package com.ozyern.exhale.designsystem.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GlassMaterialTest {
    private val brightCover = Color(0xFFF4E9C8) // pale gold
    private val darkCover = Color(0xFF1B1530) // deep indigo
    private val midCover = Color(0xFF4A6FA5) // mid blue
    private val nearBlackPage = Color(0xFF121212)

    /** Compose stores sRGB alpha in 8 bits: allow one step of rounding. */
    private val q = 1f / 255f

    private val covers = listOf(
        Color.White, Color.Yellow, brightCover, midCover, darkCover, Color.Black, nearBlackPage,
        Color(0xFFFF4F6E), Color(0xFF2F6BFF), Color(0xFFFF8A2A), Color(0xFF777777), Color(0xFF808080),
    )

    @Test
    fun contrastRatioMatchesWcag() {
        assertEquals(21f, GlassMaterial.contrastRatio(Color.White, Color.Black), 0.01f)
        assertEquals(1f, GlassMaterial.contrastRatio(midCover, midCover), 0.001f)
        assertEquals(
            GlassMaterial.contrastRatio(Color.White, midCover),
            GlassMaterial.contrastRatio(midCover, Color.White),
            0.0001f,
        )
    }

    @Test
    fun tintIsCappedAndNeverDarkerThanThePalette() {
        for (palette in covers + Color.Unspecified) {
            for (l in listOf(0f, 0.01f, 0.05f, 0.1f, 0.25f, 0.5f, 0.75f, 1f)) {
                val tint = GlassMaterial.surfaceTint(palette, l)
                assertTrue(tint.alpha <= GlassMaterial.TintAlphaMax + q, "alpha ${tint.alpha} for $palette at $l")
                val reference = if (palette == Color.Unspecified) GlassMaterial.NeutralTint else palette
                assertTrue(
                    tint.copy(alpha = 1f).luminance() >= reference.luminance() - 0.002f,
                    "tint darker than palette $palette at $l",
                )
            }
        }
    }

    @Test
    fun nearBlackPagesGetALightWhiteTint() {
        for (palette in listOf(Color.Unspecified, midCover, darkCover, Color(0xFFFF4F6E))) {
            val tint = GlassMaterial.surfaceTint(palette, nearBlackPage.luminance())
            assertTrue(tint.alpha in (GlassMaterial.ClearTintAlphaMin - q)..(GlassMaterial.ClearTintAlphaMax + q), "alpha ${tint.alpha}")
            // White, with at most a hint of hue.
            assertTrue(tint.copy(alpha = 1f).luminance() > 0.7f, "tint ${tint.copy(alpha = 1f)} is not light")
            // Drawn over the page it lightens it: never a dark slab.
            assertTrue(tint.compositeOver(nearBlackPage).luminance() > nearBlackPage.luminance())
        }
    }

    @Test
    fun colourfulContentGetsAPaletteTintThickerWhenBrighter() {
        val overDark = GlassMaterial.surfaceTint(midCover, 0.15f)
        val overBright = GlassMaterial.surfaceTint(midCover, 0.8f)
        assertTrue(overDark.alpha < overBright.alpha)
        assertTrue(overBright.alpha >= GlassMaterial.TintAlphaMax - q)
    }

    @Test
    fun darkPagesBrightenTheRimAndBendMore() {
        for (role in GlassRole.entries) {
            val bright = GlassMaterial.spec(role, 0.6f)
            val dark = GlassMaterial.spec(role, nearBlackPage.luminance())
            assertEquals(GlassMaterial.spec(role), bright)
            assertTrue(dark.rimAlpha > bright.rimAlpha)
            assertTrue(dark.innerGlowAlpha > bright.innerGlowAlpha)
            assertTrue(dark.saturation > bright.saturation)
            assertTrue(dark.refractionAmountDp > bright.refractionAmountDp)
            assertTrue(dark.magnification >= bright.magnification)
        }
    }

    @Test
    fun glassContrastNeverChangesTheTint() {
        for (cover in covers) {
            val tint = GlassMaterial.surfaceTint(cover, cover.luminance())
            val result = GlassMaterial.glassContrast(cover, tint)
            assertEquals(tint, result.tint)
        }
    }

    @Test
    fun labelsGoDarkOnLightGlassAndWhiteOnDarkGlass() {
        val onBright = GlassMaterial.glassContrast(brightCover, GlassMaterial.surfaceTint(brightCover, brightCover.luminance()))
        assertEquals(GlassMaterial.DarkLabel, onBright.label)
        val onDark = GlassMaterial.glassContrast(darkCover, GlassMaterial.surfaceTint(darkCover, darkCover.luminance()))
        assertEquals(Color.White, onDark.label)
        val onPage = GlassMaterial.glassContrast(nearBlackPage, GlassMaterial.surfaceTint(Color.Unspecified, nearBlackPage.luminance()))
        assertEquals(Color.White, onPage.label)
        assertEquals(0f, onPage.glowAlpha)
    }

    @Test
    fun everyCoverReadsWithTheLabelAloneOrWithItsGlow() {
        for (cover in covers) {
            val tint = GlassMaterial.surfaceTint(cover, cover.luminance())
            val result = GlassMaterial.glassContrast(cover, tint)
            if (result.ratio >= GlassMaterial.MinTextContrast) {
                assertEquals(0f, result.glowAlpha, "cover $cover needs no glow")
            } else {
                assertTrue(result.glowAlpha > 0f && result.glowAlpha <= GlassMaterial.MaxGlowAlpha + 1e-4f)
                assertTrue(
                    result.glowRatio >= GlassMaterial.MinTextContrast || result.glowAlpha >= GlassMaterial.MaxGlowAlpha - 1e-4f,
                    "cover $cover: ${result.glowRatio} with glow ${result.glowAlpha}",
                )
            }
        }
    }

    @Test
    fun aForcedLabelThatFailsGetsTheOppositeGlowNotADarkerPanel() {
        // White text forced over a bright cover: the old strategy darkened the tint to ~70%.
        val tint = GlassMaterial.surfaceTint(brightCover, brightCover.luminance())
        val result = GlassMaterial.glassContrast(brightCover, tint, Color.White)
        assertEquals(tint, result.tint)
        assertTrue(result.glowAlpha > 0f)
        assertEquals(Color.Black, result.glowColor)
        assertTrue(result.glowRatio > result.ratio)
    }

    @Test
    fun tiersFallBackInOrder() {
        assertEquals(GlassTier.Full, GlassMaterial.tier(blur = true, refraction = true))
        assertEquals(GlassTier.Blur, GlassMaterial.tier(blur = true, refraction = false))
        assertEquals(GlassTier.Flat, GlassMaterial.tier(blur = false, refraction = false))
        assertEquals(GlassTier.Flat, GlassMaterial.tier(blur = true, refraction = true, batterySaver = true))
        assertEquals(GlassTier.Flat, GlassMaterial.tier(blur = true, refraction = true, reduceTransparency = true))
        assertEquals(GlassTier.Flat, GlassMaterial.tier(blur = true, refraction = true, lowRam = true))
        assertEquals("full", GlassMaterial.tierWithReason(blur = true, refraction = true).second)
        assertEquals("battery-saver", GlassMaterial.tierWithReason(blur = true, refraction = true, batterySaver = true).second)
    }

    @Test
    fun theLensIsClearAndMagnifiesGently() {
        val lens = GlassMaterial.spec(GlassRole.Lens)
        assertEquals(0f, lens.blurDp)
        assertTrue(lens.magnification in 1.05f..1.15f)
        assertTrue(lens.tintAlphaScale < 1f)
        // Brighter than the bar it rides on.
        assertTrue(lens.rimAlpha > GlassMaterial.spec(GlassRole.Dock).rimAlpha)
    }
}
