/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * The way archive.org fails lossless playback, on this PC with no internet: a FLAC with a 1 MB cover in
 * its header, from a server that holds each connection below the music's own rate and takes a moment
 * to answer each one. Read straight, mpv spends its first half-minute on the cover and then runs dry;
 * through [LosslessRangeProxy] it must start within seconds and not stop. Needs ffmpeg on PATH and
 * EXHALE_SMOKE=1, since it plays through the bundled libmpv (muted).
 */
class ThrottledLosslessTest {
    @Test
    fun aThrottledCoverHeavyFlacStartsQuicklyAndKeepsPlaying() {
        assumeTrue("set EXHALE_SMOKE=1 to run", System.getenv("EXHALE_SMOKE") == "1")
        if (System.getProperty("compose.application.resources.dir") == null) {
            System.setProperty("compose.application.resources.dir", File("../resources/windows").absolutePath)
        }
        val dir = kotlin.io.path.createTempDirectory("exhale-throttle").toFile()
        try {
            val flac = coverHeavyFlac(dir)
            val connections = AtomicInteger()
            val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
            thread(isDaemon = true) {
                while (!server.isClosed) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    connections.incrementAndGet()
                    thread(isDaemon = true) { serveThrottled(socket, flac) }
                }
            }
            val url = "http://127.0.0.1:${server.localPort}/song.flac"
            val direct = play(url, throughProxy = false)
            val proxied = play(url, throughProxy = true)
            // The song queued next: its opening read while the one before it plays.
            LosslessRangeProxy.prefetch(url, StreamHeaders(userAgent = "Exhale", origin = null, referer = null))
            Thread.sleep(PrefetchWaitMs)
            val prefetched = play(url, throughProxy = true)
            server.close()
            println("THROTTLE TEST: file ${flac.size / 1024} KB, ${PerConnectionBytesPerSecond / 1024} KB/s per connection")
            println("THROTTLE TEST: direct  $direct")
            println("THROTTLE TEST: proxied $proxied (${connections.get()} connections in all)")
            println("THROTTLE TEST: prefetched $prefetched")
            assertTrue("prefetched, the song took ${prefetched.soundMs} ms to start", (prefetched.soundMs ?: Long.MAX_VALUE) < 2_500)
            assertTrue("through the range reader the song took ${proxied.soundMs} ms to start", (proxied.soundMs ?: Long.MAX_VALUE) < 10_000)
            assertEquals("through the range reader the song stopped to buffer", 0, proxied.stalls)
            assertTrue("through the range reader the song only reached ${proxied.reached} s", proxied.reached > ListenSeconds - 15)
        } finally {
            dir.deleteRecursively()
        }
    }

    private data class Outcome(val soundMs: Long?, val stalls: Int, val reached: Double, val error: String?) {
        override fun toString() = "sound=${soundMs ?: "-"} ms stalls=$stalls reached=${"%.1f".format(reached)} s" + (error?.let { " error=$it" } ?: "")
    }

    private fun play(url: String, throughProxy: Boolean): Outcome {
        val started = System.currentTimeMillis()
        var soundMs: Long? = null
        var stalls = 0
        var reached = 0.0
        var error: String? = null
        val done = CountDownLatch(1)
        val mpv = Mpv(object : Mpv.Listener {
            override fun onPositionChanged(seconds: Double) {
                if (soundMs == null && seconds > 0.05) soundMs = System.currentTimeMillis() - started
                reached = seconds
            }
            override fun onBufferingChanged(buffering: Boolean) {
                if (buffering && soundMs != null) stalls++
            }
            override fun onError(message: String) {
                error = message
                done.countDown()
            }
            override fun onEndOfFile() = done.countDown()
        })
        try {
            mpv.setVolume(0)
            val headers = StreamHeaders(userAgent = "Exhale", origin = null, referer = null)
            mpv.load(if (throughProxy) LosslessRangeProxy.serve(url, headers) else url, headers, lossless = true)
            done.await(ListenSeconds.toLong(), TimeUnit.SECONDS)
        } finally {
            mpv.close()
            LosslessRangeProxy.forget(url)
        }
        return Outcome(soundMs, stalls, reached, error)
    }

    /** 60 s of 16-bit/44.1 kHz noise (FLAC barely shrinks noise: ~150 KB/s) behind a 1 MB embedded cover. */
    private fun coverHeavyFlac(dir: File): ByteArray {
        val cover = File(dir, "cover.png")
        val song = File(dir, "song.flac")
        run(
            "ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "nullsrc=s=640x640,geq=random(1)*255:128:128",
            "-frames:v", "1", cover.absolutePath,
        )
        run(
            "ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "anoisesrc=d=60:c=pink:a=0.3", "-i", cover.absolutePath,
            "-map", "0:a", "-map", "1:v", "-c:v", "copy", "-disposition:v", "attached_pic",
            "-ac", "2", "-ar", "44100", "-sample_fmt", "s16", song.absolutePath,
        )
        val bytes = song.readBytes()
        assumeTrue("the cover came out at ${cover.length() / 1024} KB, too small to matter", cover.length() > 700 * 1024)
        return bytes
    }

    private fun run(vararg command: String) {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assumeTrue("ffmpeg failed: $output", process.waitFor() == 0)
    }

    /** Answers ranges, each connection after [FirstByteDelayMs] and at no more than [PerConnectionBytesPerSecond]. */
    private fun serveThrottled(socket: Socket, body: ByteArray) {
        socket.use { answer(it, body) }
    }

    private fun answer(socket: Socket, body: ByteArray) {
        val input = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        input.readLine() ?: return
        val headers = generateSequence { input.readLine()?.takeIf { it.isNotEmpty() } }.toList()
        val range = headers.firstOrNull { it.startsWith("Range:", true) }?.substringAfter("bytes=")?.trim()
        val from = range?.substringBefore('-')?.toIntOrNull() ?: 0
        val to = range?.substringAfter('-')?.toIntOrNull()?.coerceAtMost(body.size - 1) ?: (body.size - 1)
        Thread.sleep(FirstByteDelayMs)
        val out = socket.getOutputStream()
        val status = if (range != null) "206 Partial Content" else "200 OK"
        val contentRange = if (range != null) "Content-Range: bytes $from-$to/${body.size}\r\n" else ""
        out.write(
            ("HTTP/1.1 $status\r\nContent-Type: audio/flac\r\nAccept-Ranges: bytes\r\n$contentRange" +
                "Content-Length: ${to - from + 1}\r\nConnection: close\r\n\r\n").toByteArray(),
        )
        val slice = PerConnectionBytesPerSecond / 10
        var at = from
        runCatching {
            while (at <= to) {
                val n = minOf(slice, to - at + 1)
                out.write(body, at, n)
                out.flush()
                at += n
                Thread.sleep(100)
            }
        }
    }

    private companion object {
        const val ListenSeconds = 45
        const val PerConnectionBytesPerSecond = 60 * 1024
        const val FirstByteDelayMs = 400L

        /** Time for the next song's opening to arrive while this one plays; a song lasts minutes. */
        const val PrefetchWaitMs = 25_000L
    }
}
