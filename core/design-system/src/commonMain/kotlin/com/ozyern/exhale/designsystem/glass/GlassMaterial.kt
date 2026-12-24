/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.designsystem.glass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/**
 * The one liquid-glass material, shared by the Android app and Exhale for Windows. Only numbers
 * and colour maths live here; each platform draws it with its own thin modifier
 * (`Modifier.exhaleGlass` on Android, `Modifier.liquidGlass`/`menuGlass` on Windows).
 *
 * The look, as the design system draws it: clear and colourful, never a dark slab.
 *  - Over colourful content the glass takes a light palette tint (at most [TintAlphaMax], and
 *    never darker than the palette colour itself) over a moderate, saturated blur.
 *  - Over near-black pages there is nothing colourful to blur, so the glass brings its own light:
 *    a faint white tint ([ClearTintAlphaMin]..[ClearTintAlphaMax]), a brighter specular rim and
 *    inner top highlight, a deeper lens and a little magnification, so its edge and thickness
 *    read and the content under it visibly bends as it scrolls.
 *  - Contrast is the label's job, never the tint's: labels go dark on light glass and white on
 *    dark glass ([glassContrast]); where that still falls short a soft, tight glow sits behind
 *    the label only.
 */
object GlassMaterial {
    /** Saturation boost on what is behind, so it glows instead of going grey. */
    const val Saturation = 1.3f

    /** The palette tint's alpha range: thinner over dark content, up to the cap over bright. */
    const val TintAlphaMin = 0.12f
    const val TintAlphaMax = 0.30f

    /** The white tint glass takes over near-black pages: light, not a dark palette tint. */
    const val ClearTintAlphaMin = 0.08f
    const val ClearTintAlphaMax = 0.14f

    /** WCAG AA for body text. */
    const val MinTextContrast = 4.5f

    /** The strongest label glow; past it the glow would read as a panel behind the text. */
    const val MaxGlowAlpha = 0.55f

    /** Below this relative luminance a page counts as near-black (fully "dark" glass). */
    const val NearBlack = 0.02f

    /** At and above this relative luminance a page is not dark at all. */
    const val NotDark = 0.12f

    /** The tint used when there is no artwork colour (a neutral, faintly cool white). */
    val NeutralTint = Color(0xFFF2F2F7)

    /** Flat tier (no blur): the same tint with enough body to read as a surface, still light. */
    const val FlatTintAlpha = 0.30f

    /** Near-black label for light glass. */
    val DarkLabel = Color(0xFF1A1A1A)

    fun spec(role: GlassRole): GlassSpec = when (role) {
        // Big, held up over the page: the full material.
        GlassRole.Menu -> GlassSpec(
            blurDp = 24f, refractionHeightDp = 14f, refractionAmountDp = 20f,
            chromaticAberration = 0.3f, rimAlpha = 0.55f, innerGlowAlpha = 0.07f,
            shadowRadiusDp = 28f, shadowOffsetDp = 8f, shadowAlpha = 0.18f, backdropScale = 0.5f,
        )
        GlassRole.Sheet -> GlassSpec(
            blurDp = 28f, refractionHeightDp = 16f, refractionAmountDp = 22f,
            chromaticAberration = 0.25f, rimAlpha = 0.45f, innerGlowAlpha = 0.05f,
            shadowRadiusDp = 32f, shadowOffsetDp = 6f, shadowAlpha = 0.16f, backdropScale = 0.4f,
        )
        GlassRole.Header -> GlassSpec(
            blurDp = 24f, refractionHeightDp = 12f, refractionAmountDp = 16f,
            chromaticAberration = 0.2f, rimAlpha = 0.40f, innerGlowAlpha = 0.05f,
            shadowRadiusDp = 16f, shadowOffsetDp = 4f, shadowAlpha = 0.12f, backdropScale = 0.5f,
        )
        // The dock and the mini player over it. The design system's tab bar: what scrolls under it stays recognisable (a light blur, sampled at full
        // resolution so the bent edge stays crisp), richer in colour, and the rounded ends bend it
        // deeply, so the bar reads as a thick clear slab rather than frosted plastic.
        GlassRole.Dock -> GlassSpec(
            blurDp = 5f, saturation = 1.8f, refractionHeightDp = 24f, refractionAmountDp = 34f,
            chromaticAberration = 0.25f, rimAlpha = 0.70f, innerGlowAlpha = 0.06f,
            shadowRadiusDp = 20f, shadowOffsetDp = 6f, shadowAlpha = 0.16f, backdropScale = 1f,
        )
        // Small controls: the band is most of the surface, so a shallower lens keeps it calm.
        GlassRole.Pill -> GlassSpec(
            blurDp = 20f, refractionHeightDp = 12f, refractionAmountDp = 16f,
            chromaticAberration = 0.3f, rimAlpha = 0.60f, innerGlowAlpha = 0.08f,
            shadowRadiusDp = 14f, shadowOffsetDp = 4f, shadowAlpha = 0.16f, backdropScale = 0.6f,
        )
        GlassRole.Chip -> GlassSpec(
            // A small button: a narrow lens band and a quiet rim, so it reads as a sliver of glass
            // with light catching two corners rather than a glossy bubble ringed in white.
            blurDp = 20f, refractionHeightDp = 6f, refractionAmountDp = 10f,
            chromaticAberration = 0.25f, rimAlpha = 0.40f, innerGlowAlpha = 0.05f,
            shadowRadiusDp = 10f, shadowOffsetDp = 3f, shadowAlpha = 0.14f, backdropScale = 0.6f,
        )
        // The dock's selection lens: clear, ~1.1x magnification, edge refraction only, so the
        // icon and label under it stay whole. Brighter than the bar it rides on.
        GlassRole.Lens -> GlassSpec(
            blurDp = 0f, refractionHeightDp = 12f, refractionAmountDp = 14f,
            chromaticAberration = 0.2f, rimAlpha = 0.80f, innerGlowAlpha = 0.10f,
            shadowRadiusDp = 12f, shadowOffsetDp = 3f, shadowAlpha = 0.14f, backdropScale = 1f,
            magnification = 1.1f, tintAlphaScale = 0.4f,
        )
    }

    /**
     * How dark what is behind the glass is, 0 (not dark) to 1 (near-black), from its relative
     * luminance: a smooth step between [NotDark] and [NearBlack].
     */
    fun darkness(behindLuminance: Float): Float {
        val t = ((NotDark - behindLuminance) / (NotDark - NearBlack)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * [spec] for [role], adjusted for what it sits on. Over dark pages the glass brings its own
     * light: a brighter rim and inner top highlight, more saturation from what colour there is,
     * a deeper lens and a touch of magnification so the content under it visibly bends.
     */
    fun spec(role: GlassRole, behindLuminance: Float): GlassSpec {
        val base = spec(role)
        val d = darkness(behindLuminance)
        if (d <= 0f) return base
        return base.copy(
            rimAlpha = min(1f, base.rimAlpha + DarkRimBoost * d),
            innerGlowAlpha = base.innerGlowAlpha + DarkGlowBoost * d,
            saturation = base.saturation + DarkSaturationBoost * d,
            refractionAmountDp = base.refractionAmountDp * (1f + DarkRefractionBoost * d),
            magnification = if (role == GlassRole.Lens) base.magnification else base.magnification + DarkMagnification * d,
        )
    }

    private const val DarkRimBoost = 0.30f
    private const val DarkGlowBoost = 0.08f
    private const val DarkSaturationBoost = 0.25f
    private const val DarkRefractionBoost = 0.35f
    private const val DarkMagnification = 0.03f

    /**
     * Which tier draws the glass. [refraction] needs AGSL (API 33+), [blur] needs RenderEffect
     * (API 31+). Battery saver, "reduce transparency" (the app's glass-off switch, Lite graphics
     * on Windows) and low-RAM devices drop to [GlassTier.Flat].
     */
    fun tier(
        blur: Boolean,
        refraction: Boolean,
        batterySaver: Boolean = false,
        reduceTransparency: Boolean = false,
        lowRam: Boolean = false,
    ): GlassTier = tierWithReason(blur, refraction, batterySaver, reduceTransparency, lowRam).first

    /** [tier], with the condition that decided it, for the debug log. */
    fun tierWithReason(
        blur: Boolean,
        refraction: Boolean,
        batterySaver: Boolean = false,
        reduceTransparency: Boolean = false,
        lowRam: Boolean = false,
    ): Pair<GlassTier, String> = when {
        reduceTransparency -> GlassTier.Flat to "reduce-transparency (glass off or Transparent style)"
        batterySaver -> GlassTier.Flat to "battery-saver"
        lowRam -> GlassTier.Flat to "low-ram"
        !blur -> GlassTier.Flat to "no-render-effect"
        !refraction -> GlassTier.Blur to "no-runtime-shader"
        else -> GlassTier.Full to "full"
    }

    /**
     * The glass tint for [palette] over content of [behindLuminance]. Never darker than the
     * palette colour, never thicker than [TintAlphaMax]:
     *  - near-black behind: white at [ClearTintAlphaMin]..[ClearTintAlphaMax] (a hint of the
     *    palette's hue at most), so the glass lights the page rather than greying it;
     *  - colourful or bright behind: the palette colour (washed a little towards white over
     *    darker content) at [TintAlphaMin]..[TintAlphaMax], thicker the brighter it is behind.
     * [palette] is the artwork's colour; [Color.Unspecified] uses [NeutralTint].
     */
    fun surfaceTint(palette: Color, behindLuminance: Float): Color {
        val l = behindLuminance.coerceIn(0f, 1f)
        val base = if (palette == Color.Unspecified) NeutralTint else palette.copy(alpha = 1f)
        // Washed towards white over darker content: lighter, never darker, than the palette.
        val hue = lerp(base, Color.White, (1f - l) * 0.35f)
        val tintAlpha = TintAlphaMin + (TintAlphaMax - TintAlphaMin) * l.coerceAtMost(0.6f) / 0.6f
        val d = darkness(l)
        if (d <= 0f) return hue.copy(alpha = tintAlpha)
        val clear = lerp(Color.White, base, 0.12f)
        val clearAlpha = ClearTintAlphaMin + (ClearTintAlphaMax - ClearTintAlphaMin) * d
        val color = lerp(hue, clear, d)
        return color.copy(alpha = tintAlpha + (clearAlpha - tintAlpha) * d)
    }

    /** WCAG contrast ratio of two opaque colours, 1..21. */
    fun contrastRatio(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    /**
     * Legibility of a label on [tint] over [behind] (the estimated colour behind the glass). The
     * tint is never changed: the label adapts instead. [label] defaults to whichever of white or
     * [DarkLabel] reads better on the glass; when even that falls short of [minRatio] a glow of
     * the opposite colour (dark behind white text, light behind dark text) is added behind the
     * label only, as faint as reaches [minRatio], at most [MaxGlowAlpha].
     */
    fun glassContrast(
        behind: Color,
        tint: Color,
        label: Color? = null,
        minRatio: Float = MinTextContrast,
    ): GlassContrast {
        val surface = tint.compositeOver(behind.copy(alpha = 1f))
        val ink = label ?: labelFor(behind, tint)
        val ratio = contrastRatio(ink, surface)
        val glowColor = if (ink.luminance() > 0.5f) Color.Black else Color.White
        if (ratio >= minRatio) {
            return GlassContrast(tint = tint, label = ink, ratio = ratio, glowAlpha = 0f, glowColor = glowColor, glowRatio = ratio)
        }
        var glow = 0f
        var glowRatio = ratio
        while (glow < MaxGlowAlpha && glowRatio < minRatio) {
            glow = min(MaxGlowAlpha, glow + GlowStep)
            glowRatio = contrastRatio(ink, glowColor.copy(alpha = glow).compositeOver(surface))
        }
        return GlassContrast(tint = tint, label = ink, ratio = ratio, glowAlpha = glow, glowColor = glowColor, glowRatio = glowRatio)
    }

    private const val GlowStep = 0.02f

    /**
     * The label colour that reads best on [tint] over [behind]: white unless the glass comes out
     * light enough that near-black does better.
     */
    fun labelFor(behind: Color, tint: Color): Color {
        val surface = tint.compositeOver(behind.copy(alpha = 1f))
        val white = contrastRatio(Color.White, surface)
        val ink = contrastRatio(DarkLabel, surface)
        return if (white >= ink) Color.White else DarkLabel
    }
}

/** Where a glass surface is used; it sets the size-dependent numbers in [GlassSpec]. */
enum class GlassRole { Menu, Sheet, Header, Dock, Pill, Chip, Lens }

/** How much of the material a device draws. */
enum class GlassTier {
    /** Blur, saturation, tint, lens refraction with colour split, rim, glow, shadow (API 33+). */
    Full,

    /** Everything but the refraction (API 31–32). */
    Blur,

    /** A translucent tint and the rim (API < 31, battery saver, reduce transparency). */
    Flat,
}

@Immutable
data class GlassSpec(
    val blurDp: Float,
    val saturation: Float = GlassMaterial.Saturation,
    /** Width of the band along the rounded edge where light bends; ~none in the middle. */
    val refractionHeightDp: Float,
    val refractionAmountDp: Float,
    /** Colour separation right at the rim, 0..1. */
    val chromaticAberration: Float,
    /** Specular rim opacity: brightest along the top edge, fading round the sides. */
    val rimAlpha: Float,
    /** The soft glow inside the top of the surface. */
    val innerGlowAlpha: Float,
    val shadowRadiusDp: Float,
    val shadowOffsetDp: Float,
    val shadowAlpha: Float,
    /** Resolution the backdrop is sampled at; the blur hides the upscale. */
    val backdropScale: Float,
    /** Lens magnification of what is behind (the dock lens); 1 for flat glass. */
    val magnification: Float = 1f,
    /** Scales the tint's alpha (the dock lens is clearer than a menu). */
    val tintAlphaScale: Float = 1f,
)

/**
 * [GlassMaterial.glassContrast]'s answer: the tint (unchanged), the label colour to use, the
 * ratio the label gets on the glass, and the glow behind the label ([glowAlpha] 0 for none) with
 * the ratio it reaches with that glow.
 */
@Immutable
data class GlassContrast(
    val tint: Color,
    val label: Color,
    val ratio: Float,
    val glowAlpha: Float,
    val glowColor: Color,
    val glowRatio: Float,
)
