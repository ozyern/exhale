/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsClockTest {
    private val clock = LyricsClock(0.0)
    private var now = 0.0

    /** [ms] of frames, the player reporting [position] as asked; returns what the lyrics show. */
    private fun run(ms: Int, running: Boolean, opening: Boolean, song: String = "a", position: (Double) -> Double): Long {
        val from = now
        var shown = 0L
        while (now - from < ms) {
            shown = clock.frame(now, position(now - from), running, opening, 1.0, song)
            now += 16.0
        }
        return shown
    }

    private fun reports(from: Double): (Double) -> Double = { from + (it / 200).toInt() * 200.0 }

    @Test
    fun theLyricsWaitForTheSong() {
        assertEquals(0L, run(3_000, running = false, opening = true) { 0.0 })
        // The file is open and said to be playing, but nothing has come out of it yet.
        assertEquals(0L, run(2_500, running = true, opening = false) { 0.0 })
        val heard = run(5_000, running = true, opening = false, position = reports(0.0))
        assertTrue("$heard", heard in 4_850L..5_050L)
    }

    @Test
    fun aStallHoldsTheLyrics() {
        run(200, running = false, opening = true) { 0.0 }
        run(4_000, running = true, opening = false, position = reports(0.0))
        val stalled = run(6_000, running = true, opening = false) { 4_000.0 }
        assertTrue("$stalled", stalled < 4_800)
    }

    @Test
    fun theNextSongStartsFromItsOwnBeginning() {
        run(4_000, running = true, opening = false, position = reports(60_000.0))
        assertEquals(0L, run(1_000, running = false, opening = true, song = "b") { 0.0 })
        assertEquals(0L, run(1_000, running = true, opening = false, song = "b") { 0.0 })
    }
}
