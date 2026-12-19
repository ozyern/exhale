/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Real archive.org copies opened in the bundled libmpv, muted: how long until the file is open, until
 * sound starts, and how often it stops for want of data over the first [ListenSeconds]. Run with
 * EXHALE_SMOKE=1; EXHALE_LOSSLESS_DIRECT=1 opens the URLs straight, as builds before the range
 * reader did, for comparison. EXHALE_LOSSLESS_URLS overrides the list (separated by '|').
 */
class LosslessOpenProbe {
    @Test
    fun archiveCopiesOpenAndKeepPlaying() {
        assumeTrue("set EXHALE_SMOKE=1 to run", System.getenv("EXHALE_SMOKE") == "1")
        if (System.getProperty("compose.application.resources.dir") == null) {
            System.setProperty("compose.application.resources.dir", File("../resources/windows").absolutePath)
        }
        val direct = System.getenv("EXHALE_LOSSLESS_DIRECT") == "1"
        val urls = System.getenv("EXHALE_LOSSLESS_URLS")?.split('|')?.filter { it.isNotBlank() } ?: DefaultUrls
        val results = urls.map { url -> probe(url, direct) }
        println("LOSSLESS PROBE (${if (direct) "direct" else "range reader"}):")
        results.forEach { println("  $it") }
    }

    private data class Result(
        val file: String,
        val openMs: Long?,
        val soundMs: Long?,
        val stalls: Int,
        val reachedSeconds: Double,
        val error: String?,
    ) {
        override fun toString() =
            "${file.take(48).padEnd(48)} open=${openMs ?: "-"} ms  sound=${soundMs ?: "-"} ms  stalls=$stalls  reached=${"%.1f".format(reachedSeconds)} s" +
                (error?.let { "  ERROR: $it" } ?: "")
    }

    private fun probe(url: String, direct: Boolean): Result {
        val started = System.currentTimeMillis()
        var openMs: Long? = null
        var soundMs: Long? = null
        var stalls = 0
        var error: String? = null
        var position = 0.0
        val done = CountDownLatch(1)
        val mpv = Mpv(object : Mpv.Listener {
            override fun onFileLoaded() {
                openMs = System.currentTimeMillis() - started
            }
            override fun onPositionChanged(seconds: Double) {
                if (soundMs == null && seconds > 0.05) soundMs = System.currentTimeMillis() - started
                position = seconds
            }
            override fun onBufferingChanged(buffering: Boolean) {
                if (buffering && soundMs != null) stalls++
            }
            override fun onError(message: String) {
                error = message
                done.countDown()
            }
            override fun onEndOfFile() {
                done.countDown()
            }
        })
        try {
            mpv.setVolume(0)
            val headers = StreamHeaders(userAgent = "Exhale", origin = null, referer = null)
            val target = if (direct) url else LosslessRangeProxy.serve(url, headers)
            mpv.load(target, headers, lossless = true)
            done.await(ListenSeconds, TimeUnit.SECONDS)
        } finally {
            mpv.close()
            LosslessRangeProxy.forget(url)
        }
        return Result(java.net.URLDecoder.decode(url.substringAfterLast('/'), "UTF-8"), openMs, soundMs, stalls, position, error)
    }

    companion object {
        const val ListenSeconds = 45L
        val DefaultUrls = listOf(
            "https://archive.org/download/flac-eminem-killer-remix-8edaf464/Eminem%20-%20Killer%20(Remix).flac",
            "https://archive.org/download/gs_eminem-stans-the-official-soundtrack/10%20Everybody%E2%80%99s%20Looking%20At%20Me.flac",
            "https://archive.org/download/gs_eminem-stans-the-official-soundtrack/06%20Rap%20God.flac",
            "https://archive.org/download/20261027_20261027_0920/02.%20hate%20that%20i%20made%20you%20love%20me.flac",
        )
    }
}
