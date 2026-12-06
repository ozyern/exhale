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
 * The look, as iOS 26 draws it: mostly clear and colourful. What is behind is blurred a moderate
 * amount and saturated a little so its colour glows rather than greys; a light tint from the
 * artwork's palette sits over it; the rim bends light (strongest in a band along the rounded
 * edge, nearly none in the middle) with a touch of colour split right at the edge; a thin
 * specular rim, a soft inner glow and a soft shadow lift it off the page.
 */
object GlassMaterial {
    /** Saturation boost on what is behind, so it glows instead of going grey. */
    const val Saturation = 1.3f

    /** The palette tint's alpha range before any contrast raise. */
    const val TintAlphaMin = 0.15f
    const val TintAlphaMax = 0.30f

    /** The most a contrast raise may push the tint to: past this the surface is a plate, not glass. */
    const val TintAlphaCeiling = 0.88f

    /** WCAG AA for body text. */
    const val MinTextContrast = 4.5f

    /** The tint used when there is no artwork colour (a neutral, faintly cool grey). */
    val NeutralTint = Color(0xFF8E8E96)

    /** Flat tier (no blur): a translucent palette plate with enough body to read over anything. */
    const val FlatTintAlpha = 0.78f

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
        // Small controls: the band is most of the surface, so a shallower lens keeps it calm.
        GlassRole.Pill -> GlassSpec(
            blurDp = 20f, refractionHeightDp = 12f, refractionAmountDp = 16f,
            chromaticAberration = 0.3f, rimAlpha = 0.60f, innerGlowAlpha = 0.08f,
            shadowRadiusDp = 14f, shadowOffsetDp = 4f, shadowAlpha = 0.16f, backdropScale = 0.6f,
        )
        GlassRole.Chip -> GlassSpec(
            blurDp = 20f, refractionHeightDp = 10f, refractionAmountDp = 12f,
            chromaticAberration = 0.25f, rimAlpha = 0.60f, innerGlowAlpha = 0.08f,
            shadowRadiusDp = 10f, shadowOffsetDp = 3f, shadowAlpha = 0.14f, backdropScale = 0.6f,
        )
        // The dock's selection lens: clear, gentle magnification, edge refraction only, so
        // the icon and label under it stay whole.
        GlassRole.Lens -> GlassSpec(
            blurDp = 0f, refractionHeightDp = 12f, refractionAmountDp = 14f,
            chromaticAberration = 0.2f, rimAlpha = 0.70f, innerGlowAlpha = 0.06f,
            shadowRadiusDp = 12f, shadowOffsetDp = 3f, shadowAlpha = 0.14f, backdropScale = 1f,
            magnification = 1.1f, tintAlphaScale = 0.4f,
        )
    }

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
    ): GlassTier = when {
        reduceTransparency || batterySaver || lowRam || !blur -> GlassTier.Flat
        !refraction -> GlassTier.Blur
        else -> GlassTier.Full
    }

    /**
     * The palette tint at its resting alpha (15–30%), adjusted for what it sits on: over a
     * bright cover a little darker and stronger, over a dark one a little lighter and thinner.
     * [palette] is the artwork's colour ([Color.Unspecified] or a hueless grey falls back to
     * [NeutralTint]); [behindLuminance] is the relative luminance of what the glass covers.
     */
    fun adaptiveTint(palette: Color, behindLuminance: Float): Color {
        val base = if (palette == Color.Unspecified) NeutralTint else palette.copy(alpha = 1f)
        val l = behindLuminance.coerceIn(0f, 1f)
        // Bright behind: pull the hue towards black so the glass deepens it; dark: towards white.
        val shaded = if (l > 0.5f) {
            lerp(base, Color.Black, (l - 0.5f) * 1.1f)
        } else {
            lerp(base, Color.White, (0.5f - l) * 0.5f)
        }
        val alpha = TintAlphaMin + (TintAlphaMax - TintAlphaMin) * l
        return shaded.copy(alpha = alpha)
    }

    /** WCAG contrast ratio of two opaque colours, 1..21. */
    fun contrastRatio(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    /**
     * Keeps [label] text at [minRatio] or better on the glass. [behind] is the worst case the
     * glass may cover — for light labels the brightest palette swatch, for dark labels the
     * darkest — since reading the blurred pixels every frame would cost more than the glass.
     * [tint] is the resting tint ([adaptiveTint]). It is raised only when the resting glass
     * would fail, in small steps, never past [TintAlphaCeiling]: each step thickens it and also
     * deepens it away from the label (towards black under white text, white under dark text),
     * since a pale palette hue at any opacity can never carry white text on its own.
     */
    fun glassContrast(
        behind: Color,
        tint: Color,
        label: Color,
        minRatio: Float = MinTextContrast,
    ): GlassContrast {
        val ground = behind.copy(alpha = 1f)
        val restingAlpha = tint.alpha
        var ratio = contrastRatio(label, tint.compositeOver(ground))
        if (ratio >= minRatio) return GlassContrast(tint = tint, ratio = ratio, raised = false)
        val steps = raiseSteps(restingAlpha)
        var raised = tint
        for (step in 1..steps) {
            raised = raisedTint(tint, label, step, steps)
            ratio = contrastRatio(label, raised.compositeOver(ground))
            if (ratio >= minRatio) break
        }
        return GlassContrast(tint = raised, ratio = ratio, raised = true)
    }

    /** How many raise steps lie between [restingAlpha] and the ceiling. */
    fun raiseSteps(restingAlpha: Float): Int =
        ((TintAlphaCeiling - restingAlpha) / RaiseStep).toInt().coerceAtLeast(1)

    /** [tint] raised [step] of [steps] towards the ceiling: thicker, and deepened away from [label]. */
    fun raisedTint(tint: Color, label: Color, step: Int, steps: Int): Color {
        val t = (step.toFloat() / steps).coerceIn(0f, 1f)
        val away = if (label.luminance() > 0.5f) Color.Black else Color.White
        val alpha = min(TintAlphaCeiling, tint.alpha + (TintAlphaCeiling - tint.alpha) * t)
        return lerp(tint.copy(alpha = 1f), away, MaxDeepen * t).copy(alpha = alpha)
    }

    private const val RaiseStep = 0.02f

    /** At the ceiling the tint is this far from its hue towards black (or white). */
    private const val MaxDeepen = 0.85f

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

    /** Near-black label for light glass. */
    val DarkLabel = Color(0xFF1A1A1A)
}

/** Where a glass surface is used; it sets the size-dependent numbers in [GlassSpec]. */
enum class GlassRole { Menu, Sheet, Header, Pill, Chip, Lens }

/** How much of the material a device draws. */
enum class GlassTier {
    /** Blur, saturation, tint, lens refraction with colour split, rim, glow, shadow (API 33+). */
    Full,

    /** Everything but the refraction (API 31–32). */
    Blur,

    /** A translucent palette plate and the rim (API < 31, battery saver, reduce transparency). */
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
    /** Scales the palette tint's alpha (the dock lens is clearer than a menu). */
    val tintAlphaScale: Float = 1f,
)

/** [GlassMaterial.glassContrast]'s answer: the tint to draw, the ratio it gives, and whether it was raised. */
@Immutable
data class GlassContrast(val tint: Color, val ratio: Float, val raised: Boolean)
