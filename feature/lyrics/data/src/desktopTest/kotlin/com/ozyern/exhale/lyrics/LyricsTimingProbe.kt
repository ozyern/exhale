/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.lyrics

import com.music.innertube.YouTube
import com.music.innertube.models.WatchEndpoint
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.time.TimeSource

/**
 * How long the shared lyrics engine takes, cold and from its cache, for a popular song, a
 * less-known one, a non-English one and one without lyrics: when the first lyrics could be shown,
 * when "no lyrics" could be said, when the lookup ends, and what it picked. Every source's answer
 * is traced with its time. The recordings are the ones the Windows probe resolved.
 * EXHALE_SMOKE=1 to run (it goes to the network).
 */
class LyricsTimingProbe {
    private val songs = listOf(
        "popular" to LyricsRequest("kIft-LUHHVA", "Espresso", "Sabrina Carpenter", 176, "Short n' Sweet"),
        "less-known" to LyricsRequest("PbbUeLkZt74", "Cherry-coloured Funk", "Cocteau Twins", 193, "Heaven or Las Vegas"),
        "non-English" to LyricsRequest("NJAv_7lHUIU", "Kesariya (From \"Brahmastra\")", "Arijit Singh", 269, "Kesariya (From \"Brahmastra\")"),
        "no lyrics" to LyricsRequest("eQ6--TNre9k", "Weightless Part 1", "Marconi Union", 487, "Weightless (Ambient Transmissions Vol. 2)"),
    )

    @Test
    fun timings() = runBlocking {
        if (System.getenv("EXHALE_SMOKE") != "1") return@runBlocking
        YouTubeLyricsBackend.install(object : YouTubeLyricsBackend {
            override suspend fun lyrics(videoId: String): String? =
                YouTube.next(WatchEndpoint(videoId = videoId)).getOrNull()?.lyricsEndpoint
                    ?.let { YouTube.lyrics(it).getOrNull() }
        })
        val dir = File(System.getProperty("java.io.tmpdir"), "exhale-lyrics-probe").apply { deleteRecursively() }
        val engine = LyricsEngine(FileLyricsCache(dir), ::systemNow)
        val providers = LyricsProviderRegistry.getDefaultProviderOrder()
            .filter(LyricsProviderRegistry::enabledByDefault)
            .mapNotNull(LyricsProviderRegistry::getProvider)
        for ((kind, song) in songs) {
            val start = TimeSource.Monotonic.markNow()
            fun t() = start.elapsedNow().inWholeMilliseconds
            engine.trace = { println("PROBE    ${t().toString().padStart(6)} ms  $it") }
            var firstShown: Long? = null
            var firstSync = ""
            var verdict: Long? = null
            println("PROBE $kind | ${song.title} — ${song.artist}")
            val pick = engine.lookup(song, providers) { progress ->
                if (progress.pick != null && firstShown == null) {
                    firstShown = t()
                    firstSync = "${progress.pick.provider} ${progress.pick.sync.name.lowercase()}"
                }
                if (progress.settled && progress.pick == null && verdict == null) verdict = t()
            }
            val cold = t()
            // A fresh engine on the same disk cache: a repeat play after the app restarted.
            val again = LyricsEngine(FileLyricsCache(dir), ::systemNow)
            val warmStart = TimeSource.Monotonic.markNow()
            again.lookup(song, providers)
            val warm = warmStart.elapsedNow().inWholeMilliseconds
            println(
                "PROBE  => first shown ${firstShown ?: "-"} ms ($firstSync), no-lyrics verdict ${verdict ?: "-"} ms, " +
                    "lookup ends $cold ms, final ${pick?.provider ?: "none"} ${pick?.sync?.name?.lowercase().orEmpty()}, " +
                    "from disk cache $warm ms",
            )
        }
    }
}
