/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.floating

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberDialogState
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.lyrics.Lyrics
import com.ozyern.exhale.desktop.lyrics.LyricsRepository
import com.ozyern.exhale.desktop.lyrics.LyricsSync
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.ui.CoverInk
import com.ozyern.exhale.desktop.ui.ExhaleTheme
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.ThemeSeed
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.player.GlassTrack
import com.ozyern.exhale.desktop.ui.player.LyricTicker
import com.ozyern.exhale.desktop.ui.rememberCoverInk
import com.ozyern.exhale.desktop.ui.rememberPosition
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import kotlin.math.roundToInt
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce

/** The player as a small pane that stays above other windows, for while you work in them. */
object MiniPlayer {
    private val _open = MutableStateFlow(System.getenv("EXHALE_PLAYER") == "mini")
    val open = _open.asStateFlow()

    fun toggle() {
        _open.value = !_open.value
    }

    fun close() {
        _open.value = false
    }
}

private const val PlaceKey = "mini_player_place"
private const val PaneWidth = 372
private const val PaneHeight = 116

@OptIn(FlowPreview::class)
@Composable
fun MiniPlayerWindow(player: DesktopPlayer, onExpand: () -> Unit) {
    val place = remember { savedPlace() }
    val state = rememberDialogState(position = WindowPosition(place.x.dp, place.y.dp), width = PaneWidth.dp, height = PaneHeight.dp)
    LaunchedEffect(state) {
        snapshotFlow { state.position }.debounce(400).collect {
            if (it is WindowPosition.Absolute) DesktopPrefs.putAll(mapOf(PlaceKey to "${it.x.value.roundToInt()},${it.y.value.roundToInt()}"))
        }
    }
    DialogWindow(
        onCloseRequest = MiniPlayer::close,
        state = state,
        title = "Exhale Mini Player",
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = true,
    ) {
        val settings by AppSettings.state.collectAsState()
        val seed by ThemeSeed.artwork.collectAsState()
        ExhaleTheme(settings.copy(uiScale = 1f), seed) {
            WindowDraggableArea { MiniPlayerPane(player, onExpand) }
        }
    }
}

/** Cover, song and the line being sung; under the pointer, the controls. Dragged from anywhere. */
@Composable
private fun MiniPlayerPane(player: DesktopPlayer, onExpand: () -> Unit) {
    val state by player.state.collectAsState()
    val song = state.current
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val lengthKnown = state.durationSeconds > 0
    val lyrics by produceState<Lyrics?>(null, song?.id, lengthKnown) {
        value = null
        if (song != null) LyricsRepository.updates(song, state.durationSeconds.toInt()).collect { value = it }
    }
    FloatingPanel(song?.thumbnail, RoundedCornerShape(26.dp), Modifier.fillMaxSize().hoverable(hover)) {
        Row(Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                song?.thumbnail?.resizedThumbnail(300),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(92.dp).clip(RoundedCornerShape(16.dp)),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        song?.title ?: "Nothing playing",
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (hovered) {
                        PanelButton(NavIcons.OpenInNew, "Open Exhale", diameter = 22.dp, iconSize = 13.dp, onClick = onExpand)
                        PanelButton(TransportIcons.Collapse, "Close mini player", diameter = 22.dp, iconSize = 14.dp, onClick = MiniPlayer::close)
                    }
                }
                Text(
                    state.error ?: song?.artists?.joinToString { it.name }.orEmpty(),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sung = (lyrics as? Lyrics.Synced)?.lines?.isNotEmpty() == true
                AnimatedContent(
                    hovered || !sung,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(110)) },
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                    contentAlignment = Alignment.Center,
                    label = "mini_controls",
                ) { controls -> if (controls) Controls(player) else Sung(player, song?.id.orEmpty(), lyrics, onExpand) }
                val position = player.rememberPosition()
                GlassTrack(
                    value = if (lengthKnown) (position.value / state.durationSeconds).toFloat().coerceIn(0f, 1f) else 0f,
                    onCommit = { if (lengthKnown) player.seekTo(it * state.durationSeconds) },
                    enabled = lengthKnown,
                    restHeight = 3.dp,
                    ink = rememberCoverInk(song?.thumbnail, Color.White),
                    modifier = Modifier.fillMaxWidth().height(14.dp),
                )
            }
        }
    }
}

@Composable
private fun Controls(player: DesktopPlayer) {
    val state by player.state.collectAsState()
    val ready = state.current != null
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        PanelButton(TransportIcons.Backward, "Previous", diameter = 32.dp, iconSize = 22.dp, enabled = ready, onClick = player::previous)
        PanelButton(
            if (state.isPlaying) TransportIcons.Pause else TransportIcons.Play,
            if (state.isPlaying) "Pause" else "Play",
            diameter = 34.dp,
            iconSize = 26.dp,
            enabled = ready,
            onClick = player::togglePlayPause,
        )
        PanelButton(TransportIcons.Forward, "Next", diameter = 32.dp, iconSize = 22.dp, enabled = state.hasNext, onClick = player::next)
        GlassTrack(
            value = state.volume / 100f,
            onChange = { player.setVolume((it * 100).roundToInt()) },
            onCommit = { player.setVolume((it * 100).roundToInt()) },
            restHeight = 4.dp,
            modifier = Modifier.weight(1f).padding(start = 12.dp, end = 4.dp),
        )
    }
}

@Composable
private fun Sung(player: DesktopPlayer, songId: String, lyrics: Lyrics?, onOpen: () -> Unit) {
    val seconds = player.rememberPosition()
    val position = remember(seconds) { derivedStateOf { (seconds.value * 1000).toLong() } }
    val offset = LocalSettings.current.lyricsOffsetMs + LyricsSync.offsetFor(songId)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { LyricTicker(lyrics, position, offset, onOpen) }
}

/** Where it was left, if that is still on a screen; otherwise above the clock. */
private fun savedPlace(): Rectangle {
    val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
    val saved = DesktopPrefs.raw(PlaceKey)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }
        ?.let { (x, y) -> Rectangle(x, y, PaneWidth, PaneHeight) }
    if (saved != null && environment.screenDevices.any { it.defaultConfiguration.bounds.contains(saved) }) return saved
    val work = environment.maximumWindowBounds
    return Rectangle(work.x + work.width - PaneWidth - 18, work.y + work.height - PaneHeight - 18, PaneWidth, PaneHeight)
}
