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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.data.LocalSettings
import kotlin.math.PI
import kotlin.math.pow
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
 * The Fruitcake ground: a room lit by a camera flash at a holiday party, as on the Android app. Velvet
 * cranberry in the corners, the flash's warm bloom near the top, fairy lights out of focus at three
 * depths, film grain over all of it and a few specks of sugar catching the light.
 *
 * The room never moves, so it is drawn once for the window's size, grain and all. Only the lights drift,
 * and they are worked out ahead as small pictures and faded from one to the next, the way Doomsday's
 * haze is: the graphics chip only ever draws two images. They rest with Doomsday's on the same clock.
 */
@Composable
fun FruitcakeBackdrop(
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    dim: Float = 1f,
    /** More light than a page can bear under its text, for where the room is shown off. */
    lift: Float = 1f,
) {
    val still = LocalSettings.current.reducedMotion || Graphics.lite
    val time = driftClock(running = !paused && !still)
    val glints = remember { List(Glints) { Glint(Random(it * 4241 + 7)) } }
    var room by remember { mutableStateOf(IntSize.Zero) }
    var wall by remember { mutableStateOf<Image?>(null) }
    var ahead by remember { mutableStateOf(emptyList<Lights>()) }

    LaunchedEffect(pureBlack, dim) {
        snapshotFlow { room }.collect { size ->
            if (size.width == 0 || size.height == 0) return@collect
            val made = withContext(Dispatchers.Default) { wall(size, pureBlack, dim) }
            wall?.close()
            wall = made
        }
    }
    LaunchedEffect(pureBlack, dim, lift) {
        var drawnFor = IntSize.Zero
        snapshotFlow { room to time.floatValue }.conflate().collect { (size, now) ->
            if (size.width == 0 || size.height == 0) return@collect
            val held = ahead
            val next = if (size != drawnFor || held.isEmpty() || now < held.first().at || now > held.last().at) {
                withContext(Dispatchers.Default) { List(3) { lights(size, now + it * LightsStep, pureBlack, dim, lift) } }
            } else if (held.last().at - now < LightsStep) {
                held.dropWhile { it.at + LightsStep <= now } + withContext(Dispatchers.Default) { lights(size, held.last().at + LightsStep, pureBlack, dim, lift) }
            } else {
                return@collect
            }
            drawnFor = size
            ahead = next
            held.forEach { if (it !in next) it.picture.close() }
        }
    }

    val paint = remember { Paint() }
    Box(modifier.onSizeChanged { room = it }) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time.floatValue
            drawIntoCanvas { canvas ->
                fun draw(image: Image, alpha: Float) {
                    if (alpha <= 0f) return
                    paint.setAlphaf(alpha)
                    canvas.nativeCanvas.drawImageRect(
                        image,
                        Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
                        Rect.makeWH(size.width, size.height),
                        SamplingMode.LINEAR,
                        paint,
                        false,
                    )
                }
                if (pureBlack) drawRect(Color.Black) else wall?.let { draw(it, 1f) } ?: drawRect(Fruitcake.Canvas)
                val from = ahead.lastOrNull { it.at <= t } ?: ahead.firstOrNull()
                if (from != null) {
                    val to = ahead.firstOrNull { it.at > t } ?: from
                    val mix = if (to === from) 0f else ((t - from.at) / (to.at - from.at)).coerceIn(0f, 1f)
                    draw(from.picture, 1f - mix)
                    draw(to.picture, mix)
                }
            }
            val reach = if (pureBlack) 0.24f else 0.9f
            glints.forEach { glint ->
                if (glint.y > reach) return@forEach
                val catchLight = sin(t * glint.speed + glint.phase).coerceAtLeast(0f).pow(10)
                if (catchLight < 0.02f) return@forEach
                val center = Offset(glint.x * size.width, glint.y * size.height)
                val alpha = catchLight * glint.alpha * (1f - 0.45f * dim) * (1f - glint.y / reach).coerceIn(0.25f, 1f)
                drawCircle(glint.color.copy(alpha = alpha * 0.22f), 2.6f * density, center)
                drawCircle(glint.color.copy(alpha = alpha), 0.75f * density, center)
            }
        }
    }
}

/** The lights at one moment of the drift. */
private class Lights(val picture: Image, val at: Float)

private val wallEffect by lazy { RuntimeEffect.makeForShader(Wall) }
private val lightsEffect by lazy { RuntimeEffect.makeForShader(LightsShader) }

private fun wall(room: IntSize, pureBlack: Boolean, dim: Float): Image =
    render(wallEffect, room.width, room.height) {
        uniform("size", room.width.toFloat(), room.height.toFloat())
        uniform("headOnly", if (pureBlack) 1f else 0f)
        uniform("dim", dim)
    }

/** Drawn at 1/[LightsScale] of [room] and stretched over it: lights out of focus hold no detail to lose. */
private fun lights(room: IntSize, at: Float, pureBlack: Boolean, dim: Float, lift: Float): Lights {
    val width = (room.width / LightsScale).coerceAtLeast(1)
    val height = (room.height / LightsScale).coerceAtLeast(1)
    val picture = render(lightsEffect, width, height) {
        uniform("size", width.toFloat(), height.toFloat())
        uniform("time", at)
        uniform("headOnly", if (pureBlack) 1f else 0f)
        uniform("dim", dim)
        uniform("lift", lift)
    }
    return Lights(picture, at)
}

private fun render(effect: RuntimeEffect, width: Int, height: Int, uniforms: RuntimeShaderBuilder.() -> Unit): Image {
    val surface = Surface.makeRasterN32Premul(width, height)
    val shader = RuntimeShaderBuilder(effect).apply(uniforms).makeShader()
    val paint = Paint().apply { this.shader = shader }
    surface.canvas.drawPaint(paint)
    val picture = surface.makeImageSnapshot()
    paint.close()
    shader.close()
    surface.close()
    return picture
}

private class Glint(random: Random) {
    val x = random.nextFloat()
    val y = random.nextFloat() * 0.9f
    val speed = 0.35f + random.nextFloat() * 0.5f
    val phase = random.nextFloat() * 2f * PI.toFloat()
    val alpha = 0.35f + random.nextFloat() * 0.45f
    val color = if (random.nextFloat() < 0.7f) Fruitcake.Flash else Fruitcake.Frost
}

private const val Glints = 22
private const val LightsScale = 4

/** Seconds of drift between one picture of the lights and the next. */
private const val LightsStep = 0.16f

/** Velvet and the room's own dark, with grain fine enough to read as film and to keep the gradients from banding. */
private const val Wall = """
uniform float2 size;
uniform float headOnly;
uniform float dim;

float grain(float2 p) {
    float a = fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453);
    float b = fract(sin(dot(p, float2(39.3468, 11.135))) * 24634.6345);
    return a + b - 1.0;
}

half4 main(float2 at) {
    float2 uv = at / size;
    float3 raised = float3(0.122, 0.047, 0.059);
    float3 base = float3(0.078, 0.031, 0.039);
    float3 foot = float3(0.040, 0.016, 0.020);
    float3 col = mix(raised, base, smoothstep(0.0, 0.45, uv.y));
    col = mix(col, foot, smoothstep(0.55, 1.0, uv.y));
    float edge = smoothstep(0.30, 1.05, length((uv - float2(0.5, 0.40)) * float2(1.15, 0.85)));
    col = mix(col, float3(0.070, 0.012, 0.022), edge * 0.75);
    col *= 1.0 - 0.10 * dim;
    col += grain(at) * (2.2 / 255.0);
    return half4(half3(max(col, float3(0.0)) * (1.0 - headOnly)), 1.0);
}
"""

/**
 * The flash, and the lights: each a disc whose edge sharpens with nearness, with the faint bright ring a
 * real lens leaves on out-of-focus highlights, and a slow breath of its own.
 */
private const val LightsShader = """
uniform float2 size;
uniform float time;
uniform float headOnly;
uniform float dim;
uniform float lift;

float hash(float n) { return fract(sin(n * 91.3458) * 47453.5453); }

half4 main(float2 at) {
    float2 uv = at / size;
    float aspect = size.y / size.x;
    float2 p = float2(uv.x, uv.y * aspect);
    float t = time;

    float2 flashAt = float2(0.66 + 0.04 * sin(t * 0.07), (0.10 + 0.02 * sin(t * 0.05 + 1.3)) * aspect);
    float fd = length(p - flashAt);
    float3 light = float3(0.969, 0.875, 0.761) * exp(-fd * fd * 9.0) * 0.17;
    light += float3(0.839, 0.549, 0.271) * exp(-fd * fd * 2.2) * 0.075;

    for (int i = 0; i < 18; i++) {
        float fi = float(i);
        float h1 = hash(fi * 1.37 + 0.1);
        float h2 = hash(fi * 2.71 + 3.3);
        float depth = hash(fi * 5.13 + 7.7);
        float tint = hash(fi * 9.10 + 1.9);
        float2 c = float2(
            h1 + 0.035 * sin(t * (0.045 + 0.035 * tint) + fi),
            (0.03 + h2 * 0.66) * aspect + 0.025 * cos(t * (0.04 + 0.03 * h1) + fi * 1.7)
        );
        float r = mix(0.035, 0.10, depth);
        float d = length(p - c);
        float soft = mix(0.92, 0.22, depth);
        float disc = 1.0 - smoothstep(r * (1.0 - soft), r, d);
        float ring = smoothstep(r * 0.72, r * 0.95, d) * (1.0 - smoothstep(r * 0.95, r * 1.02, d)) * depth;
        float breath = 0.72 + 0.28 * sin(t * (0.14 + 0.10 * tint) + fi * 2.1);
        float3 hue = tint < 0.12 ? float3(0.294, 0.651, 0.439)
            : tint < 0.40 ? float3(0.910, 0.329, 0.392)
            : mix(float3(0.839, 0.549, 0.271), float3(0.969, 0.875, 0.761), h2);
        float lower = 1.0 - 0.75 * smoothstep(0.50, 0.95, uv.y);
        light += hue * (disc + ring * 0.55) * mix(0.065, 0.17, depth) * breath * lower;
    }

    float crown = 1.0 - smoothstep(0.02, 0.30, uv.y);
    light *= mix((1.0 - 0.30 * dim) * lift, crown * 1.7, headOnly);
    float a = clamp(max(light.r, max(light.g, light.b)), 0.0, 1.0);
    return half4(half3(light), half(a));
}
"""
