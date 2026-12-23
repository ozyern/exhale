/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.data.LocalSettings
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface

/**
 * The Fruitcake ground, as on the Android app: a red Christmas sweater knit with snowflakes under a
 * camera flash, frost creeping in from its edges, icing dripping over its head with pecans set in it,
 * and the glazed ring of the cake at the foot, crowned with holly. Fairy lights out of focus drift over
 * it and a little snow falls.
 *
 * On pure black the ground is exactly #000000 and the picture keeps to the head of the window. The lights
 * are worked out ahead as small pictures and faded from one to the next, the way Doomsday's haze is, and
 * they rest with Doomsday's on the same clock.
 */
@Composable
fun FruitcakeBackdrop(pureBlack: Boolean, modifier: Modifier = Modifier, paused: Boolean = false, dim: Float = 1f) {
    val still = LocalSettings.current.reducedMotion || Graphics.lite
    val time = driftClock(running = !paused && !still)
    var painting by remember { mutableStateOf(FruitcakePicture.loaded) }
    LaunchedEffect(Unit) { if (painting == null) painting = withContext(Dispatchers.IO) { FruitcakePicture.load() } }
    val flakes = remember { List(Flakes) { Flake(Random(it * 4241 + 7)) } }

    Box(
        modifier.drawWithCache {
            // Leaning to cranberry rather than grey, so the red stays warm under the content.
            val night = Color(0xFF0C0305)
            val shade = if (pureBlack) {
                Brush.verticalGradient(0f to night.copy(alpha = 0.40f), 0.16f to night.copy(alpha = 0.76f), 0.32f to Color.Black)
            } else {
                Brush.verticalGradient(
                    0f to night.copy(alpha = 0.30f * dim),
                    0.16f to night.copy(alpha = 0.68f * dim),
                    0.72f to night.copy(alpha = 0.64f * dim),
                    1f to night.copy(alpha = 0.30f * dim),
                )
            }
            val picture = painting
            onDrawBehind {
                drawRect(if (pureBlack) Color.Black else Fruitcake.Canvas)
                if (picture != null) {
                    // Filled from the foot up: a shorter window loses some of the icing, never the cake.
                    val scale = maxOf(size.width / picture.width, size.height / picture.height)
                    val shown = IntSize((picture.width * scale).roundToInt(), (picture.height * scale).roundToInt())
                    val at = IntOffset(((size.width - shown.width) / 2f).roundToInt(), (size.height - shown.height).roundToInt())
                    drawImage(picture, dstOffset = at, dstSize = shown)
                    drawRect(shade)
                }
            }
        },
    ) {
        if (still) return@Box
        var ahead by remember { mutableStateOf(emptyList<Lights>()) }
        var room by remember { mutableStateOf(IntSize.Zero) }
        LaunchedEffect(pureBlack, dim) {
            var drawnFor = IntSize.Zero
            snapshotFlow { room to time.floatValue }.conflate().collect { (size, now) ->
                if (size.width == 0 || size.height == 0) return@collect
                val held = ahead
                val next = if (size != drawnFor || held.isEmpty() || now < held.first().at || now > held.last().at) {
                    withContext(Dispatchers.Default) { List(3) { lights(size, now + it * LightsStep, pureBlack, dim) } }
                } else if (held.last().at - now < LightsStep) {
                    held.dropWhile { it.at + LightsStep <= now } + withContext(Dispatchers.Default) { lights(size, held.last().at + LightsStep, pureBlack, dim) }
                } else {
                    return@collect
                }
                drawnFor = size
                ahead = next
                // Whatever is already drawn holds on to its own copy.
                held.forEach { if (it !in next) it.picture.close() }
            }
        }
        val paint = remember { Paint() }
        Canvas(Modifier.fillMaxSize().onSizeChanged { room = it }) {
            val t = time.floatValue
            val from = ahead.lastOrNull { it.at <= t } ?: ahead.firstOrNull()
            if (from != null) {
                val to = ahead.firstOrNull { it.at > t } ?: from
                val mix = if (to === from) 0f else ((t - from.at) / (to.at - from.at)).coerceIn(0f, 1f)
                drawIntoCanvas { canvas ->
                    fun draw(lights: Lights, share: Float) {
                        if (share <= 0f) return
                        paint.setAlphaf(share)
                        val picture = lights.picture
                        canvas.nativeCanvas.drawImageRect(
                            picture,
                            Rect.makeWH(picture.width.toFloat(), picture.height.toFloat()),
                            Rect.makeWH(size.width, size.height),
                            SamplingMode.LINEAR,
                            paint,
                            false,
                        )
                    }
                    draw(from, 1f - mix)
                    draw(to, mix)
                }
            }
            flakes.forEach { flake ->
                // 0 at the top, 1 at the foot; each flake fades in high and melts away as it falls.
                val fall = (flake.start + t * flake.speed) % 1f
                val y = -0.04f + fall * flake.reach
                if (pureBlack && y > 0.30f) return@forEach
                val x = flake.x + 0.015f * sin(t * flake.sway + flake.phase)
                val glow = flake.alpha * sin(fall * PI.toFloat())
                val center = Offset(x * size.width, y * size.height)
                val radius = flake.size * density
                drawCircle(flake.color.copy(alpha = glow * 0.20f), radius * 2.4f, center)
                drawCircle(flake.color.copy(alpha = glow), radius, center)
            }
        }
    }
}

/** The lights at one moment of the drift. */
private class Lights(val picture: Image, val at: Float)

private val lightsEffect by lazy { RuntimeEffect.makeForShader(LightsShader) }

/** Drawn at 1/[LightsScale] of [room] and stretched over it: lights out of focus hold no detail to lose. */
private fun lights(room: IntSize, at: Float, pureBlack: Boolean, dim: Float): Lights {
    val width = (room.width / LightsScale).coerceAtLeast(1)
    val height = (room.height / LightsScale).coerceAtLeast(1)
    val surface = Surface.makeRasterN32Premul(width, height)
    val shader = RuntimeShaderBuilder(lightsEffect).apply {
        uniform("size", width.toFloat(), height.toFloat())
        uniform("time", at)
        uniform("headOnly", if (pureBlack) 1f else 0f)
        uniform("dim", dim)
    }.makeShader()
    val paint = Paint().apply { this.shader = shader }
    surface.canvas.drawPaint(paint)
    val picture = surface.makeImageSnapshot()
    paint.close()
    shader.close()
    surface.close()
    return Lights(picture, at)
}

private object FruitcakePicture {
    @Volatile var loaded: ImageBitmap? = null
        private set

    fun load(): ImageBitmap = loaded ?: synchronized(this) {
        loaded ?: javaClass.getResourceAsStream("/fruitcake_hall.webp")!!.use {
            Image.makeFromEncoded(it.readAllBytes()).toComposeImageBitmap()
        }.also { loaded = it }
    }
}

private class Flake(random: Random) {
    val x = random.nextFloat()
    val start = random.nextFloat()
    /** How much of the window it falls through before it melts. */
    val reach = 0.45f + random.nextFloat() * 0.6f
    val size = 0.6f + random.nextFloat() * 0.9f
    val speed = 0.010f + random.nextFloat() * 0.014f
    val sway = 0.20f + random.nextFloat() * 0.35f
    val phase = random.nextFloat() * 2f * PI.toFloat()
    val alpha = 0.25f + random.nextFloat() * 0.35f
    val color = if (random.nextFloat() < 0.75f) Fruitcake.Flash else Fruitcake.Frost
}

private const val Flakes = 26
private const val LightsScale = 4

/** Seconds of drift between one picture of the lights and the next. */
private const val LightsStep = 0.16f

/**
 * Light only, laid over the painting: each fairy light a disc whose edge sharpens with nearness, with the
 * faint bright ring a real lens leaves on out-of-focus highlights, and a slow breath of its own. They keep
 * to the sides, where the painting hangs its lamps, so the knit in the middle stays clear.
 */
private const val LightsShader = """
uniform float2 size;
uniform float time;
uniform float headOnly;
uniform float dim;

float hash(float n) { return fract(sin(n * 91.3458) * 47453.5453); }

half4 main(float2 at) {
    float2 uv = at / size;
    float aspect = size.y / size.x;
    float2 p = float2(uv.x, uv.y * aspect);
    float t = time;
    float3 light = float3(0.0);

    for (int i = 0; i < 18; i++) {
        float fi = float(i);
        float h1 = hash(fi * 1.37 + 0.1);
        float h2 = hash(fi * 2.71 + 3.3);
        float depth = hash(fi * 5.13 + 7.7);
        float tint = hash(fi * 9.10 + 1.9);
        float side = h1 < 0.5 ? h1 * 0.5 : 1.0 - (1.0 - h1) * 0.5;
        float2 c = float2(
            side + 0.03 * sin(t * (0.045 + 0.035 * tint) + fi),
            (0.06 + h2 * 0.82) * aspect + 0.025 * cos(t * (0.04 + 0.03 * h1) + fi * 1.7)
        );
        float r = mix(0.030, 0.085, depth);
        float d = length(p - c);
        float soft = mix(0.92, 0.22, depth);
        float disc = 1.0 - smoothstep(r * (1.0 - soft), r, d);
        float ring = smoothstep(r * 0.72, r * 0.95, d) * (1.0 - smoothstep(r * 0.95, r * 1.02, d)) * depth;
        float breath = 0.65 + 0.35 * sin(t * (0.14 + 0.10 * tint) + fi * 2.1);
        float3 hue = tint < 0.14 ? float3(0.294, 0.651, 0.439)
            : tint < 0.42 ? float3(0.910, 0.329, 0.392)
            : mix(float3(0.839, 0.549, 0.271), float3(0.969, 0.875, 0.761), h2);
        light += hue * (disc + ring * 0.55) * mix(0.05, 0.14, depth) * breath;
    }

    float crown = 1.0 - smoothstep(0.02, 0.30, uv.y);
    light *= mix(1.0 - 0.35 * dim, crown * 1.4, headOnly);
    float a = clamp(max(light.r, max(light.g, light.b)), 0.0, 1.0);
    return half4(half3(light), half(a));
}
"""
