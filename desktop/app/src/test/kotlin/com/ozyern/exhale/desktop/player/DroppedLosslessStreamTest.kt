/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.innertube.models.Artist
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * A FLAC server that hangs up partway through a song, the way archive.org's item servers do on long
 * files, through the real player and the bundled libmpv. The song must pick up where it dropped, not
 * be skipped for the next one. Needs ffmpeg on PATH to make the files; EXHALE_SMOKE=1 to run.
 */
class DroppedLosslessStreamTest {
    @Test
    fun aDroppedFlacStreamResumesInsteadOfSkipping() {
        assumeTrue("set EXHALE_SMOKE=1 to run", System.getenv("EXHALE_SMOKE") == "1")
        // Tests run from desktop/app; the bundled libmpv is in desktop/resources/windows.
        if (System.getProperty("compose.application.resources.dir") == null) {
            System.setProperty("compose.application.resources.dir", File("../resources/windows").absolutePath)
        }
        val dir = kotlin.io.path.createTempDirectory("exhale-drop").toFile()
        val first = flac(File(dir, "first.flac"), seconds = 40)
        val second = flac(File(dir, "second.flac"), seconds = 20)

        // The first song's first connection is cut at 30%; until the player opens it again from the top,
        // the server won't pick up mid-file either (ffmpeg's own reconnect), as a failing server won't.
        val cutAt = first.size * 3 / 10
        val dropped = AtomicBoolean(false)
        val broken = AtomicBoolean(false)
        val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { serve(socket, mapOf("/first.flac" to first, "/second.flac" to second), cutAt, dropped, broken) }
            }
        }
        val base = "http://127.0.0.1:${server.localPort}"
        val songs = listOf(
            SongItem(id = "flac:$base/first.flac", title = "First", artists = listOf(Artist("Test", null)), thumbnail = "", duration = 40),
            SongItem(id = "flac:$base/second.flac", title = "Second", artists = listOf(Artist("Test", null)), thumbnail = "", duration = 20),
        )

        val player = DesktopPlayer(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        try {
            player.setVolume(0)
            player.play(songs, 0)
            waitFor(20_000) { player.state.value.isPlaying && player.position.value > 0.5 }
            println("DROP TEST: first song playing, lossless=${player.state.value.isLossless}")
            // 30% of 40 s is ~12 s; past that by a good margin, the song should still be the first one.
            var lastLogged = -1
            waitFor(45_000) {
                val s = player.state.value
                val at = player.position.value.toInt()
                if (at != lastLogged && at % 3 == 0) {
                    lastLogged = at
                    println("DROP TEST: ${s.current?.title} at $at s, playing=${s.isPlaying}, dropped=${dropped.get()}, error=${s.error}")
                }
                s.current?.id != songs[0].id || (dropped.get() && player.position.value > 20.0)
            }
            val s = player.state.value
            println("DROP TEST: ended on ${s.current?.title} at ${"%.1f".format(player.position.value)} s, playing=${s.isPlaying}, error=${s.error}")
            assertTrue("the server never dropped the stream", dropped.get())
            assertEquals("the first song was skipped after its stream dropped", songs[0].id, s.current?.id)
            assertTrue("the first song didn't carry on past the drop", player.position.value > 20.0)
        } finally {
            player.close()
            server.close()
            dir.deleteRecursively()
        }
    }

    private fun flac(file: File, seconds: Int): ByteArray {
        val process = ProcessBuilder(
            "ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "anoisesrc=d=$seconds:c=pink:a=0.3",
            "-ac", "2", "-ar", "44100", "-sample_fmt", "s16", file.absolutePath,
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assumeTrue("ffmpeg couldn't make a FLAC: $output", process.waitFor() == 0 && file.length() > 0)
        return file.readBytes()
    }

    private fun serve(socket: Socket, files: Map<String, ByteArray>, cutAt: Int, dropped: AtomicBoolean, broken: AtomicBoolean): Unit = socket.use {
        val input = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val request = input.readLine() ?: return
        val headers = generateSequence { input.readLine()?.takeIf { it.isNotEmpty() } }.toList()
        val path = request.split(" ").getOrNull(1) ?: return
        val body = files[path]
        val out = socket.getOutputStream()
        if (body == null) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            return
        }
        val from = headers.firstOrNull { it.startsWith("Range:", true) }
            ?.substringAfter("bytes=")?.substringBefore('-')?.trim()?.toIntOrNull() ?: 0
        val isFirst = path == "/first.flac"
        if (isFirst && broken.get()) {
            if (from > 0) {
                println("DROP TEST server: refusing reconnect at byte $from")
                out.write("HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                return
            }
            println("DROP TEST server: song opened again from the top, serving normally")
            broken.set(false)
        }
        val status = if (from > 0) "206 Partial Content" else "200 OK"
        val range = if (from > 0) "Content-Range: bytes $from-${body.size - 1}/${body.size}\r\n" else ""
        out.write(
            ("HTTP/1.1 $status\r\nContent-Type: audio/flac\r\nAccept-Ranges: bytes\r\n$range" +
                "Content-Length: ${body.size - from}\r\nConnection: close\r\n\r\n").toByteArray(),
        )
        val cut = isFirst && from < cutAt && dropped.compareAndSet(false, true)
        val end = if (cut) cutAt else body.size
        runCatching {
            out.write(body, from, end - from)
            out.flush()
        }
        if (cut) {
            broken.set(true)
            println("DROP TEST server: hung up at byte $cutAt of ${body.size}")
            socket.setSoLinger(true, 0) // a reset, as a dropped connection is
        }
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end && !condition()) Thread.sleep(200)
    }
}
