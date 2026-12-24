/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.lyrics.providers

import com.ozyern.exhale.lyrics.LyricsMatch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** JioSaavn: words without timing, strong on Hindi and regional film songs nobody else has. */
object JioSaavn {
    private const val BASE = "https://www.jiosaavn.com/api.php"

    suspend fun lyrics(title: String, artist: String, durationMs: Long, album: String? = null): List<LyricLine>? {
        val found = call("search.getResults") {
            addQueryParameter("q", "$title $artist")
            addQueryParameter("n", "15")
            addQueryParameter("p", "1")
        } ?: return null
        val id = pick(found, title, artist, durationMs, album) ?: return null
        return parse(call("lyrics.getLyrics") { addQueryParameter("lyrics_id", id) } ?: return null)
    }

    internal fun pick(body: String, title: String, artist: String, durationMs: Long, album: String? = null): String? {
        val songs = runCatching { lyricsJson.decodeFromString<Search>(body) }.getOrNull()?.results.orEmpty()
            .filter { it.info?.hasLyrics == "true" }
        return LyricsMatch.best("JioSaavn", songs, title, artist, durationMs / 1000.0, album) { song ->
            LyricsMatch.Candidate(
                song.title,
                song.info?.artists?.primary.orEmpty().joinToString(", ") { it.name },
                song.info?.duration?.toDoubleOrNull(),
                song.info?.album,
            )
        }?.id
    }

    internal fun parse(body: String): List<LyricLine>? {
        val text = runCatching { lyricsJson.decodeFromString<Lyric>(body) }.getOrNull()?.lyrics ?: return null
        return text.replace(BREAK, "\n").lineSequence()
            .map { EnhancedLrc.decodeEntities(it.replace(TAG, "")).trim() }
            .filter { it.isNotEmpty() }
            .map { LyricLine(0L, it) }
            .toList().takeIf { it.isNotEmpty() }
    }

    private suspend fun call(name: String, more: HttpUrl.Builder.() -> Unit): String? = lyricsGet(
        BASE.toHttpUrl().newBuilder()
            .addQueryParameter("__call", name)
            .addQueryParameter("_format", "json")
            .addQueryParameter("_marker", "0")
            .addQueryParameter("api_version", "4")
            .addQueryParameter("ctx", "web6dot0")
            .apply(more).build().toString(),
    )

    private val BREAK = Regex("(?i)<br\\s*/?>")
    private val TAG = Regex("<[^>]+>")

    @Serializable
    private data class Search(val results: List<Song> = emptyList())

    @Serializable
    private data class Song(val id: String, val title: String = "", @SerialName("more_info") val info: Info? = null)

    @Serializable
    private data class Info(
        val album: String? = null,
        val duration: String? = null,
        @SerialName("has_lyrics") val hasLyrics: String? = null,
        @SerialName("artistMap") val artists: Artists? = null,
    )

    @Serializable
    private data class Artists(@SerialName("primary_artists") val primary: List<Named> = emptyList())

    @Serializable
    private data class Named(val name: String = "")

    @Serializable
    private data class Lyric(val lyrics: String? = null)
}
