/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.connect.ConnectAction
import com.ozyern.exhale.connect.ConnectMessage
import com.ozyern.exhale.connect.ConnectStatus
import com.ozyern.exhale.connect.positionAt
import com.ozyern.exhale.phoneconnect.PhoneConnect
import com.ozyern.exhale.ui.ios.compat.Icon
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.ios.foundation.iosGlass
import com.ozyern.exhale.ui.utils.bounceClick
import kotlinx.coroutines.delay

/** Height of [OtherDevicePill], for the space the screens keep clear above the dock. */
val OtherDevicePillHeight = 56.dp

/**
 * Whether the paired PC's playback is worth a pill over the dock: it has a song, and it is
 * playing or the phone has nothing of its own to show.
 */
@Composable
fun rememberShowsOtherDevice(): Boolean {
    val status by PhoneConnect.status.collectAsStateWithLifecycle()
    val pc by PhoneConnect.pc.collectAsStateWithLifecycle()
    val phoneSong = LocalPlayerConnection.current?.mediaMetadata?.collectAsStateWithLifecycle()?.value
    val remote = pc
    return status is ConnectStatus.Connected && remote?.track != null && (remote.playing || phoneSong == null)
}

/**
 * What the paired PC is playing, live: its song, "On <PC>" with the time, a hairline of progress
 * that moves with the song, play/pause for the PC, and "Play here" to carry the song on on this
 * phone. Tapping it opens the PC's song large, with its lyrics in step.
 */
@Composable
fun OtherDevicePill(
    visible: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pc by PhoneConnect.pc.collectAsStateWithLifecycle()
    val current = pc?.takeIf { visible && it.track != null }
    // Kept through the exit, so the pill leaves with what it showed rather than going blank.
    var lastShown by remember { mutableStateOf<ConnectMessage.NowPlaying?>(null) }
    SideEffect { if (current != null) lastShown = current }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = 500f)) { it / 2 } + fadeIn(tween(180)),
        exit = slideOutVertically(tween(180)) { it / 2 } + fadeOut(tween(140)),
        modifier = modifier,
    ) {
        val state = current ?: lastShown ?: return@AnimatedVisibility
        PillContent(state, PhoneConnect.pcName() ?: "PC", onOpen)
    }
}

@Composable
private fun PillContent(remote: ConnectMessage.NowPlaying, deviceName: String, onOpen: () -> Unit) {
    val track = remote.track ?: return
    val shape = RoundedCornerShape(percent = 50)
    // The position moves on once a second, from the PC's last word, without asking it again.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(remote) {
        now = System.currentTimeMillis()
        while (remote.playing) {
            delay(1_000L - now % 1_000L)
            now = System.currentTimeMillis()
        }
    }
    val positionMs = remote.positionAt(now)
    val durationMs = track.durationMs
    val label = IosTheme.colors.label
    val secondary = IosTheme.colors.secondaryLabel

    Box(
        Modifier
            .fillMaxWidth()
            .height(OtherDevicePillHeight)
            .iosGlass(shape)
            .clip(shape)
            .bounceClick(onClick = onOpen),
    ) {
        Row(
            Modifier.fillMaxWidth().height(OtherDevicePillHeight).padding(start = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(IosTheme.colors.secondarySystemFill),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text(
                    track.title,
                    style = IosTheme.typography.subheadline,
                    fontWeight = FontWeight.SemiBold,
                    color = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "On $deviceName · ${formatTime(positionMs)}" + if (durationMs > 0) " / ${formatTime(durationMs)}" else "",
                    style = IosTheme.typography.caption,
                    color = secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PillButton(
                description = "Play here",
                onClick = { PhoneConnect.takeOverFromPc() },
            ) {
                Text("Play here", style = IosTheme.typography.caption, fontWeight = FontWeight.SemiBold, color = label)
            }
            PillButton(
                description = if (remote.playing) "Pause on $deviceName" else "Play on $deviceName",
                onClick = { PhoneConnect.commandPc(ConnectAction.TOGGLE) },
            ) {
                AnimatedContent(
                    targetState = remote.playing,
                    transitionSpec = { (fadeIn(tween(150)) + scaleIn(tween(180), initialScale = 0.7f)) togetherWith fadeOut(tween(90)) },
                    label = "otherDevicePlayPause",
                ) { playing ->
                    Icon(
                        painterResource(if (playing) R.drawable.pause else R.drawable.play),
                        contentDescription = null,
                        tint = label,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
        // The song's progress as a hairline along the foot of the pill.
        val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        val rail = secondary.copy(alpha = 0.25f)
        Canvas(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 5.dp)
                .height(2.dp),
        ) {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(rail, cornerRadius = radius)
            drawRoundRect(label, size = Size(size.width * fraction, size.height), topLeft = Offset.Zero, cornerRadius = radius)
        }
    }
}

@Composable
private fun PillButton(description: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .height(44.dp)
            .padding(horizontal = 2.dp)
            .clip(CircleShape)
            .bounceClick(onClick = onClick)
            .padding(horizontal = 10.dp)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { content() }
}

private fun formatTime(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
