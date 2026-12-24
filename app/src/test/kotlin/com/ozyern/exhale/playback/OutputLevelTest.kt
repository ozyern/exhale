/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class OutputLevelTest {
    private val level = OutputLevel().apply { chosen = 0.8f }

    @Test
    fun `an interrupted sleep fade gives the chosen volume back`() {
        for (step in 10 downTo 0) level.sleepFade = step / 10f
        assertEquals(0f, level.value, 0f)
        level.sleepFade = 1f
        assertEquals(0.8f, level.value, 1e-6f)
    }

    @Test
    fun `causes that overlap let go in any order`() {
        level.focusDuck = 0.2f
        level.sleepFade = 0.5f
        level.focusDuck = 1f
        assertEquals(0.4f, level.value, 1e-6f)
        level.requestDuck = 0.3f
        level.sleepFade = 1f
        level.requestDuck = 1f
        assertEquals(0.8f, level.value, 1e-6f)
    }

    @Test
    fun `a volume changed while muted is there on unmute`() {
        level.muted = true
        level.chosen = 0.5f
        assertEquals(0f, level.value, 0f)
        level.muted = false
        assertEquals(0.5f, level.value, 1e-6f)
    }

    @Test
    fun `a bad number never silences the player`() {
        level.chosen = Float.NaN
        level.sleepFade = Float.NEGATIVE_INFINITY
        assertEquals(1f, level.value, 0f)
    }
}
