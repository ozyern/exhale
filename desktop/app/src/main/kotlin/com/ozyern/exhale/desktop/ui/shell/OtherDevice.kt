/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.desktop.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.connect.ConnectAction
import com.ozyern.exhale.connect.ConnectMessage
import com.ozyern.exhale.connect.positionAt
import com.ozyern.exhale.desktop.integrations.DesktopConnect
import com.ozyern.exhale.desktop.lyrics.LyricsParser
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import kotlinx.coroutines.delay

/**
 * What the paired phone plays, when it is playing and this PC is not: the bar and the panel below
 * read it from here. Null otherwise.
 */
@Composable
fun rememberOtherDevice(pcPlaying: Boolean, pcHasSong: Boolean): ConnectMessage.NowPlaying? {
    val phone by DesktopConnect.phone.collectAsState()
    val connected by DesktopConnect.connected.collectAsState()
    val (id, remote) = phone ?: return null
    return remote.takeIf { id in connected && it.track != null && !pcPlaying && (it.playing || !pcHasSong) }
}

/** The phone's position, moved on once a second from its last word. */
@Composable
internal fun rememberRemotePosition(remote: ConnectMessage.NowPlaying, everyMs: Long = 1_000L): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(remote, everyMs) {
        now = System.currentTimeMillis()
        while (remote.playing) {
            delay(everyMs - now % everyMs)
            now = System.currentTimeMillis()
        }
    }
    return remote.positionAt(now)
}

/**
 * The phone's song in the bar: cover, title and "On <phone> · time", a hairline of progress, and
 * "Play here". Clicking it opens [OtherDevicePanel].
 */
@Composable
internal fun OtherDeviceSlot(remote: ConnectMessage.NowPlaying, onOpen: () -> Unit, modifier: Modifier) {
    val track = remote.track ?: return
    val positionMs = rememberRemotePosition(remote)
    val durationMs = track.durationMs
    val phoneName = DesktopConnect.connectedPhoneName() ?: "phone"
    Box(
        modifier
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onOpen),
    ) {
        Row(Modifier.fillMaxSize().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.08f))) {
                AsyncImage(track.artworkUrl?.resizedThumbnail(240), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(10.dp))
            AnimatedContent(
                targetState = track,
                contentKey = { it.id },
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
                label = "bar_other_device_song",
                modifier = Modifier.weight(1f),
            ) { current ->
                Column(verticalArrangement = Arrangement.Center) {
                    Text(current.title, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "On $phoneName · ${clock(positionMs)}" + if (durationMs > 0) " / ${clock(durationMs)}" else "",
                        fontSize = 14.sp,
                        lineHeight = 17.sp,
                        color = Color.White.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            RoundButton(TransportIcons.Play, "Play here", size = 38) { DesktopConnect.takeOverFromPhone() }
        }
        ProgressLine(
            fraction = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 4.dp, end = 6.dp).height(3.dp),
        )
    }
}

/**
 * The phone's song, large: its cover over its own blurred colours, the song, progress with times,
 * its controls, and its lyrics in step with it, the sung line bright and centred.
 */
@Composable
fun OtherDevicePanel(remote: ConnectMessage.NowPlaying, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val track = remote.track ?: return
    val lyricsMessage by DesktopConnect.phoneLyrics.collectAsState()
    val lines = remember(lyricsMessage, track.id) {
        lyricsMessage?.takeIf { it.songId == track.id }?.lrc?.takeIf { it.isNotBlank() }?.let { LyricsParser.parse(it) }.orEmpty()
    }
    // Lyrics want a finer clock than the bar: a line changes on its own time.
    val positionMs = rememberRemotePosition(remote, everyMs = if (lines.isEmpty()) 1_000L else 200L)
    val durationMs = track.durationMs
    val phoneName = DesktopConnect.connectedPhoneName() ?: "phone"

    Box(
        modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E12))
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
        AsyncImage(
            track.artworkUrl?.resizedThumbnail(240),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.2f; scaleY = 1.2f }.blur(80.dp).graphicsLayer { alpha = 0.55f },
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        Row(Modifier.fillMaxSize().padding(48.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            Column(
                Modifier.weight(1f).fillMaxHeight().widthIn(max = 520.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                AsyncImage(
                    track.artworkUrl?.resizedThumbnail(720),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)),
                )
                Spacer(Modifier.height(24.dp))
                Text("PLAYING ON ${phoneName.uppercase()}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF6482), letterSpacing = 0.8.sp)
                Spacer(Modifier.height(4.dp))
                Text(track.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.artists, fontSize = 18.sp, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(16.dp))
                ProgressLine(
                    fraction = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f,
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                )
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text(clock(positionMs), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                    Spacer(Modifier.weight(1f))
                    if (durationMs > 0) Text("-" + clock(durationMs - positionMs), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(TransportIcons.Backward, "Previous on phone", size = 52) { DesktopConnect.commandPhone(ConnectAction.PREVIOUS) }
                    Spacer(Modifier.width(18.dp))
                    RoundButton(if (remote.playing) TransportIcons.Pause else TransportIcons.Play, if (remote.playing) "Pause on phone" else "Play on phone", size = 64) {
                        DesktopConnect.commandPhone(ConnectAction.TOGGLE)
                    }
                    Spacer(Modifier.width(18.dp))
                    RoundButton(TransportIcons.Forward, "Next on phone", size = 52) { DesktopConnect.commandPhone(ConnectAction.NEXT) }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    TextPill("Play here") {
                        if (DesktopConnect.takeOverFromPhone()) onClose()
                    }
                }
            }
            Box(Modifier.weight(1.2f).fillMaxHeight()) {
                if (lines.isEmpty()) {
                    Text(
                        if (lyricsMessage?.songId == track.id) "No synced lyrics for this song" else "Lyrics will show here when the phone has them",
                        fontSize = 18.sp,
                        color = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    SyncedLyrics(lines, positionMs, onSeek = { DesktopConnect.commandPhone(ConnectAction.SEEK, it) })
                }
            }
        }
        RoundButton(TransportIcons.Collapse, "Close", size = 40, modifier = Modifier.align(Alignment.TopEnd).padding(16.dp), onClick = onClose)
    }
}

@Composable
private fun SyncedLyrics(lines: List<com.ozyern.exhale.desktop.lyrics.LyricLine>, positionMs: Long, onSeek: (Long) -> Unit) {
    val current = LyricsParser.currentIndex(lines, positionMs)
    val listState = rememberLazyListState()
    LaunchedEffect(current) {
        if (current < 0) return@LaunchedEffect
        val layout = listState.layoutInfo
        val line = layout.visibleItemsInfo.firstOrNull { it.index == current }
        if (line != null) {
            val middle = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            listState.animateScrollBy(
                (line.offset + line.size / 2 - middle).toFloat(),
                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
            )
        } else {
            listState.scrollToItem(current)
        }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = maxHeight / 2),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lines, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
                val active = index == current
                val emphasis by animateFloatAsState(if (active) 1f else 0f, spring(stiffness = Spring.StiffnessLow), label = "remote_lyric")
                Text(
                    line.text,
                    fontSize = 30.sp,
                    lineHeight = 38.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = 0.32f + 0.68f * emphasis
                            val scale = 0.96f + 0.04f * emphasis
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        }
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onSeek(line.timeMs) }
                        .padding(vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun ProgressLine(fraction: Float, modifier: Modifier) {
    val clamped = fraction.coerceIn(0f, 1f)
    Canvas(modifier) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(Color.White.copy(alpha = 0.18f), cornerRadius = radius)
        drawRoundRect(Color.White.copy(alpha = 0.85f), size = Size(size.width * clamped, size.height), cornerRadius = radius)
    }
}

@Composable
private fun RoundButton(icon: ImageVector, description: String, size: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = Color.White, modifier = Modifier.size((size * 0.55f).dp))
    }
}

@Composable
private fun TextPill(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) { Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
}

internal fun clock(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
