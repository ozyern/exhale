package com.ozyern.exhale.designsystem.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlassMaterialTest {
    private val brightCover = Color(0xFFF4E9C8) // pale gold
    private val darkCover = Color(0xFF1B1530) // deep indigo
    private val midCover = Color(0xFF4A6FA5) // mid blue

    @Test
    fun contrastRatioMatchesWcag() {
        assertEquals(21f, GlassMaterial.contrastRatio(Color.White, Color.Black), 0.01f)
        assertEquals(1f, GlassMaterial.contrastRatio(midCover, midCover), 0.001f)
        // Symmetric.
        assertEquals(
            GlassMaterial.contrastRatio(Color.White, midCover),
            GlassMaterial.contrastRatio(midCover, Color.White),
            0.0001f,
        )
    }

    @Test
    fun restingTintIsLightAndFollowsLuminance() {
        for (l in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val tint = GlassMaterial.adaptiveTint(midCover, l)
            // Compose stores sRGB alpha in 8 bits: allow one step of rounding.
            val q = 1f / 255f
            assertTrue(tint.alpha in (GlassMaterial.TintAlphaMin - q)..(GlassMaterial.TintAlphaMax + q), "alpha ${tint.alpha} at $l")
        }
        // Darker over a bright cover, lighter over a dark one.
        val overBright = GlassMaterial.adaptiveTint(midCover, 0.95f).copy(alpha = 1f)
        val overDark = GlassMaterial.adaptiveTint(midCover, 0.05f).copy(alpha = 1f)
        assertTrue(GlassMaterial.contrastRatio(overBright, Color.Black) < GlassMaterial.contrastRatio(overDark, Color.Black))
    }

    @Test
    fun noArtworkFallsBackToTheNeutralTint() {
        val tint = GlassMaterial.adaptiveTint(Color.Unspecified, 0.5f)
        assertEquals(GlassMaterial.NeutralTint.red, tint.red, 0.01f)
    }

    @Test
    fun darkCoverNeedsNoRaise() {
        val resting = GlassMaterial.adaptiveTint(darkCover, 0.05f)
        val result = GlassMaterial.glassContrast(darkCover, resting, Color.White)
        assertFalse(result.raised)
        assertEquals(resting.alpha, result.tint.alpha)
        assertTrue(result.ratio >= GlassMaterial.MinTextContrast)
    }

    @Test
    fun brightCoverRaisesTheTintUntilWhiteTextReads() {
        val resting = GlassMaterial.adaptiveTint(brightCover, 0.85f)
        val result = GlassMaterial.glassContrast(brightCover, resting, Color.White)
        assertTrue(result.raised)
        assertTrue(result.ratio >= GlassMaterial.MinTextContrast, "ratio ${result.ratio}")
        // Still glass, not a plate: well short of the ceiling.
        assertTrue(result.tint.alpha < GlassMaterial.TintAlphaCeiling, "alpha ${result.tint.alpha}")
        // Raised only as far as needed: the step before it would fail.
        val steps = GlassMaterial.raiseSteps(resting.alpha)
        val step = (1..steps).first { GlassMaterial.raisedTint(resting, Color.White, it, steps) == result.tint }
        if (step > 1) {
            val before = GlassMaterial.raisedTint(resting, Color.White, step - 1, steps)
            assertTrue(GlassMaterial.contrastRatio(Color.White, before.compositeOver(brightCover)) < GlassMaterial.MinTextContrast)
        }
    }

    @Test
    fun everyCoverEndsAtAaOrAtTheCeiling() {
        val covers = listOf(Color.White, Color.Yellow, brightCover, midCover, darkCover, Color.Black, Color(0xFFFF4F6E))
        for (cover in covers) {
            val l = GlassMaterial.contrastRatio(cover, Color.Black).let { (it * 0.05f - 0.05f).coerceIn(0f, 1f) }
            val resting = GlassMaterial.adaptiveTint(cover, l)
            val label = GlassMaterial.labelFor(cover, resting)
            val result = GlassMaterial.glassContrast(cover, resting, label)
            assertTrue(
                result.ratio >= GlassMaterial.MinTextContrast || result.tint.alpha >= GlassMaterial.TintAlphaCeiling,
                "cover $cover: ratio ${result.ratio} at alpha ${result.tint.alpha}",
            )
        }
    }

    @Test
    fun tiersFallBackInOrder() {
        assertEquals(GlassTier.Full, GlassMaterial.tier(blur = true, refraction = true))
        assertEquals(GlassTier.Blur, GlassMaterial.tier(blur = true, refraction = false))
        assertEquals(GlassTier.Flat, GlassMaterial.tier(blur = false, refraction = false))
        assertEquals(GlassTier.Flat, GlassMaterial.tier(blur = true, refraction = true, batterySaver = true))
        assertEquals(GlassTier.Flat, GlassMaterial.tier(blur = true, refraction = true, reduceTransparency = true))
        assertEquals(GlassTier.Flat, GlassMaterial.tier(blur = true, refraction = true, lowRam = true))
    }

    @Test
    fun theLensIsClearAndMagnifiesGently() {
        val lens = GlassMaterial.spec(GlassRole.Lens)
        assertEquals(0f, lens.blurDp)
        assertTrue(lens.magnification in 1.05f..1.15f)
        assertTrue(lens.tintAlphaScale < 1f)
    }
}
