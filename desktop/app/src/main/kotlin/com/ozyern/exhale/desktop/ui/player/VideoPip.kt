/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberDialogState
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.ui.ExhaleTheme
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.ThemeSeed
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.floating.PanelButton
import kotlinx.coroutines.delay
import java.awt.GraphicsEnvironment
import kotlin.math.roundToInt

/**
 * The picture in a small window above the others. mpv has to be started again to draw somewhere new, so
 * the window the picture leaves stays until the one it goes to has a surface: the player then changes over
 * once, at the second it had reached, rather than stopping between the two.
 */
object VideoPip {
    var open by mutableStateOf(false)

    /** The surface in the small window is the one in use. */
    internal var holding by mutableStateOf(false)
}

private const val PipWidth = 420
private const val StripHeight = 46

@Composable
internal fun VideoPipWindow(player: DesktopPlayer, onExpand: () -> Unit) {
    val aspect by player.videoAspect.collectAsState()
    val pictureHeight = (PipWidth / aspect.coerceIn(0.6f, 2.6f)).roundToInt()
    val work = remember { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
    val state = rememberDialogState(
        position = WindowPosition((work.x + work.width - PipWidth - 18).dp, (work.y + work.height - pictureHeight - StripHeight - 18).dp),
        width = PipWidth.dp,
        height = (pictureHeight + StripHeight).dp,
    )
    LaunchedEffect(pictureHeight) { state.size = state.size.copy(height = (pictureHeight + StripHeight).dp) }
    DialogWindow(
        onCloseRequest = onExpand,
        state = state,
        title = "Exhale",
        undecorated = true,
        resizable = false,
        alwaysOnTop = true,
        focusable = false,
    ) {
        // Modal by default, which would take every click in the window it came from.
        LaunchedEffect(window) {
            if (window.isModal) {
                window.isVisible = false
                window.modalityType = java.awt.Dialog.ModalityType.MODELESS
                window.isVisible = true
                delay(1)
            }
        }
        val settings by AppSettings.state.collectAsState()
        val seed by ThemeSeed.artwork.collectAsState()
        ExhaleTheme(settings.copy(uiScale = 1f), seed) {
            Column(Modifier.fillMaxSize().background(Color.Black)) {
                VideoSurface(
                    Modifier.fillMaxWidth().weight(1f),
                    onGone = { player.detachVideoSurface(it) },
                    onClick = onExpand,
                    onSurface = {
                        player.attachVideoSurface(it)
                        VideoPip.holding = true
                    },
                )
                WindowDraggableArea { PipStrip(player, onExpand) }
            }
        }
    }
}

@Composable
private fun PipStrip(player: DesktopPlayer, onExpand: () -> Unit) {
    val state by player.state.collectAsState()
    val song = state.current
    Row(
        Modifier.fillMaxWidth().height(StripHeight.dp).background(Color(0xFF141416)).padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(song?.title.orEmpty(), fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song?.artists?.joinToString { it.name }.orEmpty(), fontSize = 11.sp, lineHeight = 14.sp, color = Color.White.copy(alpha = 0.62f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PanelButton(TransportIcons.Back10, "Back ten seconds", diameter = 30.dp, iconSize = 18.dp) { player.seekBy(-10.0) }
        PanelButton(
            if (state.isPlaying) TransportIcons.Pause else TransportIcons.Play,
            if (state.isPlaying) "Pause" else "Play",
            diameter = 32.dp,
            iconSize = 22.dp,
            onClick = player::togglePlayPause,
        )
        PanelButton(TransportIcons.Next, "Next", diameter = 30.dp, iconSize = 18.dp, enabled = state.hasNext, onClick = player::next)
        Spacer(Modifier.width(6.dp))
        PanelButton(NavIcons.OpenInNew, "Back to Exhale", diameter = 28.dp, iconSize = 15.dp, onClick = onExpand)
    }
}
