/** GPL-3.0. Third-party portions: see NOTICE. */
package com.ozyern.exhale.ui.player.controls

import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.PI
import kotlin.math.sin

/** How far the glyph turns and gives at the middle of its change. */
private const val TURN_DEGREES = 5f
private const val GIVE = 0.05f

private const val CIRCLE_HOLD_MS = 85
private const val CIRCLE_REMAINING = 0.20f

/** Where the shape is between play (0) and pause (1), and whether it may animate there. */
internal class ExpandedPlayPauseMotion(
    private val playing: State<Boolean>,
    internal val visible: State<Boolean>,
    internal val reduceMotion: State<Boolean>,
) {
    internal val phase = Animatable(if (playing.value) 1f else 0f)
    internal var previousPlaying = playing.value
    internal var wasVisible = visible.value

    // Animatable drops its velocity when its effect is cancelled; kept so a quick second tap turns
    // the shape round where it is instead of starting it again.
    internal var carriedVelocity = 0f

    internal var taps by mutableIntStateOf(0)

    internal fun target(): Float = if (playing.value) 1f else 0f

    internal fun animates(): Boolean = visible.value && wasVisible && !reduceMotion.value

    internal fun shownPhase(): Float = if (animates()) phase.value else target()

    fun onTap() { taps++ }
}

@Composable
internal fun rememberExpandedPlayPauseMotion(
    isPlaying: Boolean,
    active: Boolean,
    reduceMotion: Boolean,
): ExpandedPlayPauseMotion {
    val foreground = rememberIsForeground()
    val playingState = rememberUpdatedState(isPlaying)
    val visibleState = rememberUpdatedState(active && foreground)
    val reduceState = rememberUpdatedState(reduceMotion)
    val motion = remember { ExpandedPlayPauseMotion(playingState, visibleState, reduceState) }
    LaunchedEffect(isPlaying, active, foreground, reduceMotion) {
        val animate = isPlaying != motion.previousPlaying && motion.wasVisible &&
            active && foreground && !reduceMotion
        motion.previousPlaying = isPlaying
        motion.wasVisible = active && foreground
        if (animate) {
            motion.phase.animateTo(motion.target(), MorphSpring, motion.carriedVelocity) {
                motion.carriedVelocity = velocity
            }
        } else {
            motion.phase.snapTo(motion.target())
        }
        motion.carriedVelocity = 0f
    }
    return motion
}

/** The play and pause glyph, one path redrawn as it turns from one into the other. */
@Composable
internal fun ExpandedPlayPauseGlyph(
    motion: ExpandedPlayPauseMotion,
    contentDescription: String,
    tint: Color,
    modifier: Modifier = Modifier,
    /** The play triangle taller and rounder, and set a little to the right of centre. The pause bars are the same. */
    soft: Boolean = false,
) {
    Spacer(
        modifier
            .semantics { this.contentDescription = contentDescription }
            .graphicsLayer {
                val middle = sin(PI.toFloat() * motion.shownPhase().coerceIn(0f, 1f))
                rotationZ = -TURN_DEGREES * middle
                scaleX = 1f - GIVE * middle
                scaleY = 1f - GIVE * middle
            }
            .drawWithCache {
                val path = Path()
                val scratch = PlayPauseMorph.Scratch()
                var built = Float.NaN
                val unit = size.minDimension / PlayPauseMorph.VIEWPORT
                onDrawBehind {
                    val phase = motion.shownPhase()
                    if (phase != built) {
                        PlayPauseMorph.build(path, phase, scratch)
                        built = phase
                    }
                    if (!soft) {
                        withTransform({ scale(unit, unit, Offset.Zero) }) { drawPath(path, tint) }
                        return@onDrawBehind
                    }
                    val play = PlayPauseMorph.playness(phase)
                    val aside = 3.3.dp.toPx()
                    withTransform({
                        translate(left = aside * play)
                        scale(1f - 0.065f * play, 1f + 0.03f * play, center)
                        scale(unit, unit, Offset.Zero)
                    }) {
                        drawPath(path, tint)
                        if (play > 0f) drawPath(path, tint, style = Stroke(2.7.dp.toPx() / unit * play, join = StrokeJoin.Round))
                    }
                }
            },
    )
}

@Composable
internal fun Modifier.expandedPlayPausePressCircle(
    motion: ExpandedPlayPauseMotion,
    interactionSource: MutableInteractionSource,
    tint: Color,
    glyphSize: Dp,
    diameter: Dp,
): Modifier = playerPressCircle(
    interactionSource = interactionSource,
    trigger = motion.taps,
    enabled = motion.visible.value,
    reduceMotion = motion.reduceMotion.value,
    tint = tint,
    glyphSize = glyphSize,
    diameter = diameter,
    minimumHoldMs = CIRCLE_HOLD_MS,
    hasMotion = { false }, // External playback changes do not manufacture touch feedback.
    settled = { abs(motion.phase.value - motion.target()) <= CIRCLE_REMAINING },
)
