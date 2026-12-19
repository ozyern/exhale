/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import com.ozyern.exhale.ui.component.DoomsdayBackdrop
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** What setup stands on: enough of the chosen look to draw its backdrop. */
@Immutable
data class SetupLook(val dark: Boolean, val pureBlack: Boolean, val doomsday: Boolean)

/** Where the last choice was touched, so its backdrop can spread from there. */
@Stable
internal class SetupReveal {
    var origin by mutableStateOf(Offset.Unspecified)
}

/**
 * The moving ground behind a setup page. When [look] changes, the new one pours out of [reveal]'s
 * origin with a soft edge and covers the old.
 */
@Composable
internal fun SetupGround(look: SetupLook, welcome: Boolean, modifier: Modifier = Modifier, reveal: SetupReveal? = null) {
    var under by remember { mutableStateOf<SetupLook?>(null) }
    var over by remember { mutableStateOf(look) }
    val spread = remember { Animatable(1f) }
    LaunchedEffect(look) {
        if (look == over) return@LaunchedEffect
        under = over
        spread.snapTo(0f)
        over = look
        spread.animateTo(1f, spring(dampingRatio = 1f, stiffness = 34f, visibilityThreshold = 0.004f))
        under = null
    }
    Box(modifier.fillMaxSize()) {
        under?.let { old -> key(old) { Ground(old, welcome) } }
        key(over) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        compositingStrategy = if (spread.value < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                    }
                    .drawWithContent {
                        drawContent()
                        if (spread.value >= 1f) return@drawWithContent
                        val from = reveal?.origin?.takeIf { it != Offset.Unspecified } ?: center
                        drawRect(
                            Brush.radialGradient(
                                0.55f to Color.Black,
                                1f to Color.Transparent,
                                center = from,
                                radius = (hypot(size.width, size.height) * 1.9f * spread.value).coerceAtLeast(1f),
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) { Ground(over, welcome) }
        }
    }
}

@Composable
private fun Ground(look: SetupLook, welcome: Boolean) {
    if (look.doomsday && look.dark) {
        DoomsdayBackdrop(pureBlack = look.pureBlack, modifier = Modifier.fillMaxSize(), dim = if (welcome) 0.45f else 1f)
        return
    }
    val palette = remember(look, welcome) { if (welcome) welcomePalette(look.dark) else preferencesPalette(look.dark, look.pureBlack) }
    // Read only while drawing, so the drift never recomposes the page over it.
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(palette) {
        if (palette.glows.isEmpty()) return@LaunchedEffect
        while (true) withInfiniteAnimationFrameMillis { clock.floatValue = it / 1000f }
    }
    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val brushes = PaletteBrushes(palette, size)
            onDrawBehind { paint(brushes, clock.floatValue) }
        },
    )
}

/** The ground's own colours and the lights that drift across it. */
@Immutable
private data class SetupPalette(val ground: List<Color>, val glows: List<Color>)

private fun welcomePalette(dark: Boolean) = SetupPalette(
    ground = List(2) { if (dark) Color.Black else Color.White },
    glows = listOf(Color(0xFF6DBB7C), Color(0xFF7F83E8), Color(0xFFD0A866), Color(0xFF7FE3D0))
        .map { it.copy(alpha = if (dark) 0.42f else 0.72f) },
)

private fun preferencesPalette(dark: Boolean, pureBlack: Boolean) = when {
    dark && pureBlack -> SetupPalette(listOf(Color.Black, Color.Black), emptyList())
    dark -> SetupPalette(
        listOf(Color(0xFF0C101A), Color(0xFF0A171E), Color(0xFF020607)),
        listOf(Color(0xFF2A3B6B).copy(alpha = 0.5f), Color(0xFF14504E).copy(alpha = 0.4f)),
    )
    else -> SetupPalette(
        listOf(Color(0xFFE6D3C7), Color(0xFFE1D6D8), Color(0xFFCDD0E5)),
        listOf(Color(0xFFF3D2BB).copy(alpha = 0.7f), Color(0xFFC7D6F2).copy(alpha = 0.7f)),
    )
}

/** One gradient per light, built once per size and centred on the origin: a frame only moves them. */
private class PaletteBrushes(palette: SetupPalette, size: Size) {
    val ground = Brush.verticalGradient(palette.ground, endY = size.height)
    val reach = size.maxDimension * 0.42f
    val glows = palette.glows.map { Brush.radialGradient(listOf(it, it.copy(alpha = 0f)), center = Offset.Zero, radius = reach) }
}

private fun DrawScope.paint(brushes: PaletteBrushes, seconds: Float) {
    drawRect(brushes.ground)
    brushes.glows.forEachIndexed { index, glow ->
        val turn = seconds * (0.55f + 0.09f * index) + index * 1.7f
        translate(
            left = size.width * (0.10f + 0.34f * (0.5f + 0.5f * cos(turn * 0.8f))),
            top = size.height * ((index + 0.35f) / brushes.glows.size + 0.13f * sin(turn)),
        ) { drawCircle(glow, radius = brushes.reach, center = Offset.Zero) }
    }
}
