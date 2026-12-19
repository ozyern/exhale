/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.lyrics.Lyrics
import com.ozyern.exhale.desktop.lyrics.LyricsParser
import com.ozyern.exhale.desktop.player.SongBestPart
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.glass.GlassChip

/** The line being sung, one at a time under the title while the lyrics themselves are put away. Clicking opens them. */
@Composable
internal fun LyricTicker(lyrics: Lyrics?, position: State<Long>, offsetMs: Long, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val lines = (lyrics as? Lyrics.Synced)?.lines
    val offset by rememberUpdatedState(offsetMs)
    val line by remember(lines) {
        derivedStateOf { lines?.let { it.getOrNull(LyricsParser.currentIndex(it, position.value + offset)) }?.text?.takeIf { text -> text.isNotBlank() } }
    }
    Box(
        modifier.fillMaxWidth().height(24.dp).clipToBounds().clickable(remember { MutableInteractionSource() }, indication = null, enabled = line != null, onClick = onOpen),
        contentAlignment = Alignment.CenterStart,
    ) {
        AnimatedContent(
            targetState = line,
            transitionSpec = {
                (slideInVertically(spring(0.86f, 260f)) { it } + fadeIn(tween(260))) togetherWith (slideOutVertically(tween(220)) { -it } + fadeOut(tween(180)))
            },
            contentAlignment = Alignment.CenterStart,
            label = "lyric_ticker",
        ) { text ->
            Text(
                text.orEmpty(),
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** A jump to the part people replay most, or the first chorus, for as long as it is still to come. */
@Composable
internal fun BestPartButton(songId: String, durationMs: Long, lyrics: Lyrics?, position: State<Long>, onSeek: (Double) -> Unit, modifier: Modifier = Modifier) {
    val start by produceState<Long?>(null, songId, durationMs, lyrics) {
        value = null
        if (durationMs <= 0) return@produceState
        val lines = (lyrics as? Lyrics.Synced)?.lines.orEmpty().map { com.ozyern.exhale.bestpart.LyricLine(it.timeMs, it.text) }
        value = SongBestPart.startMs(songId, durationMs, lines)
    }
    var heard by remember(songId) { mutableStateOf(false) }
    val at = start
    val ahead by remember(at) { derivedStateOf { at != null && position.value < at - SlackMs } }
    val reached by remember(at) { derivedStateOf { at != null && position.value in (at - SlackMs)..(at + HeardMs) } }
    LaunchedEffect(reached) { if (reached) heard = true }
    AnimatedVisibility(
        visible = ahead && !heard,
        enter = fadeIn(tween(240)) + scaleIn(spring(0.6f, 300f), initialScale = 0.85f),
        exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.9f),
        modifier = modifier,
    ) {
        GlassChip("Best Part", selected = false, icon = NavIcons.MusicNote) { at?.let { onSeek(it / 1000.0) } }
    }
}

private const val SlackMs = 400L
private const val HeardMs = 20_000L
