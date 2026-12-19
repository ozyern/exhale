/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import androidx.compose.foundation.Canvas
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.theme.LocalDoomsday
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import com.ozyern.exhale.R
import kotlin.math.roundToInt
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.ozyern.exhale.constants.DoomsdayEmbersKey
import com.ozyern.exhale.constants.ReduceDynamicBlurKey
import com.ozyern.exhale.ui.theme.Doomsday
import com.ozyern.exhale.utils.rememberPreference
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * The Doomsday ground: a candlelit tapestry with a cloaked figure before it, haze turning over in
 * the light and a little gold dust rising. On pure black the ground is exactly #000000 and the
 * picture keeps to the head of the page, dying out above the content.
 *
 * Everything moves on one clock shared by every page, so one page giving way to another never makes
 * the haze jump. It drifts for a while after the page appears or is touched, then comes to rest,
 * so a screen left open costs nothing. It also stops while the page is covered ([LocalPageCovered]),
 * while glass moves over it ([BackdropStillness]), and when [paused].
 */
@Composable
fun DoomsdayBackdrop(
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    /** How far the painting is held back: 1 behind lists, near 0 where it is the subject. */
    dim: Float = 1f,
) {
    val (embersOn) = rememberPreference(DoomsdayEmbersKey, true)
    val (reduceMotion) = rememberPreference(ReduceDynamicBlurKey, false)
    val embers = remember { List(EMBERS) { Ember(Random(it * 7919 + 13)) } }
    val time = driftClock(running = !reduceMotion && !paused)

    val hall = HallPicture.of(LocalContext.current.resources)

    Box(
        modifier.drawWithCache {
            // Filled from the foot up: a shorter page loses some of the light above, never the cloak.
            val scale = maxOf(size.width / hall.width, size.height / hall.height)
            val shown = IntSize((hall.width * scale).roundToInt(), (hall.height * scale).roundToInt())
            val at = IntOffset(((size.width - shown.width) / 2f).roundToInt(), (size.height - shown.height).roundToInt())
            val shade = if (pureBlack) {
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.52f), 0.16f to Color.Black.copy(alpha = 0.78f), 0.30f to Color.Black)
            } else {
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.42f * dim),
                    0.16f to Color.Black.copy(alpha = 0.66f * dim),
                    0.72f to Color.Black.copy(alpha = 0.62f * dim),
                    1f to Color.Black.copy(alpha = 0.22f * dim),
                )
            }
            onDrawBehind {
                drawImage(hall, dstOffset = at, dstSize = shown)
                drawRect(shade)
            }
        },
    ) {
        // Smoke holds no detail: drawn small and stretched, it costs a sliver of the pixels.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ShadedSmoke(pureBlack, time)
        } else {
            Canvas(Modifier.fillMaxSize().stretchedFrom(SMOKE_SCALE)) {
                mist(SmokeBody.copy(alpha = 0.16f), Offset(0.50f, 0.02f), 0.95f)
                if (!pureBlack) mist(SmokeBody.copy(alpha = 0.10f), Offset(0.95f, 0.58f), 0.8f)
            }
        }
        if (embersOn) {
            // A layer of its own: the glass above the page replays the page for each pane, and this way it
            // replays one small picture instead of every ember.
            Canvas(Modifier.fillMaxSize().stretchedFrom(EMBER_SCALE)) {
                val t = time.floatValue
                embers.forEach { ember ->
                    // 1 at the foot, 0 at the top; each ember fades in low and burns out as it rises.
                    val climb = (ember.start + t * ember.speed) % 1f
                    val y = 1.04f - climb * ember.reach
                    val x = ember.x + 0.02f * sin(t * ember.sway + ember.phase)
                    val life = sin(climb * PI.toFloat())
                    val flicker = 0.75f + 0.25f * sin(t * ember.sway * 2.3f + ember.phase)
                    val center = Offset(x * size.width, y * size.height)
                    val radius = ember.size * density / EMBER_SCALE
                    val glow = ember.alpha * life * flicker
                    drawCircle(ember.color.copy(alpha = glow * 0.18f), radius * 2.6f, center)
                    drawCircle(ember.color.copy(alpha = glow), radius, center)
                }
            }
        }
    }
}

/**
 * The Doomsday ground for a page painted in [pageColor], drawn only when that is the theme's own
 * background, plain or grouped: a page tinted by its artwork, or a colour the user picked, stays as it is.
 */
@Composable
fun DoomsdayGround(pageColor: Color, modifier: Modifier = Modifier) {
    if (!standsOnDoomsday(pageColor)) return
    DoomsdayBackdrop(pureBlack = pageColor == Color.Black, modifier = modifier.fillMaxSize())
}

@Composable
internal fun standsOnDoomsday(pageColor: Color): Boolean {
    // Read whatever the theme: the scheme is remembered, and the compiler puts no group around a read that
    // `&&` may skip, so switching theme moved every value the caller had remembered after this one.
    val plain = AppTheme.colorScheme.background
    val grouped = IosTheme.colors.systemGroupedBackground
    return LocalDoomsday.current && (pageColor == plain || pageColor == grouped)
}

private val SmokeBody = Color(0xFFB07A30)

private fun DrawScope.mist(color: Color, at: Offset, spread: Float) {
    val center = Offset(at.x * size.width, at.y * size.height)
    val radius = spread * size.width
    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun ShadedSmoke(pureBlack: Boolean, time: FloatState) {
    val shader = remember { RuntimeShader(SMOKE) }
    val brush = remember(shader) { ShaderBrush(shader) }
    Canvas(Modifier.fillMaxSize().stretchedFrom(SMOKE_SCALE)) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("time", time.floatValue)
        shader.setFloatUniform("headOnly", if (pureBlack) 1f else 0f)
        drawRect(brush)
    }
}

/** Two folds of noise, the second bent by the first, so the smoke curls instead of sliding past. */
private const val SMOKE = """
uniform float2 size;
uniform float time;
uniform float headOnly;

float hash(float2 p) {
    p = fract(p * float2(123.34, 345.45));
    p += dot(p, p + 34.345);
    return fract(p.x * p.y);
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
    float2 p = float2(uv.x, uv.y * size.y / size.x) * 1.7;
    float t = time * 0.045;
    float2 bend = float2(fold(p + float2(t, -t * 0.6)), fold(p + float2(5.2 - t * 0.7, 1.3 + t)));
    float n = fold(p + 2.4 * bend + float2(-t * 0.5, t * 1.1));
    float body = smoothstep(0.30, 0.78, n);
    float core = smoothstep(0.58, 0.86, n);
    // Lit where the painting's own light falls: the shaft from above and the two lamps.
    float shaft = exp(-pow((uv.x - 0.5) / (0.20 + 0.45 * uv.y), 2.0)) * (1.0 - smoothstep(0.0, 0.62, uv.y));
    float lamps = exp(-6.0 * length(float2(min(uv.x, 1.0 - uv.x), (uv.y - 0.585) * 1.6)));
    float open = 0.10 + 0.90 * shaft + 0.80 * lamps;
    float crown = 1.0 - smoothstep(0.03, 0.27, uv.y);
    float where = mix(open, crown, headOnly);
    float3 tone = mix(float3(0.165, 0.090, 0.030), float3(0.690, 0.450, 0.170), body);
    tone = mix(tone, float3(1.000, 0.840, 0.540), core * 0.45);
    float a = (0.04 + 0.20 * body + 0.10 * core) * where * mix(1.0, 0.85, headOnly);
    return half4(half3(tone * a), half(a));
}
"""

/** The painting itself, decoded once and shared by every page that hangs it. */
private object HallPicture {
    private var picture: ImageBitmap? = null

    fun of(resources: Resources): ImageBitmap =
        picture ?: ImageBitmap.imageResource(resources, R.drawable.doomsday_hall).also { picture = it }
}

/** Seconds of drift so far, the same for every page: read it only while drawing. */
private val DriftTime = mutableFloatStateOf(0f)
private var driftedAt = 0L

@Composable
private fun driftClock(running: Boolean): FloatState {
    val covered = rememberUpdatedState(LocalPageCovered.current)
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        fun held() = covered.value() || BackdropStillness.held
        while (true) {
            var drifted = 0f
            var pace = 0f
            // Eases in, drifts, and eases out again, so nothing halts in mid-air.
            while (drifted < DRIFT_SECONDS || pace > 0f) {
                withFrameNanos { now ->
                    // Two pages share the clock while one gives way to the other; whichever is due moves it.
                    if (now - driftedAt >= STEP_NANOS) {
                        val step = ((now - driftedAt) / 1e9f).coerceAtMost(0.08f)
                        val resting = held() || drifted >= DRIFT_SECONDS
                        pace = (pace + step / (if (held()) HOLD_SECONDS else EASE_SECONDS) * if (resting) -1f else 1f)
                            .coerceIn(0f, 1f)
                        DriftTime.floatValue += step * pace
                        drifted += step
                        driftedAt = now
                    }
                }
                if (pace == 0f && held()) break
            }
            // Rest until the page is touched or shown again.
            if (!held()) snapshotFlow { held() }.first { it }
            snapshotFlow { held() }.first { !it }
        }
    }
    return DriftTime
}

private class Ember(random: Random) {
    val x = random.nextFloat()
    val start = random.nextFloat()
    /** How much of the screen it climbs before it burns out. */
    val reach = 0.35f + random.nextFloat() * 0.6f
    val size = 0.5f + random.nextFloat() * 0.8f
    val speed = 0.012f + random.nextFloat() * 0.018f
    val sway = 0.25f + random.nextFloat() * 0.4f
    val phase = random.nextFloat() * 2f * PI.toFloat()
    val alpha = 0.22f + random.nextFloat() * 0.34f
    val color = if (random.nextFloat() < 0.8f) Color(0xFFE9BE6B) else Doomsday.Emerald
}

private const val EMBERS = 18
private const val SMOKE_SCALE = 8
private const val EMBER_SCALE = 3
private const val STEP_NANOS = 30_000_000L
private const val DRIFT_SECONDS = 20f
private const val EASE_SECONDS = 1.4f
private const val HOLD_SECONDS = 0.18f
