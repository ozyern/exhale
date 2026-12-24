/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.connect.soundchem

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.URLEncoder

/** The app's own HTTP client, as little of it as syncing needs. */
fun interface ChemHttp {
    class Reply(val code: Int, val body: ByteArray)

    @Throws(IOException::class)
    fun call(method: String, url: String, headers: Map<String, String>, body: ByteArray?, contentType: String?): Reply
}

/** A private folder in the cloud holding this app's files and nothing else. */
interface ChemCloud {
    /** [version] changes whenever the content does. */
    data class Entry(val id: String, val name: String, val version: String)

    @Throws(IOException::class) fun list(): List<Entry>
    @Throws(IOException::class) fun read(entry: Entry): ByteArray

    /** Writes over [existing], or makes a new file called [name]. */
    @Throws(IOException::class) fun write(name: String, existing: Entry?, bytes: ByteArray): Entry
    @Throws(IOException::class) fun delete(entry: Entry)
}

/** Google turned the sign-in down; asking again without the listener won't help. */
class ChemSignedOutException(message: String) : IOException(message)

/** Where a valid access token comes from: renewed by the platform's own sign-in. */
fun interface ChemTokens {
    @Throws(IOException::class)
    fun accessToken(renew: Boolean): String
}

/**
 * The hidden application-data folder of the listener's Google Drive. Only Exhale can open it, it does
 * not show among their files, and it stays when Exhale is uninstalled.
 */
class DriveAppData(private val http: ChemHttp, private val tokens: ChemTokens, private val base: String = "https://www.googleapis.com") : ChemCloud {
    private val json = Json { ignoreUnknownKeys = true }

    override fun list(): List<ChemCloud.Entry> {
        val all = ArrayList<ChemCloud.Entry>()
        var page: String? = null
        do {
            val next = page?.let { "&pageToken=" + encode(it) }.orEmpty()
            val reply = call("GET", "$base/drive/v3/files?spaces=appDataFolder&pageSize=1000&fields=" + encode("nextPageToken,files($Fields)") + next).json()
            reply["files"]?.jsonArray?.forEach { all += entry(it.jsonObject) }
            page = reply.text("nextPageToken")
        } while (page != null)
        return all
    }

    override fun read(entry: ChemCloud.Entry): ByteArray = call("GET", "$base/drive/v3/files/${entry.id}?alt=media").body

    override fun write(name: String, existing: ChemCloud.Entry?, bytes: ByteArray): ChemCloud.Entry {
        val type = if (name.endsWith(".gz")) "application/gzip" else "application/json"
        val fields = "fields=" + encode(Fields)
        if (existing != null) {
            return entry(call("PATCH", "$base/upload/drive/v3/files/${existing.id}?uploadType=media&$fields", bytes, type).json())
        }
        val boundary = "exhale-sound-chem-part"
        val head = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n{\"name\":\"$name\",\"parents\":[\"appDataFolder\"]}\r\n--$boundary\r\nContent-Type: $type\r\n\r\n"
        val body = head.toByteArray() + bytes + "\r\n--$boundary--\r\n".toByteArray()
        return entry(call("POST", "$base/upload/drive/v3/files?uploadType=multipart&$fields", body, "multipart/related; boundary=$boundary").json())
    }

    override fun delete(entry: ChemCloud.Entry) {
        call("DELETE", "$base/drive/v3/files/${entry.id}", missingIsFine = true)
    }

    /** The signed-in account's address, for the settings card. */
    fun account(): String? = call("GET", "$base/drive/v3/about?fields=" + encode("user(emailAddress,displayName)")).json()["user"]?.jsonObject
        ?.let { it.text("emailAddress") ?: it.text("displayName") }

    private fun call(method: String, url: String, body: ByteArray? = null, type: String? = null, missingIsFine: Boolean = false): ChemHttp.Reply {
        fun once(renew: Boolean) = http.call(method, url, mapOf("Authorization" to "Bearer ${tokens.accessToken(renew)}"), body, type)
        var reply = once(renew = false)
        if (reply.code == 401) reply = once(renew = true)
        return when {
            reply.code in 200..299 || missingIsFine && reply.code == 404 -> reply
            reply.code == 401 -> throw ChemSignedOutException("Google Drive no longer accepts this sign-in")
            else -> throw IOException("Google Drive answered ${reply.code}${reason(reply)}")
        }
    }

    private fun reason(reply: ChemHttp.Reply): String =
        runCatching { reply.json()["error"]?.jsonObject?.text("message") }.getOrNull()?.let { ": $it" }.orEmpty()

    private fun entry(file: JsonObject) = ChemCloud.Entry(
        id = file.text("id") ?: throw IOException("Google Drive sent a file without an id"),
        name = file.text("name").orEmpty(),
        version = file.text("md5Checksum") ?: file.text("modifiedTime").orEmpty(),
    )

    private fun ChemHttp.Reply.json(): JsonObject =
        runCatching { json.parseToJsonElement(body.decodeToString()).jsonObject }.getOrElse { throw IOException("Google Drive sent something unreadable") }

    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private companion object {
        const val Fields = "id,name,md5Checksum,modifiedTime"
    }
}
