/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.desktop.lyrics

import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * How long Exhale for Windows takes to show lyrics, cold and from its cache, and what it picks,
 * for a popular song, a less-known one, a non-English one and one without lyrics. Prints one line
 * per song with the YouTube id and length, so the Android probe can ask for exactly the same
 * recordings. EXHALE_SMOKE=1 to run (it goes to the network).
 */
class LyricsTimingProbe {
    @Test
    fun timings() = runBlocking {
        assumeTrue("set EXHALE_SMOKE=1 to run", System.getenv("EXHALE_SMOKE") == "1")
        YouTube.visitorData = YouTube.visitorData().getOrThrow()
        val queries = listOf(
            "popular" to "Espresso Sabrina Carpenter",
            "less-known" to "Cherry-coloured Funk Cocteau Twins",
            "non-English" to "Kesariya Arijit Singh",
            "no lyrics" to "Weightless Marconi Union",
        )
        for ((kind, query) in queries) {
            val song = YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrNull()
                ?.items?.filterIsInstance<SongItem>()?.firstOrNull()
            if (song == null) {
                println("TIMING $kind | $query | no search result")
                continue
            }
            val duration = song.duration ?: 0
            val coldStart = System.nanoTime()
            val cold = LyricsRepository.lyricsFor(song, duration)
            val coldMs = (System.nanoTime() - coldStart) / 1_000_000
            val warmStart = System.nanoTime()
            LyricsRepository.lyricsFor(song, duration)
            val warmMs = (System.nanoTime() - warmStart) / 1_000_000
            val picked = when (cold) {
                is Lyrics.Synced -> "${cold.source} ${if (cold.wordLevel) "word" else "line"} ${cold.lines.size} lines"
                is Lyrics.Plain -> "${cold.source} plain ${cold.lines.size} lines"
                Lyrics.NotFound -> "not found"
            }
            println(
                "TIMING $kind | id=${song.id} title=${song.title} artist=${song.artists.joinToString { it.name }} " +
                    "album=${song.album?.name} duration=$duration | cold=${coldMs}ms cached=${warmMs}ms | $picked",
            )
        }
    }
}
