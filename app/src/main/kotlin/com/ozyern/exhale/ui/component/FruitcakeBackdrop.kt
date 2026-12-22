/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.ozyern.exhale.constants.ReduceDynamicBlurKey
import com.ozyern.exhale.ui.theme.Fruitcake
import com.ozyern.exhale.utils.rememberPreference
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The Fruitcake ground: a room lit by a camera flash at a holiday party. Velvet cranberry and cocoa
 * in the corners, the flash's warm bloom near the top, and fairy lights out of focus at three depths,
 * the near ones sharper and ringed the way a lens draws them. Grain over all of it, fine enough to
 * read as film and to stop the dark gradients banding, and a few specks of sugar catching the light.
 *
 * On pure black the page is #000000 and only a feathered glow of lights stays at the head of it.
 * It moves on the same clock as Doomsday's ground, so it drifts for a while after a touch and then
 * costs nothing.
 */
@Composable
fun FruitcakeBackdrop(
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    /** How far the room is held back: 1 behind lists, near 0 where it is the subject. */
    dim: Float = 1f,
    /** More light than a page can bear under its text, for where the room is shown off. */
    lift: Float = 1f,
) {
    val (reduceMotion) = rememberPreference(ReduceDynamicBlurKey, false)
    val time = driftClock(running = !reduceMotion && !paused)
    val glints = remember { List(GLINTS) { Glint(Random(it * 4241 + 7)) } }

    Box(modifier.filmGrain(if (pureBlack) 0.035f else 0.06f)) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ShadedRoom(pureBlack, dim, lift, time)
        } else {
            Canvas(Modifier.fillMaxSize().stretchedFrom(ROOM_SCALE)) { paintedRoom(pureBlack, dim, time.floatValue) }
        }
        // Full resolution: a speck of sugar is a pixel or two, and stretched up it would be a smudge.
        Canvas(Modifier.fillMaxSize()) {
            val t = time.floatValue
            val reach = if (pureBlack) 0.24f else 0.9f
            glints.forEach { glint ->
                if (glint.y > reach) return@forEach
                // Mostly dark; now and then a sharp catch of light that fades as it came.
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

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun ShadedRoom(pureBlack: Boolean, dim: Float, lift: Float, time: FloatState) {
    val shader = remember { RuntimeShader(ROOM) }
    val brush = remember(shader) { ShaderBrush(shader) }
    // The lights are out of focus by nature: a third of the pixels, stretched, loses nothing.
    Canvas(Modifier.fillMaxSize().stretchedFrom(ROOM_SCALE)) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("time", time.floatValue)
        shader.setFloatUniform("headOnly", if (pureBlack) 1f else 0f)
        shader.setFloatUniform("dim", dim)
        shader.setFloatUniform("lift", lift)
        drawRect(brush)
    }
}

/** The same room for phones without runtime shaders: the flash, and the larger lights as soft discs. */
private fun DrawScope.paintedRoom(pureBlack: Boolean, dim: Float, t: Float) {
    val crown = if (pureBlack) 0.28f else 1f
    if (!pureBlack) {
        drawRect(Brush.verticalGradient(0f to Fruitcake.CanvasRaised, 0.45f to Fruitcake.Canvas, 1f to Fruitcake.CanvasFoot))
    }
    val light = 1f - 0.38f * dim
    val flash = Offset(size.width * (0.66f + 0.04f * sin(t * 0.07f)), size.height * 0.10f)
    drawCircle(Brush.radialGradient(listOf(Fruitcake.Flash.copy(alpha = 0.16f * light), Color.Transparent), flash, size.width * 0.75f), size.width * 0.75f, flash)
    FallbackLights.forEach { (x, y, color) ->
        if (y > crown) return@forEach
        val center = Offset(size.width * (x + 0.02f * sin(t * 0.05f + x * 9f)), size.height * y)
        val radius = size.width * 0.11f
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.14f * light), Color.Transparent), center, radius), radius, center)
    }
}

private val FallbackLights = listOf(
    Triple(0.18f, 0.08f, Fruitcake.Pecan),
    Triple(0.82f, 0.16f, Fruitcake.Cranberry),
    Triple(0.42f, 0.22f, Fruitcake.Flash),
    Triple(0.70f, 0.34f, Fruitcake.Pecan),
    Triple(0.10f, 0.40f, Fruitcake.Citron),
    Triple(0.55f, 0.52f, Fruitcake.Cranberry),
)

private class Glint(random: Random) {
    val x = random.nextFloat()
    val y = random.nextFloat() * 0.9f
    val speed = 0.35f + random.nextFloat() * 0.5f
    val phase = random.nextFloat() * 2f * PI.toFloat()
    val alpha = 0.35f + random.nextFloat() * 0.45f
    val color = if (random.nextFloat() < 0.7f) Fruitcake.Flash else Fruitcake.Frost
}

/**
 * Velvet and flash, then the lights. Each light is a disc whose edge sharpens with nearness, with the
 * faint bright ring a real lens leaves on out-of-focus highlights, and a slow breath of its own.
 */
private const val ROOM = """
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

    float3 raised = float3(0.122, 0.047, 0.059);
    float3 base = float3(0.078, 0.031, 0.039);
    float3 foot = float3(0.040, 0.016, 0.020);
    float3 col = mix(raised, base, smoothstep(0.0, 0.45, uv.y));
    col = mix(col, foot, smoothstep(0.55, 1.0, uv.y));
    // Velvet at the edges: the corners fall into a deeper cranberry, not into grey.
    float edge = smoothstep(0.30, 1.05, length((uv - float2(0.5, 0.40)) * float2(1.15, 0.85)));
    col = mix(col, float3(0.070, 0.012, 0.022), edge * 0.75);

    // The flash: a tight champagne core inside a wide amber warmth, drifting a little.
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
        float r = mix(0.045, 0.13, depth);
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
    float held = (1.0 - 0.30 * dim) * lift;
    float3 lit = col + light * held;
    // Pure black: nothing of the room but the head of its lights, feathered into #000000.
    float3 outColor = mix(lit, light * crown * 1.7, headOnly);
    return half4(half3(outColor), 1.0);
}
"""

private const val ROOM_SCALE = 3
private const val GLINTS = 16
