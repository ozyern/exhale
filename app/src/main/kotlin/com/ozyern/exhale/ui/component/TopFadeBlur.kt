/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.component

import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.os.Build
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.ozyern.exhale.constants.ReduceDynamicBlurKey
import com.ozyern.exhale.constants.TopBarBlurStyle
import com.ozyern.exhale.constants.TopBarBlurStyleKey
import com.ozyern.exhale.ui.component.backdrop.Backdrop
import com.ozyern.exhale.ui.component.backdrop.BackdropEffectScope
import com.ozyern.exhale.ui.component.backdrop.drawPlainBackdrop
import com.ozyern.exhale.ui.component.backdrop.effects.blur
import com.ozyern.exhale.ui.component.backdrop.effects.runtimeShaderEffect
import com.ozyern.exhale.utils.rememberPreference
import com.ozyern.exhale.utils.rememberEnumPreference
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

/** Distance below the bar over which the blur fades to clear. */
private val FADE_RUN = 64.dp

/** Start inset reserved for the floating side bar; display cutout insets are too small to count. */
@Composable
private fun sideBarStartInset(): Dp =
    com.ozyern.exhale.LocalPlayerAwareWindowInsets.current.asPaddingValues()
        .calculateStartPadding(androidx.compose.ui.platform.LocalLayoutDirection.current)
        .let { if (it >= SideBarCollapsedWidth) it else 0.dp }

/** Half-width of the horizontal fade centred on the side bar's edge. */
private val SIDE_FADE_RUN = 28.dp

/** Peak opacity of the readability scrim at the top of the strip. */
private const val SCRIM_PEAK = 0.42f

private const val SCRIM_STOPS = 12

private const val MASK_STOPS = 16

/** Blurs the top bar and fades the blur to clear below it, with a readability scrim. */
@OptIn(ExperimentalHazeMaterialsApi::class, ExperimentalHazeApi::class)
@Composable
fun TopFadeBlur(
    hazeState: HazeState,
    pageColor: Color,
    modifier: Modifier = Modifier,
    scrimColor: Color = pageColor,
    // Use this for strips that do not include the status bar.
    heightOverride: Dp? = null,
    /** Optional app backdrop. Use only when this strip is outside its recorded subtree. */
    backdrop: Backdrop? = null,
    /** Width of the side bar docked at the start edge; the strip fades out before it instead of ending abruptly. */
    startFade: Dp = sideBarStartInset(),
) {
    val reduceDynamicBlur by rememberPreference(ReduceDynamicBlurKey, false)
    // The caller uses a solid bar when dynamic blur is disabled.
    if (reduceDynamicBlur) return

    val blurStyle by rememberEnumPreference(TopBarBlurStyleKey, TopBarBlurStyle.SINGLE_PASS)
    val barHeight = if (heightOverride != null) 0.dp else topBarHeight()
    val height = heightOverride ?: (barHeight + FADE_RUN)
    val solid = (barHeight / height).coerceIn(0f, 0.9f)

    val mask = remember(solid) {
        Brush.verticalGradient(
            colorStops = Array(MASK_STOPS) { i ->
                val t = i / (MASK_STOPS - 1f)
                val u = ((t - solid) / (1f - solid)).coerceIn(0f, 1f)
                t to Color.Black.copy(alpha = 1f - u * u * (3f - 2f * u))
            },
        )
    }

    val density = LocalDensity.current
    val inputScale = remember(blurStyle) {
        HazeInputScale.Fixed(if (blurStyle == TopBarBlurStyle.HAZE_PROGRESSIVE) 0.5f else 0.25f)
    }
    val progressiveBlur = remember(height, solid, density) {
        HazeProgressive.verticalGradient(
            startIntensity = 1f,
            endIntensity = 0f,
            easing = EaseOutCubic,
            // API 31–32 use a mask instead of Haze's expensive stacked blur layers.
            preferPerformance = true,
        )
    }
    val scrim = remember(scrimColor) { scrimBrush(scrimColor) }
    val sideFade = if (startFade > 0.dp) {
        Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val end = startFade.toPx()
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        ((end - SIDE_FADE_RUN.toPx()) / size.width).coerceAtLeast(0f) to Color.Transparent,
                        ((end + SIDE_FADE_RUN.toPx()) / size.width).coerceAtMost(1f) to Color.Black,
                        1f to Color.Black,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
    } else {
        Modifier
    }
    Box(modifier.fillMaxWidth().height(height).then(sideFade)) {
        if (blurStyle == TopBarBlurStyle.SINGLE_PASS && backdrop != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            DirectTopFadeBlur(backdrop, pageColor, scrimColor, height, solid, Modifier.graphicsLayer())
        } else {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer()
                    .hazeEffect(state = hazeState, style = HazeMaterials.ultraThin(pageColor)) {
                        // Haze takes a progressive ramp or a mask, not both: setting both draws nothing.
                        if (blurStyle == TopBarBlurStyle.HAZE_PROGRESSIVE) {
                            progressive = progressiveBlur
                        } else {
                            this.mask = mask
                        }
                        noiseFactor = 0f
                        this.inputScale = inputScale
                    },
            )
            Box(Modifier.matchParentSize().background(scrim))
        }
    }
}

private fun scrimBrush(scrimColor: Color) = Brush.verticalGradient(
    colorStops = Array(SCRIM_STOPS) { i ->
        val t = i / (SCRIM_STOPS - 1f)
        t to scrimColor.copy(alpha = SCRIM_PEAK * (1f - EaseOutCubic.transform(t)))
    },
)

/** Direct-backdrop variant: one Gaussian over the page, faded out downwards, under the tint and scrim. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun DirectTopFadeBlur(
    backdrop: Backdrop,
    pageColor: Color,
    scrimColor: Color,
    height: Dp,
    solid: Float,
    modifier: Modifier,
) {
    val material = HazeMaterials.ultraThin(pageColor)
    // Quarter resolution: the blur hides what the capture loses.
    val scale = TopFadeScale
    val blurPx = with(LocalDensity.current) { TopFadeRadius.toPx() } * scale
    val effects: BackdropEffectScope.() -> Unit = remember(blurPx, solid) {
        {
            blur(blurPx)
            runtimeShaderEffect("TopFadeMask", TopFadeMaskShader, "content") {
                setFloatUniform("height", size.height)
                setFloatUniform("solid", solid)
            }
        }
    }
    val shapeBlock = remember { { RectangleShape } }
    val tint = material.tints.firstOrNull()?.color ?: Color.Unspecified
    val tintBrush = remember(tint, solid) {
        if (tint == Color.Unspecified) null else Brush.verticalGradient(
            colorStops = Array(MASK_STOPS) { i ->
                val t = i / (MASK_STOPS - 1f)
                t to tint.copy(alpha = tint.alpha * fadeMask(t, solid))
            },
        )
    }
    val scrim = remember(scrimColor) { scrimBrush(scrimColor) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .drawPlainBackdrop(
                backdrop = backdrop,
                shape = shapeBlock,
                effects = effects,
                backdropScale = scale,
            )
            .then(if (tintBrush != null) Modifier.background(tintBrush) else Modifier)
            .background(scrim),
    )
}

/** Smoothstep fade: 1 through the solid band, easing to 0 at the strip's foot. */
private fun fadeMask(t: Float, solid: Float): Float {
    val u = ((t - solid) / (1f - solid)).coerceIn(0f, 1f)
    return 1f - u * u * (3f - 2f * u)
}

/** Capture scale of [DirectTopFadeBlur]; the blur radius is in these scaled pixels. */
private const val TopFadeScale = 0.25f
private val TopFadeRadius = 16.dp

/** Full strength through the solid band, then eased out to the sharp page, dithered against banding. */
private const val TopFadeMaskShader = """
uniform shader content;
uniform float height;
uniform float solid;

half4 main(float2 c) {
    float u = clamp((c.y / height - solid) / (1.0 - solid), 0.0, 1.0);
    half4 col = content.eval(c) * half(1.0 - u * u * (3.0 - 2.0 * u));
    float noise = fract(52.9829189 * fract(dot(c, float2(0.06711056, 0.00583715))));
    col.rgb += half((noise - 0.5) / 255.0) * col.a;
    return col;
}"""

/**
 * Dissolves a list as it passes under the top bar. For pages whose list lies straight on artwork: with
 * nothing solid behind the rows, a blur over them leaves the sharp ones showing through.
 */
@Composable
fun Modifier.dissolveUnderTopBar(): Modifier {
    val bar = topBarHeight()
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val end = (bar + DISSOLVE_BELOW).toPx()
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    (bar - DISSOLVE_ABOVE).toPx() / end to Color.Transparent,
                    1f to Color.Black,
                    endY = end,
                ),
                size = Size(size.width, end),
                blendMode = BlendMode.DstIn,
            )
        }
}

private val DISSOLVE_ABOVE = 8.dp
private val DISSOLVE_BELOW = 18.dp
