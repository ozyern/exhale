/** GPL-3.0. Third-party portions: see NOTICE. */
package com.ozyern.exhale.ui.player.controls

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
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Down under the finger: quick, no overshoot. */
internal val TactileCompressSpring: SpringSpec<Float> = spring(1f, 1600f, 0.001f)

/** Back up on release, a little past its size and home. */
internal val TactilePressSpring: SpringSpec<Float> = spring(0.52f, 460f, 0.001f)

/** Shapes turning into other shapes: play to pause, a bar growing, a pill lighting up. */
internal val MorphSpring: SpringSpec<Float> = spring(0.8f, 520f, 0.001f)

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
