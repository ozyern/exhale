/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.lyrics.Lyrics
import com.ozyern.exhale.desktop.lyrics.LyricsRepository
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.player.SongBestPart
import com.ozyern.exhale.desktop.ui.AppShortcuts
import com.ozyern.exhale.desktop.ui.AudioOutputMenu
import com.ozyern.exhale.desktop.ui.BenchAction
import com.ozyern.exhale.desktop.ui.Command
import com.ozyern.exhale.desktop.ui.CoverInk
import com.ozyern.exhale.desktop.ui.LoadingRing
import com.ozyern.exhale.desktop.ui.LocalWindowState
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.fillIcon
import com.ozyern.exhale.desktop.ui.formatTime
import com.ozyern.exhale.desktop.ui.glass.LiquidSegmented
import com.ozyern.exhale.desktop.ui.glass.LiquidToggle
import com.ozyern.exhale.desktop.ui.glass.glassPlate
import com.ozyern.exhale.desktop.ui.rememberCoverInk
import com.ozyern.exhale.desktop.ui.rememberPosition
import com.ozyern.exhale.innertube.models.SongItem
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What was just asked of the picture, shown in the middle of it for a moment. */
internal class Burst(val icon: ImageVector, val text: String? = null)

/** The keys that mean something of their own over a picture. */
internal object VideoKeys {
    val bursts = MutableSharedFlow<Burst>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    fun run(command: Command, player: DesktopPlayer): Boolean {
        when (command) {
            Command.PlayPause -> playPause(player)
            Command.SeekForward -> seek(player, AppSettings.current.seekStepSeconds)
            Command.SeekBack -> seek(player, -AppSettings.current.seekStepSeconds)
            Command.VideoForward -> seek(player, 10)
            Command.VideoBack -> seek(player, -10)
            Command.VideoLouder, Command.VolumeUp -> volume(player, 5)
            Command.VideoQuieter, Command.VolumeDown -> volume(player, -5)
            Command.VideoFullscreen -> AppShortcuts.run?.invoke(Command.Fullscreen)
            Command.VideoCaptions -> AppSettings.update { it.copy(videoCaptions = !it.videoCaptions) }
            Command.VideoFill -> AppSettings.update { it.copy(videoFill = !it.videoFill) }
            Command.VideoPip -> VideoPip.open = true
            else -> return false
        }
        return true
    }

    fun playPause(player: DesktopPlayer) {
        bursts.tryEmit(Burst(if (player.state.value.isPlaying) TransportIcons.Pause else TransportIcons.Play))
        player.togglePlayPause()
    }

    private fun seek(player: DesktopPlayer, seconds: Int) {
        bursts.tryEmit(Burst(if (seconds > 0) TransportIcons.Forward else TransportIcons.Backward, "${if (seconds > 0) "+" else "−"}${abs(seconds)} s"))
        player.seekBy(seconds.toDouble())
    }

    fun volume(player: DesktopPlayer, by: Int) {
        val next = (player.state.value.volume + by).coerceIn(0, 100)
        bursts.tryEmit(Burst(if (next == 0) TransportIcons.VolumeOff else TransportIcons.VolumeUp, "$next%"))
        player.setVolume(next)
    }
}

private const val HideAfterMs = 2_500L
private val PlateBase = Color(0xA8141417)
private val PlateGap = 24.dp

/**
 * The controls over the picture: two capsules at the top and a dock at the foot, nothing between them. They
 * leave after two and a half still seconds, the pointer with them, and stay for as long as the song is
 * paused, the pointer is on them or something they opened is.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun VideoControls(
    state: PlayerState,
    song: SongItem,
    player: DesktopPlayer,
    onClose: () -> Unit,
    openSheet: Boolean = false,
    onPointer: (shown: Boolean) -> Unit,
) {
    val settings by AppSettings.state.collectAsState()
    val hover = remember { MutableInteractionSource() }
    val over by hover.collectIsHoveredAsState()
    var sheet by remember { mutableStateOf(openSheet) }
    BenchAction("video sheet") { sheet = !sheet }
    var menu by remember { mutableStateOf(false) }
    var outputs by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    val moved = remember { Channel<Unit>(Channel.CONFLATED) }
    var shown by remember { mutableStateOf(true) }
    val held = over || sheet || menu || outputs || scrubbing || !state.isPlaying
    LaunchedEffect(held) {
        while (true) {
            shown = true
            if (held) awaitCancellation()
            while (withTimeoutOrNull(HideAfterMs) { moved.receive() } != null) { /* moved again */ }
            shown = false
            moved.receive()
        }
    }
    LaunchedEffect(shown) { onPointer(shown) }
    val lyrics by produceState<Lyrics?>(null, song.id, state.durationSeconds > 0) {
        value = null
        LyricsRepository.updates(song, state.durationSeconds.toInt()).collect { value = it }
    }
    val window = LocalWindowState.current
    val fullscreen = window?.placement == WindowPlacement.Fullscreen
    fun toggleFullscreen() {
        window?.placement = if (fullscreen) WindowPlacement.Floating else WindowPlacement.Fullscreen
    }
    val full by rememberUpdatedState(::toggleFullscreen)

    Box(
        Modifier
            .fillMaxSize()
            .onPointerEvent(PointerEventType.Move) { moved.trySend(Unit) }
            .onPointerEvent(PointerEventType.Scroll) {
                val change = it.changes.first()
                if (!change.isConsumed && change.scrollDelta.y != 0f) VideoKeys.volume(player, if (change.scrollDelta.y < 0f) 4 else -4)
            }
            .pointerInput(Unit) {
                // Acted on at once: waiting to see whether a second click follows made every pause late.
                var last = 0L
                awaitEachGesture {
                    awaitFirstDown()
                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                    moved.trySend(Unit)
                    if (sheet) {
                        sheet = false
                        return@awaitEachGesture
                    }
                    VideoKeys.playPause(player)
                    if (up.uptimeMillis - last < 320L) {
                        last = 0L
                        full()
                    } else {
                        last = up.uptimeMillis
                    }
                }
            },
    ) {
        Scrim(shown)
        val lift by animateDpAsState(if (shown) 152.dp else 44.dp, spring(0.86f, 320f), label = "caption_lift")
        if (settings.videoCaptions) Captions(lyrics, player, Modifier.align(Alignment.BottomCenter).padding(bottom = lift, start = 40.dp, end = 40.dp))
        CentreBurst(Modifier.align(Alignment.Center))
        if (state.isLoading || state.isBuffering) {
            Box(Modifier.align(Alignment.Center).size(64.dp).glassPlate(CircleShape, base = PlateBase), contentAlignment = Alignment.Center) {
                LoadingRing(Modifier.size(28.dp), color = Color.White, stroke = 2.5.dp)
            }
        }

        Cluster(shown, up = true, Modifier.align(Alignment.TopStart).padding(start = PlateGap, top = 18.dp)) {
            Row(
                Modifier.hoverable(hover).height(46.dp).widthIn(max = 420.dp).glassPlate(CircleShape, base = PlateBase).padding(start = 5.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(TransportIcons.Collapse, "Close the player", hover, onClick = onClose)
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(song.title, fontSize = 13.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val artist = song.artists.joinToString { it.name }
                    if (artist.isNotBlank()) Text(artist, fontSize = 11.5.sp, lineHeight = 14.sp, color = Color.White.copy(alpha = 0.66f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                playingHeight(state.streamInfo)?.let { height ->
                    Text(
                        heightTag(height)?.takeIf { it == "4K" } ?: "${height}p",
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.padding(start = 12.dp).clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }

        Cluster(shown, up = true, Modifier.align(Alignment.TopEnd).padding(end = PlateGap, top = 18.dp)) {
            Row(
                Modifier.hoverable(hover).height(46.dp).glassPlate(CircleShape, base = PlateBase).padding(horizontal = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(NavIcons.New, "Back to the song", hover) { player.setVideoMode(false) }
                if (lyrics is Lyrics.Synced) {
                    Glyph(TransportIcons.Lyrics, if (settings.videoCaptions) "Hide the lyrics" else "Show the lyrics", hover, faint = !settings.videoCaptions) {
                        AppSettings.update { it.copy(videoCaptions = !it.videoCaptions) }
                    }
                }
                Glyph(PipIcon, "Picture in picture", hover) { VideoPip.open = true }
                if (window != null) Glyph(if (fullscreen) NavIcons.FullscreenExit else NavIcons.Fullscreen, if (fullscreen) "Leave full screen" else "Full screen", hover, size = 22.dp, onClick = ::toggleFullscreen)
            }
        }

        Cluster(shown, up = false, Modifier.align(Alignment.BottomCenter).padding(start = PlateGap, end = PlateGap, bottom = 24.dp)) {
            Column(
                Modifier.hoverable(hover).widthIn(max = 720.dp).fillMaxWidth().glassPlate(RoundedCornerShape(24.dp), base = PlateBase).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
            ) {
                Timeline(state, player, song, lyrics, onScrub = { scrubbing = it })
                Box(Modifier.fillMaxWidth().height(48.dp)) {
                    Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                        Volume(state, player, hover)
                        var known by remember { mutableStateOf(player.knownOutputs) }
                        LaunchedEffect(outputs) { if (outputs) known = withContext(Dispatchers.IO) { player.audioOutputs() } }
                        Box {
                            Glyph(TransportIcons.AirPlay, "Sound output", hover) { outputs = true }
                            AudioOutputMenu(player, known, expanded = outputs, onDismiss = { outputs = false })
                        }
                    }
                    Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Glyph(TransportIcons.Previous, "Previous", hover, size = 22.dp, onClick = player::previous)
                        Glyph(TransportIcons.Back10, "Back ten seconds", hover, size = 24.dp) { player.seekBy(-10.0) }
                        Glyph(
                            if (state.isPlaying) TransportIcons.Pause else TransportIcons.Play,
                            if (state.isPlaying) "Pause" else "Play",
                            hover,
                            size = 32.dp,
                            room = 46.dp,
                            onClick = player::togglePlayPause,
                        )
                        Glyph(TransportIcons.Forward10, "Forward ten seconds", hover, size = 24.dp) { player.seekBy(10.0) }
                        Glyph(TransportIcons.Next, "Next", hover, size = 22.dp, enabled = state.hasNext, onClick = player::next)
                    }
                    Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(NavIcons.Settings, "Picture settings", hover) { sheet = !sheet }
                        Box {
                            Glyph(NavIcons.More, "More", hover) { menu = true }
                            PlayerMenu(song, state, player, expanded = menu, onDismiss = { menu = false })
                        }
                    }
                }
            }
        }
        SettingsSheet(sheet, state, player, settings, hover) { sheet = false }
    }
}

@Composable
private fun Captions(lyrics: Lyrics?, player: DesktopPlayer, modifier: Modifier) {
    val position by player.rememberPosition()
    VideoCaptions(lyrics, (position * 1000).toLong(), modifier)
}

/** Only while the controls are out, and only as dark as white type over a bright picture needs. */
@Composable
private fun BoxScope.Scrim(shown: Boolean) {
    val dark by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 180 else 320), label = "video_scrim")
    if (dark <= 0.004f) return
    val ink = Color.Black.copy(alpha = 0.42f)
    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(130.dp).graphicsLayer { alpha = dark }.background(Brush.verticalGradient(listOf(ink, Color.Transparent))))
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(230.dp).graphicsLayer { alpha = dark }.background(Brush.verticalGradient(listOf(Color.Transparent, ink))))
}

@Composable
private fun Cluster(shown: Boolean, up: Boolean, modifier: Modifier, content: @Composable () -> Unit) = AnimatedVisibility(
    visible = shown,
    enter = fadeIn(tween(160)) + slideInVertically(spring(0.86f, 460f)) { if (up) -it / 2 else it / 3 },
    exit = fadeOut(tween(280)) + slideOutVertically(tween(300)) { if (up) -it / 3 else it / 4 },
    modifier = modifier,
) { content() }

@Composable
private fun CentreBurst(modifier: Modifier) {
    var burst by remember { mutableStateOf<Burst?>(null) }
    val life = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        VideoKeys.bursts.collectLatest {
            burst = it
            life.snapTo(0f)
            life.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
            burst = null
        }
    }
    val now = burst ?: return
    Column(
        modifier
            .graphicsLayer {
                val t = life.value
                scaleX = 0.78f + 0.34f * t
                scaleY = scaleX
                alpha = if (t < 0.45f) 1f else 1f - (t - 0.45f) / 0.55f
            }
            .size(92.dp)
            .glassPlate(CircleShape, base = PlateBase),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(now.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(if (now.text == null) 42.dp else 32.dp))
        now.text?.let { Text(it, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
    }
}

/** The song from end to end. With the captions, the only part read again as the time moves. */
@Composable
private fun Timeline(state: PlayerState, player: DesktopPlayer, song: SongItem, lyrics: Lyrics?, onScrub: (Boolean) -> Unit) {
    val position by player.rememberPosition()
    val buffered by player.buffered.collectAsState()
    val duration = state.durationSeconds.coerceAtLeast(0.0)
    val lines = remember(lyrics) { (lyrics as? Lyrics.Synced)?.lines.orEmpty().map { com.ozyern.exhale.bestpart.LyricLine(it.timeMs, it.text) } }
    val best by produceState<Long?>(null, song.id, duration > 0, lines) {
        value = null
        if (duration > 0) value = runCatching { SongBestPart.startMs(song.id, (duration * 1000).toLong(), lines) }.getOrNull()
    }
    fun share(of: Double) = if (duration > 0) (of / duration).toFloat().coerceIn(0f, 1f) else 0f
    Row(verticalAlignment = Alignment.CenterVertically) {
        Time(formatTime(position), Alignment.CenterStart)
        OverlayScrubber(
            progress = share(position),
            buffered = share(buffered),
            enabled = duration > 0,
            onSeek = { player.seekTo(it * duration) },
            onScrub = onScrub,
            modifier = Modifier.weight(1f),
            preview = { formatTime(it * duration) },
            mark = best?.let { share(it / 1000.0) },
            ink = rememberCoverInk(song.thumbnail, Color.White),
        )
        Time(if (duration > 0) "−${formatTime((duration - position).coerceAtLeast(0.0))}" else formatTime(0.0), Alignment.CenterEnd)
    }
}

@Composable
private fun Time(text: String, side: Alignment) = Box(Modifier.width(50.dp), contentAlignment = side) {
    Text(
        text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        color = Color.White.copy(alpha = 0.72f),
        maxLines = 1,
        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
    )
}

/** A glyph on a round of light that comes up under the pointer. */
@Composable
private fun Glyph(
    icon: ImageVector,
    description: String,
    hover: MutableInteractionSource,
    size: Dp = 20.dp,
    room: Dp = 36.dp,
    enabled: Boolean = true,
    faint: Boolean = false,
    onClick: () -> Unit,
) {
    val own = remember { MutableInteractionSource() }
    val hovered by own.collectIsHoveredAsState()
    val pressed by own.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.86f else 1f, spring(0.55f, 800f), label = "video_glyph")
    val light by animateFloatAsState(if (hovered && enabled) 1f else 0f, tween(130), label = "video_glyph_light")
    Box(
        Modifier
            .size(room)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f * light))
            .hoverable(own)
            .hoverable(hover)
            .clickable(own, indication = null, enabled = enabled, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color.White.copy(alpha = if (!enabled) 0.3f else if (faint) 0.45f else 0.94f), modifier = Modifier.size(size))
    }
}

@Composable
private fun Volume(state: PlayerState, player: DesktopPlayer, hover: MutableInteractionSource) {
    val own = remember { MutableInteractionSource() }
    val hovered by own.collectIsHoveredAsState()
    val width by animateDpAsState(if (hovered) 84.dp else 0.dp, spring(0.86f, 380f), label = "video_volume")
    val muted = state.volume == 0
    Row(Modifier.hoverable(own), verticalAlignment = Alignment.CenterVertically) {
        Glyph(if (muted) TransportIcons.VolumeOff else TransportIcons.VolumeUp, if (muted) "Unmute" else "Mute", hover, size = 22.dp, onClick = player::toggleMute)
        if (width > 1.dp) {
            OverlayScrubber(
                progress = state.volume / 100f,
                enabled = true,
                onSeek = { player.setVolume((it * 100).roundToInt()) },
                live = true,
                modifier = Modifier.padding(start = 4.dp, end = 8.dp).width(width),
            )
        }
    }
}

private fun playingHeight(streamInfo: String?): Int? = streamInfo?.substringAfter("Video · ", "")?.filter { it.isDigit() }?.toIntOrNull()

/** Resolution, speed, lyrics, how the picture sits and its glow. Composed from the start, so opening it only fades it in. */
@Composable
private fun BoxScope.SettingsSheet(open: Boolean, state: PlayerState, player: DesktopPlayer, settings: Settings, hover: MutableInteractionSource, onDismiss: () -> Unit) {
    val out by animateFloatAsState(if (open) 1f else 0f, spring(0.82f, 620f), label = "video_sheet")
    Column(
        Modifier
            .align(Alignment.BottomEnd)
            .padding(end = PlateGap, bottom = 142.dp, top = 76.dp)
            .graphicsLayer {
                alpha = out.coerceIn(0f, 1f)
                scaleX = 0.9f + 0.1f * out
                scaleY = scaleX
                transformOrigin = TransformOrigin(0.9f, 1f)
                // Away from the pointer while it is only waiting.
                translationX = if (out < 0.01f) size.width * 4f else 0f
            }
            .width(316.dp)
            .glassPlate(RoundedCornerShape(22.dp), base = Color(0xF0161618))
            .hoverable(hover)
            .pointerInput(Unit) { detectTapGestures { } }
            .verticalScroll(rememberScrollState())
            .padding(vertical = 10.dp),
    ) {
        val available by player.videoQualities.collectAsState()
        SheetTitle("Resolution", playingHeight(state.streamInfo)?.let { "Playing ${it}p" })
        val ticked = tickedOption(settings.videoQuality, available)
        qualityOptions(available).forEach { option ->
            QualityRow(option, selected = option.value == ticked) {
                onDismiss()
                if (option.value != settings.videoQuality) {
                    AppSettings.update { it.copy(videoQuality = option.value) }
                    player.refreshVideo()
                }
            }
        }
        SheetTitle("Speed", "${settings.playbackSpeed}×")
        val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
            LiquidSegmented(
                labels = speeds.map { if (it % 1f == 0f) "${it.toInt()}×" else "$it" },
                selected = speeds.indexOfFirst { it == settings.playbackSpeed },
                onSelect = { index -> AppSettings.update { it.copy(playbackSpeed = speeds[index]) } },
                accent = Color.White,
            )
        }
        SheetTitle("Picture", null)
        SheetSwitch("Lyrics over the picture", settings.videoCaptions) { on -> AppSettings.update { it.copy(videoCaptions = on) } }
        SheetSwitch("Fill the window", settings.videoFill) { on -> AppSettings.update { it.copy(videoFill = on) } }
        SheetSwitch("Ambient glow", settings.videoGlow && !settings.pureBlack, enabled = !settings.pureBlack) { on -> AppSettings.update { it.copy(videoGlow = on) } }
    }
}

@Composable
private fun SheetTitle(title: String, detail: String?) = Row(
    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.weight(1f))
    detail?.let { Text(it, fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.5f)) }
}

@Composable
private fun SheetSwitch(title: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .heightIn(min = 40.dp)
        .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
        .clickable(enabled = enabled) { onChange(!on) }
        .padding(start = 18.dp, end = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = Color.White, modifier = Modifier.weight(1f))
    LiquidToggle(
        on,
        onCheckedChange = { if (enabled) onChange(it) },
        accent = Color(0xFF34C759),
        modifier = Modifier.graphicsLayer {
            scaleX = 0.76f
            scaleY = 0.76f
        },
    )
}

private val PipIcon by lazy {
    fillIcon("Video.Pip", "M19,11h-8v6h8v-6zM23,19V4.98C23,3.88 22.1,3 21,3H3c-1.1,0 -2,0.88 -2,1.98V19c0,1.1 0.9,2 2,2h18c1.1,0 2,-0.9 2,-2zM21,19.02H3V4.97h18v14.05z")
}
