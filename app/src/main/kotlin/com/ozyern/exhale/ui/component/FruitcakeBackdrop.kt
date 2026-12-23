/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import android.content.res.Resources
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.DoomsdayEmbersKey
import com.ozyern.exhale.constants.ReduceDynamicBlurKey
import com.ozyern.exhale.ui.theme.Fruitcake
import com.ozyern.exhale.utils.rememberPreference
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * The Fruitcake ground: a red Christmas sweater knit with snowflakes under a camera flash, frost
 * creeping in from its edges, icing dripping over its head with pecans set in it, and the glazed
 * ring of the cake at the foot, dusted with sugar and crowned with holly. Over it, fairy lights out
 * of focus drift and breathe, and a little snow falls.
 *
 * On pure black the ground is exactly #000000 and the picture keeps to the head of the page, the
 * icing dying out above the content. It moves on the same clock as Doomsday's ground, so it drifts
 * for a while after a touch and then costs nothing.
 */
@Composable
fun FruitcakeBackdrop(
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    /** How far the painting is held back: 1 behind lists, near 0 where it is the subject. */
    dim: Float = 1f,
) {
    val (snowOn) = rememberPreference(DoomsdayEmbersKey, true)
    val (reduceMotion) = rememberPreference(ReduceDynamicBlurKey, false)
    val flakes = remember { List(FLAKES) { Flake(Random(it * 4241 + 7)) } }
    val time = driftClock(running = !reduceMotion && !paused)

    val hall = FruitcakePicture.of(LocalContext.current.resources)

    Box(
        modifier.drawWithCache {
            // Filled from the foot up: a shorter page loses some of the icing, never the cake.
            val scale = maxOf(size.width / hall.width, size.height / hall.height)
            val shown = IntSize((hall.width * scale).roundToInt(), (hall.height * scale).roundToInt())
            val at = IntOffset(((size.width - shown.width) / 2f).roundToInt(), (size.height - shown.height).roundToInt())
            // The shade leans to cranberry rather than grey, so the red stays warm under the content.
            val night = Color(0xFF0C0305)
            val shade = if (pureBlack) {
                Brush.verticalGradient(0f to night.copy(alpha = 0.40f), 0.14f to night.copy(alpha = 0.76f), 0.28f to Color.Black)
            } else {
                Brush.verticalGradient(
                    0f to night.copy(alpha = 0.30f * dim),
                    0.14f to night.copy(alpha = 0.70f * dim),
                    0.72f to night.copy(alpha = 0.66f * dim),
                    1f to night.copy(alpha = 0.26f * dim),
                )
            }
            onDrawBehind {
                drawImage(hall, dstOffset = at, dstSize = shown)
                drawRect(shade)
            }
        },
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ShadedLights(pureBlack, dim, time)
        } else {
            Canvas(Modifier.fillMaxSize().stretchedFrom(LIGHTS_SCALE)) {
                val t = time.floatValue
                val reach = if (pureBlack) 0.28f else 1f
                FallbackLights.forEach { (x, y, color) ->
                    if (y > reach) return@forEach
                    val center = Offset(size.width * (x + 0.02f * sin(t * 0.05f + x * 9f)), size.height * y)
                    val radius = size.width * 0.10f
                    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.12f * (1f - 0.4f * dim)), Color.Transparent), center, radius), radius, center)
                }
            }
        }
        if (snowOn) {
            // A layer of its own, small and stretched, like Doomsday's embers: the glass replays one picture.
            Canvas(Modifier.fillMaxSize().stretchedFrom(FLAKE_SCALE)) {
                val t = time.floatValue
                flakes.forEach { flake ->
                    // 0 at the top, 1 at the foot; each flake fades in high and melts away as it falls.
                    val fall = (flake.start + t * flake.speed) % 1f
                    val y = -0.04f + fall * flake.reach
                    if (pureBlack && y > 0.30f) return@forEach
                    val x = flake.x + 0.025f * sin(t * flake.sway + flake.phase)
                    val life = sin(fall * PI.toFloat())
                    val center = Offset(x * size.width, y * size.height)
                    val radius = flake.size * density / FLAKE_SCALE
                    val glow = flake.alpha * life
                    drawCircle(flake.color.copy(alpha = glow * 0.20f), radius * 2.4f, center)
                    drawCircle(flake.color.copy(alpha = glow), radius, center)
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun ShadedLights(pureBlack: Boolean, dim: Float, time: FloatState) {
    val shader = remember { RuntimeShader(LIGHTS) }
    val brush = remember(shader) { ShaderBrush(shader) }
    // The lights are out of focus by nature: a third of the pixels, stretched, loses nothing.
    Canvas(Modifier.fillMaxSize().stretchedFrom(LIGHTS_SCALE)) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("time", time.floatValue)
        shader.setFloatUniform("headOnly", if (pureBlack) 1f else 0f)
        shader.setFloatUniform("dim", dim)
        drawRect(brush)
    }
}

private val FallbackLights = listOf(
    Triple(0.10f, 0.12f, Fruitcake.Pecan),
    Triple(0.88f, 0.20f, Fruitcake.Cranberry),
    Triple(0.06f, 0.46f, Fruitcake.Flash),
    Triple(0.94f, 0.42f, Fruitcake.Pecan),
    Triple(0.08f, 0.70f, Fruitcake.Citron),
    Triple(0.92f, 0.74f, Fruitcake.Flash),
)

private class Flake(random: Random) {
    val x = random.nextFloat()
    val start = random.nextFloat()
    /** How much of the screen it falls through before it melts. */
    val reach = 0.45f + random.nextFloat() * 0.6f
    val size = 0.5f + random.nextFloat() * 0.8f
    val speed = 0.010f + random.nextFloat() * 0.014f
    val sway = 0.20f + random.nextFloat() * 0.35f
    val phase = random.nextFloat() * 2f * PI.toFloat()
    val alpha = 0.25f + random.nextFloat() * 0.35f
    val color = if (random.nextFloat() < 0.75f) Fruitcake.Flash else Fruitcake.Frost
}

/**
 * Light only, laid over the painting: each fairy light a disc whose edge sharpens with nearness, with
 * the faint bright ring a real lens leaves on out-of-focus highlights, and a slow breath of its own.
 * They keep to the sides, where the painting hangs its lamps, so the knit in the middle stays clear.
 */
private const val LIGHTS = """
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

    for (int i = 0; i < 16; i++) {
        float fi = float(i);
        float h1 = hash(fi * 1.37 + 0.1);
        float h2 = hash(fi * 2.71 + 3.3);
        float depth = hash(fi * 5.13 + 7.7);
        float tint = hash(fi * 9.10 + 1.9);
        // Pushed out towards either edge.
        float side = h1 < 0.5 ? h1 * 0.5 : 1.0 - (1.0 - h1) * 0.5;
        float2 c = float2(
            side + 0.03 * sin(t * (0.045 + 0.035 * tint) + fi),
            (0.06 + h2 * 0.82) * aspect + 0.025 * cos(t * (0.04 + 0.03 * h1) + fi * 1.7)
        );
        float r = mix(0.040, 0.11, depth);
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

    float crown = 1.0 - smoothstep(0.02, 0.28, uv.y);
    light *= mix(1.0 - 0.35 * dim, crown * 1.4, headOnly);
    return half4(half3(light), half(max(light.r, max(light.g, light.b))));
}
"""

/** The painting itself, decoded once and shared by every page that hangs it. */
private object FruitcakePicture {
    private var picture: ImageBitmap? = null

    fun of(resources: Resources): ImageBitmap =
        picture ?: ImageBitmap.imageResource(resources, R.drawable.fruitcake_hall).also { picture = it }
}

private const val FLAKES = 22
private const val FLAKE_SCALE = 3
private const val LIGHTS_SCALE = 3
