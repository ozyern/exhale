/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The cold-start intro, drawn over the already-composed app. The system splash before it is
 * invisible (no icon, the same black), so this is the first thing anyone sees.
 *
 * 1.5 s on one clock:
 * - **Particles** (0–550 ms): gold motes drift in from a wide ring and gather at the centre.
 * - **Logo** (300–750 ms): the mark forms where they meet, springing to size, with a glossy top
 *   light on it.
 * - **Shine** (700–1050 ms): one bright band sweeps across the mark, with a haptic tick.
 * - **Shrink** (1050–1500 ms): the mark shrinks away as the black lifts, while home underneath
 *   settles from 1.04x to 1x ([onReveal], 0..1).
 *
 * The clock advances per frame, at most [MAX_STEP_MS] at a time, so a startup stall pauses it
 * rather than skipping it. With the system's animations off it is a 200 ms fade, nothing else.
 */
@Composable
fun BootSplash(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    @androidx.annotation.DrawableRes markRes: Int = R.drawable.splash_logo_gold,
    onReveal: (Float) -> Unit = {},
) {
    val context = LocalContext.current
    val view = LocalView.current
    val reducedMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val total = if (reducedMotion) REDUCED_MS else TOTAL_MS
    val reveal by rememberUpdatedState(onReveal)
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (clock.floatValue < total) {
            val now = withFrameNanos { it }
            val before = clock.floatValue
            val after = (before + ((now - last) / 1e6f).coerceAtMost(MAX_STEP_MS)).coerceAtMost(total)
            last = now
            clock.floatValue = after
            if (!reducedMotion && SHINE_START in before..after && SHINE_START != before) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            reveal(if (reducedMotion) after / total else outCubic(phase(after, SHRINK_START, TOTAL_MS)))
        }
        onFinished()
    }

    val mark = remember {
        runCatching {
            android.graphics.BitmapFactory.decodeResource(context.resources, markRes)
                ?.asImageBitmap()
        }.getOrNull()
    }
    val motes = remember {
        val random = Random(7)
        List(MOTES) {
            SplashMote(
                angle = random.nextFloat() * 2f * PI.toFloat(),
                distance = 1.6f + random.nextFloat() * 2.4f,
                size = 1.2f + random.nextFloat() * 2.2f,
                delay = random.nextFloat() * 160f,
                swirl = (random.nextFloat() - 0.5f) * 1.4f,
            )
        }
    }
    val layerPaint = remember { Paint() }

    Canvas(
        modifier
            .fillMaxSize()
            // Nothing underneath answers a touch until the app is revealed.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
    ) {
        val t = clock.floatValue
        if (reducedMotion) {
            drawRect(Color.Black.copy(alpha = 1f - t / REDUCED_MS))
            return@Canvas
        }
        val c = center
        val r0 = 56.dp.toPx()

        // The black lifts over the shrink, so home shows through as it settles.
        drawRect(Color.Black.copy(alpha = 1f - inOutCubic(phase(t, SHRINK_START + 80f, TOTAL_MS))))

        // Particles: in from a wide ring on a slight swirl, gathering into the mark as it forms.
        motes.forEach { m ->
            val p = phase(t, m.delay, PARTICLES_END)
            if (p <= 0f || p >= 1f) return@forEach
            val e = inOutCubic(p)
            val d = r0 * m.distance * (1f - e)
            val a = m.angle + m.swirl * (1f - e)
            val alpha = (sin(PI.toFloat() * p)).coerceIn(0f, 1f) * 0.9f
            val pos = Offset(c.x + cos(a) * d, c.y + sin(a) * d)
            drawCircle(Gold.copy(alpha = alpha * 0.35f), radius = m.size.dp.toPx() * 2.6f, center = pos)
            drawCircle(GoldLight.copy(alpha = alpha), radius = m.size.dp.toPx(), center = pos)
        }

        // The mark: springs in, holds, shines, then shrinks to nothing.
        val grow = outBack(phase(t, LOGO_START, LOGO_END))
        val shrink = inCubic(phase(t, SHRINK_START, TOTAL_MS - 60f))
        val scale = grow * (1f - shrink)
        if (scale <= 0.001f || mark == null) return@Canvas

        // A soft glow behind it, brightest under the shine.
        val shineP = phase(t, SHINE_START, SHINE_END)
        val glow = 0.22f + 0.18f * sin(PI.toFloat() * shineP)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Gold.copy(alpha = glow * (1f - shrink)), Color.Transparent),
                center = c,
                radius = r0 * 2.2f * scale.coerceAtLeast(0.3f),
            ),
            radius = r0 * 2.2f * scale.coerceAtLeast(0.3f),
            center = c,
        )

        val side = (r0 * 2f / MARK_FILL * scale).toInt().coerceAtLeast(1)
        val topLeft = IntOffset((c.x - side / 2f).toInt(), (c.y - side / 2f).toInt())
        val bounds = Rect(topLeft.x.toFloat(), topLeft.y.toFloat(), topLeft.x + side.toFloat(), topLeft.y + side.toFloat())
        // The mark, then gloss and shine drawn onto its own pixels only (SrcAtop in a layer).
        drawIntoCanvas { it.saveLayer(bounds, layerPaint) }
        drawImage(
            image = mark,
            dstOffset = topLeft,
            dstSize = IntSize(side, side),
            alpha = phase(t, LOGO_START, LOGO_START + 160f),
            filterQuality = FilterQuality.High,
        )
        // Gloss: a top light fading out by the middle.
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.38f),
                0.48f to Color.White.copy(alpha = 0.06f),
                0.5f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.12f),
                startY = bounds.top,
                endY = bounds.bottom,
            ),
            topLeft = bounds.topLeft,
            size = bounds.size,
            blendMode = BlendMode.SrcAtop,
        )
        // Shine: a diagonal band crossing from left to right.
        if (shineP in 0.0001f..0.9999f) {
            val band = side * 0.35f
            val x = bounds.left - band + (side + band * 2f) * inOutCubic(shineP)
            drawRect(
                brush = Brush.linearGradient(
                    0f to Color.Transparent,
                    0.5f to Color.White.copy(alpha = 0.75f),
                    1f to Color.Transparent,
                    start = Offset(x - band, bounds.top),
                    end = Offset(x + band, bounds.top + band * 0.6f),
                ),
                topLeft = bounds.topLeft,
                size = bounds.size,
                blendMode = BlendMode.SrcAtop,
            )
        }
        drawIntoCanvas { it.restore() }
    }
}

private class SplashMote(val angle: Float, val distance: Float, val size: Float, val delay: Float, val swirl: Float)

/** How much of its image the glyph itself fills. */
private const val MARK_FILL = 0.70f

private val Gold = Color(0xFFDEB41A)
private val GoldLight = Color(0xFFFFE07A)

private const val MOTES = 42
private const val PARTICLES_END = 550f
private const val LOGO_START = 300f
private const val LOGO_END = 750f
private const val SHINE_START = 700f
private const val SHINE_END = 1050f
private const val SHRINK_START = 1050f
private const val TOTAL_MS = 1500f
private const val REDUCED_MS = 200f

/** The most the clock advances in one frame (about two at 60 Hz): a stall pauses, never skips. */
private const val MAX_STEP_MS = 34f

private fun phase(t: Float, start: Float, end: Float) = ((t - start) / (end - start)).coerceIn(0f, 1f)

private fun outCubic(x: Float) = 1f - (1f - x).pow(3)

private fun inCubic(x: Float) = x * x * x

private fun inOutCubic(x: Float) = if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f

private fun outBack(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    return 1f + c3 * (x - 1f).pow(3) + c1 * (x - 1f).pow(2)
}
