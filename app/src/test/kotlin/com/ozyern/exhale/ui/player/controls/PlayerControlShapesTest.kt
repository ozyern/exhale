package com.ozyern.exhale.ui.player.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerControlShapesTest {
    @Test
    fun `play and pause share every corner, so nothing jumps between them`() {
        val before = FloatArray(3)
        val after = FloatArray(3)
        for (right in listOf(false, true)) for (index in 0 until 5) for (step in 0 until 100) {
            PlayPauseMorph.corner(right, index, step / 100f, before)
            PlayPauseMorph.corner(right, index, (step + 1) / 100f, after)
            for (axis in 0..1) {
                assertTrue(after[axis] in 0f..PlayPauseMorph.VIEWPORT)
                assertTrue("corner $index moved ${after[axis] - before[axis]}", kotlin.math.abs(after[axis] - before[axis]) < 12f)
            }
        }
    }

    @Test
    fun `a skip starts and ends as the glyph at rest`() {
        val start = playerSkipPose(0f)
        assertEquals(1f, start.frontScale, 0.001f)
        assertEquals(1f, start.frontAlpha, 0.001f)
        assertEquals(0f, start.newAlpha, 0.001f)
        val end = playerSkipPose(1f)
        assertEquals(0f, end.frontAlpha, 0.001f)
        assertEquals(1f, end.newScale, 0.001f)
        assertEquals(1f, end.newAlpha, 0.001f)
        assertEquals(0f, playerSkipNudge(0f), 0.001f)
        assertEquals(0f, playerSkipNudge(1f), 0.001f)
        assertTrue((0..100).maxOf { playerSkipNudge(it / 100f) } > 0.99f)
    }

    @Test
    fun `fast taps queue one more cycle and never a backlog`() {
        var target = playerSkipTarget(0f, 0f)
        assertEquals(1f, target, 0f)
        repeat(6) { target = playerSkipTarget(0.3f, target) }
        assertEquals(2f, target, 0f)
    }

    @Test
    fun `queue rows leave one after another and all come home`() {
        for (row in 0..2) {
            assertEquals(0f, queueRowShift(row, 0f), 0.001f)
            assertEquals(0f, queueRowShift(row, 1f), 0.001f)
        }
        assertTrue(queueRowShift(0, 0.12f) > queueRowShift(1, 0.12f))
    }

    @Test
    fun `speaker waves stand up in order`() {
        assertEquals(listOf(0f, 0f, 0f), (0..2).map { speakerWave(it, 3, 0f) })
        assertEquals(1f, speakerWave(0, 3, 0.5f), 0.001f)
        assertEquals(0.5f, speakerWave(1, 3, 0.5f), 0.001f)
        assertEquals(listOf(1f, 1f, 1f), (0..2).map { speakerWave(it, 3, 1f) })
    }
}
