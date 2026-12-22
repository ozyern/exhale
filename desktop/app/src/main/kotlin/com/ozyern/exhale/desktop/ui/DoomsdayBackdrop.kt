/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.data.LocalSettings
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface

/**
 * The Doomsday ground: a candlelit hall hung with gold and a cloaked figure before it, haze turning over
 * in the light and a little gold dust rising. On pure black the ground is exactly #000000 and the
 * picture keeps to the head of the window, dying out above the content.
 *
 * It drifts for a while after it appears or the window comes forward, then rests, and it stops while the
 * window is behind another, while the interface itself is moving, and when [paused].
 */
@Composable
fun DoomsdayBackdrop(pureBlack: Boolean, modifier: Modifier = Modifier, paused: Boolean = false, dim: Float = 1f) {
    val still = LocalSettings.current.reducedMotion || Graphics.lite
    val time = driftClock(running = !paused && !still)
    var hall by remember { mutableStateOf(HallPicture.loaded) }
    LaunchedEffect(Unit) { if (hall == null) hall = withContext(Dispatchers.IO) { HallPicture.load() } }
    val embers = remember { List(Embers) { Ember(Random(it * 7919 + 13)) } }

    Box(
        modifier.drawWithCache {
            val shade = if (pureBlack) {
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.52f), 0.18f to Color.Black.copy(alpha = 0.78f), 0.34f to Color.Black)
            } else {
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.42f * dim),
                    0.16f to Color.Black.copy(alpha = 0.64f * dim),
                    0.72f to Color.Black.copy(alpha = 0.60f * dim),
                    1f to Color.Black.copy(alpha = 0.30f * dim),
                )
            }
            val picture = hall
            onDrawBehind {
                drawRect(if (pureBlack) Color.Black else Doomsday.Canvas)
                if (picture != null) {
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
        // Worked out a few times a second as small pictures, and faded from one to the next: as a shader it ran
        // again for the page, and for every pane of glass that looks through to it, on every frame.
        var ahead by remember { mutableStateOf(emptyList<Haze>()) }
        var room by remember { mutableStateOf(IntSize.Zero) }
        LaunchedEffect(pureBlack) {
            var drawnFor = IntSize.Zero
            snapshotFlow { room to time.floatValue }.conflate().collect { (room, now) ->
                if (room.width == 0 || room.height == 0) return@collect
                val held = ahead
                val next = if (room != drawnFor || held.isEmpty() || now < held.first().at || now > held.last().at) {
                    withContext(Dispatchers.Default) { List(3) { haze(room, now + it * HazeStep, pureBlack) } }
                } else if (held.last().at - now < HazeStep) {
                    held.dropWhile { it.at + HazeStep <= now } + withContext(Dispatchers.Default) { haze(room, held.last().at + HazeStep, pureBlack) }
                } else {
                    return@collect
                }
                drawnFor = room
                ahead = next
                // Whatever is already drawn holds on to its own copy.
                held.forEach { if (it !in next) it.picture.close() }
            }
        }
        val paint = remember { Paint() }
        Canvas(Modifier.fillMaxSize().onSizeChanged { room = it }) {
            val t = time.floatValue
            val from = ahead.lastOrNull { it.at <= t } ?: ahead.firstOrNull() ?: return@Canvas
            val to = ahead.firstOrNull { it.at > t } ?: from
            val mix = if (to === from) 0f else ((t - from.at) / (to.at - from.at)).coerceIn(0f, 1f)
            drawIntoCanvas { canvas ->
                fun draw(haze: Haze, share: Float) {
                    if (share <= 0f) return
                    paint.setAlphaf(share)
                    val picture = haze.picture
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
            embers.forEach { ember ->
                val climb = (ember.start + t * ember.speed) % 1f
                val y = 1.04f - climb * ember.reach
                if (pureBlack && y > 0.30f) return@forEach
                val x = ember.x + 0.012f * sin(t * ember.sway + ember.phase)
                val flicker = 0.75f + 0.25f * sin(t * ember.sway * 2.3f + ember.phase)
                val glow = ember.alpha * sin(climb * PI.toFloat()) * flicker
                val center = Offset(x * size.width, y * size.height)
                val radius = ember.size * density
                drawCircle(ember.color.copy(alpha = glow * 0.18f), radius * 2.6f, center)
                drawCircle(ember.color.copy(alpha = glow), radius, center)
            }
        }
    }
}

/** The haze at one moment of the drift. */
private class Haze(val picture: Image, val at: Float)

private val smoke by lazy { RuntimeEffect.makeForShader(Smoke) }

/** Drawn at 1/[SmokeScale] of [room] and stretched over it: haze holds no detail to lose. */
private fun haze(room: IntSize, at: Float, headOnly: Boolean): Haze {
    val width = (room.width / SmokeScale).coerceAtLeast(1)
    val height = (room.height / SmokeScale).coerceAtLeast(1)
    val surface = Surface.makeRasterN32Premul(width, height)
    val shader = RuntimeShaderBuilder(smoke).apply {
        uniform("size", width.toFloat(), height.toFloat())
        uniform("time", at)
        uniform("headOnly", if (headOnly) 1f else 0f)
    }.makeShader()
    val paint = Paint().apply { this.shader = shader }
    surface.canvas.drawPaint(paint)
    val picture = surface.makeImageSnapshot()
    paint.close()
    shader.close()
    surface.close()
    return Haze(picture, at)
}

private object HallPicture {
    @Volatile var loaded: ImageBitmap? = null
        private set

    fun load(): ImageBitmap = loaded ?: synchronized(this) {
        loaded ?: javaClass.getResourceAsStream("/doomsday_hall.webp")!!.use {
            org.jetbrains.skia.Image.makeFromEncoded(it.readAllBytes()).toComposeImageBitmap()
        }.also { loaded = it }
    }
}

/** Seconds of drift so far, shared by every scene so one giving way to another never jumps. */
private val DriftTime = mutableFloatStateOf(0f)

@Composable
internal fun driftClock(running: Boolean): FloatState {
    val focused by rememberUpdatedState(LocalWindowInfo.current.isWindowFocused)
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        while (true) {
            snapshotFlow { focused }.first { it }
            var drifted = 0f
            var pace = 0f
            var last = System.nanoTime()
            while (focused && (drifted < DriftSeconds || pace > 0f)) {
                delay(BackgroundTickMs)
                val now = System.nanoTime()
                val step = ((now - last) / 1e9f).coerceAtMost(0.08f)
                last = now
                val resting = drifted >= DriftSeconds || UiMotion.busy
                pace = (pace + step / EaseSeconds * if (resting) -1f else 1f).coerceIn(0f, 1f)
                if (pace > 0f) DriftTime.floatValue += step * pace
                drifted += step
            }
            // Rested: wait for the window to be left and come back to.
            snapshotFlow { focused }.first { !it }
        }
    }
    return DriftTime
}

private class Ember(random: Random) {
    val x = random.nextFloat()
    val start = random.nextFloat()
    val reach = 0.35f + random.nextFloat() * 0.6f
    val size = 0.6f + random.nextFloat() * 0.9f
    val speed = 0.012f + random.nextFloat() * 0.018f
    val sway = 0.25f + random.nextFloat() * 0.4f
    val phase = random.nextFloat() * 2f * PI.toFloat()
    val alpha = 0.22f + random.nextFloat() * 0.34f
    val color = if (random.nextFloat() < 0.8f) Color(0xFFE9BE6B) else Doomsday.Emerald
}

private const val Embers = 26
private const val SmokeScale = 12

/** Seconds of drift between one picture of the haze and the next. */
private const val HazeStep = 0.16f
private const val DriftSeconds = 20f
private const val EaseSeconds = 1.4f

/** Two folds of noise, the second bent by the first, so the smoke curls instead of sliding past. */
private const val Smoke = """
uniform float2 size;
uniform float time;
uniform float headOnly;

// Whole numbers throughout, so a lattice corner comes out the same from every cell that shares it.
float permute(float x) { return mod((x * 34.0 + 1.0) * x, 289.0); }
float hash(float2 p) {
    p = mod(p, 289.0);
    return permute(permute(p.x) + p.y) / 289.0;
}
float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1, 0)), f.x),
               mix(hash(i + float2(0, 1)), hash(i + float2(1, 1)), f.x), f.y);
}
float fold(float2 p) {
    return 0.55 * noise(p) + 0.30 * noise(p * 2.1 + 7.3) + 0.15 * noise(p * 4.3 + 2.9);
}
half4 main(float2 at) {
    float2 uv = at / size;
    float2 p = float2(uv.x * size.x / size.y, uv.y) * 1.9;
    float t = time * 0.045;
    float2 bend = float2(fold(p + float2(t, -t * 0.6)), fold(p + float2(5.2 - t * 0.7, 1.3 + t)));
    float n = fold(p + 2.4 * bend + float2(-t * 0.5, t * 1.1));
    float body = smoothstep(0.30, 0.78, n);
    float core = smoothstep(0.58, 0.86, n);
    float shaft = exp(-pow((uv.x - 0.5) / (0.16 + 0.34 * uv.y), 2.0)) * (1.0 - smoothstep(0.0, 0.62, uv.y));
    float open = 0.14 + 0.90 * shaft;
    float crown = 1.0 - smoothstep(0.03, 0.29, uv.y);
    float lit = mix(open, crown, headOnly);
    float3 tone = mix(float3(0.165, 0.090, 0.030), float3(0.690, 0.450, 0.170), body);
    tone = mix(tone, float3(1.000, 0.840, 0.540), core * 0.45);
    float a = (0.04 + 0.20 * body + 0.10 * core) * lit * mix(1.0, 0.85, headOnly);
    return half4(half3(tone * a), half(a));
}
"""
