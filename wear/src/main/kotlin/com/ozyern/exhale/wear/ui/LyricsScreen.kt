/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import com.ozyern.exhale.wear.NowPlaying
import com.ozyern.exhale.wear.R
import com.ozyern.exhale.wear.SongLyrics
import com.ozyern.exhale.wearlink.Lyrics
import kotlinx.coroutines.delay

/** How long the list stays where the wearer scrolled it before following the song again. */
private const val FOLLOW_AGAIN_MS = 3_000L

/**
 * The song's lyrics, the line being sung centred and bright, the rest dimmed around it. The crown
 * or a finger scrolls; a few seconds later the list goes back to following the song. Tapping a
 * line jumps the song there.
 */
@Composable
fun LyricsScreen(
    nowPlaying: NowPlaying?,
    lyrics: SongLyrics?,
    artwork: Bitmap?,
    onSeek: (Long) -> Unit,
) {
    val lines = lyrics?.takeIf { it.songId == nowPlaying?.songId }?.lines.orEmpty()
    val round = LocalConfiguration.current.isScreenRound
    BoxWithConstraints(Modifier.fillMaxSize().background(WearColors.Night)) {
        LyricsBackdrop(artwork)
        if (lines.isEmpty()) {
            BasicText(
                stringResource(R.string.no_lyrics),
                style = TextStyle(color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, textAlign = TextAlign.Center),
                modifier = Modifier.align(Alignment.Center).padding(horizontal = maxWidth * 0.15f),
            )
            return@BoxWithConstraints
        }

        // The line being sung, moved on exactly when the next one starts: no ticking in between,
        // so the watch's processor sleeps through each line.
        var current by remember(lines) { mutableIntStateOf(-1) }
        LaunchedEffect(lines, nowPlaying) {
            val playing = nowPlaying ?: return@LaunchedEffect
            while (true) {
                val position = playing.positionAt(System.currentTimeMillis())
                current = Lyrics.currentIndex(lines, position)
                if (!playing.playing) break
                val next = lines.getOrNull(current + 1) ?: break
                delay((next.timeMs - position).coerceAtLeast(16))
            }
        }

        val listState = rememberLazyListState()
        val focus = remember { FocusRequester() }
        val halfHeight = maxHeight / 2
        // When the wearer last scrolled; the list's own scrolling to follow the song does not count.
        var wearerScrolledAt by remember { mutableLongStateOf(0L) }
        var following by remember { mutableStateOf(false) }
        LaunchedEffect(listState) {
            snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
                if (scrolling && !following) wearerScrolledAt = System.currentTimeMillis()
            }
        }
        LaunchedEffect(current, wearerScrolledAt) {
            val since = System.currentTimeMillis() - wearerScrolledAt
            if (since < FOLLOW_AGAIN_MS) delay(FOLLOW_AGAIN_MS - since)
            if (current < 0) return@LaunchedEffect
            following = true
            try {
                val layout = listState.layoutInfo
                val line = layout.visibleItemsInfo.firstOrNull { it.index == current }
                if (line != null) {
                    // On screen already: glide it to the middle on a soft spring, the way the
                    // lines drift up as the song goes on.
                    val middle = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
                    listState.animateScrollBy(
                        (line.offset + line.size / 2 - middle).toFloat(),
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessVeryLow * 2.5f),
                    )
                } else {
                    // contentPadding already puts the first item at the middle, so index alone centres it.
                    listState.animateScrollToItem(current)
                }
            } finally {
                following = false
            }
        }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                horizontal = if (round) maxWidth * 0.13f else 12.dp,
                vertical = halfHeight - 20.dp,
            ),
            modifier = Modifier
                .fillMaxSize()
                .rotaryScrollable(RotaryScrollableDefaults.behavior(listState), focusRequester = focus)
                .focusRequester(focus),
        ) {
            itemsIndexed(lines, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
                val active = index == current
                // Read in the layer only: a line lighting up redraws it, never recomposes the list.
                val emphasis by animateFloatAsState(
                    if (active) 1f else 0f,
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
                    label = "lyricLine",
                )
                val sung = index < current
                BasicText(
                    line.text,
                    style = TextStyle(
                        color = Color.White,
                        fontSize = 19.sp,
                        lineHeight = 23.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val scale = 0.92f + 0.08f * emphasis
                            scaleX = scale
                            scaleY = scale
                            // Lines already sung fade further than those to come.
                            alpha = (if (sung) 0.28f else 0.4f) + (1f - (if (sung) 0.28f else 0.4f)) * emphasis
                        }
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onSeek(line.timeMs) }
                        .padding(vertical = 7.dp),
                )
            }
        }
        // The list fades out under the curve at the top and bottom.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.7f),
                    0.22f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.7f),
                ),
            ),
        )
    }
}

@Composable
private fun LyricsBackdrop(artwork: Bitmap?) {
    // The same wash as the player, so turning to the lyrics keeps the colours where they were.
    val wash = rememberArtworkWash(artwork)
    if (wash == null) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(WearColors.Deep, WearColors.Night))))
    } else {
        Image(
            wash,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
            modifier = Modifier.fillMaxSize(),
        )
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
}
