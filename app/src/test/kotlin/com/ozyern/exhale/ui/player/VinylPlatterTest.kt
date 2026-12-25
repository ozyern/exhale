package com.ozyern.exhale.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VinylPlatterTest {
    private val frame = 8_333_333L

    @Test
    fun `it comes up to 33 and a third, coasts down and keeps its angle`() {
        val platter = Platter()
        var now = 1L
        repeat(120 * 4) { platter.step(now, true); now += frame }
        assertEquals(1f, platter.speed, 0.01f)
        val before = platter.angle.floatValue
        platter.step(now, true)
        val turned = (platter.angle.floatValue - before + 360f) % 360f
        assertEquals(Platter.DEGREES_PER_SECOND / 120f, turned, 0.05f)

        var frames = 0
        while (platter.moving) { now += frame; platter.step(now, false); frames++ }
        assertTrue("coasts for a while", frames in 120..1200)
        val resting = platter.angle.floatValue
        platter.rest()
        assertEquals(resting, platter.angle.floatValue, 0f)
        assertFalse(platter.moving)
    }

    @Test
    fun `two readers in one frame turn it once`() {
        val platter = Platter()
        platter.step(1L, true)
        platter.step(1L + frame, true)
        val once = platter.angle.floatValue
        platter.step(1L + frame, true)
        assertEquals(once, platter.angle.floatValue, 0f)
    }

    @Test
    fun `the arm moves inward through the song and rests off the record`() {
        val arm = (0..10).map { ArmGeometry.playing(it / 10f) }
        assertTrue(arm.zipWithNext().all { (a, b) -> b > a })
        fun groove(degrees: Float): Double {
            val a = Math.toRadians(degrees.toDouble())
            return Math.hypot(ArmGeometry.PIVOT_X + ArmGeometry.LENGTH * Math.cos(a), ArmGeometry.PIVOT_Y + ArmGeometry.LENGTH * Math.sin(a))
        }
        assertEquals(0.84, groove(arm.first()), 0.01)
        assertEquals(0.78, groove(arm.last()), 0.01)
        assertTrue(groove(ArmGeometry.REST_DEGREES) > 1.05)
        assertEquals(arm.last(), ArmGeometry.playing(4f), 0f)
        assertTrue(arm.all { it - ArmGeometry.REST_DEGREES in 20f..26f })
    }
}
