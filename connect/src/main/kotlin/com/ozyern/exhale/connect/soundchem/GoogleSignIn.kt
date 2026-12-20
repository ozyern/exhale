/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.connect.soundchem

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"

/** Keeps the tokens, sealed by the platform so that a copy of the file is worth nothing elsewhere. */
interface ChemVault {
    fun load(): ByteArray?
    fun save(secret: ByteArray?)
}

/**
 * Google's sign-in for installed apps: the listener's own browser, PKCE, and a redirect back to the app.
 * [clientSecret] is only there for desktop clients; Google issues one with them and says itself that it
 * is not a secret there.
 */
class GoogleSignIn(
    private val http: ChemHttp,
    private val vault: ChemVault,
    private val clientId: String,
    private val clientSecret: String = "",
    private val tokenEndpoint: String = "https://oauth2.googleapis.com/token",
    private val now: () -> Long = System::currentTimeMillis,
) : ChemTokens {
    /** A sign-in under way: the page to open, and what its answer is checked against. */
    class Request internal constructor(val url: String, internal val state: String, internal val verifier: String, internal val redirect: String)

    @Serializable
    private data class Tokens(val access: String, val refresh: String, val expiresAt: Long)

    private val json = Json { ignoreUnknownKeys = true }
    private var tokens: Tokens? = runCatching { vault.load()?.let { json.decodeFromString(Tokens.serializer(), it.decodeToString()) } }.getOrNull()

    val isSignedIn: Boolean @Synchronized get() = tokens != null

    fun begin(redirect: String): Request {
        val verifier = random(48)
        val state = random(24)
        val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val url = "https://accounts.google.com/o/oauth2/v2/auth?" + form(
            "client_id" to clientId, "redirect_uri" to redirect, "response_type" to "code", "scope" to DRIVE_APPDATA_SCOPE,
            "code_challenge" to challenge, "code_challenge_method" to "S256", "state" to state, "access_type" to "offline", "prompt" to "consent",
        )
        return Request(url, state, verifier, redirect)
    }

    /** Finishes [request] with the query the browser came back with. */
    @Throws(IOException::class)
    fun finish(request: Request, query: String) {
        val answer = query.split('&').filter { '=' in it }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        if (answer["state"] != request.state) throw IOException("The answer wasn't to this sign-in")
        answer["error"]?.let { throw IOException(if (it == "access_denied") "Sign-in was cancelled" else "Google said: $it") }
        val code = answer["code"] ?: throw IOException("Google sent no sign-in code")
        ask("grant_type" to "authorization_code", "code" to code, "code_verifier" to request.verifier, "redirect_uri" to request.redirect)
    }

    @Synchronized
    override fun accessToken(renew: Boolean): String {
        val held = tokens ?: throw ChemSignedOutException("Not signed in to Google")
        if (!renew && held.expiresAt - now() > 60_000) return held.access
        return ask("grant_type" to "refresh_token", "refresh_token" to held.refresh).access
    }

    /** Forgets the sign-in here and tells Google to end it. What is in Drive stays. */
    @Synchronized
    fun signOut() {
        tokens?.let { held ->
            runCatching { http.call("POST", "https://oauth2.googleapis.com/revoke", emptyMap(), form("token" to held.refresh).toByteArray(), FormType) }
        }
        forget()
    }

    @Synchronized
    private fun forget() {
        tokens = null
        vault.save(null)
    }

    @Synchronized
    private fun ask(vararg fields: Pair<String, String>): Tokens {
        val client = listOfNotNull("client_id" to clientId, ("client_secret" to clientSecret).takeIf { clientSecret.isNotEmpty() })
        val reply = http.call("POST", tokenEndpoint, emptyMap(), form(*fields, *client.toTypedArray()).toByteArray(), FormType)
        val body = runCatching { json.parseToJsonElement(reply.body.decodeToString()).jsonObject }.getOrNull()
        fun text(key: String) = body?.get(key)?.jsonPrimitive?.contentOrNull
        if (reply.code !in 200..299) {
            if (text("error") == "invalid_grant") {
                forget()
                throw ChemSignedOutException("Google ended this sign-in")
            }
            throw IOException("Google answered ${reply.code}" + (text("error_description") ?: text("error"))?.let { ": $it" }.orEmpty())
        }
        val scopes = text("scope")
        if (scopes != null && DRIVE_APPDATA_SCOPE !in scopes.split(' ')) throw IOException("Exhale wasn't given its private Google Drive folder")
        val next = Tokens(
            access = text("access_token") ?: throw IOException("Google sent no access"),
            refresh = text("refresh_token") ?: tokens?.refresh ?: throw IOException("Google sent nothing to stay signed in with"),
            expiresAt = now() + (body?.get("expires_in")?.jsonPrimitive?.longOrNull ?: 3600) * 1000,
        )
        tokens = next
        vault.save(json.encodeToString(Tokens.serializer(), next).toByteArray())
        return next
    }

    private fun random(bytes: Int) = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(bytes).also(SecureRandom()::nextBytes))

    private companion object {
        const val FormType = "application/x-www-form-urlencoded"
        fun form(vararg fields: Pair<String, String>) = fields.joinToString("&") { (key, value) -> key + "=" + URLEncoder.encode(value, "UTF-8") }
    }
}

/** Where the browser hands the answer back on a PC: a port on this machine only, open for one sign-in. */
class LoopbackRedirect : AutoCloseable {
    private val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
    val uri: String = "http://127.0.0.1:${server.localPort}"

    /** The query Google came back with. Throws when nothing came in [timeoutMs], or this was closed. */
    @Throws(IOException::class)
    fun await(timeoutMs: Long = 5 * 60_000): String {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            val left = end - System.currentTimeMillis()
            if (left <= 0) throw IOException("Sign-in wasn't finished in the browser")
            server.soTimeout = left.toInt()
            val socket = try {
                server.accept()
            } catch (_: SocketTimeoutException) {
                continue
            }
            val query = socket.use {
                it.soTimeout = 5_000
                val line = runCatching { it.getInputStream().bufferedReader().readLine() }.getOrNull().orEmpty()
                // A browser asks for a favicon too; only the answer carries a state.
                val found = line.split(' ').getOrNull(1)?.substringAfter('?', "")?.takeIf { text -> "state=" in text }
                val page = if (found != null) Page else ""
                val status = if (found != null) "200 OK" else "404 Not Found"
                runCatching {
                    it.getOutputStream().write(
                        ("HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${page.toByteArray().size}\r\n" +
                            "Connection: close\r\n\r\n$page").toByteArray(),
                    )
                }
                found
            }
            if (query != null) return query
        }
    }

    override fun close() = server.close()

    private companion object {
        const val Page = "<!doctype html><meta name=viewport content='width=device-width'><title>Exhale</title>" +
            "<body style='background:#0b0b0d;color:#fff;font:17px system-ui;display:grid;place-items:center;height:100vh;margin:0'>" +
            "<p>You can close this tab and go back to Exhale.</p>"
    }
}
