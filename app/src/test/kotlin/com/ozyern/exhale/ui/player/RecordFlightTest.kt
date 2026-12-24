/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordFlightTest {
    private val dock = Rect(40f, 2600f, 180f, 2740f)
    private val label = Rect(500f, 900f, 940f, 1340f)

    @Test
    fun coverStartsOnTheDockAndLandsOnTheLabel() {
        assertEquals(dock, riseWindow(dock, label, 0f))
        assertEquals(label, riseWindow(dock, label, 1f))
    }

    @Test
    fun coverOnlyEverRisesAndGrows() {
        val path = (0..100).map { riseWindow(dock, label, it / 100f) }
        path.zipWithNext { a, b ->
            assertTrue(b.top <= a.top)
            assertTrue(b.width >= a.width)
        }
    }

    @Test
    fun discIsHiddenUnderTheCoverAtTheDockAndWholeAtTheTop() {
        assertTrue(RecordFlight.disc(0f) < 1f)
        assertEquals(1f / VINYL_LABEL, RecordFlight.disc(1f), 0.0001f)
    }

    @Test
    fun armArrivesBeforeItLowers() {
        assertEquals(0f, RecordFlight.armLowered(RecordFlightArmIn), 0f)
        assertEquals(1f, RecordFlight.armShown(0.77f), 0f)
        assertEquals(1f, RecordFlight.armLowered(1f), 0f)
    }

    @Test
    fun turnCarriesOnPastAFullCircle() {
        val turn = Unwound()
        assertEquals(-10f, turn.at(350f), 0.001f)
        assertEquals(5f, turn.at(5f), 0.001f)
        assertEquals(-5f, turn.at(355f), 0.001f)
    }

    private companion object {
        const val RecordFlightArmIn = 0.7f
    }
}
