/** GPL-3.0. Third-party portions: see NOTICE. */
package com.ozyern.exhale.ui.player.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.PI
import kotlin.math.sin

/** How far the glyph turns and gives at the middle of its change. */
private const val TURN_DEGREES = 5f
private const val GIVE = 0.05f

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

    internal fun target(): Float = if (playing.value) 1f else 0f

    internal fun animates(): Boolean = visible.value && wasVisible && !reduceMotion.value

    internal fun shownPhase(): Float = if (animates()) phase.value else target()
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
    /** A signature theme's colour, let into the glyph's lower edge; the glyph stays near white. */
    sheen: Color? = null,
    modifier: Modifier = Modifier,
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
                val ink = Brush.linearGradient(
                    0.35f to tint,
                    1f to if (sheen == null) tint else lerp(tint, sheen.copy(alpha = tint.alpha), 0.38f),
                    start = Offset.Zero,
                    end = Offset(PlayPauseMorph.VIEWPORT, PlayPauseMorph.VIEWPORT),
                )
                onDrawBehind {
                    val phase = motion.shownPhase()
                    if (phase != built) {
                        PlayPauseMorph.build(path, phase, scratch)
                        built = phase
                    }
                    withTransform({ scale(unit, unit, Offset.Zero) }) { drawPath(path, ink) }
                }
            },
    )
}
