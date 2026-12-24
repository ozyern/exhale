/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.data

import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem
import com.ozyern.exhale.innertube.models.YouTubeLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Real searches, end to end, however they are spelled. Run with -PexhaleSmoke=1. */
class SearchQualityTest {
    private class Wanted(val album: String, val artist: String, val songs: List<String>, vararg val spellings: String)

    private val wanted = listOf(
        Wanted("Short n' Sweet", "Sabrina Carpenter", listOf("Espresso", "Please Please Please", "Taste"), "short n sweet", "Short n' Sweet", "short n’ sweet", "SHORT N SWEET"),
        Wanted("Minutes to Midnight", "Linkin Park", listOf("What I've Done", "Bleed It Out", "Given Up"), "minutes to midnight", "Minutes To Midnight!"),
        Wanted("fruitcake", "Sabrina Carpenter", listOf("A Nonsense Christmas", "buy me presents"), "fruitcake", "Fruitcake."),
    )

    /** Uploads that share a word with these and nothing else. */
    private val strangers = listOf("DJ Bhav", "Nyashinski", "Linwoodnate", "Eli Viibez")

    private fun YTItem.line() = when (this) {
        is SongItem -> "Song '$title' by ${artists.joinToString { it.name }} [${album?.name}] plays=$playCount ${duration}s"
        is AlbumItem -> "Album '$title' by ${artists?.joinToString { it.name }} $year"
        else -> "${this::class.simpleName} '$title'"
    }

    @Test
    fun india() = check("IN")

    @Test
    fun unitedStates() = check("US")

    private fun check(country: String) = runBlocking {
        assumeTrue(System.getenv("EXHALE_SMOKE") == "1")
        YouTube.locale = YouTubeLocale(gl = country, hl = "en")
        YouTube.visitorData = YouTube.visitorData().getOrThrow()
        val wrong = wanted.flatMap { want -> want.spellings.map { want to it } }.map { (want, typed) ->
            async(Dispatchers.IO) {
                val page = CatalogueSearch.search(typed).last()
                val top = page.top
                val report = buildString {
                    appendLine("QUALITY [$country] $typed -> ${top?.line()}")
                    page.songs.take(6).forEach { appendLine("QUALITY   song ${it.line()}") }
                    appendLine("QUALITY   artists ${page.artists.take(6).joinToString { it.title }}")
                    appendLine("QUALITY   albums ${page.albums.take(6).joinToString { it.line() }}")
                    append("QUALITY   ${page.songs.size} songs, ${page.playlists.size} playlists, ${page.videos.size} videos: ${page.videos.take(3).joinToString { it.title }}")
                }
                println(report)
                buildList {
                    val right = (top is AlbumItem && top.title.equals(want.album, true) && top.artists.orEmpty().any { it.name == want.artist }) ||
                        (top is ArtistItem && top.title == want.artist)
                    if (!right) add("[$country] $typed: top is ${top?.line()}")
                    want.songs.filter { name -> page.songs.none { it.title.startsWith(name, true) && it.artists.any { a -> a.name == want.artist } } }
                        .forEach { add("[$country] $typed: no $it") }
                    if (page.artists.none { it.title == want.artist } && top !is ArtistItem) add("[$country] $typed: no ${want.artist} in Artists")
                    val shown = page.songs + page.albums + page.artists + page.videos
                    shown.map { it.line() }.filter { line -> strangers.any { it in line } }.forEach { add("[$country] $typed: shows $it") }
                }
            }
        }.awaitAll().flatten()
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }
}
