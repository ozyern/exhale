/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.designsystem.glass

import androidx.compose.runtime.Immutable
import kotlin.math.pow

/**
 * The numbers behind Exhale's liquid glass: the Clear ↔ Tinted curve every glass surface follows, and
 * the floating "more" menu.
 *
 * Measured off DrizL Music (iOS 26 style, premium quality) on a OnePlus 9 Pro at 4 px/dp, stepping its
 * slider over the same content. The slider is a frost control first: 0 has no blur at all, 0.35 a
 * sigma near 5px, 0.5 near 6.5px, and 1 dissolves text completely. The edge lens and the rim barely
 * change on the way, and the pane only lifts a few levels, so tinted glass is still glass, not a slab.
 */
object ExhaleGlassTokens {
    /** Where the slider rests on a fresh install, as DrizL Music's does. */
    const val DefaultIntensity = 0.35f

    /**
     * How far the glass sits between clear and tinted, as multipliers on a surface's own spec.
     * [DefaultIntensity] is the identity, so a surface keeps the look it was tuned for until the
     * slider moves.
     */
    fun intensity(value: Float): GlassIntensity {
        val t = value.coerceIn(0f, 1f)
        if (t <= DefaultIntensity) {
            val u = t / DefaultIntensity
            return GlassIntensity(
                blurScale = u,
                tintScale = lerp(ClearTint, 1f, u),
                refractionScale = lerp(ClearRefraction, 1f, u),
                rimScale = lerp(ClearRim, 1f, u),
                tintDepth = 0f,
            )
        }
        val v = (t - DefaultIntensity) / (1f - DefaultIntensity)
        return GlassIntensity(
            // Barely more frost by the middle of the slider, then it closes in fast.
            blurScale = 1f + (TintedBlur - 1f) * v.pow(2f),
            tintScale = lerp(1f, TintedTint, v),
            refractionScale = lerp(1f, TintedRefraction, v),
            rimScale = lerp(1f, TintedRim, v),
            tintDepth = v * TintedDepth,
        )
    }

    private const val ClearTint = 0.35f
    private const val ClearRefraction = 1.25f
    private const val ClearRim = 1.15f
    private const val TintedBlur = 7f
    private const val TintedTint = 1.7f
    private const val TintedRefraction = 0.85f
    private const val TintedRim = 0.95f
    private const val TintedDepth = 0.5f

    /** The heaviest frost any surface reaches: past this, more blur only costs frames. */
    const val MaxBlurDp = 30f

    /** The heaviest tint any surface reaches at full intensity, so a label never sits on a slab. */
    const val MaxTintAlpha = 0.6f

    /** How far towards black a tinted surface pulls the colour behind it at full intensity. */
    const val TintedDarken = 0.45f

    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f

    /**
     * The floating "more" menu: a panel whose top-right corner sits on the button's, poured out of a
     * droplet the size of that button.
     */
    object MoreMenu {
        /** Reads as a round corner of this size; the curve itself starts earlier, so it has no seam. */
        const val CornerRadiusDp = 40f
        const val MinWidthDp = 216f
        const val MaxWidthDp = 264f
        const val WideWidthDp = 264f
        const val QuickMaxHeightDp = 300f
        const val WideMaxHeightDp = 440f
        const val RowHeightDp = 42f
        const val VerticalPaddingDp = 12f
        const val IconStartDp = 28f
        const val IconSizeDp = 18f
        /** The list glyphs carry more air inside their box than the symbols do. */
        const val ListGlyphSizeDp = 21f
        const val LabelStartDp = 61f
        const val LabelEndDp = 26f
        const val LabelSizeSp = 14f
        const val EdgeMarginDp = 16f

        /** A hairline of caught light. */
        const val RimWidthDp = 0.8f
        const val RimAlpha = 0.42f
        /** Darkening just inside the edge where no light lands: the thickness of the pane. */
        const val InnerShade = 0.10f
        const val BlurDp = 15f
        /** Labels have to survive the clear end of the slider, so the menu never goes unfrosted. */
        const val MinBlurDp = 6f
        const val Saturation = 1.3f
        const val Gain = 1f
        /** Gives a blurred button back the light the blur and the dimmed controls take from it. */
        const val Glow = 0.7f
        const val LensHeightDp = 14f
        const val LensAmountDp = 28f
        const val Dispersion = 0.06f
        const val Legibility = 0.34f
        const val Shade = 0.16f
        const val ShadowAlpha = 0.28f

        /** The droplet is the button's own size. */
        const val DropletRadiusDp = 22f
        const val NeckDp = 26f
        /** What leaves the droplet, before it spreads into the panel. */
        const val BeadDp = 40f

        /** One spring carries the whole opening: flight, spread, frost, refraction and light. */
        const val OpenStiffness = 300f
        const val OpenDamping = 0.68f
        const val CloseStiffness = 700f
        const val CloseDamping = 0.92f
        /** Where along it the button has swelled, the bead has landed, and the panel starts to spread. */
        const val SwellBy = 0.06f
        const val LandBy = 0.42f
        const val SpreadFrom = 0.14f
        const val CloseContentBlurDp = 8f
    }

    /** A centred dialog: a narrow card, frosted well past a menu, over a dimmed page. */
    object Dialog {
        const val WidthDp = 272f
        const val WideWidthDp = 312f
        const val CornerRadiusDp = 16f
        const val ActionHeightDp = 45f
        const val HairlineAlpha = 0.16f
        const val ScrimAlpha = 0.5f
        /** On top of the menu's own frost, shade and rim. */
        const val BlurScale = 2.2f
        const val Shade = 0.06f
        const val RimScale = 0.8f
        const val EnterScale = 0.92f
        const val EnterStiffness = 620f
        const val EnterDamping = 0.86f
        const val ExitStiffness = 1400f
    }
}

/**
 * The intensity curve at one point: [blurScale], [tintScale], [refractionScale] and [rimScale]
 * multiply a surface's frost, tint alpha, lens and rim; [tintDepth] (0..1) is how far the tint has
 * turned from the surface's own colour to a darkened tone of what is behind it.
 */
@Immutable
data class GlassIntensity(
    val blurScale: Float,
    val tintScale: Float,
    val refractionScale: Float,
    val rimScale: Float,
    val tintDepth: Float,
) {
    companion object {
        val Default = ExhaleGlassTokens.intensity(ExhaleGlassTokens.DefaultIntensity)
    }
}
