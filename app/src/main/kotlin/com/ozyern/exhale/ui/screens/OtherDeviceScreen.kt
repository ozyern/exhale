/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.ozyern.exhale.R
import com.ozyern.exhale.connect.ConnectAction
import com.ozyern.exhale.connect.ConnectMessage
import com.ozyern.exhale.connect.positionAt
import com.ozyern.exhale.phoneconnect.PhoneConnect
import com.ozyern.exhale.ui.ios.compat.Icon
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.utils.bounceClick
import com.ozyern.exhale.wearlink.LyricLine
import com.ozyern.exhale.wearlink.Lyrics
import kotlinx.coroutines.delay

/**
 * What the paired PC is playing, large: its cover over its own blurred colours, the song, live
 * progress with times, its controls, "Play here", and its lyrics in step with it, the sung line
 * bright and centred (a tap on a line seeks the PC there). Leaves by itself when the PC stops.
 */
@Composable
fun OtherDeviceScreen(navController: NavController) {
    val pc by PhoneConnect.pc.collectAsStateWithLifecycle()
    val lyricsMessage by PhoneConnect.pcLyrics.collectAsStateWithLifecycle()
    val remote = pc?.takeIf { it.track != null }
    LaunchedEffect(remote == null) { if (remote == null) navController.popBackStack() }
    remote ?: return
    val track = remote.track ?: return
    val lines = remember(lyricsMessage, track.id) {
        lyricsMessage?.takeIf { it.songId == track.id }?.let { Lyrics.parse(it.lrc) }.orEmpty()
    }
    val positionMs = rememberRemotePosition(remote, everyMs = if (lines.isEmpty()) 1_000L else 200L)
    val durationMs = track.durationMs
    val deviceName = PhoneConnect.pcName() ?: "PC"
    val dim = Color.White.copy(alpha = 0.7f)

    Box(Modifier.fillMaxSize().background(Color(0xFF0E0E12))) {
        AsyncImage(
            model = track.artworkUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.3f
                    scaleY = 1.3f
                    alpha = 0.6f
                }
                .blur(60.dp),
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))

        // Clear of the dock and its player, which stay over this screen.
        val bottomChrome = com.ozyern.exhale.LocalPlayerAwareWindowInsets.current
            .only(androidx.compose.foundation.layout.WindowInsetsSides.Bottom)
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(bottomChrome)
                .padding(horizontal = 24.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = track.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "PLAYING ON ${deviceName.uppercase()}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = Color(0xFFFF6482),
                        maxLines = 1,
                    )
                    Text(track.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artists, fontSize = 15.sp, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (lines.isEmpty()) {
                    Text(
                        if (lyricsMessage?.songId == track.id) "No synced lyrics for this song" else "Lyrics show here when the PC has them",
                        fontSize = 16.sp,
                        color = dim,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    RemoteLyrics(lines, positionMs) { PhoneConnect.commandPc(ConnectAction.SEEK, it) }
                }
            }

            Progress(if (durationMs > 0) positionMs.toFloat() / durationMs else 0f)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Text(formatClock(positionMs), fontSize = 12.sp, color = dim)
                Spacer(Modifier.weight(1f))
                if (durationMs > 0) Text("-" + formatClock(durationMs - positionMs), fontSize = 12.sp, color = dim)
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Transport(R.drawable.player_ic_player_previous, "Previous on $deviceName", 34) { PhoneConnect.commandPc(ConnectAction.PREVIOUS) }
                Transport(
                    if (remote.playing) R.drawable.pause else R.drawable.play,
                    if (remote.playing) "Pause on $deviceName" else "Play on $deviceName",
                    48,
                ) { PhoneConnect.commandPc(ConnectAction.TOGGLE) }
                Transport(R.drawable.player_ic_player_next, "Next on $deviceName", 34) { PhoneConnect.commandPc(ConnectAction.NEXT) }
            }
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.16f))
                    .bounceClick { if (PhoneConnect.takeOverFromPc()) navController.popBackStack() }
                    .padding(horizontal = 22.dp, vertical = 10.dp),
            ) { Text("Play here", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
        }
    }
}

/** The PC's position, moved on every [everyMs] from its last word. */
@Composable
private fun rememberRemotePosition(remote: ConnectMessage.NowPlaying, everyMs: Long): Long {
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

@Composable
private fun RemoteLyrics(lines: List<LyricLine>, positionMs: Long, onSeek: (Long) -> Unit) {
    val current = Lyrics.currentIndex(lines, positionMs)
    val listState = rememberLazyListState()
    LaunchedEffect(current) {
        if (current < 0) return@LaunchedEffect
        val layout = listState.layoutInfo
        val line = layout.visibleItemsInfo.firstOrNull { it.index == current }
        if (line != null) {
            // Glide the sung line to the middle, as the lines drift up through the song.
            val middle = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            listState.animateScrollBy(
                (line.offset + line.size / 2 - middle).toFloat(),
                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
            )
        } else {
            listState.scrollToItem(current)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = maxHeight / 2),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lines, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
                val emphasis by animateFloatAsState(
                    if (index == current) 1f else 0f,
                    spring(stiffness = Spring.StiffnessLow),
                    label = "remoteLyric",
                )
                Text(
                    line.text,
                    fontSize = 26.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = 0.32f + 0.68f * emphasis
                            val scale = 0.95f + 0.05f * emphasis
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .bounceClick { onSeek(line.timeMs) }
                        .padding(vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
private fun Progress(fraction: Float) {
    val clamped = fraction.coerceIn(0f, 1f)
    Canvas(Modifier.fillMaxWidth().height(5.dp)) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = radius)
        drawRoundRect(Color.White, size = Size(size.width * clamped, size.height), cornerRadius = radius)
    }
}

@Composable
private fun Transport(icon: Int, description: String, size: Int, onClick: () -> Unit) {
    Box(
        Modifier
            .size((size + 28).dp)
            .clip(CircleShape)
            .bounceClick(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(size.dp))
    }
}

private fun formatClock(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
