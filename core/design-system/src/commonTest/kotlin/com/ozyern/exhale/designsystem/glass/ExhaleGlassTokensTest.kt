package com.ozyern.exhale.designsystem.glass

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExhaleGlassTokensTest {
    private val eps = 1e-4f

    @Test
    fun defaultIntensityLeavesEverySurfaceAsTuned() {
        val d = GlassIntensity.Default
        assertEquals(1f, d.blurScale, eps)
        assertEquals(1f, d.tintScale, eps)
        assertEquals(1f, d.refractionScale, eps)
        assertEquals(1f, d.rimScale, eps)
        assertEquals(0f, d.tintDepth, eps)
    }

    @Test
    fun clearEndHasNoFrostAndBendsTheMost() {
        val clear = ExhaleGlassTokens.intensity(0f)
        assertEquals(0f, clear.blurScale, eps)
        assertTrue(clear.tintScale < 0.5f)
        assertTrue(clear.refractionScale > 1f)
        assertTrue(clear.rimScale > 1f)
    }

    @Test
    fun theMiddleOfTheSliderIsOnlyALittleFrostier() {
        assertTrue(ExhaleGlassTokens.intensity(0.5f).blurScale in 1.2f..1.5f)
    }

    @Test
    fun tintedEndIsDeeplyFrostedButStillGlass() {
        val tinted = ExhaleGlassTokens.intensity(1f)
        assertTrue(tinted.blurScale >= 6f)
        assertTrue(tinted.tintScale < 2f)
        assertTrue(tinted.refractionScale > 0.8f)
        assertTrue(tinted.rimScale > 0.9f)
    }

    @Test
    fun curveIsMonotonicAcrossTheSlider() {
        var previous = ExhaleGlassTokens.intensity(0f)
        for (step in 1..100) {
            val next = ExhaleGlassTokens.intensity(step / 100f)
            assertTrue(next.blurScale >= previous.blurScale - eps, "blur at $step")
            assertTrue(next.tintScale >= previous.tintScale - eps, "tint at $step")
            assertTrue(next.refractionScale <= previous.refractionScale + eps, "lens at $step")
            assertTrue(next.rimScale <= previous.rimScale + eps, "rim at $step")
            previous = next
        }
    }

    @Test
    fun outOfRangeValuesClamp() {
        assertEquals(ExhaleGlassTokens.intensity(0f), ExhaleGlassTokens.intensity(-2f))
        assertEquals(ExhaleGlassTokens.intensity(1f), ExhaleGlassTokens.intensity(3f))
    }
}
