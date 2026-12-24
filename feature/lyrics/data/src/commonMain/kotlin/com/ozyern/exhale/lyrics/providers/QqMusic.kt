/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.lyrics.providers

import com.ozyern.exhale.lyrics.LyricsMatch
import kotlinx.serialization.Serializable

/** QQ Music's line-timed lyrics: a search, then the chosen song's file. */
object QqMusic {
    private val headers = mapOf("User-Agent" to "Mozilla/5.0", "Referer" to "https://y.qq.com/")

    suspend fun lyrics(title: String, artist: String, durationMs: Long, album: String? = null): List<LyricLine>? {
        val words = "$title $artist".replace("\\", " ").replace("\"", " ")
        val question = """{"comm":{"ct":19,"cv":1859},"req":{"method":"DoSearchForQQMusicDesktop",""" +
            """"module":"music.search.SearchCgiService","param":{"num_per_page":10,"page_num":1,"query":"$words","search_type":0}}}"""
        val search = "https://u.y.qq.com/cgi-bin/musicu.fcg".toHttpUrl().newBuilder().addQueryParameter("data", question).build()
        val mid = pick(get(search) ?: return null, title, artist, durationMs, album) ?: return null
        val lyric = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg".toHttpUrl().newBuilder()
            .addQueryParameter("songmid", mid)
            .addQueryParameter("format", "json")
            .addQueryParameter("nobase64", "1")
            .build()
        return parse(get(lyric) ?: return null)
    }

    internal fun pick(body: String, title: String, artist: String, durationMs: Long, album: String? = null): String? {
        val songs = runCatching { lyricsJson.decodeFromString<Search>(body) }.getOrNull()?.req?.data?.body?.song?.list.orEmpty()
        return LyricsMatch.best("QQ Music", songs, title, artist, durationMs / 1000.0, album) { song ->
            LyricsMatch.Candidate(song.title ?: song.name, song.singer.joinToString(", ") { it.name }, song.interval.toDouble(), song.album?.name)
        }?.mid
    }

    internal fun parse(body: String): List<LyricLine>? {
        val text = runCatching { lyricsJson.decodeFromString<Lyric>(body) }.getOrNull()?.lyric ?: return null
        return LrcLib.parseLrc(EnhancedLrc.decodeEntities(text)).takeIf { it.isNotEmpty() }
    }

    private suspend fun get(url: HttpUrl): String? = providerGet(url.toString(), headers, 6_000, 3_000)

    @Serializable
    private data class Search(val req: Req? = null)

    @Serializable
    private data class Req(val data: Data? = null)

    @Serializable
    private data class Data(val body: Body? = null)

    @Serializable
    private data class Body(val song: Songs? = null)

    @Serializable
    private data class Songs(val list: List<Song> = emptyList())

    @Serializable
    private data class Song(
        val mid: String,
        val name: String = "",
        val title: String? = null,
        val singer: List<Named> = emptyList(),
        val interval: Int = 0,
        val album: Named? = null,
    )

    @Serializable
    private data class Named(val name: String = "")

    @Serializable
    private data class Lyric(val lyric: String? = null)
}
