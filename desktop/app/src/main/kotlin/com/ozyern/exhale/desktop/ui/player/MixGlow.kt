/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.ozyern.exhale.desktop.player.DesktopPlayer

/**
 * What a mix adds to a progress line, laid over its track: a brighter stretch where the next song is due to
 * come in, and, while the two are overlapping, a light running along it.
 */
@Composable
internal fun MixGlow(player: DesktopPlayer, ink: Color, modifier: Modifier = Modifier) {
    val window by player.mixWindow.collectAsState()
    val mixing by player.mixing.collectAsState()
    Box(modifier) {
        AnimatedVisibility(window != null, enter = fadeIn(tween(400)), exit = fadeOut(tween(250)), modifier = Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize()) {
                val range = window ?: return@Canvas
                val from = range.start * size.width
                drawRect(ink.copy(alpha = ink.alpha * 0.45f), Offset(from, 0f), Size((range.endInclusive * size.width - from).coerceAtLeast(0f), size.height))
            }
        }
        // Composed only while a mix runs: an animation that never ends keeps the window drawing.
        AnimatedVisibility(mixing != null, enter = fadeIn(tween(300)), exit = fadeOut(tween(500)), modifier = Modifier.fillMaxSize()) {
            val phase by rememberInfiniteTransition(label = "mix_sheen")
                .animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "mix_sheen_phase")
            Canvas(Modifier.fillMaxSize()) {
                val band = size.width * 0.7f
                val left = -band + (size.width + band) * phase
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.6f), Color.Transparent), startX = left, endX = left + band))
            }
        }
    }
}
