/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** How long a song handed over from a phone is silent for, cold and made ready. EXHALE_SMOKE=1 to run. */
class HandoverSmokeTest {
    @Test
    fun aSongFromThePhoneStartsSoon() = runBlocking {
        assumeTrue("set EXHALE_SMOKE=1 to run", System.getenv("EXHALE_SMOKE") == "1")
        YouTube.visitorData = YouTube.visitorData().getOrThrow()
        com.ozyern.exhale.desktop.data.AppSettings.update { it.copy(preferLossless = true) }
        val songs = listOf("Aya Nakamura Copines", "Sabrina Carpenter Espresso", "Daft Punk Instant Crush", "Adele Hello", "Coldplay Yellow", "The Weeknd Blinding Lights", "Arctic Monkeys 505")
            .map { YouTube.search(it, YouTube.SearchFilter.FILTER_SONG).getOrThrow().items.filterIsInstance<SongItem>().first() }
        val player = DesktopPlayer(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        fun start(song: SongItem, carryOn: Boolean): Long {
            val from = System.currentTimeMillis()
            player.play(listOf(song), 0, 60.0, carryOn)
            while (System.currentTimeMillis() - from < 40_000 && !(player.state.value.current?.id == song.id && player.state.value.isPlaying && player.position.value > 60.1)) Thread.sleep(20)
            return System.currentTimeMillis() - from
        }
        try {
            player.setVolume(0)
            start(songs[0], false) // The player's own first start.
            for (i in 1..2) println("HANDOVER as before: ${start(songs[i], false)} ms")
            for (i in 3..4) println("HANDOVER cold: ${start(songs[i], true)} ms")
            for (i in 5..6) {
                player.prepare(songs[i])
                Thread.sleep(8_000)
                val took = start(songs[i], true)
                println("HANDOVER made ready: $took ms")
                assertTrue("took $took ms", took < 4_000)
                // And it stays playing while the lossless copy takes over, if there is one.
                var last = System.currentTimeMillis()
                var place = player.position.value
                var quiet = 0L
                val until = last + 45_000
                while (System.currentTimeMillis() < until) {
                    Thread.sleep(50)
                    val now = System.currentTimeMillis()
                    if (player.position.value != place) {
                        place = player.position.value
                        last = now
                    }
                    quiet = maxOf(quiet, now - last)
                }
                println("HANDOVER longest pause after: $quiet ms, lossless=${player.state.value.isLossless} at ${player.position.value}")
                assertTrue("went quiet for $quiet ms", quiet < 2_500)
            }
        } finally {
            player.close()
        }
    }
}
