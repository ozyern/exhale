/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player.mix

import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.Mpv
import com.ozyern.exhale.desktop.player.StreamHeaders
import com.ozyern.exhale.desktop.player.StreamLog
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Two real songs mixed by the real player, muted. EXHALE_SMOKE=1 to run. */
class MixSmokeTest {
    private val ui = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    private suspend fun song(query: String) = YouTube.search(query, YouTube.SearchFilter.FILTER_SONG)
        .getOrThrow().items.filterIsInstance<SongItem>().first()

    private suspend fun until(seconds: Int, what: String, done: () -> Boolean) {
        repeat(seconds * 10) {
            if (done()) return
            delay(100)
        }
        println("LOG " + StreamLog.text().lines().takeLast(25).joinToString("\nLOG "))
        throw AssertionError("gave up waiting for $what")
    }

    private fun mixTwo(mode: String, seconds: Int, after: suspend (DesktopPlayer, List<SongItem>) -> Unit) = runBlocking {
        assumeTrue("set EXHALE_SMOKE=1 to run", System.getenv("EXHALE_SMOKE") == "1")
        YouTube.visitorData = YouTube.visitorData().getOrThrow()
        AppSettings.update { it.copy(songMix = mode, crossfadeSeconds = seconds, preferLossless = false, persistentQueue = false) }
        val songs = listOf(song("Dua Lipa Levitating"), song("The Weeknd Blinding Lights"), song("Daft Punk One More Time"))
        val player = withContext(ui) { DesktopPlayer(CoroutineScope(SupervisorJob() + ui)) }
        try {
            withContext(ui) {
                player.setVolume(0)
                player.play(songs, 0)
            }
            until(40, "the first song") { player.position.value > 1 }
            if (mode == "AUTOMIX") until(120, "both analyses") { SongAnalyses.of(songs[0].id).isUsable && SongAnalyses.of(songs[1].id).isUsable }
            until(10, "a mix window") { player.mixWindow.value != null }
            val window = player.mixWindow.value!!
            val length = player.state.value.durationSeconds
            println("MIX $mode window ${window.start * length}..${window.endInclusive * length} of $length")
            withContext(ui) { player.seekTo(window.start * length - 14.0) }
            until(60, "the mix") { player.mixing.value != null }
            println("MIX started: ${player.state.value.current?.title} at ${player.position.value}, ${player.mixing.value}")
            assertEquals(songs[1].id, player.state.value.current?.id)
            after(player, songs)
        } finally {
            println("LOG " + StreamLog.text().lines().filter { "mix" in it.lowercase() }.joinToString("\nLOG "))
            withContext(ui) { player.close() }
        }
    }

    @Test
    fun autoMixRunsThrough() = mixTwo("AUTOMIX", 5) { player, songs ->
        val millis = player.mixing.value!!.millis
        val from = player.position.value
        until(millis / 1000 + 5, "the mix to end") { player.mixing.value == null }
        println("MIX over: ${player.state.value.current?.title} went ${player.position.value - from} s in a $millis ms mix")
        assertTrue("the new song didn't play through", player.position.value - from > millis / 1000.0 * 0.85)
        delay(2_000)
        assertEquals(songs[1].id, player.state.value.current?.id)
        assertTrue(player.state.value.isPlaying && player.state.value.error == null)
    }

    @Test
    fun crossfadeSurvivesPauseSeekAndSkip() = mixTwo("CROSSFADE", 8) { player, songs ->
        delay(1_000)
        withContext(ui) { player.togglePlayPause() }
        delay(500)
        val held = player.position.value
        delay(1_500)
        assertTrue("paused, but it moved on", abs(player.position.value - held) < 0.3)
        withContext(ui) { player.togglePlayPause() }
        delay(700)
        withContext(ui) { player.seekTo(60.0) }
        delay(1_500)
        assertEquals(null, player.mixing.value)
        assertTrue("seek was lost: ${player.position.value}", player.position.value in 60.0..64.0)
        withContext(ui) { player.next() }
        until(30, "the song skipped to") { player.state.value.current?.id == songs[2].id && player.position.value > 1 }
    }

    /** The mix's filters, on a file: a high tone is gone once the low-pass comes down, and untouched before. */
    @Test
    fun filtersCut() {
        val dir = File("build/mix-test").apply { mkdirs() }
        val rate = 44_100
        val wav = File(dir, "tone.wav")
        val frames = rate * 8
        val data = java.nio.ByteBuffer.allocate(44 + frames * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + frames * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(frames * 2)
        repeat(frames) { data.putShort((sin(2 * PI * 6000 * it / rate) * 12000).toInt().toShort()) }
        wav.writeBytes(data.array())
        fun render(cut: Boolean): Double {
            val out = File(dir, "out-$cut.pcm")
            var ended = false
            Mpv(
                object : Mpv.Listener { override fun onEndOfFile() { ended = true } },
                extraOptions = mapOf("ao" to "pcm", "ao-pcm-file" to out.absolutePath, "ao-pcm-waveheader" to "no", "audio-format" to "s16", "cache" to "no"),
            ).use { mpv ->
                assertTrue(mpv.setProperty("af", "@mix:lavfi=[highpass=f=20:mix=0,lowpass=f=20000:mix=0]"))
                mpv.load(wav.absolutePath, StreamHeaders("test", null, null), cued = true)
                Thread.sleep(700)
                if (cut) {
                    mpv.turnFilter("mix", "frequency", "400", "lowpass")
                    mpv.turnFilter("mix", "mix", "1", "lowpass")
                }
                mpv.setPaused(false)
                val deadline = System.nanoTime() + 20_000_000_000
                while (!ended && System.nanoTime() < deadline) Thread.sleep(50)
            }
            val bytes = out.readBytes()
            val from = bytes.size / 2 / 2 * 2
            return (from until bytes.size - 1 step 2).maxOf { abs((bytes[it + 1].toInt() shl 8) or (bytes[it].toInt() and 0xFF)) }.toDouble()
        }
        val open = render(false)
        val closed = render(true)
        println("MIX filter: open $open closed $closed")
        assertTrue("the open filter changed the sound", open in 11_900.0..12_100.0)
        assertTrue("the low-pass did nothing", closed < open / 20)
    }
}
