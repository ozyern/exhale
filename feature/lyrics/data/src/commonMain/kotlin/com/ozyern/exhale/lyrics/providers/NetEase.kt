/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.lyrics.providers

import com.ozyern.exhale.lyrics.LyricsMatch
import kotlinx.serialization.Serializable

/** NetEase Cloud Music: a search, then the chosen song's word-timed (YRC) or line-timed file. */
object NetEase {
    private const val BASE = "https://music.163.com/api"
    private val headers = mapOf("User-Agent" to "Mozilla/5.0", "Referer" to "https://music.163.com/")

    suspend fun lyrics(title: String, artist: String, durationMs: Long, album: String? = null): List<LyricLine>? {
        val search = "$BASE/search/get".toHttpUrl().newBuilder()
            .addQueryParameter("s", "$title $artist")
            .addQueryParameter("type", "1")
            .addQueryParameter("limit", "10")
            .build()
        val id = pick(get(search) ?: return null, title, artist, durationMs, album) ?: return null
        val lyric = "$BASE/song/lyric/v1".toHttpUrl().newBuilder()
            .addQueryParameter("id", id.toString())
            .apply { for (kind in listOf("lv", "kv", "tv", "rv", "yv", "ytv", "yrv")) addQueryParameter(kind, "0") }
            .build()
        return parse(get(lyric) ?: return null)
    }

    internal fun pick(body: String, title: String, artist: String, durationMs: Long, album: String? = null): Long? {
        val songs = runCatching { lyricsJson.decodeFromString<Search>(body) }.getOrNull()?.result?.songs.orEmpty()
        return LyricsMatch.best("NetEase", songs, title, artist, durationMs / 1000.0, album) { song ->
            LyricsMatch.Candidate(song.name, song.artists.joinToString(", ") { it.name }, song.duration / 1000.0, song.album?.name)
        }?.id
    }

    internal fun parse(body: String): List<LyricLine>? {
        val answer = runCatching { lyricsJson.decodeFromString<Lyric>(body) }.getOrNull() ?: return null
        return answer.yrc?.lyric?.let(KaraokeLrc::parse)?.takeIf { it.isNotEmpty() }
            ?: answer.lrc?.lyric?.let(LrcLib::parseLrc)?.takeIf { it.isNotEmpty() }
    }

    private suspend fun get(url: HttpUrl): String? = providerGet(url.toString(), headers, 6_000, 3_000)

    @Serializable
    private data class Search(val result: Result? = null)

    @Serializable
    private data class Result(val songs: List<Song> = emptyList())

    @Serializable
    private data class Song(val id: Long, val name: String = "", val artists: List<Named> = emptyList(), val duration: Long = 0, val album: Named? = null)

    @Serializable
    private data class Named(val name: String = "")

    @Serializable
    private data class Lyric(val lrc: Text? = null, val yrc: Text? = null)

    @Serializable
    private data class Text(val lyric: String? = null)
}
