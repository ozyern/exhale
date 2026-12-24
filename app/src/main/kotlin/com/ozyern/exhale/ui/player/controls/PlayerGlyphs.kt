/** GPL-3.0. Third-party portions: see NOTICE. */
package com.ozyern.exhale.ui.player.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val KICK_MS = 520

/** A toggle lighting up ([lit]) and the one-off flourish its change plays ([kick], 1 at rest). */
@Stable
internal class ToggleMotion(on: Boolean) {
    internal val lit = Animatable(if (on) 1f else 0f)
    internal val kick = Animatable(1f)
    internal var shown: Any? = on
}

/** [state] is what the control shows; any change of it plays the flourish. */
@Composable
internal fun rememberToggleMotion(on: Boolean, state: Any = on): ToggleMotion {
    val motion = remember { ToggleMotion(on).apply { shown = state } }
    LaunchedEffect(on, state) {
        val changed = motion.shown != state
        motion.shown = state
        launch { motion.lit.animateTo(if (on) 1f else 0f, MorphSpring) }
        if (changed) motion.kick.snapTo(0f)
        motion.kick.animateTo(1f, tween(KICK_MS, easing = FastOutSlowInEasing))
    }
    return motion
}

/** A lit control's glass: a soft pill, a hairline of light from its top left, and a dot in [accent] below. */
internal fun Modifier.litGlass(motion: ToggleMotion, accent: Color, width: Dp, height: Dp): Modifier = drawWithCache {
    val pill = Size(width.toPx(), height.toPx())
    val origin = Offset((size.width - pill.width) / 2f, (size.height - pill.height) / 2f)
    val corner = CornerRadius(pill.height / 2f)
    val line = 1.dp.toPx()
    val rim = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.46f),
        0.45f to Color.White.copy(alpha = 0.10f),
        1f to Color.White.copy(alpha = 0.05f),
        start = origin,
        end = Offset(origin.x + pill.width, origin.y + pill.height),
    )
    val dot = Offset(size.width / 2f, origin.y + pill.height + 1.5.dp.toPx())
    val glowReach = 6.dp.toPx()
    val glow = Brush.radialGradient(
        0f to accent.copy(alpha = 0.55f),
        1f to Color.Transparent,
        center = dot,
        radius = glowReach,
    )
    onDrawBehind {
        val lit = motion.lit.value.coerceIn(0f, 1.2f)
        if (lit > 0.001f) {
            val alpha = lit.coerceAtMost(1f)
            scale(0.82f + 0.18f * lit) {
                drawRoundRect(Color.White, origin, pill, corner, alpha = 0.17f * alpha)
                drawRoundRect(
                    rim,
                    Offset(origin.x + line / 2f, origin.y + line / 2f),
                    Size(pill.width - line, pill.height - line),
                    corner,
                    alpha = alpha,
                    style = Stroke(line),
                )
            }
            drawCircle(glow, glowReach, dot, alpha = alpha)
            drawCircle(accent, 1.7.dp.toPx() * lit, dot, alpha = alpha)
        }
    }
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
    litInk: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val parts = remember(kind) {
        VectorParts(
            when (kind) {
                ToggleGlyphKind.Lyrics -> PlayerIcons.LyricsQuote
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
                val lit = motion.lit.value.coerceIn(0f, 1f)
                val color = lerp(ink, litInk, lit)
                scale(unit, unit, Offset.Zero) {
                    if (kind == ToggleGlyphKind.Queue) {
                        drawQueueRows(motion.kick.value, color)
                    } else {
                        parts.paths.forEachIndexed { index, path ->
                            val stroke = parts.strokes[index]
                            if (kind == ToggleGlyphKind.Lyrics && stroke > 0f && lit > 0f) {
                                drawPath(path, color, alpha = 0.3f * lit)
                            }
                            if (stroke > 0f) {
                                drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            } else {
                                drawPath(path, color)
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

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawQueueRows(kick: Float, color: Color) {
    for (row in 0..2) {
        val y = 7.5f + 5.5f * row
        translate(left = queueRowShift(row, kick) * if (row % 2 == 0) 3f else -3f) {
            drawCircle(color, 1.9f, Offset(4.15f, y))
            drawLine(color, Offset(8.2f, y), Offset(22.2f, y), 3f, StrokeCap.Round)
        }
    }
}

/** The "1" that pops onto the repeat loop for one song. */
@Composable
internal fun RepeatOneBadge(shown: Boolean, accent: Color, onAccent: Color, modifier: Modifier = Modifier) {
    val pop = animateFloatAsState(if (shown) 1f else 0f, TactilePressSpring, label = "repeatOne")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = pop.value.coerceAtLeast(0f)
                scaleY = pop.value.coerceAtLeast(0f)
                alpha = pop.value.coerceIn(0f, 1f)
            }
            .size(13.dp)
            .background(accent, CircleShape)
            .clearAndSetSemantics {},
    ) {
        Text(
            "1",
            color = onAccent,
            fontSize = 9.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
        )
    }
}

/** How much of wave [index] of a speaker with [waves] of them stands at [level]. */
internal fun speakerWave(index: Int, waves: Int, level: Float): Float =
    (level.coerceIn(0f, 1f) * waves - index).coerceIn(0f, 1f)

/** A speaker whose waves stand up with the level. The quiet one is struck through at silence. */
@Composable
internal fun VolumeSpeaker(level: () -> Float, loud: Boolean, ink: Color, modifier: Modifier = Modifier) {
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

private const val BARS_STEP_MS = 50L

/** Three small bars that move while sound is going out. Stepped twenty times a second, and still when not [moving]. */
@Composable
internal fun OutputBars(moving: Boolean, color: Color, modifier: Modifier = Modifier) {
    val foreground = rememberIsForeground()
    var clock by remember { mutableFloatStateOf(0f) }
    val height = animateFloatAsState(if (moving) 1f else 0f, MorphSpring, label = "outputBars")
    LaunchedEffect(moving, foreground) {
        while (moving && foreground) {
            clock += BARS_STEP_MS / 1000f
            delay(BARS_STEP_MS)
        }
    }
    Spacer(
        modifier.size(11.dp, 6.dp).drawBehind {
            val shown = height.value.coerceIn(0f, 1f)
            if (shown <= 0.01f) return@drawBehind
            val bar = 1.8.dp.toPx()
            val gap = (size.width - bar * 3f) / 2f
            for (i in 0..2) {
                val beat = 0.5f + 0.5f * sin(clock * (7.1f + 2.3f * i) + i * 1.9f)
                val tall = (bar + (size.height - bar) * beat) * shown
                drawRoundRect(
                    color,
                    Offset((bar + gap) * i, (size.height - tall) / 2f),
                    Size(bar, tall),
                    CornerRadius(bar / 2f),
                    alpha = shown,
                )
            }
        },
    )
}

private val TITLE_TOUCH = 46.dp

/** The ⋯ beside the title: a small glass disc whose dots spread as its menu opens. */
@Composable
internal fun MoreGlyph(open: Boolean, contentDescription: String, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val haptics = rememberPlayerHaptics()
    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    val spread = animateFloatAsState(if (open) 1f else 0f, MorphSpring, label = "moreDots")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(TITLE_TOUCH)
            .semantics { this.contentDescription = contentDescription }
            .combinedClickable(source, indication = null, onLongClick = onLongClick) {
                haptics.light()
                onClick()
            },
    ) {
        Spacer(
            Modifier
                .size(34.dp)
                .tactileScale(press, 0.86f)
                .drawWithCache {
                    val line = 1.dp.toPx()
                    val radius = size.minDimension / 2f
                    val rim = Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.05f)),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                    onDrawBehind {
                        val held = press.press.value.coerceIn(0f, 1f)
                        drawCircle(Color.White, radius, alpha = 0.12f + 0.10f * held)
                        drawCircle(rim, radius - line / 2f, style = Stroke(line))
                        val step = 5.4.dp.toPx() * (1f + 0.34f * spread.value)
                        for (i in -1..1) {
                            drawCircle(Color.White, 1.7.dp.toPx(), Offset(center.x + step * i, center.y), alpha = 0.92f)
                        }
                    }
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
    accent: Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val haptics = rememberPlayerHaptics()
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
                haptics.primary()
                onClick()
            }
            .drawBehind {
                val t = burst.value
                if (t >= 1f) return@drawBehind
                val gone = 1f - t
                val reach = size.minDimension / 2f
                drawCircle(accent, reach * (0.38f + 0.54f * t), alpha = gone, style = Stroke(2.2.dp.toPx() * gone + 0.3f))
                for (i in 0 until SPARKS) {
                    val angle = 2f * PI.toFloat() * i / SPARKS - PI.toFloat() / 2f
                    val far = reach * (0.5f + (if (i % 2 == 0) 0.52f else 0.40f) * t)
                    drawCircle(
                        if (i % 2 == 0) accent else Color.White,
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
                    val color = lerp(Color.White.copy(alpha = 0.78f), accent, lit)
                    scale(unit, unit, Offset.Zero) {
                        star.paths.forEachIndexed { index, path ->
                            if (lit > 0f) drawPath(path, color, alpha = lit)
                            drawPath(
                                path,
                                color,
                                style = Stroke(star.strokes[index], cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    }
                },
        )
    }
}
