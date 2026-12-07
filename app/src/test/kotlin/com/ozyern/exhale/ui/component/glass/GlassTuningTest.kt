package com.ozyern.exhale.ui.component.glass

import androidx.compose.ui.graphics.Color
import com.ozyern.exhale.designsystem.glass.GlassMaterial
import com.ozyern.exhale.designsystem.glass.GlassRole
import com.ozyern.exhale.ui.component.GlassEffectConfig
import com.ozyern.exhale.ui.component.GlassSettingsDefaults
import com.ozyern.exhale.ui.component.GlassStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings › Liquid glass still drives every surface on the shared material. */
class GlassTuningTest {
    private val dock = GlassMaterial.spec(GlassRole.Dock)
    private val defaults = GlassSettingsDefaults

    @Test
    fun defaultsKeepTheMaterialsOwnLook() {
        for (role in GlassRole.entries) {
            assertEquals(GlassMaterial.spec(role), GlassMaterial.spec(role).tunedBy(defaults))
        }
    }

    @Test
    fun blurSliderGoesToNoneAndAddsAboveItsDefault() {
        assertEquals(0f, dock.tunedBy(defaults.copy(blurRadius = 0f)).blurDp, 1e-4f)
        assertEquals(dock.blurDp / 2f, dock.tunedBy(defaults.copy(blurRadius = defaults.blurRadius / 2f)).blurDp, 1e-4f)
        assertEquals(dock.blurDp + 20f, dock.tunedBy(defaults.copy(blurRadius = defaults.blurRadius + 20f)).blurDp, 1e-4f)
    }

    @Test
    fun vibrancySliderRunsFromGreyscaleToTheMaterial() {
        assertEquals(1f, dock.tunedBy(defaults.copy(vibrancy = 1f)).saturation, 1e-4f)
        assertEquals(0f, dock.tunedBy(defaults.copy(vibrancy = 0f)).saturation, 1e-4f)
        assertTrue(dock.tunedBy(defaults.copy(vibrancy = 1.5f)).saturation in 1f..dock.saturation)
    }

    @Test
    fun lensHighlightAndAberrationFollowTheirControls() {
        val tuned = dock.tunedBy(
            defaults.copy(
                lensHeight = defaults.lensHeight * 2f,
                lensAmount = 0f,
                highlightOpacity = 0f,
                chromaticAberration = true,
            ),
        )
        assertEquals(dock.refractionHeightDp * 2f, tuned.refractionHeightDp, 1e-3f)
        assertEquals(0f, tuned.refractionAmountDp, 1e-4f)
        assertEquals(0f, tuned.rimAlpha, 1e-4f)
        assertTrue(tuned.chromaticAberration > dock.chromaticAberration)
    }

    @Test
    fun tintOpacityHighlightTextAndStyleReachTheLook() {
        val behind = Color(0xFF101010)
        val base = glassLookFor(GlassRole.Dock, GlassPalette.Neutral, behind, defaults)
        // The theme's resolved colours (nothing picked) leave the material's own tint and rim.
        val resolved = glassLookFor(GlassRole.Dock, GlassPalette.Neutral, behind, defaults.copy(surfaceTintColor = Color(0xFF171717), highlightColor = Color.Gray))
        assertEquals(base.tint, resolved.tint)
        assertEquals(Color.White, resolved.rimColor)
        val thicker = glassLookFor(GlassRole.Dock, GlassPalette.Neutral, behind, defaults.copy(surfaceOpacity = 1f))
        assertTrue(thicker.tint.alpha > base.tint.alpha)

        val custom = glassLookFor(
            GlassRole.Dock, GlassPalette.Neutral, behind,
            defaults.copy(
                surfaceTintColor = Color(0xFFFA2D48),
                surfaceOpacity = 0.6f,
                highlightColor = Color(0xFF66CCFF),
                textColor = Color.Black,
                style = GlassStyle.BLUR,
                customTint = true,
                customHighlight = true,
            ),
        )
        assertEquals(0.6f, custom.tint.alpha, 1f / 255f)
        assertEquals(Color(0xFF66CCFF), custom.rimColor)
        assertEquals(Color.Black, custom.label)
        assertFalse(custom.refracts)
    }
}
