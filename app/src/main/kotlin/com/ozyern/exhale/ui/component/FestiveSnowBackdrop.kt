/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.constants.HomeFestiveBackdropKey
import com.ozyern.exhale.utils.rememberPreference
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Home with nothing playing: a winter evening. A soft ground (vanilla into blush in light mode, a
 * cranberry-plum night in dark), a few out-of-focus fairy lights drifting in it, and snow falling
 * and swaying through. It fades out as soon as music plays, uncovering the live artwork.
 *
 * Everything moves in the draw phase off one frame clock: nothing recomposes per frame, and with
 * reduce motion it is a still picture.
 */
/** Home while no music is playing. */
@Composable
fun BoxScope.FestiveSnowBackdrop(pageBackground: Color, reduceMotion: Boolean) {
    val (enabled) = rememberPreference(HomeFestiveBackdropKey, true)
    if (!enabled) return
    val playerConnection = LocalPlayerConnection.current
    val playing by (playerConnection?.isPlaying ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState()
    // Idle only after a moment: the gap between two songs, or a seek, must not flash the scene.
    var idle by remember { mutableStateOf(!playing) }
    LaunchedEffect(playing) {
        if (playing) idle = false else { kotlinx.coroutines.delay(1_500); idle = true }
    }
    val shown by animateFloatAsState(if (idle) 1f else 0f, tween(900), label = "festiveIn")
    if (shown <= 0f) return

    val dark = pageBackground.luminance() < 0.4f
    val palette = if (dark) DarkPalette else LightPalette
    val flakes = remember { List(FLAKES) { Flake(Random(it * 7919 + 13)) } }
    val lights = remember { List(LIGHTS) { Light(Random(it * 104729 + 7), it) } }

    // Seconds since shown, advanced by the frame clock and read only while drawing.
    val time = remember { mutableFloatStateOf(0f) }
    if (!reduceMotion) LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) time.floatValue += ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
        }
    }

    Canvas(Modifier.matchParentSize().graphicsLayer { alpha = shown }) {
        val t = time.floatValue
        drawRect(Brush.verticalGradient(palette.ground))
        val unit = size.minDimension
        // Fairy lights, far out of focus: big soft glows wandering slowly.
        lights.forEach { light ->
            val x = (light.x + 0.04f * sin(t * light.speed + light.phase)) * size.width
            val y = (light.y + 0.03f * sin(t * light.speed * 0.7f + light.phase * 1.3f)) * size.height
            val r = light.radius * unit
            val color = palette.lights[light.colour % palette.lights.size]
            val pulse = 0.82f + 0.18f * sin(t * 0.6f + light.phase)
            drawCircle(
                Brush.radialGradient(listOf(color.copy(alpha = color.alpha * pulse), Color.Transparent), Offset(x, y), r),
                radius = r,
                center = Offset(x, y),
            )
        }
        // Snow: each flake falls at its own pace, sways, and wraps back to the top.
        val density = this.density
        flakes.forEach { flake ->
            val fall = (flake.y + t * flake.speed) % 1.2f - 0.1f
            val sway = 0.018f * sin(t * flake.swaySpeed + flake.phase)
            val center = Offset(((flake.x + sway) % 1f) * size.width, fall * size.height)
            val r = flake.size * density
            if (palette.flakeHalo.alpha > 0f) drawCircle(palette.flakeHalo, r * 1.9f, center)
            drawCircle(palette.flake.copy(alpha = palette.flake.alpha * flake.alpha), r, center)
        }
    }
}

private class Flake(random: Random) {
    val x = random.nextFloat()
    val y = random.nextFloat() * 1.2f
    /** Screen heights a second: the near, larger flakes fall faster. */
    val size = 1.2f + random.nextFloat() * 2.6f
    val speed = 0.025f + (size - 1.2f) / 2.6f * 0.05f + random.nextFloat() * 0.01f
    val swaySpeed = 0.4f + random.nextFloat() * 0.8f
    val phase = random.nextFloat() * 2f * PI.toFloat()
    val alpha = 0.55f + random.nextFloat() * 0.45f
}

private class Light(random: Random, index: Int) {
    val x = random.nextFloat()
    val y = 0.05f + random.nextFloat() * 0.75f
    val radius = 0.18f + random.nextFloat() * 0.22f
    val speed = 0.08f + random.nextFloat() * 0.1f
    val phase = random.nextFloat() * 2f * PI.toFloat()
    val colour = index
}

private class Palette(val ground: List<Color>, val lights: List<Color>, val flake: Color, val flakeHalo: Color)

private val LightPalette = Palette(
    // Vanilla icing into blush.
    ground = listOf(Color(0xFFFFF7EE), Color(0xFFFCEDE6), Color(0xFFF9DCE2)),
    lights = listOf(Color(0x66E8475E), Color(0x55F6B6C8), Color(0x66F2C46B), Color(0x44C8102E)),
    // White on a pale ground disappears: a faint rose halo gives each flake its edge.
    flake = Color(0xFFFFFFFF),
    flakeHalo = Color(0x22B4485E),
)

private val DarkPalette = Palette(
    // A cranberry-plum winter night.
    ground = listOf(Color(0xFF1C0A13), Color(0xFF2A0E1C), Color(0xFF12080F)),
    lights = listOf(Color(0x55D7263D), Color(0x44F49AB4), Color(0x55E8B04A), Color(0x33FFFFFF)),
    flake = Color(0xE6FFFFFF),
    flakeHalo = Color(0x00000000),
)

private const val FLAKES = 70
private const val LIGHTS = 6
