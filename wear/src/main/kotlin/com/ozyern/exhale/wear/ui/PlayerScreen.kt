/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    val Secondary = Color(0xFFD8DEEF)
    /** The pink-red of a "playing elsewhere" line, readable on any artwork. */
    val Accent = Color(0xFFFF6482)
}

/** The volume panel closes after this long untouched. */
private const val VOLUME_PANEL_IDLE_MS = 4_000L

/** One step of the phone's media volume, about what a phone's 15-step slider moves. */
private const val PHONE_VOLUME_STEP = 1f / 15f

/** One step of the PC's 0..100 volume, as the phone passes the watch's steps on (4 a step). */
private const val PC_VOLUME_STEP = 0.04f

/** How long the output button waits on the phone before it gives up on a tap. */
private const val OUTPUT_WAIT_MS = 6_000L

/** How far the crown turns for one step of volume. */
private const val CROWN_PX_PER_STEP = 36f

/**
 * Now Playing, laid out the way a watch music player is: the artwork filling the screen behind
 * everything, softly blurred; the time; where it plays, the song and its artist; a slim progress
 * bar; large previous / play-pause / next across the middle; and at the foot, where the sound
 * goes (this phone, the PC, or the watch itself) and the lyrics. The crown sets the volume.
 *
 * Everything that moves does so with a spring or a short fade, and nothing animates on its own:
 * the progress steps once a second, so the watch's processor sleeps in between.
 */
@Composable
fun PlayerScreen(
    nowPlaying: NowPlaying?,
    artwork: Bitmap?,
    phoneReachable: Boolean,
    onLyrics: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOutput: () -> Unit,
    /** The crown turned by [steps] notches; the level to show (0..1) when it is known. */
    onVolume: (steps: Int) -> Float?,
) {
    val round = LocalConfiguration.current.isScreenRound
    val focus = remember { FocusRequester() }
    var crownAccumulated by remember { mutableFloatStateOf(0f) }
    // The volume readout: shown while the crown turns, then fades.
    var volumeLevel by remember { mutableStateOf<Float?>(null) }
    var volumeShownAt by remember { mutableLongStateOf(0L) }
    val volumeAlpha by animateFloatAsState(
        targetValue = if (volumeShownAt > 0L) 1f else 0f,
        animationSpec = tween(if (volumeShownAt > 0L) 120 else 400),
        label = "watchVolume",
    )
    LaunchedEffect(volumeShownAt) {
        if (volumeShownAt == 0L) return@LaunchedEffect
        delay(1_400)
        volumeShownAt = 0L
    }
    // The level as the phone (or the watch's own player) last reported it.
    LaunchedEffect(nowPlaying?.volume) { nowPlaying?.volume?.let { volumeLevel = it } }
    // The volume panel, from the button at the foot; it closes by itself once left alone.
    var volumeOpen by remember { mutableStateOf(false) }
    var volumeTouchedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(volumeOpen, volumeTouchedAt) {
        if (!volumeOpen) return@LaunchedEffect
        delay(VOLUME_PANEL_IDLE_MS)
        volumeOpen = false
    }
    /**
     * [steps] of volume from the crown or the panel. The new level shows at once: the watch's own
     * player knows it; for the phone or the PC it is stepped here and corrected by their report.
     */
    fun stepVolume(steps: Int) {
        val step = if (nowPlaying?.device.isNullOrEmpty()) PHONE_VOLUME_STEP else PC_VOLUME_STEP
        val known = onVolume(steps)
        volumeLevel = known ?: ((volumeLevel ?: nowPlaying?.volume ?: 0.5f) + steps * step).coerceIn(0f, 1f)
        volumeTouchedAt = System.currentTimeMillis()
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(WearColors.Night)
            .onRotaryScrollEvent { event ->
                if (nowPlaying == null) return@onRotaryScrollEvent false
                crownAccumulated += event.verticalScrollPixels
                val steps = (crownAccumulated / CROWN_PX_PER_STEP).toInt()
                if (steps != 0) {
                    crownAccumulated -= steps * CROWN_PX_PER_STEP
                    stepVolume(steps)
                    // The panel shows the level itself; the edge readout is for the player alone.
                    if (!volumeOpen) volumeShownAt = System.currentTimeMillis()
                }
                true
            }
            .focusRequester(focus)
            .focusable(),
    ) {
        val shape = ScreenShape(maxWidth, maxHeight, round)
        ArtworkBackdrop(artwork)

        ClockText(Modifier.align(Alignment.TopCenter).offset(y = maxHeight * 0.07f))

        // The song: where it plays, its title and artist, and its progress.
        val barWidth = maxWidth * 0.54f
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = maxHeight * 0.17f)
                .padding(horizontal = shape.textInset + 4.dp),
        ) {
            SongHeader(nowPlaying, phoneReachable)
            Spacer(Modifier.height(8.dp))
            if (nowPlaying != null) {
                ProgressBar(nowPlaying, Modifier.width(barWidth))
            }
        }

        // Transport across the middle.
        val transportY = maxHeight * 0.6f
        val playSize = maxWidth * 0.3f
        val skipSize = maxWidth * 0.2f
        val skipOffset = maxWidth * 0.29f
        TransportButton(
            onClick = onPrevious,
            description = stringResource(R.string.previous),
            enabled = nowPlaying != null,
            size = skipSize,
            modifier = Modifier.placeAt(maxWidth / 2 - skipOffset, transportY, skipSize),
        ) { GlyphIcon(Glyph.Previous, skipSize * 0.56f) }
        GlassButton(
            onClick = onTogglePlay,
            contentDescription = stringResource(if (nowPlaying?.playing == true) R.string.pause else R.string.play),
            size = playSize,
            enabled = nowPlaying != null,
            modifier = Modifier.placeAt(maxWidth / 2, transportY, playSize),
        ) {
            AnimatedContent(
                targetState = nowPlaying?.playing == true,
                transitionSpec = {
                    (fadeIn(tween(140)) + scaleIn(spring(dampingRatio = 0.6f, stiffness = 700f), initialScale = 0.6f)) togetherWith
                        fadeOut(tween(90))
                },
                label = "watchPlayPause",
            ) { playing ->
                GlyphIcon(if (playing) Glyph.Pause else Glyph.Play, playSize * 0.42f)
            }
        }
        if (nowPlaying?.buffering == true) BufferingRing(playSize, Modifier.placeAt(maxWidth / 2, transportY, playSize + 8.dp))
        TransportButton(
            onClick = onNext,
            description = stringResource(R.string.next),
            enabled = nowPlaying != null && nowPlaying.hasNext,
            size = skipSize,
            modifier = Modifier.placeAt(maxWidth / 2 + skipOffset, transportY, skipSize),
        ) { GlyphIcon(Glyph.Next, skipSize * 0.56f) }

        // The foot: where the sound goes, and the lyrics.
        val footY = maxHeight * 0.85f
        val footButton = maxWidth * 0.17f
        val footSide = shape.sideOffset(footY, footButton).coerceAtMost(maxWidth * 0.2f)
        val outputGlyph = when {
            nowPlaying?.watchSpeaker == true -> Glyph.Watch
            !nowPlaying?.device.isNullOrEmpty() -> Glyph.Computer
            else -> Glyph.Phone
        }
        // A tap waits on the phone; until where it plays changes, a ring shows the tap was taken.
        var outputPending by remember { mutableStateOf(false) }
        LaunchedEffect(outputGlyph) { outputPending = false }
        LaunchedEffect(outputPending) {
            if (!outputPending) return@LaunchedEffect
            delay(OUTPUT_WAIT_MS)
            outputPending = false
        }
        GlassButton(
            onClick = {
                outputPending = true
                onOutput()
            },
            contentDescription = when {
                nowPlaying?.watchSpeaker == true -> stringResource(R.string.play_on_phone)
                !nowPlaying?.device.isNullOrEmpty() -> stringResource(R.string.play_on_phone)
                else -> stringResource(R.string.play_on_watch)
            },
            size = footButton,
            enabled = nowPlaying != null && !outputPending,
            modifier = Modifier.placeAt(maxWidth / 2 - footSide, footY, footButton),
        ) {
            Crossfade(outputGlyph, animationSpec = tween(220), label = "watchOutput") { glyph ->
                GlyphIcon(glyph, footButton * 0.52f, tint = if (glyph == Glyph.Watch) WearColors.Accent else Color.White)
            }
        }
        if (outputPending) BufferingRing(footButton, Modifier.placeAt(maxWidth / 2 - footSide, footY, footButton + 6.dp))
        GlassButton(
            onClick = onLyrics,
            contentDescription = stringResource(R.string.lyrics),
            size = footButton,
            enabled = nowPlaying != null,
            modifier = Modifier.placeAt(maxWidth / 2 + footSide, footY, footButton),
        ) { GlyphIcon(Glyph.Lyrics, footButton * 0.5f) }
        // Between them, lowest on the screen: the volume.
        GlassButton(
            onClick = {
                volumeOpen = true
                volumeTouchedAt = System.currentTimeMillis()
            },
            contentDescription = stringResource(R.string.volume),
            size = footButton,
            enabled = nowPlaying != null,
            modifier = Modifier.placeAt(maxWidth / 2, maxHeight * 0.9f, footButton),
        ) { GlyphIcon(Glyph.Volume, footButton * 0.5f) }

        // The volume while the crown turns: an arc along the right edge, as the system draws it.
        if (volumeAlpha > 0.01f) {
            VolumeIndicator(level = volumeLevel, round = round, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = volumeAlpha })
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = volumeOpen,
            enter = fadeIn(tween(160)) + scaleIn(spring(dampingRatio = 0.8f, stiffness = 500f), initialScale = 0.92f),
            exit = fadeOut(tween(140)) + androidx.compose.animation.scaleOut(tween(140), targetScale = 0.96f),
        ) {
            VolumePanel(
                level = volumeLevel,
                onStep = ::stepVolume,
                onClose = { volumeOpen = false },
            )
        }
    }
}

/**
 * The volume over the player: the level as a ring with its percentage, and large − and + either
 * side. The crown turns it too. A tap anywhere else closes it.
 */
@Composable
private fun VolumePanel(level: Float?, onStep: (Int) -> Unit, onClose: () -> Unit) {
    val eased by animateFloatAsState(level ?: 0f, spring(dampingRatio = 0.9f, stiffness = 500f), label = "watchVolumePanel")
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        val ring = maxWidth * 0.5f
        val centreY = maxHeight * 0.5f
        Canvas(Modifier.placeAt(maxWidth / 2, centreY, ring).size(ring)) {
            val stroke = 7.dp.toPx()
            val inset = stroke / 2
            val arc = Size(size.width - stroke, size.height - stroke)
            // A 270° ring open at the foot, filling clockwise from the lower left.
            drawArc(Color.White.copy(alpha = 0.2f), 135f, 270f, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
            if (level != null) {
                drawArc(WearColors.Accent, 135f, 270f * eased, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.Center),
        ) {
            GlyphIcon(Glyph.Volume, 18.dp)
            BasicText(
                level?.let { "${kotlin.math.round(it.coerceIn(0f, 1f) * 100f).toInt()}%" } ?: "–",
                style = TextStyle(color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
            )
        }
        val button = maxWidth * 0.2f
        val side = maxWidth * 0.36f
        GlassButton(
            onClick = { onStep(-1) },
            contentDescription = "Volume down",
            size = button,
            modifier = Modifier.placeAt(maxWidth / 2 - side, centreY, button),
        ) { BasicText("−", style = TextStyle(color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)) }
        GlassButton(
            onClick = { onStep(1) },
            contentDescription = "Volume up",
            size = button,
            modifier = Modifier.placeAt(maxWidth / 2 + side, centreY, button),
        ) { BasicText("+", style = TextStyle(color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)) }
    }
}

/** Where it plays, then the title (scrolling when long) and the artist; slides on a change of song. */
@Composable
private fun SongHeader(nowPlaying: NowPlaying?, phoneReachable: Boolean) {
    val place = when {
        nowPlaying == null -> null
        nowPlaying.watchSpeaker -> stringResource(R.string.on_this_watch)
        nowPlaying.device.isNotEmpty() -> stringResource(R.string.on_device, nowPlaying.device)
        else -> null
    }
    val title = when {
        nowPlaying != null -> nowPlaying.title
        !phoneReachable -> stringResource(R.string.phone_unreachable)
        else -> stringResource(R.string.nothing_playing)
    }
    val subtitle = nowPlaying?.artist ?: stringResource(R.string.open_on_phone)
    AnimatedContent(
        targetState = Triple(place, title, subtitle),
        transitionSpec = {
            (slideInVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) { it / 3 } + fadeIn(tween(220, delayMillis = 60))) togetherWith
                (slideOutVertically(tween(160)) { -it / 4 } + fadeOut(tween(120)))
        },
        label = "watchSong",
    ) { (songPlace, songTitle, songArtist) ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (songPlace != null) {
                BasicText(
                    songPlace.uppercase(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = WearColors.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, textAlign = TextAlign.Center),
                )
            }
            BasicText(
                songTitle,
                maxLines = 1,
                style = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                // Scrolls only while on screen; it stops when the activity stops.
                modifier = Modifier.basicMarquee(iterations = 2, initialDelayMillis = 1500),
            )
            BasicText(
                songArtist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = WearColors.Secondary.copy(alpha = 0.8f), fontSize = 14.sp, textAlign = TextAlign.Center),
            )
        }
    }
}

/**
 * A slim capsule of progress, the elapsed part bright. Stepped once a second: on a bar this short a
 * second of a song is under a pixel, so animating it every frame would keep the watch awake for
 * nothing.
 */
@Composable
private fun ProgressBar(nowPlaying: NowPlaying, modifier: Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(nowPlaying) {
        now = System.currentTimeMillis()
        while (nowPlaying.playing) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    val stepped = if (nowPlaying.durationMs > 0) {
        (nowPlaying.positionAt(now).toFloat() / nowPlaying.durationMs).coerceIn(0f, 1f)
    } else 0f
    // A second's step is under a pixel, so it just steps: animating it would keep the watch drawing
    // every frame. A seek or a new song, a real jump, lands with a spring instead.
    val tick = if (nowPlaying.durationMs > 0) 2_000f / nowPlaying.durationMs else 1f
    val last = remember { floatArrayOf(stepped) }
    val jumped = kotlin.math.abs(stepped - last[0]) > tick
    last[0] = stepped
    val target by animateFloatAsState(
        targetValue = stepped,
        animationSpec = if (jumped) spring(dampingRatio = 0.9f, stiffness = 400f) else androidx.compose.animation.core.snap(),
        label = "watchProgress",
    )
    Canvas(modifier.height(4.dp)) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(Color.White.copy(alpha = 0.22f), cornerRadius = radius)
        drawRoundRect(Color.White, size = Size(size.width * target, size.height), cornerRadius = radius)
    }
}

/** A skip button: just the glyph, no plate, sinking a little under the finger. */
@Composable
private fun TransportButton(
    onClick: () -> Unit,
    description: String,
    enabled: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) 0.82f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "watchSkipPress",
    )
    Box(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = press
                scaleY = press
                alpha = if (enabled) 1f else 0.35f
            }
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** A short arc chasing round the play button while the song is loading. */
@Composable
private fun BufferingRing(size: Dp, modifier: Modifier) {
    val turn = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            turn.snapTo(0f)
            turn.animateTo(360f, tween(1_100, easing = FastOutSlowInEasing))
        }
    }
    Canvas(modifier.size(size)) {
        val stroke = 2.dp.toPx()
        drawArc(
            Color.White.copy(alpha = 0.85f),
            startAngle = turn.value - 90f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(this.size.width - stroke, this.size.height - stroke),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

/** The volume as an arc hugging the right edge, filled to [level]; a speaker alone when unknown. */
@Composable
private fun VolumeIndicator(level: Float?, round: Boolean, modifier: Modifier) {
    val eased by animateFloatAsState(level ?: 0f, spring(dampingRatio = 0.9f, stiffness = 500f), label = "watchVolumeLevel")
    Box(modifier) {
        if (level != null) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 5.dp.toPx()
                val inset = stroke / 2 + 3.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                val sweep = 70f
                // From the lower right, up the right edge.
                val start = 35f
                if (round) {
                    drawArc(Color.White.copy(alpha = 0.25f), start, -sweep, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    drawArc(WearColors.Accent, start, -sweep * eased, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                } else {
                    val x = size.width - inset
                    val top = size.height * 0.3f
                    val bottom = size.height * 0.7f
                    drawLine(Color.White.copy(alpha = 0.25f), Offset(x, bottom), Offset(x, top), stroke, StrokeCap.Round)
                    drawLine(WearColors.Accent, Offset(x, bottom), Offset(x, bottom - (bottom - top) * eased), stroke, StrokeCap.Round)
                }
            }
        }
        Box(
            Modifier.align(Alignment.CenterEnd).padding(end = 18.dp).size(26.dp),
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(Glyph.Volume, 18.dp) }
    }
}

/** Places an element of [size] with its centre at ([centreX], [centreY]). */
private fun Modifier.placeAt(centreX: Dp, centreY: Dp, size: Dp): Modifier =
    offset(x = centreX - size / 2, y = centreY - size / 2)

/**
 * The artwork filling the screen behind everything as a soft wash of its colours (see
 * [rememberArtworkWash]), darkened at the top for the time and toward the foot for the controls.
 */
@Composable
private fun ArtworkBackdrop(artwork: Bitmap?) {
    val wash = rememberArtworkWash(artwork)
    Crossfade(wash, animationSpec = tween(700), label = "watchBackdrop") { image ->
        Box(Modifier.fillMaxSize()) {
            if (image != null) {
                Image(
                    image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(WearColors.Deep, WearColors.Night))))
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.4f),
                        0.4f to Color.Black.copy(alpha = 0.18f),
                        1f to Color.Black.copy(alpha = 0.62f),
                    ),
                ),
            )
        }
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
        style = TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
        modifier = modifier,
    )
}
