package com.ozyern.exhale.connect.soundchem

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import kotlin.concurrent.thread

/** The Drive client and the sign-in against a stand-in for Google that answers as its documentation says it does. */
class DriveTest {
    private val files = LinkedHashMap<String, Pair<String, ByteArray>>()
    private var validToken = "token-1"
    private var refreshes = 0
    private var revoked = false
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { createContext("/", ::answer); start() }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val client = HttpClient.newHttpClient()
    private val http = ChemHttp { method, url, headers, body, type ->
        val request = HttpRequest.newBuilder(URI(url)).method(method, body?.let(HttpRequest.BodyPublishers::ofByteArray) ?: HttpRequest.BodyPublishers.noBody())
        headers.forEach(request::header)
        type?.let { request.header("Content-Type", it) }
        client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray()).let { ChemHttp.Reply(it.statusCode(), it.body()) }
    }
    private val vault = object : ChemVault {
        var held: ByteArray? = null
        override fun load() = held
        override fun save(secret: ByteArray?) { held = secret }
    }

    @After fun stop() = server.stop(0)

    private fun form(text: String) = text.split('&').filter { it.isNotEmpty() }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }

    private fun file(id: String) = files.getValue(id).let { (name, bytes) ->
        val sum = MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }
        """{"id":"$id","name":"$name","md5Checksum":"$sum"}"""
    }

    private fun answer(call: HttpExchange) {
        val body = call.requestBody.readBytes()
        val (code, text) = runCatching { answer(call, body) }.getOrElse { 500 to it.toString().toByteArray() }
        call.sendResponseHeaders(code, if (text.isEmpty()) -1 else text.size.toLong())
        call.responseBody.use { it.write(text) }
    }

    private fun answer(call: HttpExchange, body: ByteArray): Pair<Int, ByteArray> {
        val path = call.requestURI.path
        val query = form(call.requestURI.rawQuery.orEmpty())
        if (path == "/token") {
            val sent = form(body.decodeToString())
            if (revoked) return 400 to """{"error":"invalid_grant"}""".toByteArray()
            if (sent["grant_type"] == "refresh_token") validToken = "token-${++refreshes + 1}"
            val refresh = if (sent["grant_type"] == "authorization_code") ""","refresh_token":"refresh"""" else ""
            return 200 to """{"access_token":"$validToken","expires_in":3600,"scope":"$DRIVE_APPDATA_SCOPE"$refresh}""".toByteArray()
        }
        if (call.requestHeaders.getFirst("Authorization") != "Bearer $validToken") return 401 to "{}".toByteArray()
        val id = path.substringAfterLast('/')
        return when (call.requestMethod) {
            "GET" -> when {
                path == "/drive/v3/files" -> {
                    assertEquals("appDataFolder", query["spaces"])
                    // Two to a page, so that the paging is used.
                    val from = query["pageToken"]?.toInt() ?: 0
                    val more = if (from + 2 < files.size) """"nextPageToken":"${from + 2}",""" else ""
                    200 to """{$more"files":[${files.keys.drop(from).take(2).joinToString(",", transform = ::file)}]}""".toByteArray()
                }
                path == "/drive/v3/about" -> 200 to """{"user":{"emailAddress":"someone@example.com"}}""".toByteArray()
                else -> { assertEquals("media", query["alt"]); 200 to files.getValue(id).second }
            }
            "POST" -> {
                assertEquals("multipart", query["uploadType"])
                val text = body.toString(Charsets.ISO_8859_1)
                assertTrue("\"parents\":[\"appDataFolder\"]" in text)
                val name = Regex("\"name\":\"([^\"]+)\"").find(text)!!.groupValues[1]
                val start = text.indexOf("\r\n\r\n", text.indexOf("\r\n\r\n") + 4) + 4
                val made = "f${files.size}"
                files[made] = name to text.substring(start, text.lastIndexOf("\r\n--")).toByteArray(Charsets.ISO_8859_1)
                200 to file(made).toByteArray()
            }
            "PATCH" -> { files[id] = files.getValue(id).first to body; 200 to file(id).toByteArray() }
            else -> (if (files.remove(id) != null) 204 else 404) to ByteArray(0)
        }
    }

    private fun google() = GoogleSignIn(http, vault, "client", "secret", "$base/token")

    private fun signedIn(): GoogleSignIn {
        val google = google()
        LoopbackRedirect().use { redirect ->
            val request = google.begin(redirect.uri)
            val asked = form(request.url.substringAfter('?'))
            assertEquals(DRIVE_APPDATA_SCOPE, asked["scope"])
            assertEquals("S256", asked["code_challenge_method"])
            assertEquals(redirect.uri, asked["redirect_uri"])
            thread {
                http.call("GET", redirect.uri + "/favicon.ico", emptyMap(), null, null)
                http.call("GET", redirect.uri + "/?state=${asked["state"]}&code=abc", emptyMap(), null, null)
            }
            google.finish(request, redirect.await(10_000))
        }
        return google
    }

    @Test fun signsInThroughTheBrowserAndStaysSignedIn() {
        assertTrue(signedIn().isSignedIn)
        assertTrue(google().isSignedIn)
    }

    @Test fun anAnswerToAnotherSignInIsRefused() {
        val google = google()
        assertTrue(runCatching { google.finish(google.begin("http://127.0.0.1:1"), "state=someone-elses&code=abc") }.isFailure)
        assertFalse(google.isSignedIn)
    }

    @Test fun readsWritesListsAndDeletes() {
        val drive = DriveAppData(http, signedIn(), base)
        val bytes = ChemCodec.encode(ChemMonthFile(month = "2026-12", updatedAt = 1, devices = emptyList(), plays = emptyList()))
        val made = (1..5).map { drive.write("sound_chem_2026-0${it}_x.json.gz", null, bytes) }
        assertEquals(5, drive.list().size)
        assertArrayEquals(bytes, drive.read(made[2]))
        val changed = drive.write(made[0].name, made[0], byteArrayOf(1, 2, 3))
        assertEquals(made[0].id, changed.id)
        assertTrue(changed.version != made[0].version)
        drive.delete(made[1])
        drive.delete(made[1])
        assertEquals(4, drive.list().size)
        assertEquals("someone@example.com", drive.account())
    }

    @Test fun anExpiredTokenIsRenewedAndARevokedOneSignsOut() {
        val google = signedIn()
        val drive = DriveAppData(http, google, base)
        validToken = "something else"
        drive.list()
        assertEquals(1, refreshes)
        validToken = "something else"
        revoked = true
        assertTrue(runCatching { drive.list() }.exceptionOrNull() is ChemSignedOutException)
        assertFalse(google.isSignedIn)
    }
}
