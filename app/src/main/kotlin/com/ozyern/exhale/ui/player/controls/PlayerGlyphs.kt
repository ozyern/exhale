/** GPL-3.0. Third-party portions: see NOTICE. */
package com.ozyern.exhale.ui.player.controls

import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val KICK_MS = 520

/** The one-off flourish a toggle plays when it changes: [kick] runs 0 to 1, and is 1 at rest. */
@Stable
internal class ToggleMotion(internal var shown: Any) {
    internal val kick = Animatable(1f)
}

/** [state] is what the control shows; any change of it plays the flourish. */
@Composable
internal fun rememberToggleMotion(state: Any): ToggleMotion {
    val motion = remember { ToggleMotion(state) }
    LaunchedEffect(state) {
        val changed = motion.shown != state
        motion.shown = state
        if (changed) motion.kick.snapTo(0f)
        motion.kick.animateTo(1f, tween(KICK_MS, easing = FastOutSlowInEasing))
    }
    return motion
}

internal enum class ToggleGlyphKind { Lyrics, Queue, Shuffle, Repeat, Autoplay }

/** The outline and the solid parts of one of [PlayerIcons]' vectors, ready to draw. */
private class VectorParts(vector: ImageVector) {
    val viewport = vector.viewportWidth
    val paths: List<Path>
    val strokes: List<Float>

    init {
        val nodes = (0 until vector.root.size).mapNotNull { vector.root[it] as? VectorPath }
        paths = nodes.map { it.pathData.toPath() }
        strokes = nodes.map { if (it.stroke != null) it.strokeLineWidth else 0f }
    }
}

/** One action glyph, playing its own small move when its state changes. */
@Composable
internal fun ToggleGlyph(
    kind: ToggleGlyphKind,
    motion: ToggleMotion,
    ink: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    /** Thinner lines, spread a little wider, for the lyrics and queue glyphs. */
    fine: Boolean = false,
) {
    val parts = remember(kind, fine) {
        VectorParts(
            when (kind) {
                ToggleGlyphKind.Lyrics -> if (fine) PlayerIcons.LyricsQuoteFine else PlayerIcons.LyricsQuote
                ToggleGlyphKind.Queue -> PlayerIcons.Queue
                ToggleGlyphKind.Shuffle -> PlayerIcons.Shuffle
                ToggleGlyphKind.Repeat -> PlayerIcons.Repeat
                ToggleGlyphKind.Autoplay -> PlayerIcons.Infinity
            },
        )
    }
    Spacer(
        modifier
            .size(size)
            .graphicsLayer {
                val k = motion.kick.value
                val swell = 1f + 0.13f * sin(PI.toFloat() * k)
                when (kind) {
                    // The two strands trade places and come back uncrossed.
                    ToggleGlyphKind.Shuffle -> { scaleX = swell; scaleY = swell * cos(2f * PI.toFloat() * k) }
                    // The loop looks the same half a turn on.
                    ToggleGlyphKind.Repeat -> { scaleX = swell; scaleY = swell; rotationZ = 180f * k }
                    ToggleGlyphKind.Queue -> Unit
                    else -> { scaleX = swell; scaleY = swell }
                }
            }
            .drawBehind {
                val unit = this.size.minDimension / parts.viewport
                scale(unit, unit, Offset.Zero) {
                    if (kind == ToggleGlyphKind.Queue) {
                        drawQueueRows(motion.kick.value, ink, fine)
                    } else {
                        parts.paths.forEachIndexed { index, path ->
                            val stroke = parts.strokes[index]
                            if (stroke > 0f) {
                                drawPath(path, ink, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            } else {
                                drawPath(path, ink)
                            }
                        }
                    }
                }
            },
    )
}

/** Row [index]'s sideways step, 0 at rest: each row sets off a little after the one above. */
internal fun queueRowShift(index: Int, kick: Float): Float =
    sin(PI.toFloat() * ((kick - 0.14f * index) / 0.64f).coerceIn(0f, 1f))

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawQueueRows(kick: Float, color: Color, fine: Boolean) {
    val pitch = if (fine) 6.5f else 5.5f
    for (row in 0..2) {
        val y = 13f + pitch * (row - 1)
        translate(left = queueRowShift(row, kick) * if (row % 2 == 0) 3f else -3f) {
            drawCircle(color, if (fine) 1.35f else 1.9f, Offset(if (fine) 3.4f else 4.15f, y))
            drawLine(color, Offset(if (fine) 8.7f else 8.2f, y), Offset(if (fine) 22.75f else 22.2f, y), if (fine) 2.17f else 3f, StrokeCap.Round)
        }
    }
}

/** How much of wave [index] of a speaker with [waves] of them stands at [level]. */
internal fun speakerWave(index: Int, waves: Int, level: Float): Float =
    (level.coerceIn(0f, 1f) * waves - index).coerceIn(0f, 1f)

/** A speaker whose waves stand up with the level. The quiet one is struck through at silence. */
@Composable
internal fun VolumeSpeaker(
    level: () -> Float,
    loud: Boolean,
    ink: Color,
    modifier: Modifier = Modifier,
    /** Solid waves that are there at every level: one by the quiet speaker, two by the loud one. */
    solid: Boolean = false,
) {
    val current by rememberUpdatedState(level)
    val nudge = remember { Animatable(0f) }
    LaunchedEffect(loud) {
        snapshotFlow { if (loud) current() >= 0.995f else current() <= 0.005f }
            .distinctUntilChanged()
            .drop(1)
            .collectLatest { atEnd ->
                if (atEnd) nudge.animateTo(0f, keyframes {
                    durationMillis = 300
                    1f at 80 using LinearOutSlowInEasing
                    -0.35f at 190
                })
            }
    }
    Spacer(
        modifier
            .size(20.dp)
            .graphicsLayer {
                translationX = nudge.value * 2.5.dp.toPx() * if (loud) 1f else -1f
                val scale = 1f + 0.08f * nudge.value
                scaleX = scale
                scaleY = scale
            }
            .drawWithCache {
                if (solid) return@drawWithCache drawSolidSpeaker(current, loud, ink)
                val unit = size.minDimension / 20f
                val left = if (loud) 0.3f else 3.1f
                val waves = if (loud) 3 else 1
                val body = Path().apply {
                    moveTo(left + 0.8f, 7.35f)
                    lineTo(left + 4.5f, 7.35f)
                    lineTo(left + 8.9f, 3.8f)
                    lineTo(left + 8.9f, 16.2f)
                    lineTo(left + 4.5f, 12.65f)
                    lineTo(left + 0.8f, 12.65f)
                    close()
                }
                val arcs = List(waves) { wave ->
                    Path().apply {
                        val x = left + 12.2f + 2.15f * wave
                        val reach = 2.9f + 2.1f * wave
                        moveTo(x, 10f - reach)
                        quadraticTo(x + 1.9f + 1.25f * wave, 10f, x, 10f + reach)
                    }
                }
                val edge = Stroke(1.6f, join = StrokeJoin.Round)
                val line = Stroke(1.45f, cap = StrokeCap.Round)
                onDrawBehind {
                    val now = current()
                    // The quiet speaker's one wave is full by a third of the way up.
                    val heard = if (loud) now else now * 3f
                    scale(unit, unit, Offset.Zero) {
                        drawPath(body, ink)
                        drawPath(body, ink, style = edge)
                        arcs.forEachIndexed { index, arc ->
                            val stands = speakerWave(index, waves, heard)
                            val rest = if (loud) 0.28f else 0f
                            scale(0.72f + 0.28f * stands, Offset(left + 8.9f, 10f)) {
                                drawPath(arc, ink, alpha = rest + (1f - rest) * stands, style = line)
                            }
                        }
                        val silent = if (loud) 0f else 1f - (now / 0.04f).coerceIn(0f, 1f)
                        if (silent > 0f) {
                            drawLine(
                                ink,
                                Offset(left + 1f, 3.2f),
                                Offset(left + 1f + 12f * silent, 3.2f + 13.6f * silent),
                                1.6f,
                                StrokeCap.Round,
                            )
                        }
                    }
                }
            },
    )
}

/** The solid speaker. Its outer wave leans out a little as the level rises. */
private fun CacheDrawScope.drawSolidSpeaker(level: () -> Float, loud: Boolean, ink: Color): DrawResult {
    val unit = size.minDimension / 20f
    val left = if (loud) 2.3f else 4f
    val body = Path().apply {
        moveTo(left + 0.6f, 7.9f)
        lineTo(left + 3.2f, 7.9f)
        lineTo(left + 6.9f, 5f)
        lineTo(left + 6.9f, 15f)
        lineTo(left + 3.2f, 12.1f)
        lineTo(left + 0.6f, 12.1f)
        close()
    }
    val near = Path().apply {
        moveTo(left + 9.2f, 7f)
        quadraticTo(left + 13.4f, 10f, left + 9.2f, 13f)
        close()
    }
    val far = Path().apply {
        moveTo(left + 9.9f, 4f)
        cubicTo(left + 14.9f, 6.2f, left + 14.9f, 13.8f, left + 9.9f, 16f)
    }
    val edge = Stroke(1.2f, join = StrokeJoin.Round)
    val soft = Stroke(0.6f, join = StrokeJoin.Round)
    val line = Stroke(1.75f, cap = StrokeCap.Round)
    return onDrawBehind {
        scale(unit, unit, Offset.Zero) {
            drawPath(body, ink)
            drawPath(body, ink, style = edge)
            drawPath(near, ink)
            drawPath(near, ink, style = soft)
            if (loud) scale(0.95f + 0.05f * level().coerceIn(0f, 1f), Offset(left + 7f, 10f)) { drawPath(far, ink, style = line) }
        }
    }
}

private val TITLE_TOUCH = 46.dp
private val TitleInk = Color.White.copy(alpha = 0.74f)

/** The ⋯ beside the title: three bare dots that spread as its menu opens. */
@Composable
internal fun MoreGlyph(open: Boolean, contentDescription: String, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    val spread = animateFloatAsState(if (open) 1f else 0f, MorphSpring, label = "moreDots")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(TITLE_TOUCH)
            .semantics { this.contentDescription = contentDescription }
            .combinedClickable(source, indication = null, onLongClick = onLongClick) {
                haptics.play(Haptic.Tap)
                onClick()
            },
    ) {
        Spacer(
            Modifier
                .size(24.dp)
                .tactileScale(press, 0.86f)
                .drawBehind {
                    val unit = size.minDimension / 24f
                    val step = 6.8f * unit * (1f + 0.22f * spread.value)
                    for (i in -1..1) drawCircle(TitleInk, 1.8f * unit, Offset(center.x + step * i, center.y))
                },
        )
    }
}

private const val SPARKS = 7

/** The favourite: a bounce, a ring and a few sparks on the way in, a small dip on the way out. */
@Composable
internal fun FavouriteGlyph(
    liked: Boolean,
    songId: String?,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    val bounce = remember { Animatable(1f) }
    val burst = remember { Animatable(1f) }
    val fill = remember(songId) { Animatable(if (liked) 1f else 0f) }
    // Keyed by song: arriving at a song that is already liked is not a tap.
    var previous by remember(songId) { mutableStateOf(liked) }
    LaunchedEffect(liked, songId) {
        if (previous == liked) return@LaunchedEffect
        previous = liked
        launch { fill.animateTo(if (liked) 1f else 0f, tween(if (liked) 160 else 220)) }
        if (liked) {
            launch {
                burst.snapTo(0f)
                burst.animateTo(1f, tween(620, easing = LinearOutSlowInEasing))
            }
            bounce.animateTo(0.76f, tween(70))
            bounce.animateTo(1.26f, tween(130, easing = LinearOutSlowInEasing))
            bounce.animateTo(1f, TactilePressSpring)
        } else {
            burst.snapTo(1f)
            bounce.animateTo(0.92f, tween(80))
            bounce.animateTo(1f, MorphSpring)
        }
    }
    val star = remember { VectorParts(PlayerIcons.Star) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(TITLE_TOUCH)
            .semantics { this.contentDescription = contentDescription }
            .combinedClickable(source, indication = null) {
                haptics.play(Haptic.Tap)
                onClick()
            }
            .drawBehind {
                val t = burst.value
                if (t >= 1f) return@drawBehind
                val gone = 1f - t
                val reach = size.minDimension / 2f
                drawCircle(Color.White, reach * (0.38f + 0.54f * t), alpha = gone, style = Stroke(2.2.dp.toPx() * gone + 0.3f))
                for (i in 0 until SPARKS) {
                    val angle = 2f * PI.toFloat() * i / SPARKS - PI.toFloat() / 2f
                    val far = reach * (0.5f + (if (i % 2 == 0) 0.52f else 0.40f) * t)
                    drawCircle(
                        Color.White,
                        (if (i % 2 == 0) 1.7f else 1.2f).dp.toPx() * gone,
                        Offset(center.x + cos(angle) * far, center.y + sin(angle) * far),
                        alpha = gone,
                    )
                }
            },
    ) {
        Spacer(
            Modifier
                .size(32.dp)
                .graphicsLayer {
                    val scale = bounce.value * press.scale(0.88f)
                    scaleX = scale
                    scaleY = scale
                }
                .drawBehind {
                    val unit = size.minDimension / star.viewport
                    val lit = fill.value
                    scale(unit, unit, Offset.Zero) {
                        star.paths.forEachIndexed { index, path ->
                            if (lit > 0f) drawPath(path, TitleInk, alpha = lit)
                            drawPath(
                                path,
                                TitleInk,
                                style = Stroke(star.strokes[index], cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    }
                },
        )
    }
}
