/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import kotlin.math.ceil
import kotlin.math.min

/** The stage's half width and height in record radii: room for the arm at rest and the shadow. */
private const val STAGE_HALF_WIDTH = 1.24f
private const val STAGE_HALF_HEIGHT = 1.14f

/** The record sits this far left of centre, to balance the arm. */
private const val RECORD_SHIFT = -0.09f

private const val ARM_CHANGE_MS = 460L

/** Prints are made at every so many pixels, so a window being resized is not painting all the way. */
private const val PRINT_STEP = 64
private const val PRINT_LARGEST = 1536

/**
 * A record on its turntable: the disc and its label turn, the light across it stands still, and the
 * arm rides the groove as far as the song has got. It fits itself to the space it is given.
 */
@Composable
internal fun VinylTurntable(
    song: SongItem,
    /** Its place in the queue: a song further on comes in from the right. */
    index: Int,
    /** 0..1 through the song; read while drawing. */
    progress: () -> Float,
    playing: Boolean,
    visible: Boolean,
    still: Boolean,
    finish: VinylFinish,
    /** The light behind the record; its alpha is its strength. */
    glow: () -> Color,
    modifier: Modifier = Modifier,
) {
    val angle = rememberPlatterAngle(playing && !still, visible)
    // The arm lifts clear while one record leaves and the next lands.
    var changing by remember { mutableStateOf(false) }
    var landed by remember { mutableStateOf(song.id) }
    LaunchedEffect(song.id) {
        if (landed != song.id) {
            landed = song.id
            changing = true
            delay(ARM_CHANGE_MS)
        }
        changing = false
    }
    val lowered = animateFloatAsState(
        if (playing && !changing) 1f else 0f,
        spring(dampingRatio = 0.68f, stiffness = 46f, visibilityThreshold = 0.0005f),
        label = "tonearm",
    )

    BoxWithConstraints(modifier) {
        val radius = min((maxWidth / 2).value / STAGE_HALF_WIDTH, (maxHeight / 2).value / STAGE_HALF_HEIGHT).coerceAtLeast(1f).dp
        val shift = radius * RECORD_SHIFT
        val density = LocalDensity.current
        val side = with(density) { (ceil(radius.toPx() * 2f / PRINT_STEP).toInt() * PRINT_STEP).coerceIn(PRINT_STEP, PRINT_LARGEST) }
        val sheen = remember { mutableStateOf<Image?>(null) }
        LaunchedEffect(side, finish) {
            if (sheen.value != null) delay(PRINT_AFTER_MS)
            sheen.value = withContext(Dispatchers.Default) { VinylPrints.sheen(side, density, finish) }
        }

        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                val r = radius.toPx()
                val centre = Offset(size.width / 2f + shift.toPx(), size.height / 2f)
                // Read here, so the colour fading from one song to the next only redraws.
                val light = glow()
                val halo = Brush.radialGradient(
                    0f to light.copy(alpha = 0.64f * light.alpha),
                    0.62f to light.copy(alpha = 0.38f * light.alpha),
                    1f to Color.Transparent,
                    center = centre,
                    radius = r * 1.34f,
                )
                val below = Offset(centre.x, centre.y + r * 0.05f)
                fun shadow(reach: Float, strength: Float) = Brush.radialGradient(
                    0f to Color.Black.copy(alpha = strength),
                    1f / reach to Color.Black.copy(alpha = strength * 0.86f),
                    1f to Color.Transparent,
                    center = below,
                    radius = r * reach,
                )
                val near = shadow(1.07f, 0.62f)
                val far = shadow(1.22f, 0.40f)
                onDrawBehind {
                    if (light.alpha > 0f) drawCircle(halo, r * 1.34f, centre)
                    drawCircle(far, r * 1.22f, below)
                    drawCircle(near, r * 1.07f, below)
                }
            },
        )
        AnimatedContent(
            targetState = song to index,
            contentKey = { it.first.id },
            transitionSpec = {
                val way = if (targetState.second >= initialState.second) 1 else -1
                val glide = spring<IntOffset>(dampingRatio = 0.86f, stiffness = 210f)
                (slideInHorizontally(glide) { it * way / 2 } + fadeIn(tween(280)) + scaleIn(tween(360), 0.9f)) togetherWith
                    (slideOutHorizontally(glide) { -it * way / 2 } + fadeOut(tween(220)) + scaleOut(tween(300), 0.9f)) using
                    SizeTransform(clip = false)
            },
            contentAlignment = Alignment.Center,
            label = "record",
            modifier = Modifier.align(Alignment.Center).offset(x = shift).size(radius * 2),
        ) { (on, _) ->
            val record by rememberRecord(on, side, finish)
            Box(Modifier.fillMaxSize()) {
                Spacer(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = angle.value }
                        .drawBehind { record?.let { drawPrint(it) } },
                )
                Spacer(Modifier.fillMaxSize().drawBehind { if (record != null) sheen.value?.let { drawPrint(it) } })
            }
        }
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                val r = radius.toPx()
                val centre = Offset(size.width / 2f + shift.toPx(), size.height / 2f)
                val arm = Tonearm(r, finish)
                val pivot = Offset(centre.x + ArmGeometry.PIVOT_X * r, centre.y + ArmGeometry.PIVOT_Y * r)
                onDrawBehind {
                    val down = lowered.value
                    val at = ArmGeometry.playing(progress())
                    with(arm) { draw(pivot, ArmGeometry.REST_DEGREES + (at - ArmGeometry.REST_DEGREES) * down, 1f - down) }
                }
            },
        )
    }
}

private const val PRINT_AFTER_MS = 160L

/** The record for [song] at [side] pixels; the last size stays up while another is being painted. */
@Composable
private fun rememberRecord(song: SongItem, side: Int, finish: VinylFinish): State<Image?> {
    val density = LocalDensity.current
    val made = remember(song.id) { mutableStateOf<Image?>(null) }
    val sources by produceState<RecordSources?>(null, song.id) {
        val pressing = VinylPrints.pressing(song)
        value = RecordSources(if (pressing == null) VinylPrints.cover(song) else null, pressing)
    }
    LaunchedEffect(sources, side, finish) {
        val from = sources ?: return@LaunchedEffect
        if (made.value != null) delay(PRINT_AFTER_MS)
        made.value = withContext(Dispatchers.Default) { VinylPrints.record(side, density, finish, from.cover, from.pressing) }
    }
    return made
}

private class RecordSources(val cover: Image?, val pressing: Image?)

/** The arm, built once for a record's size and turned about its pivot. */
private class Tonearm(private val r: Float, private val finish: VinylFinish) {
    private val length = ArmGeometry.LENGTH * r
    private val tube = Path().apply {
        val wide = r * 0.026f
        val slim = r * 0.015f
        moveTo(-wide, 0f)
        lineTo(wide, 0f)
        lineTo(slim, length * 0.88f)
        lineTo(-slim, length * 0.88f)
        close()
    }
    private val brushed = Brush.horizontalGradient(
        0f to finish.shade,
        0.3f to finish.metal,
        0.5f to finish.light,
        0.72f to finish.metal,
        1f to finish.shade,
        startX = -r * 0.03f,
        endX = r * 0.03f,
    )
    private val weight = Brush.horizontalGradient(
        0f to finish.shade,
        0.35f to finish.metal,
        0.5f to finish.light,
        1f to finish.shade,
        startX = -r * 0.07f,
        endX = r * 0.07f,
    )

    /** [lift] 0 with the stylus down, 1 raised: the shadow falls further from a raised arm. */
    fun DrawScope.draw(pivot: Offset, degrees: Float, lift: Float) {
        val fall = r * (0.018f + 0.05f * lift.coerceIn(0f, 1.2f))
        translate(pivot.x + fall * 0.5f, pivot.y + fall) {
            rotate(degrees - 90f, Offset.Zero) {
                for (layer in 1..3) {
                    drawLine(Color.Black.copy(alpha = 0.13f), Offset(0f, -r * 0.12f), Offset(0f, length), r * (0.03f + 0.022f * layer), StrokeCap.Round)
                }
            }
        }
        // The base stays put; the arm turns on it.
        drawCircle(Color.Black.copy(alpha = 0.35f), r * 0.145f, pivot + Offset(0f, r * 0.02f))
        drawCircle(
            Brush.linearGradient(listOf(finish.metal, finish.shade), start = pivot - Offset(r * 0.13f, r * 0.13f), end = pivot + Offset(r * 0.13f, r * 0.13f)),
            r * 0.13f,
            pivot,
        )
        drawCircle(finish.light.copy(alpha = 0.55f), r * 0.13f, pivot, style = Stroke(r * 0.006f))
        translate(pivot.x, pivot.y) {
            rotate(degrees - 90f, Offset.Zero) {
                drawRoundRect(weight, Offset(-r * 0.06f, -r * 0.13f), Size(r * 0.12f, r * 0.10f), CornerRadius(r * 0.02f))
                drawPath(tube, brushed)
                rotate(9f, Offset(0f, length * 0.88f)) {
                    drawRoundRect(finish.shade, Offset(-r * 0.034f, length * 0.855f), Size(r * 0.068f, length * 0.145f), CornerRadius(r * 0.014f))
                    drawRoundRect(finish.accent, Offset(-r * 0.034f, length * 0.965f), Size(r * 0.068f, length * 0.035f), CornerRadius(r * 0.012f))
                    drawLine(finish.light.copy(alpha = 0.6f), Offset(-r * 0.022f, length * 0.87f), Offset(-r * 0.022f, length * 0.95f), r * 0.006f, StrokeCap.Round)
                }
            }
        }
        drawCircle(finish.light, r * 0.045f, pivot)
        drawCircle(finish.shade, r * 0.045f, pivot, style = Stroke(r * 0.008f))
    }
}
