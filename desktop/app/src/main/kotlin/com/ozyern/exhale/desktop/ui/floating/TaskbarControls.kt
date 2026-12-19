/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.floating

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import com.ozyern.exhale.desktop.WindowsTheme
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.RepeatMode
import com.ozyern.exhale.desktop.player.TaskbarButtons
import com.ozyern.exhale.desktop.player.TaskbarButtons.Action
import com.ozyern.exhale.desktop.player.TaskbarButtons.Face
import com.ozyern.exhale.desktop.ui.TransportIcons
import java.awt.image.BufferedImage

/** Keeps the buttons under the taskbar preview saying what the player is doing, and passes presses back to it. */
@Composable
fun TaskbarControls(player: DesktopPlayer, window: java.awt.Window) {
    DisposableEffect(window) {
        TaskbarButtons.attach(com.sun.jna.Native.getComponentID(window)) { action ->
            when (action) {
                Action.Shuffle -> player.toggleShuffle()
                Action.Previous -> player.previous()
                Action.PlayPause -> player.togglePlayPause()
                Action.Next -> player.next()
                Action.Repeat -> player.cycleRepeat()
            }
        }
        onDispose { TaskbarButtons.detach() }
    }

    val ink = remember { if (WindowsTheme.systemUsesLightTheme()) Color(0xFF1A1A1A) else Color.White }
    val lit = remember(ink) { WindowsTheme.accentRgb()?.let { Color(0xFF000000 or it.toLong()) } ?: ink }
    val faint = ink.copy(alpha = 0.55f)
    val shuffleOff = taskbarIcon(TransportIcons.Shuffle, faint)
    val shuffleOn = taskbarIcon(TransportIcons.Shuffle, lit)
    val back = taskbarIcon(TransportIcons.Backward, ink)
    val play = taskbarIcon(TransportIcons.Play, ink)
    val pause = taskbarIcon(TransportIcons.Pause, ink)
    val forward = taskbarIcon(TransportIcons.Forward, ink)
    val repeatOff = taskbarIcon(TransportIcons.Repeat, faint)
    val repeatAll = taskbarIcon(TransportIcons.Repeat, lit)
    val repeatOne = taskbarIcon(TransportIcons.RepeatOne, lit)

    val state by player.state.collectAsState()
    val ready = state.current != null
    LaunchedEffect(ready, state.isPlaying, state.shuffle, state.repeat, state.hasNext) {
        TaskbarButtons.show(
            listOf(
                Face(Action.Shuffle, if (state.shuffle) "Shuffle on" else "Shuffle off", ready, if (state.shuffle) shuffleOn else shuffleOff),
                Face(Action.Previous, "Previous", ready, back),
                Face(Action.PlayPause, if (state.isPlaying) "Pause" else "Play", ready, if (state.isPlaying) pause else play),
                Face(Action.Next, "Next", ready && state.hasNext, forward),
                when (state.repeat) {
                    RepeatMode.ONE -> Face(Action.Repeat, "Repeating this song", ready, repeatOne)
                    RepeatMode.ALL -> Face(Action.Repeat, "Repeating the queue", ready, repeatAll)
                    RepeatMode.OFF -> Face(Action.Repeat, "Repeat off", ready, repeatOff)
                },
            ),
        )
    }
}

/** [icon] at the taskbar's small icon size for this display, in [ink]. */
@Composable
private fun taskbarIcon(icon: ImageVector, ink: Color): BufferedImage {
    val painter = rememberVectorPainter(icon)
    val density = LocalDensity.current
    return remember(icon, ink, density.density) {
        val side = 16f * density.density
        val drawn = painter.toAwtImage(density, LayoutDirection.Ltr, Size(side, side))
        BufferedImage(side.toInt(), side.toInt(), BufferedImage.TYPE_INT_ARGB).apply {
            createGraphics().run {
                drawImage(drawn, 0, 0, null)
                dispose()
            }
            val rgb = ink.toArgb() and 0xFFFFFF
            for (y in 0 until height) for (x in 0 until width) {
                setRGB(x, y, (((getRGB(x, y) ushr 24) * ink.alpha).toInt() shl 24) or rgb)
            }
        }
    }
}
