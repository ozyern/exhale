/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.bestpart.BestPart
import com.ozyern.exhale.bestpart.BestPartStart
import com.ozyern.exhale.bestpart.Heatmap
import com.ozyern.exhale.bestpart.LyricLine
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.YouTubeClient
import java.util.Locale
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Where the player's Best Part button jumps to, worked out by the Android app's own [BestPart]. */
object SongBestPart {
    private const val Origin = "https://www.youtube.com"
    private val YouTubeId = Regex("[A-Za-z0-9_-]{11}")
    private val curves = ConcurrentHashMap<String, Optional<Heatmap>>()

    /** Null when only a guess could place it: the button is offered only for the real thing. */
    suspend fun startMs(songId: String, durationMs: Long, lines: List<LyricLine>): Long? {
        val heat = if (YouTubeId.matches(songId)) curve(songId) else null
        return BestPart.pick(heat, lines, durationMs).takeIf { it.source != BestPartStart.Source.FALLBACK }?.startMs
    }

    private suspend fun curve(videoId: String): Heatmap? {
        curves[videoId]?.let { return it.orElse(null) }
        val answer = withContext(Dispatchers.IO) { runCatching { BestPart.parseHeatmap(next(videoId)) } }
        // No answer isn't the same as no curve, so only an answer is kept.
        return answer.onSuccess {
            if (curves.size > 300) curves.clear()
            curves[videoId] = Optional.ofNullable(it)
        }.getOrNull()
    }

    /** youtube.com's own answer: the curve isn't in YouTube Music's, and needs no account. */
    private fun next(videoId: String) = buildJsonObject {
        putJsonObject("context") {
            putJsonObject("client") {
                put("clientName", YouTubeClient.WEB.clientName)
                put("clientVersion", YouTubeClient.WEB.clientVersion)
                put("hl", Locale.getDefault().toLanguageTag())
            }
        }
        put("videoId", videoId)
    }.toString().let { body ->
        val request = Request.Builder()
            .url("$Origin/youtubei/v1/next?prettyPrint=false")
            .header("User-Agent", YouTubeClient.WEB.userAgent)
            .header("Origin", Origin)
            .header("Referer", "$Origin/")
            .header("X-YouTube-Client-Name", YouTubeClient.WEB.clientId)
            .header("X-YouTube-Client-Version", YouTubeClient.WEB.clientVersion)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        val http = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).dns(IpFamily).proxy(YouTube.proxy).build()
        http.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            Json.parseToJsonElement(response.body.string()).jsonObject
        }
    }
}
