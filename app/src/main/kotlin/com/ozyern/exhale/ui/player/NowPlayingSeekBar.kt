/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.player

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.playback.PlayerConnection
import com.ozyern.exhale.ui.player.controls.PlayerScrubber

/**
 * The Now Playing seek bar: the white-into-accent fill, the two times and the quality badge
 * between them. The player page and the lyrics view both show this one bar, so nothing about it
 * changes when the page does.
 */
@Composable
internal fun NowPlayingSeekBar(
    playerConnection: PlayerConnection,
    /** Where the handle is, 0..1; read in here so the playhead's tick recomposes only the bar. */
    fraction: () -> Float,
    durationMs: Long,
    showTotalDuration: Boolean,
    /** The artwork palette's accent; the fill runs from white into it. */
    accent: com.ozyern.exhale.ui.player.controls.BarGradient?,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onOpenQualitySettings: () -> Unit,
    plainTimes: Boolean = false,
) {
    val arrived = rememberBufferedFraction(playerConnection)
    PlayerScrubber(
        shown = fraction,
        durationMs = durationMs,
        showTotalDuration = showTotalDuration,
        accent = accent,
        buffered = { arrived.floatValue },
        loading = false,
        mixing = false,
        transitionWindow = null,
        onScrub = onScrub,
        onScrubFinished = onScrubFinished,
        plainTimes = plainTimes,
    ) {
        AudioQualityBadge(
            playerConnection = playerConnection,
            tint = Color.White,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 8.dp),
            onOpenQualitySettings = onOpenQualitySettings,
        )
    }
}

/** How much of the song has arrived, looked at now and then while the player is open. */
@Composable
private fun rememberBufferedFraction(connection: PlayerConnection): androidx.compose.runtime.MutableFloatState {
    val arrived = androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val open = com.ozyern.exhale.ui.component.LocalBottomSheet.current?.isCollapsed != true
    androidx.compose.runtime.LaunchedEffect(connection, open) {
        while (open) {
            val length = connection.player.duration
            arrived.floatValue = if (length > 0) (connection.player.bufferedPosition.toFloat() / length).coerceIn(0f, 1f) else 0f
            kotlinx.coroutines.delay(BUFFERED_LOOK_MS)
        }
    }
    return arrived
}

private const val BUFFERED_LOOK_MS = 600L
