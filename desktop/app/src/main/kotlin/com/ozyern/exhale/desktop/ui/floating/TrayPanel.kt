/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.floating

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberDialogState
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.appIcon
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.player.RepeatMode
import com.ozyern.exhale.desktop.ui.CoverInk
import com.ozyern.exhale.desktop.ui.ExhaleTheme
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.OptionsDivider
import com.ozyern.exhale.desktop.ui.OptionsIcons
import com.ozyern.exhale.desktop.ui.OptionsMenuRow
import com.ozyern.exhale.desktop.ui.ThemeSeed
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.player.GlassTrack
import com.ozyern.exhale.desktop.ui.rememberCoverInk
import com.ozyern.exhale.desktop.ui.rememberPosition
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Point
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import kotlin.math.roundToInt

private const val PanelWidth = 340
private const val PanelRoom = 620

/** Exhale beside the clock: a click opens the panel over it, a double click the window. */
@Composable
fun ExhaleTray(player: DesktopPlayer?, onShow: () -> Unit, onQuit: () -> Unit) {
    if (!SystemTray.isSupported()) return
    val show by rememberUpdatedState(onShow)
    var anchor by remember { mutableStateOf<Point?>(null) }
    // A click on the icon first takes the focus from an open panel, which closes it; the same click
    // would then open it again.
    var closedAt by remember { mutableStateOf(0L) }
    fun close() {
        anchor = null
        closedAt = System.currentTimeMillis()
    }

    val icon = remember {
        val scale = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.defaultTransform.scaleX.toFloat()
        TrayIcon(appIcon.toAwtImage(Density(scale), LayoutDirection.Ltr, Size(16f * scale, 16f * scale)), "Exhale").apply {
            addMouseListener(
                object : MouseAdapter() {
                    override fun mouseReleased(e: MouseEvent) {
                        if (e.clickCount == 2) {
                            close()
                            show()
                        } else if (System.currentTimeMillis() - closedAt > 300) {
                            anchor = MouseInfo.getPointerInfo()?.location
                        }
                    }
                },
            )
        }
    }
    DisposableEffect(icon) {
        val tray = SystemTray.getSystemTray()
        val added = runCatching { tray.add(icon) }.isSuccess
        onDispose { if (added) tray.remove(icon) }
    }
    if (player != null) {
        val state by player.state.collectAsState()
        val song = state.current
        // Windows cuts a tooltip off at 127 characters.
        LaunchedEffect(song?.id) {
            icon.toolTip = (song?.let { "${it.title} — ${it.artists.joinToString { a -> a.name }}" } ?: "Exhale").take(127)
        }
    }
    anchor?.let { at ->
        TrayPanelWindow(
            player = player,
            at = at,
            onClose = ::close,
            onShow = {
                close()
                onShow()
            },
            onQuit = onQuit,
        )
    }
}

@Composable
private fun TrayPanelWindow(player: DesktopPlayer?, at: Point, onClose: () -> Unit, onShow: () -> Unit, onQuit: () -> Unit) {
    val place = remember(at) { placeNear(at) }
    val close by rememberUpdatedState(onClose)
    DialogWindow(
        onCloseRequest = onClose,
        state = rememberDialogState(position = WindowPosition(place.x.dp, place.y.dp), width = PanelWidth.dp, height = PanelRoom.dp),
        title = "Exhale",
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = true,
        onPreviewKeyEvent = { event ->
            if (event.key == Key.Escape) onClose()
            event.key == Key.Escape
        },
    ) {
        DisposableEffect(window) {
            val listener = object : WindowFocusListener {
                override fun windowGainedFocus(e: WindowEvent) = Unit
                override fun windowLostFocus(e: WindowEvent) = close()
            }
            window.addWindowFocusListener(listener)
            window.toFront()
            window.requestFocus()
            onDispose { window.removeWindowFocusListener(listener) }
        }
        val settings by AppSettings.state.collectAsState()
        val seed by ThemeSeed.artwork.collectAsState()
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, spring(0.82f, 520f)) }
        ExhaleTheme(settings.copy(uiScale = 1f), seed) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } }, contentAlignment = if (at.y > place.y + PanelRoom / 2) Alignment.BottomCenter else Alignment.TopCenter) {
                Box(
                    Modifier
                        .padding(8.dp)
                        .graphicsLayer {
                            val t = rise.value
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            scaleX = 0.94f + 0.06f * t
                            scaleY = 0.90f + 0.10f * t
                            translationY = (1f - t) * 26.dp.toPx()
                            alpha = (t * 1.6f).coerceIn(0f, 1f)
                        }
                        .pointerInput(Unit) { detectTapGestures { } },
                ) { TrayPanel(player, onClose, onShow, onQuit) }
            }
        }
    }
}

@Composable
private fun TrayPanel(player: DesktopPlayer?, onClose: () -> Unit, onShow: () -> Unit, onQuit: () -> Unit) {
    val state = player?.state?.collectAsState()?.value
    FloatingPanel(state?.current?.thumbnail, RoundedCornerShape(28.dp), Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
            if (player != null && state?.current != null) {
                NowPlaying(player, state)
                Spacer(Modifier.height(6.dp))
                OptionsDivider()
            }
            if (player != null) {
                OutputRows(player)
                OptionsMenuRow("Mini player", NavIcons.Split) {
                    MiniPlayer.toggle()
                    onClose()
                }
            }
            OptionsMenuRow("Open Exhale", NavIcons.OpenInNew, onClick = onShow)
            OptionsMenuRow("Quit", NavIcons.Logout, onClick = onQuit)
        }
    }
}

@Composable
private fun NowPlaying(player: DesktopPlayer, state: PlayerState) {
    val song = state.current ?: return
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(
            song.thumbnail.resizedThumbnail(240),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)),
        )
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                song.artists.joinToString { it.name },
                fontSize = 13.sp,
                lineHeight = 17.sp,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    val position = player.rememberPosition()
    val length = state.durationSeconds
    GlassTrack(
        value = if (length > 0) (position.value / length).toFloat().coerceIn(0f, 1f) else 0f,
        onCommit = { if (length > 0) player.seekTo(it * length) },
        enabled = length > 0,
        restHeight = 4.dp,
        ink = rememberCoverInk(song.thumbnail, Color.White),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp).fillMaxWidth(),
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val lit = MaterialTheme.colorScheme.primary
        val faint = Color.White.copy(alpha = 0.62f)
        PanelButton(TransportIcons.Shuffle, "Shuffle", iconSize = 18.dp, tint = if (state.shuffle) lit else faint, onClick = player::toggleShuffle)
        PanelButton(TransportIcons.Backward, "Previous", diameter = 42.dp, iconSize = 28.dp, onClick = player::previous)
        PanelButton(
            if (state.isPlaying) TransportIcons.Pause else TransportIcons.Play,
            if (state.isPlaying) "Pause" else "Play",
            diameter = 48.dp,
            iconSize = 36.dp,
            onClick = player::togglePlayPause,
        )
        PanelButton(TransportIcons.Forward, "Next", diameter = 42.dp, iconSize = 28.dp, enabled = state.hasNext, onClick = player::next)
        PanelButton(
            if (state.repeat == RepeatMode.ONE) TransportIcons.RepeatOne else TransportIcons.Repeat,
            "Repeat",
            iconSize = 18.dp,
            tint = if (state.repeat != RepeatMode.OFF) lit else faint,
            onClick = player::cycleRepeat,
        )
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        PanelButton(
            if (state.volume == 0) TransportIcons.VolumeOff else TransportIcons.VolumeDown,
            "Mute",
            diameter = 30.dp,
            iconSize = 17.dp,
            onClick = player::toggleMute,
        )
        GlassTrack(
            value = state.volume / 100f,
            onChange = { player.setVolume((it * 100).roundToInt()) },
            onCommit = { player.setVolume((it * 100).roundToInt()) },
            restHeight = 5.dp,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Icon(TransportIcons.VolumeUp, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(17.dp))
    }
}

/** The output in use; clicking it lists the others in place. */
@Composable
private fun OutputRows(player: DesktopPlayer) {
    var outputs by remember { mutableStateOf(player.audioOutputs()) }
    var current by remember { mutableStateOf(player.currentAudioOutput()) }
    var open by remember { mutableStateOf(false) }
    if (outputs.isEmpty()) return
    val used = outputs.firstOrNull { it.name == current } ?: outputs.first()
    OptionsMenuRow(
        title = used.description,
        icon = OptionsIcons.Speaker,
        trailing = {
            Icon(
                NavIcons.ChevronRight,
                contentDescription = if (open) "Hide outputs" else "Other outputs",
                tint = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = if (open) 90f else 0f },
            )
        },
    ) {
        outputs = player.audioOutputs()
        open = !open
    }
    if (open) {
        outputs.filter { it.name != used.name }.take(5).forEach { output ->
            OptionsMenuRow(output.description) {
                player.setAudioOutput(output.name)
                current = output.name
                open = false
            }
        }
    }
}

/** Centred on the click and kept inside the screen's work area, whichever edge the taskbar is on. */
private fun placeNear(at: Point): Point {
    val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
    val screen = environment.screenDevices.map { it.defaultConfiguration }.firstOrNull { it.bounds.contains(at) }
        ?: environment.defaultScreenDevice.defaultConfiguration
    val taken = Toolkit.getDefaultToolkit().getScreenInsets(screen)
    val left = screen.bounds.x + taken.left
    val top = screen.bounds.y + taken.top
    val right = screen.bounds.x + screen.bounds.width - taken.right
    val bottom = screen.bounds.y + screen.bounds.height - taken.bottom
    return Point(
        (at.x - PanelWidth / 2).coerceIn(left, (right - PanelWidth).coerceAtLeast(left)),
        (at.y - PanelRoom).coerceIn(top, (bottom - PanelRoom).coerceAtLeast(top)),
    )
}
