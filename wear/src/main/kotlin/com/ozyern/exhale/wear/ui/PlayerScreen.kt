/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.wear.NowPlaying
import com.ozyern.exhale.wear.R
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/** Colours the watch player is drawn in. */
internal object WearColors {
    val Night = Color(0xFF0B0E2A)
    val Deep = Color(0xFF1B2A8C)
    val Secondary = Color(0xFFB9CBFF)
}

/**
 * Now Playing: the artwork in the middle on its own blurred colours, the song under it, close and
 * lyrics at the top beside the time, and previous / play-pause / next along the foot, the play
 * button ringed by the song's progress.
 */
@Composable
fun PlayerScreen(
    nowPlaying: NowPlaying?,
    artwork: Bitmap?,
    phoneReachable: Boolean,
    onClose: () -> Unit,
    onLyrics: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val round = LocalConfiguration.current.isScreenRound
    BoxWithConstraints(Modifier.fillMaxSize().background(WearColors.Night)) {
        val shape = ScreenShape(maxWidth, maxHeight, round)
        ArtworkBackdrop(artwork)

        // Top row: close, the time, lyrics.
        val topY = maxHeight * 0.17f
        val topButton = maxWidth * 0.2f
        val topSide = shape.sideOffset(topY, topButton)
        ClockText(Modifier.align(Alignment.TopCenter).offset(y = topY - 9.dp))
        GlassButton(
            onClick = onClose,
            contentDescription = stringResource(R.string.close),
            size = topButton,
            modifier = Modifier.placeAt(maxWidth / 2 - topSide, topY, topButton),
        ) { GlyphIcon(Glyph.Close, topButton * 0.42f) }
        GlassButton(
            onClick = onLyrics,
            contentDescription = stringResource(R.string.lyrics),
            size = topButton,
            enabled = nowPlaying != null,
            modifier = Modifier.placeAt(maxWidth / 2 + topSide, topY, topButton),
        ) { GlyphIcon(Glyph.Lyrics, topButton * 0.5f) }

        // Middle: artwork and the song.
        val artSize = maxWidth * 0.36f
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = maxHeight * 0.27f)
                .padding(horizontal = shape.textInset),
        ) {
            Crossfade(artwork, animationSpec = tween(300), label = "watchArtwork") { bitmap ->
                if (bitmap != null) {
                    Image(
                        bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.artwork),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(artSize).clip(RoundedCornerShape(10.dp)),
                    )
                } else {
                    Box(Modifier.size(artSize).clip(RoundedCornerShape(10.dp)).glassBodyRect())
                }
            }
            val title = when {
                nowPlaying != null -> nowPlaying.title
                !phoneReachable -> stringResource(R.string.phone_unreachable)
                else -> stringResource(R.string.nothing_playing)
            }
            val subtitle = nowPlaying?.artist ?: stringResource(R.string.open_on_phone)
            AnimatedContent(
                targetState = title to subtitle,
                transitionSpec = { fadeIn(tween(240, delayMillis = 80)) togetherWith fadeOut(tween(120)) },
                label = "watchSong",
            ) { (songTitle, songArtist) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 7.dp)) {
                    BasicText(
                        songTitle,
                        maxLines = 1,
                        style = TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                        // Scrolls only while on screen; it stops when the activity stops.
                        modifier = Modifier.basicMarquee(iterations = 2, initialDelayMillis = 1500),
                    )
                    BasicText(
                        songArtist,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = WearColors.Secondary, fontSize = 14.sp, textAlign = TextAlign.Center),
                    )
                }
            }
        }

        // Foot: previous, play/pause with the progress ring, next.
        val footY = maxHeight * 0.83f
        val sideButton = maxWidth * 0.2f
        val playButton = maxWidth * 0.27f
        val footSide = shape.sideOffset(footY, sideButton)
        GlassButton(
            onClick = onPrevious,
            contentDescription = stringResource(R.string.previous),
            size = sideButton,
            enabled = nowPlaying != null,
            modifier = Modifier.placeAt(maxWidth / 2 - footSide, footY, sideButton),
        ) { GlyphIcon(Glyph.Previous, sideButton * 0.5f) }
        Box(Modifier.placeAt(maxWidth / 2, footY, playButton), contentAlignment = Alignment.Center) {
            GlassButton(
                onClick = onTogglePlay,
                contentDescription = stringResource(if (nowPlaying?.playing == true) R.string.pause else R.string.play),
                size = playButton,
                enabled = nowPlaying != null,
            ) {
                AnimatedContent(
                    targetState = nowPlaying?.playing == true,
                    transitionSpec = { (fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.7f)) togetherWith fadeOut(tween(100)) },
                    label = "watchPlayPause",
                ) { playing ->
                    GlyphIcon(if (playing) Glyph.Pause else Glyph.Play, playButton * 0.4f)
                }
            }
            if (nowPlaying != null) ProgressRing(nowPlaying, playButton)
        }
        GlassButton(
            onClick = onNext,
            contentDescription = stringResource(R.string.next),
            size = sideButton,
            enabled = nowPlaying != null,
            modifier = Modifier.placeAt(maxWidth / 2 + footSide, footY, sideButton),
        ) { GlyphIcon(Glyph.Next, sideButton * 0.5f) }
    }
}

/** Places an element of [size] with its centre at ([centreX], [centreY]). */
private fun Modifier.placeAt(centreX: Dp, centreY: Dp, size: Dp): Modifier =
    offset(x = centreX - size / 2, y = centreY - size / 2)

/** The artwork filling the screen behind everything, blurred and darkened so controls read on it. */
@Composable
private fun ArtworkBackdrop(artwork: Bitmap?) {
    Crossfade(artwork, animationSpec = tween(500), label = "watchBackdrop") { bitmap ->
        Box(Modifier.fillMaxSize()) {
            if (bitmap != null) {
                Image(
                    bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().blur(36.dp),
                )
            } else {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(WearColors.Deep, WearColors.Night))))
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.25f),
                        0.5f to Color.Black.copy(alpha = 0.15f),
                        1f to Color.Black.copy(alpha = 0.45f),
                    ),
                ),
            )
        }
    }
}

/** A rounded-rect glass placeholder for missing artwork. */
private fun Modifier.glassBodyRect(): Modifier = background(
    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.08f))),
)

/**
 * The song's progress around the play button. Stepped once a second rather than animated every
 * frame: a ring moving by a hair at 60 fps kept the watch's main processor awake for nothing.
 */
@Composable
private fun ProgressRing(nowPlaying: NowPlaying, size: Dp) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(nowPlaying) {
        now = System.currentTimeMillis()
        while (nowPlaying.playing) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    val fraction = if (nowPlaying.durationMs > 0) {
        (nowPlaying.positionAt(now).toFloat() / nowPlaying.durationMs).coerceIn(0f, 1f)
    } else 0f
    Canvas(Modifier.size(size + 6.dp)) {
        val stroke = 2.5.dp.toPx()
        val inset = stroke / 2f
        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
        drawArc(
            color = Color.White.copy(alpha = 0.18f),
            startAngle = -90f, sweepAngle = 360f, useCenter = false,
            topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke),
        )
        drawArc(
            color = Color.White,
            startAngle = -90f, sweepAngle = 360f * fraction, useCenter = false,
            topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

/** The time at the top, as the watch face shows it; redrawn once a minute, on the minute. */
@Composable
private fun ClockText(modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - now % 60_000)
            now = System.currentTimeMillis()
        }
    }
    val format = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
    BasicText(
        format.format(Date(now)),
        style = TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
        modifier = modifier,
    )
}
