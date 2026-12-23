/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import android.graphics.BitmapFactory
import android.graphics.Paint
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot

/**
 * Fruitcake's cold-start intro, over the already-composed app: [DotFilm] with the theme's [mark], on velvet or on
 * pure black. The dots close up while the app dissolves in under them; [onReveal] reports that, 0..1. A tap skips
 * ahead to it. With the system's animations off the finished picture is shown for a moment instead.
 */
@Composable
fun DotBootSplash(@DrawableRes mark: Int, pureBlack: Boolean, onFinished: () -> Unit, onReveal: (Float) -> Unit = {}) {
    val context = LocalContext.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val finish by rememberUpdatedState(onFinished)
    val reveal by rememberUpdatedState(onReveal)
    var film by remember { mutableStateOf<DotFilm?>(null) }
    var t by remember { mutableFloatStateOf(0f) }
    var gone by remember { mutableFloatStateOf(0f) }
    val skipped = remember { booleanArrayOf(false) }
    LaunchedEffect(Unit) {
        // Off the main thread; a device that can't have it ready in time goes straight to the app.
        film = withTimeoutOrNull(PREPARE_TIMEOUT_MS) {
            withContext(Dispatchers.Default) {
                runCatching {
                    val picture = BitmapFactory.decodeResource(context.resources, mark)
                    val pixels = IntArray(picture.width * picture.height)
                    picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
                    DotFilm(pixels, picture.width).also { picture.recycle() }
                }.getOrNull()
            }
        }
        if (film != null) {
            if (still) t = DotFilm.SETTLED
            var shown = 0f
            var last = withFrameNanos { it }
            while (gone < 1f) {
                val now = withFrameNanos { it }
                // At most two frames' worth at a time: a hitch while the app starts underneath skips nothing.
                val step = ((now - last) / 1e9f).coerceAtMost(MAX_STEP_S)
                last = now
                shown += step
                if (!still) t += step
                if (skipped[0] || shown >= if (still) STILL_S else DotFilm.SETTLED) {
                    gone = (gone + step / LEAVE_S).coerceAtMost(1f)
                    reveal(FastOutSlowInEasing.transform(gone))
                }
            }
        }
        reveal(1f)
        finish()
    }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(
        Modifier
            .fillMaxSize()
            // Alpha applied to what is drawn, not to a copy of the whole screen per frame.
            .graphicsLayer {
                alpha = 1f - FastOutSlowInEasing.transform(gone)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .pointerInput(Unit) { detectTapGestures { skipped[0] = true } }
            .drawWithCache {
                val lit = if (pureBlack) null else velvet(size.width, size.height)
                onDrawBehind {
                    // Out of the system splash's black.
                    drawRect(Color.Black)
                    val on = if (film == null) 0f else DotFilm.smooth(0f, 0.45f, t)
                    if (lit != null && on > 0f) drawRect(lit, alpha = on)
                }
            },
    ) {
        val playing = film ?: return@Canvas
        playing.fit(size.width, size.height)
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            playing.each(t, gone) { x, y, radius, color ->
                paint.color = color
                canvas.drawCircle(center.x + x, center.y + y, radius, paint)
            }
        }
    }
}

/** Crimson lit a little from behind the mark, falling away to the corners. */
private fun velvet(w: Float, h: Float): Brush {
    val stops = Array(STOPS + 1) {
        val d = it / STOPS.toFloat()
        val color = if (d < 0.55f) {
            DotGrid.between(DotFilm.GLOW, DotFilm.GROUND, DotFilm.smooth(0f, 0.55f, d))
        } else {
            DotGrid.between(DotFilm.GROUND, DotFilm.EDGE, DotFilm.smooth(0.55f, 1f, d))
        }
        d to Color(DotGrid.argb(1f, color))
    }
    return Brush.radialGradient(*stops, center = Offset(w / 2f, h / 2f), radius = hypot(w, h) / 2f)
}

private const val STOPS = 16

/** The most the film moves on in one frame: two frames at 60 Hz. */
private const val MAX_STEP_S = 0.034f

/** How long the dots take to close up while the app dissolves in. */
private const val LEAVE_S = 0.48f

/** How long the finished picture is up with animations off. */
private const val STILL_S = 0.9f
private const val PREPARE_TIMEOUT_MS = 1_500L
