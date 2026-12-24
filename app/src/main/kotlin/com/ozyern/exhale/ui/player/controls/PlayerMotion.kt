/** GPL-3.0. Third-party portions: see NOTICE. */
package com.ozyern.exhale.ui.player.controls

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Down under the finger: quick, no overshoot. */
internal val TactileCompressSpring: SpringSpec<Float> = spring(1f, 1600f, 0.001f)

/** Back up on release, a little past its size and home. */
internal val TactilePressSpring: SpringSpec<Float> = spring(0.52f, 460f, 0.001f)

/** Shapes turning into other shapes: play to pause, a bar growing, a pill lighting up. */
internal val MorphSpring: SpringSpec<Float> = spring(0.8f, 520f, 0.001f)

/** The cover settling between playing and paused. */
internal val HeroBreathSpring: SpringSpec<Float> = spring(0.72f, 150f, 0.0005f)

/** A quick tap still compresses at least this far before it springs back. */
private const val LEAST_COMPRESSION = 0.6f

private const val PULSE_MS = 420

/** One control's press, read only while drawing. */
@Stable
internal class PressMotion {
    internal val press = Animatable(0f)

    /** The light a release lets go of: 0 as it leaves, 1 once it is gone. */
    internal val pulse: Animatable<Float, AnimationVector1D> = Animatable(1f)

    fun scale(pressed: Float): Float = 1f - (1f - pressed) * press.value
}

@Composable
internal fun rememberPressMotion(source: InteractionSource, enabled: Boolean = true): PressMotion {
    val motion = remember { PressMotion() }
    LaunchedEffect(source, enabled) {
        if (!enabled) {
            motion.press.snapTo(0f)
            motion.pulse.snapTo(1f)
            return@LaunchedEffect
        }
        var release: Job? = null
        source.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    release?.cancel()
                    launch { motion.press.animateTo(1f, TactileCompressSpring) }
                }
                is PressInteraction.Release -> {
                    release = launch {
                        snapshotFlow { motion.press.value }.first { it >= LEAST_COMPRESSION }
                        launch {
                            motion.pulse.snapTo(0f)
                            motion.pulse.animateTo(1f, tween(PULSE_MS, easing = LinearOutSlowInEasing))
                        }
                        motion.press.animateTo(0f, TactilePressSpring)
                    }
                }
                is PressInteraction.Cancel -> {
                    release = launch { motion.press.animateTo(0f, TactilePressSpring) }
                }
            }
        }
    }
    return motion
}

internal fun Modifier.tactileScale(motion: PressMotion, pressed: Float): Modifier = graphicsLayer {
    val scale = motion.scale(pressed)
    scaleX = scale
    scaleY = scale
}

/**
 * The press light: a soft disc of glass inside the control with a rim that brightens, and with
 * [releasePulse] a faint ring of light that leaves it on release. Always round, never a clipped box.
 */
internal fun Modifier.glassBloom(
    motion: PressMotion,
    accent: Color,
    diameter: Dp = Dp.Unspecified,
    releasePulse: Boolean = false,
): Modifier = drawWithCache {
    val radius = (if (diameter == Dp.Unspecified) size.minDimension else diameter.toPx()) / 2f
    val center = Offset(size.width / 2f, size.height / 2f)
    val light = lerp(Color.White, accent.copy(alpha = 1f), 0.4f)
    val fill = Brush.radialGradient(
        0f to light.copy(alpha = 0.20f),
        0.62f to light.copy(alpha = 0.12f),
        0.94f to light.copy(alpha = 0.07f),
        1f to Color.Transparent,
        center = center,
        radius = radius,
    )
    val line = 1.dp.toPx()
    val rim = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.42f),
        0.5f to light.copy(alpha = 0.10f),
        1f to light.copy(alpha = 0.18f),
        start = Offset(center.x - radius, center.y - radius),
        end = Offset(center.x + radius, center.y + radius),
    )
    onDrawBehind {
        val held = motion.press.value.coerceIn(0f, 1f)
        if (held > 0f) {
            drawCircle(fill, radius, center, alpha = held)
            drawCircle(rim, radius - line, center, alpha = held, style = Stroke(line))
        }
        val leaving = motion.pulse.value
        if (releasePulse && leaving < 1f) {
            drawCircle(
                color = light,
                radius = radius * (0.7f + 0.42f * leaving),
                center = center,
                alpha = 0.22f * (1f - leaving) * (1f - leaving),
                style = Stroke(line * (1f + 5f * (1f - leaving))),
            )
        }
    }
}

/** A tap that gives under the finger instead of rippling: the scale, the glass light and the tick. */
@Composable
internal fun Modifier.tactileClick(
    pressed: Float,
    accent: Color = Color.White,
    enabled: Boolean = true,
    primary: Boolean = false,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val motion = rememberPressMotion(source, enabled)
    val haptics = rememberPlayerHaptics()
    return this
        .tactileScale(motion, pressed)
        .glassBloom(motion, accent, releasePulse = primary)
        .clickable(source, indication = null, enabled = enabled, role = Role.Button) {
            if (primary) haptics.primary() else haptics.light()
            onClick()
        }
}
