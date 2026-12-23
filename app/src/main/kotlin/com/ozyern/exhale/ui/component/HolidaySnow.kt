/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Snow over the Fruitcake ground and behind all that is on it. */
@Composable
internal fun SnowLayer(festive: Boolean, time: FloatState, modifier: Modifier = Modifier) {
    // A flake holds no detail: drawn small and stretched, the glass above replays one little picture of them all.
    Canvas(modifier.fillMaxSize().stretchedFrom(SNOW_SCALE)) {
        SnowField.shared.run {
            fit(size, density / SNOW_SCALE, festive)
            advanceTo(time.floatValue)
            drawIntoCanvas { draw(it.nativeCanvas) }
        }
    }
}

/**
 * The flakes: three depths of them, a wind, and the pull of a finger drawn across the page, which moves the near
 * ones further than the far. Every page shows the same sky, so one giving way to another never makes it jump.
 */
internal class SnowField {
    private class Flake(random: Random, val depth: Int) {
        var x = random.nextFloat()
        var y = random.nextFloat()
        var pushX = 0f
        var pushY = 0f
        val pace = 0.75f + random.nextFloat() * 0.5f
        val sway = 0.35f + random.nextFloat() * 0.7f
        val phase = random.nextFloat() * 2f * PI.toFloat()
        val size = random.nextFloat()
        val alpha = 0.72f + random.nextFloat() * 0.28f
        val sprite = when {
            depth == 2 -> SnowSprite.Near
            depth == 0 -> SnowSprite.Far
            random.nextFloat() < 0.28f -> SnowSprite.Ember
            else -> SnowSprite.Mid
        }
    }

    private var flakes = emptyList<Flake>()
    private var room = Size.Zero
    private var unit = 1f
    private var time = 0f
    private var wasX = 0f
    private var wasY = 0f
    private var held = false
    private var handX = 0f
    private var handY = 0f
    private val random = Random(20)
    private val ink = Paint(Paint.FILTER_BITMAP_FLAG)
    private val into = RectF()

    fun fit(size: Size, density: Float, festive: Boolean) {
        room = size
        unit = density
        // As thick on a phone as on a tablet.
        val area = size.width * size.height / (density * density) / (412f * 915f)
        val wanted = ((if (festive) 40 else 20) * area).toInt().coerceIn(12, 110)
        if (flakes.size == wanted) return
        val each = Random(4241)
        // Farthest first, so the near ones pass in front of them.
        flakes = List(wanted) { i -> Flake(each, depth = if (i % 13 == 0) 2 else if (i % 13 % 3 == 1) 1 else 0) }.sortedBy { it.depth }
    }

    fun advanceTo(now: Float) {
        val dt = (now - time).coerceAtMost(0.08f)
        time = now
        if (dt <= 0f || room.width <= 0f) return
        val wind = (sin(time * 0.23f) * 7f + sin(time * 0.071f + 1.3f) * 5f) * unit
        val at = GroundTouch.position
        val most = 900f * unit
        val x = (at?.x ?: 0f) / SNOW_SCALE
        val y = (at?.y ?: 0f) / SNOW_SCALE
        val speedX = if (at != null && held) ((x - wasX) / dt).coerceIn(-most, most) else 0f
        val speedY = if (at != null && held) ((y - wasY) / dt).coerceIn(-most, most) else 0f
        held = at != null
        wasX = x
        wasY = y
        handX += (speedX - handX) * 0.35f
        handY += (speedY - handY) * 0.35f
        val gust = hypot(handX, handY)
        val reach = 120f * unit
        val settle = exp(-dt * 2.2f)
        for (flake in flakes) {
            val near = 0.55f + flake.depth * 0.45f
            if (gust > 20f * unit) {
                flake.pushX += handX * 0.10f * near * dt * 5f
                flake.pushY += handY * 0.16f * near * dt * 5f
                if (at != null) {
                    val dx = flake.x * room.width - x
                    val dy = flake.y * room.height - y
                    val far = hypot(dx, dy)
                    if (far < reach && far > 1f) {
                        val pull = (1f - far / reach).let { it * it } * near * dt * 5f
                        flake.pushX += dx / far * gust * 0.34f * pull
                        flake.pushY += dy / far * gust * 0.34f * pull
                    }
                }
            }
            flake.pushX *= settle
            flake.pushY *= settle
            val fall = (9f + flake.depth * 11f) * flake.pace * unit
            val drift = wind * near + sin(time * flake.sway + flake.phase) * (5f + flake.depth * 5f) * unit
            flake.x += (drift + flake.pushX) * dt / room.width
            flake.y += (fall + flake.pushY) * dt / room.height
            if (flake.y > 1.03f) {
                flake.y = -0.03f
                flake.x = random.nextFloat()
            } else if (flake.y < -0.06f) {
                flake.y = 1.02f
            }
            if (flake.x > 1.05f) flake.x = -0.05f else if (flake.x < -0.05f) flake.x = 1.05f
        }
    }

    fun draw(canvas: android.graphics.Canvas) {
        for (flake in flakes) {
            val radius = when (flake.depth) {
                0 -> 3.1f + flake.size * 2.2f
                1 -> 6f + flake.size * 4f
                else -> 10f + flake.size * 8f
            } * unit
            val glint = 0.88f + 0.12f * sin(time * (0.7f + flake.sway) + flake.phase * 2f)
            val depth = when (flake.depth) {
                0 -> 0.70f
                1 -> 0.86f
                else -> 0.28f
            }
            ink.alpha = (255f * depth * flake.alpha * glint).toInt()
            flake.sprite.stamp(canvas, flake.x * room.width, flake.y * room.height, radius, ink, into)
        }
    }

    companion object {
        val shared = SnowField()
    }
}

/** A flake's glow at each depth, painted once. */
internal enum class SnowSprite(side: Int, color: Int, vararg stops: Pair<Float, Float>) {
    Far(32, 0xFFFAF4, 0f to 1f, 0.34f to 0.95f, 0.46f to 0.20f, 0.72f to 0.05f, 1f to 0f),
    Mid(64, 0xFFFAF4, 0f to 1f, 0.19f to 0.96f, 0.26f to 0.30f, 0.54f to 0.10f, 1f to 0f),
    Ember(64, 0xFFE2B0, 0f to 1f, 0.19f to 0.94f, 0.26f to 0.32f, 0.54f to 0.12f, 1f to 0f),
    Near(96, 0xFFFAF4, 0f to 0.62f, 0.34f to 0.56f, 0.58f to 0.34f, 0.80f to 0.09f, 1f to 0f);

    private val picture: Bitmap by lazy {
        val half = side / 2f
        val colors = IntArray(stops.size) { DotGrid.argb(stops[it].second, color) }
        val places = FloatArray(stops.size) { stops[it].first }
        Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            paint.shader = RadialGradient(half, half, half, colors, places, Shader.TileMode.CLAMP)
            android.graphics.Canvas(it).drawCircle(half, half, half, paint)
        }
    }

    /** [radius] is out to where the glow ends; [paint] lends its alpha and [into] is only borrowed. */
    fun stamp(canvas: android.graphics.Canvas, x: Float, y: Float, radius: Float, paint: Paint, into: RectF) {
        into.set(x - radius, y - radius, x + radius, y + radius)
        canvas.drawBitmap(picture, null, into, paint)
    }
}

private const val SNOW_SCALE = 3
