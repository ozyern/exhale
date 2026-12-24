/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.lyrics.Lyrics
import com.ozyern.exhale.desktop.lyrics.LyricsRepository
import com.ozyern.exhale.desktop.lyrics.LyricsSync
import com.ozyern.exhale.desktop.player.AudioOutputStatus
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.DolbyAccess
import com.ozyern.exhale.desktop.player.MotionCoverRenderer
import com.ozyern.exhale.desktop.player.MotionCovers
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.player.RepeatMode
import com.ozyern.exhale.desktop.ui.AmbientGlow
import com.ozyern.exhale.desktop.ui.AppShortcuts
import com.ozyern.exhale.desktop.ui.ArtistChoice
import com.ozyern.exhale.desktop.ui.BenchAction
import com.ozyern.exhale.desktop.ui.Command
import com.ozyern.exhale.desktop.ui.CoverInk
import com.ozyern.exhale.desktop.ui.EqualizerBars
import com.ozyern.exhale.desktop.ui.FluidArtwork
import com.ozyern.exhale.desktop.ui.LoadingRing
import com.ozyern.exhale.desktop.ui.LocalNavigator
import com.ozyern.exhale.desktop.ui.LocalWindowState
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.OptionsHeader
import com.ozyern.exhale.desktop.ui.OptionsMenu
import com.ozyern.exhale.desktop.ui.OptionsMenuRow
import com.ozyern.exhale.desktop.ui.OptionsMenuSetting
import com.ozyern.exhale.desktop.ui.PlayPauseIcon
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.fluidBackgroundAvailable
import com.ozyern.exhale.desktop.ui.formatTime
import com.ozyern.exhale.desktop.ui.glass.LocalPageBackdrop
import com.ozyern.exhale.desktop.ui.glass.glassPlate
import com.ozyern.exhale.desktop.ui.glass.pageGlass
import com.ozyern.exhale.desktop.ui.glass.recordBackdrop
import com.ozyern.exhale.desktop.ui.itemMenu
import com.ozyern.exhale.desktop.ui.pressScale
import com.ozyern.exhale.desktop.ui.pressToOpen
import com.ozyern.exhale.desktop.ui.rememberArtworkColors
import com.ozyern.exhale.desktop.ui.rememberCoverInk
import com.ozyern.exhale.desktop.ui.rememberDragReorder
import com.ozyern.exhale.desktop.ui.rememberPosition
import com.ozyern.exhale.desktop.ui.LocalWindowAway
import com.ozyern.exhale.desktop.ui.rememberWindowCovered
import com.ozyern.exhale.desktop.ui.reorderHandle
import com.ozyern.exhale.desktop.ui.reorderable
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.desktop.ui.shell.LocalTitleBarHeight
import com.ozyern.exhale.desktop.ui.withPages
import com.ozyern.exhale.innertube.models.SongItem
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URI
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PlayerPanel { None, Lyrics, Queue, Artist }

/** How the lyrics are laid out: beside the cover, across the whole player, or word by word in depth. */
enum class LyricsLayout { Beside, Full, Immersive }

/** Settings → Lyrics → Open lyrics as. */
private fun Settings.lyricsLayout(): LyricsLayout = when (lyricsView) {
    "FULL" -> LyricsLayout.Full
    "IMMERSIVE" -> LyricsLayout.Immersive
    else -> LyricsLayout.Beside
}

/** The player's open/close progress, so its sections can arrive one after another as it grows out of the dock. */
val LocalPlayerReveal = compositionLocalOf<() -> Float> { { 1f } }

/**
 * False while the player is kept ready but out of sight. Anything that would tick on its own — a
 * marquee, a spinner, the moving background, the time — holds still, so a hidden player costs nothing.
 */
val LocalPlayerActive = compositionLocalOf { true }

/** A marquee only while the player is on screen: a running one asks for frames even when unseen. */
@Composable
internal fun Modifier.playerMarquee(): Modifier = if (LocalPlayerActive.current) basicMarquee() else this

/** Fades and rises a section in once the player is [start] of the way open; reversed on the way out. */
@Composable
internal fun Modifier.reveal(start: Float, rise: Dp): Modifier {
    val progress = LocalPlayerReveal.current
    return graphicsLayer {
        val t = FastOutSlowInEasing.transform(((progress() - start) / (1f - start)).coerceIn(0f, 1f))
        alpha = t
        translationY = (1f - t) * rise.toPx()
    }
}

/**
 * The full-screen player. The cover is the whole window, with the time, the title and bare white controls
 * on it (see [PlayerStage]); lyrics, Up Next and the artist open beside it as it slides over. Lyrics also
 * come full screen, and as a stage of their own ([ImmersiveLyrics]). Drag the cover down, or click the
 * handle at the top, to put the player back in the dock.
 *
 * Esc closes (the open panel first), Space plays/pauses, L lyrics, Q up next, A the artist, F full-screen
 * lyrics, Shift+L or I immersive lyrics, ←/→ seek.
 */
@Composable
fun FullPlayer(
    state: PlayerState,
    player: DesktopPlayer,
    onClose: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    initialPanel: PlayerPanel = PlayerPanel.None,
    /** Straight to the immersive stage, with the bare player behind it. */
    initialImmersive: Boolean = false,
    onArtworkBounds: (Rect) -> Unit = {},
    artworkAlpha: () -> Float = { 1f },
    /** Asked for, if not here yet: what it opens on had better be made now. */
    summoned: Boolean = false,
    active: Boolean = true,
) {
    val song = state.current ?: return
    val settings = LocalSettings.current
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val colors by rememberArtworkColors(song.thumbnail.resizedThumbnail(120))
    val watching by player.videoMode.collectAsState()
    // With the picture in its small window, the player is the player again.
    val videoMode = watching && !VideoPip.open
    val vinyl = settings.vinylPlayer()
    // The record deck opens with its notes out unless they were last put away.
    fun opening(wanted: PlayerPanel) = if (vinyl && wanted == PlayerPanel.None && settings.vinylNotes) PlayerPanel.Lyrics else wanted
    var panel by remember { mutableStateOf(opening(initialPanel)) }
    // Under another window the record keeps its place, and the whole window rests as if minimised.
    val covered by rememberWindowCovered(vinyl && active && state.isPlaying)
    val awake = active && !covered
    val away = LocalWindowAway.current
    DisposableEffect(away, covered) {
        away.covered = covered
        onDispose { away.covered = false }
    }
    // The frame-by-frame lyrics clock runs only while lyrics are showing; otherwise it redrew the whole
    // player at the display's full rate for nothing.
    val smoothPosition = rememberSmoothPositionMs(state, player.position, active = awake && (vinyl || panel == PlayerPanel.Lyrics))
    var menuOpen by remember { mutableStateOf(false) }
    // Settings → Lyrics → Open lyrics as: full screen starts lyrics that way when opened from the dock.
    var layout by remember { mutableStateOf(if (initialPanel == PlayerPanel.Lyrics) settings.lyricsLayout() else LyricsLayout.Beside) }
    var outputOpen by remember { mutableStateOf(false) }
    // What was open beside the cover when the immersive stage took over, to come back to.
    var beforeStage by remember { mutableStateOf(initialPanel) }
    // A button that was clicked has the focus, and takes it along when its layout or panel goes: without it
    // back here the player's keys would stop answering.
    LaunchedEffect(focused, layout, panel, outputOpen) {
        if (!active || focused || menuOpen) return@LaunchedEffect
        delay(60)
        runCatching { focus.requestFocus() }
    }
    // The player stays composed between opens (building it at the start of the morph was the hitch), so
    // each open starts it fresh here, and each close puts it away: panels shut, keyboard handed back.
    LaunchedEffect(active, initialPanel, initialImmersive) {
        if (active) {
            panel = if (initialImmersive) PlayerPanel.Lyrics else opening(initialPanel)
            beforeStage = if (initialImmersive) PlayerPanel.None else opening(initialPanel)
            layout = if (initialImmersive) LyricsLayout.Immersive else if (initialPanel == PlayerPanel.Lyrics) settings.lyricsLayout() else LyricsLayout.Beside
            runCatching { focus.requestFocus() }
        } else {
            panel = PlayerPanel.None
            layout = LyricsLayout.Beside
            menuOpen = false
            outputOpen = false
            if (focused) focusManager.clearFocus()
        }
    }
    var syncShownAt by remember { mutableStateOf(0L) }
    LaunchedEffect(syncShownAt) {
        if (syncShownAt > 0L) {
            delay(1_600)
            syncShownAt = 0L
        }
    }
    val songNudge = LyricsSync.offsetFor(song.id)
    val lyricOffset = settings.lyricsOffsetMs + songNudge

    // Asked again once the song's length is known. Plenty of songs arrive without one — anything off
    // Home or a radio — and the sources that match on runtime have nothing to match against until
    // then, so the first answer is the poor one and this is where the good one arrives.
    val durationKnown = state.durationSeconds > 0
    // The first good lyrics show the moment they're in, better ones replace them as they arrive.
    val chosen by LyricsRepository.chosen.collectAsState()
    val lyricsFrom = chosen[song.id]
    val lyrics by produceState<Lyrics?>(initialValue = null, song.id, durationKnown, lyricsFrom) {
        if (!durationKnown || lyricsFrom != null) value = null
        LyricsRepository.updates(song, state.durationSeconds.toInt()).collect { value = it }
    }

    fun toggle(target: PlayerPanel) {
        panel = if (panel == target) PlayerPanel.None else target
        if (vinyl && target == PlayerPanel.Lyrics) AppSettings.update { it.copy(vinylNotes = panel == PlayerPanel.Lyrics) }
        layout = LyricsLayout.Beside
        outputOpen = false
    }

    fun toggleLayout(target: LyricsLayout) {
        layout = if (panel == PlayerPanel.Lyrics && layout == target) LyricsLayout.Beside else target
        panel = PlayerPanel.Lyrics
        outputOpen = false
    }

    fun toggleStage() {
        menuOpen = false
        if (layout == LyricsLayout.Immersive && panel == PlayerPanel.Lyrics) {
            layout = LyricsLayout.Beside
            panel = beforeStage
        } else {
            beforeStage = panel
            layout = LyricsLayout.Immersive
            panel = PlayerPanel.Lyrics
            outputOpen = false
        }
    }

    BenchAction("player output") { outputOpen = !outputOpen }
    BenchAction("player more") { menuOpen = !menuOpen }
    BenchAction("player lyrics") { toggle(PlayerPanel.Lyrics) }
    BenchAction("player queue") { toggle(PlayerPanel.Queue) }
    BenchAction("player artist") { toggle(PlayerPanel.Artist) }
    BenchAction("player immersive") { toggleStage() }
    BenchAction("player pause") { player.togglePlayPause() }

    fun nudge(deltaMs: Long) {
        LyricsSync.nudge(song.id, deltaMs)
        syncShownAt = System.nanoTime()
    }

    val command by rememberUpdatedState { command: Command ->
        when (command) {
            Command.OpenPlayer -> onClose()
            Command.OpenLyrics -> if (videoMode) return@rememberUpdatedState false else toggle(PlayerPanel.Lyrics)
            Command.OpenStage -> if (videoMode) return@rememberUpdatedState true else toggleStage()
            Command.OpenQueue -> if (videoMode) return@rememberUpdatedState true else toggle(PlayerPanel.Queue)
            Command.Artist -> toggle(PlayerPanel.Artist)
            Command.FullLyrics -> toggleLayout(LyricsLayout.Full)
            Command.LyricsEarlier -> nudge(100)
            Command.LyricsLater -> nudge(-100)
            Command.LyricsReset -> {
                LyricsSync.reset(song.id)
                syncShownAt = System.nanoTime()
            }
            else -> return@rememberUpdatedState videoMode && VideoKeys.run(command, player)
        }
        true
    }
    DisposableEffect(active, videoMode) {
        if (active) {
            AppShortcuts.player = { command(it) }
            AppShortcuts.watching = videoMode
        }
        onDispose {
            if (active) {
                AppShortcuts.player = null
                AppShortcuts.watching = false
            }
        }
    }

    val latestDrag by rememberUpdatedState(onDrag)
    val latestDragEnd by rememberUpdatedState(onDragEnd)
    val dismissGesture = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(onDragEnd = { latestDragEnd() }, onDragCancel = { latestDragEnd() }) { change, dy ->
            change.consume()
            latestDrag(dy)
        }
    }

    val ground = rememberLayerBackdrop()
    CompositionLocalProvider(LocalPlayerActive provides awake, LocalPageBackdrop provides ground.takeUnless { videoMode }) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF110E12))
            .onFocusChanged { focused = it.hasFocus }
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent {
                if (!active || it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (it.key) {
                    Key.Escape -> {
                        when {
                            menuOpen -> menuOpen = false
                            outputOpen -> outputOpen = false
                            layout == LyricsLayout.Immersive && panel == PlayerPanel.Lyrics -> toggleStage()
                            layout != LyricsLayout.Beside && panel == PlayerPanel.Lyrics -> layout = LyricsLayout.Beside
                            panel != PlayerPanel.None -> panel = PlayerPanel.None
                            else -> onClose()
                        }
                        true
                    }
                    else -> false
                }
            }
            // Swallow clicks so nothing underneath reacts.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        val lyricsLeft = settings.lyricsSide == "LEFT"
        val plate = rememberCoverPlate(song.thumbnail, song.id, enabled = settings.fullBleedCover() || layout == LyricsLayout.Immersive, hurry = active || summoned)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val bar = LocalTitleBarHeight.current
            val metrics = remember(maxWidth, maxHeight, bar) { StageMetrics(maxWidth, maxHeight, bar) }
            val shown = if (panel == PlayerPanel.Lyrics) layout else LyricsLayout.Beside
            val motion = rememberStageMotion(metrics, panel, lyricsLeft)
            val veil by animateFloatAsState(if (shown == LyricsLayout.Full) 1f else 0f, tween(340), label = "lyrics_veil")

            // Watching: nothing is drawn behind the picture. Every frame of it would be spent underneath an
            // opaque picture, taking the graphics card away from the thing actually being watched.
            if (videoMode) {
                Box(Modifier.fillMaxSize().background(Color.Black))
            } else {
                Box(Modifier.fillMaxSize().recordBackdrop(ground)) {
                    if (vinyl) {
                        LinerPaper(rememberVinylTint(song), settings.pureBlack)
                    } else if (settings.fullBleedCover()) {
                        FullBleedCover(
                            song, plate,
                            playing = active && state.isPlaying && shown != LyricsLayout.Immersive,
                            shift = { motion.shift },
                            panel = { motion.open },
                            panelFrom = { motion.panelFrom },
                            panelLeft = lyricsLeft,
                            veil = { veil },
                        )
                    } else {
                        PlayerBackground(song.thumbnail, colors, settings, paused = !active || !state.isPlaying)
                    }
                }
            }

            if (videoMode) {
                // Watching takes the whole player: the picture, and the controls that float over it.
                val filled = LocalWindowState.current?.placement == WindowPlacement.Fullscreen
                VideoStage(state, player, Modifier.fillMaxSize().padding(top = if (filled) 0.dp else bar))
            } else {
                val videoAvailable by player.videoAvailable.collectAsState()
                val notes = NotesSource(state, player, lyrics, smoothPosition, lyricOffset, songNudge != 0L, ::nudge) { LyricsSync.reset(song.id) }
                AnimatedContent(
                    targetState = shown,
                    transitionSpec = {
                        (fadeIn(tween(340)) + scaleIn(spring(dampingRatio = 0.9f, stiffness = 240f), initialScale = 0.97f)) togetherWith
                            (fadeOut(tween(220)) + scaleOut(tween(240), targetScale = 1.03f))
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "lyrics_layout",
                ) { which ->
                    when (which) {
                        LyricsLayout.Full -> FullScreenLyrics(
                            state = state,
                            player = player,
                            lyrics = lyrics,
                            position = smoothPosition,
                            lyricOffset = lyricOffset,
                            nudged = songNudge != 0L,
                            onNudge = ::nudge,
                            onResetNudge = { LyricsSync.reset(song.id) },
                            onExit = { layout = LyricsLayout.Beside },
                            notes = notes.takeIf { vinyl },
                            modifier = Modifier.padding(top = bar + 12.dp),
                        )
                        LyricsLayout.Immersive -> ImmersiveLyrics(
                            state = state,
                            plate = plate,
                            lyrics = lyrics,
                            position = smoothPosition,
                            offsetMs = lyricOffset,
                            metrics = metrics,
                            onPlain = { layout = LyricsLayout.Beside },
                            onPlayPause = player::togglePlayPause,
                            onExit = ::toggleStage,
                            vinyl = { EspressoVinylScene(notes, metrics, onMore = { menuOpen = true }) },
                        )
                        LyricsLayout.Beside -> if (vinyl) EspressoVinylStage(
                            source = notes,
                            metrics = metrics,
                            motion = motion,
                            panel = panel,
                            lyricsLeft = lyricsLeft,
                            dismissGesture = dismissGesture,
                            onToggle = ::toggle,
                            onMore = { menuOpen = true },
                            onFullLyrics = { toggleLayout(LyricsLayout.Full) },
                            onImmersive = ::toggleStage,
                            onVideo = if (videoAvailable) ({ player.setVideoMode(true) }) else null,
                            onClose = onClose,
                            outputOpen = outputOpen,
                            onOutput = { outputOpen = it },
                        ) else PlayerStage(
                            state = state,
                            player = player,
                            metrics = metrics,
                            motion = motion,
                            panel = panel,
                            lyrics = lyrics,
                            position = smoothPosition,
                            lyricOffset = lyricOffset,
                            nudged = songNudge != 0L,
                            onNudge = ::nudge,
                            onResetNudge = { LyricsSync.reset(song.id) },
                            lyricsLeft = lyricsLeft,
                            dismissGesture = dismissGesture,
                            onArtworkBounds = onArtworkBounds,
                            artworkAlpha = artworkAlpha,
                            onToggle = ::toggle,
                            onMore = { menuOpen = true },
                            onFullLyrics = { toggleLayout(LyricsLayout.Full) },
                            onImmersive = ::toggleStage,
                            // Only for a song YouTube actually has a video of.
                            onVideo = if (videoAvailable) ({ player.setVideoMode(true) }) else null,
                            onClose = onClose,
                            outputOpen = outputOpen,
                            onOutput = { outputOpen = it },
                        )
                    }
                }
            }
        }

        PlayerMenu(song, state, player, expanded = menuOpen, onDismiss = { menuOpen = false }, onImmersive = ::toggleStage)
        AnimatedVisibility(
            visible = syncShownAt > 0L,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 84.dp + LocalTitleBarHeight.current),
            enter = fadeIn(tween(140)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = 500f)) { -it / 2 },
            exit = fadeOut(tween(220)),
        ) {
            SyncToast(lyricOffset)
        }
    }
    }
}

/**
 * Lyrics as the whole player: large type across the width of the window, with what's playing
 * reduced to a glass bar along the bottom — cover, title, progress and transport.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FullScreenLyrics(
    state: PlayerState,
    player: DesktopPlayer,
    lyrics: Lyrics?,
    position: State<Long>,
    lyricOffset: Long,
    nudged: Boolean,
    onNudge: (Long) -> Unit,
    onResetNudge: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier,
    /** Set as the record sleeve's notes, where the player is a record deck. */
    notes: NotesSource? = null,
) {
    val song = state.current ?: return
    val duration = state.durationSeconds.coerceAtLeast(0.0)
    Column(modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth().reveal(0.4f, 24.dp), contentAlignment = Alignment.TopCenter) {
            if (notes != null) SleeveNotes(notes, 1.5f, Modifier.widthIn(max = 1240.dp).fillMaxSize(), onSolo = null) else LyricsPanel(
                lyrics = lyrics,
                position = position,
                onSeek = player::seekTo,
                modifier = Modifier.widthIn(max = 1240.dp).fillMaxSize(),
                scale = 1.5f,
                anchor = 0.34f,
                offsetMs = lyricOffset,
                nudged = nudged,
                onNudge = onNudge,
                onResetNudge = onResetNudge,
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier
                .reveal(0.55f, 24.dp)
                .widthIn(max = 1240.dp)
                .fillMaxWidth()
                .height(84.dp)
                .glassPlate(RoundedCornerShape(42.dp), base = Color.White.copy(alpha = 0.04f))
                .padding(start = 14.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(56.dp)
                    .shadow(10.dp, RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.06f)),
            ) {
                AsyncImage(song.thumbnail.resizedThumbnail(1200), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.width(220.dp)) {
                Text(song.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, modifier = Modifier.playerMarquee())
                Text(song.artists.joinToString { it.name }, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(18.dp))
            BarProgress(player, state, duration)
            Spacer(Modifier.width(14.dp))
            GlyphButton(48.dp, onClick = player::previous, nudge = -1f) {
                Icon(TransportIcons.Previous, "Previous", tint = Color.White, modifier = Modifier.size(28.dp))
            }
            GlyphButton(60.dp, onClick = player::togglePlayPause, enabled = !state.isLoading) {
                if ((state.isLoading || state.isBuffering) && LocalPlayerActive.current) {
                    LoadingRing(Modifier.size(28.dp), color = Color.White, stroke = 2.5.dp)
                } else {
                    PlayPauseIcon(state.isPlaying, Color.White, Modifier.size(40.dp))
                }
            }
            GlyphButton(48.dp, onClick = player::next, enabled = state.hasNext, nudge = 1f) {
                Icon(TransportIcons.Next, "Next", tint = Color.White.copy(alpha = if (state.hasNext) 1f else 0.35f), modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.width(10.dp))
            PlayerCircleButton(NavIcons.FullscreenExit, "Exit full-screen lyrics", active = true, onClick = onExit)
        }
    }
}

@Composable
private fun SyncToast(offsetMs: Long) {
    Row(
        Modifier
            .pageGlass(CircleShape)
            .clip(CircleShape)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NavIcons.Sync, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(syncLabel(offsetMs), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun PlayerBackground(thumbnail: String, colors: List<Color>, settings: Settings, paused: Boolean) {
    val style = settings.playerBackground
    val base = colors.firstOrNull() ?: MaterialTheme.colorScheme.primary
    val fluid = style == "COLOURS" && settings.animatedBackground && fluidBackgroundAvailable && !com.ozyern.exhale.desktop.data.Graphics.lite
    when {
        // Nothing sits over the player's background, so it drifts smoothly at the display's own rate.
        fluid -> FluidArtwork(thumbnail.resizedThumbnail(120), Modifier.fillMaxSize(), brightness = 0.95f, paused = paused, smooth = true)
        style == "COLOURS" || style == "BLUR" -> Crossfade(targetState = thumbnail, animationSpec = tween(700), modifier = Modifier.fillMaxSize(), label = "backdrop") { url ->
            AsyncImage(
                model = url.resizedThumbnail(544),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.85f,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.3f
                        scaleY = 1.3f
                    }
                    .blur(96.dp, BlurredEdgeTreatment.Rectangle),
            )
        }
        style == "GRADIENT" -> Box(Modifier.fillMaxSize().background(Brush.linearGradient(if (colors.size >= 2) colors else listOf(base, MaterialTheme.colorScheme.surface))))
        style == "SOLID" -> Box(Modifier.fillMaxSize().background(base))
    }
    if (style == "GLOW" || style == "GRADIENT") AmbientGlow(colors, Modifier.fillMaxSize(), intensity = if (style == "GLOW") 1.3f else 0.6f, paused = paused)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.16f), Color.Black.copy(alpha = 0.5f)))))
}

/** What went wrong, with the stream log one click away for a report. */
@Composable
internal fun PlaybackError(message: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
        Text(
            "Copy details",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.75f),
            modifier = Modifier.clip(CircleShape).clickable {
                runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(com.ozyern.exhale.desktop.player.StreamLog.text()), null) }
            }.padding(vertical = 4.dp),
        )
    }
}

/** The Music app's star beside the title: Favorite Songs, kept on this PC. */
@Composable
internal fun FavoriteStar(song: SongItem) {
    val favorites by DesktopPrefs.favorites.collectAsState()
    val on = favorites.any { it.id == song.id }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, pressedScale = 0.8f)
    Box(
        Modifier
            .size(32.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(interactionSource = interaction, indication = null) { DesktopPrefs.toggleFavorite(song) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (on) NavIcons.Star else NavIcons.StarOutline, if (on) "Undo Favorite" else "Favorite", tint = Color.White, modifier = Modifier.size(17.dp))
    }
}

/** The cover. The cue for a paused song: it sits back, and its shadow comes in close. */
@Composable
internal fun Artwork(song: SongItem, size: Dp, playing: Boolean, modifier: Modifier, onBounds: (Rect) -> Unit, alpha: () -> Float) {
    val thumbnail = song.thumbnail
    val rest by animateFloatAsState(if (playing) 1f else 0.82f, spring(dampingRatio = 0.62f, stiffness = 180f), label = "art_rest")
    val elevation by animateDpAsState(if (playing) 48.dp else 14.dp, spring(0.8f, 200f), label = "art_shadow")
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = rest
                scaleY = rest
            }
            // After the scale, so the flight into the player lands on the cover as drawn.
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .graphicsLayer { this.alpha = alpha() }
            .reveal(0.3f, 28.dp)
            .then(if (com.ozyern.exhale.desktop.ui.Bench.off("artshadow")) Modifier else Modifier.shadow(elevation, shape))
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f)),
    ) {
        MeltingCover(thumbnail.resizedThumbnail(1200), song.id, Modifier.fillMaxSize())
        if (LocalSettings.current.motionCovers && !com.ozyern.exhale.desktop.ui.Bench.off("motioncover")) {
            // Keyed on the song, so the next one starts from its still cover and fades its own in.
            key(song.id) { MotionCoverLayer(song, playing, Modifier.fillMaxSize()) }
        }
    }
}

/**
 * The song's moving cover over its still one, as the Android player shows it: looked up once, faded
 * in on its first frame, paused with the song. Nothing at all for a song that hasn't one.
 */
@Composable
internal fun MotionCoverLayer(song: SongItem, playing: Boolean, modifier: Modifier, onStart: (org.jetbrains.skia.Image) -> Unit = {}, draw: DrawScope.(org.jetbrains.skia.Image) -> Unit = { drawFrame(it) }) {
    var url by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { url = runCatching { MotionCovers.find(song) }.getOrNull() }
    val source = url ?: return
    // Loading libmpv and starting a second core takes a while: never on the thread that draws.
    val renderer by produceState<MotionCoverRenderer?>(null, source) {
        val made = withContext(Dispatchers.IO) { runCatching { MotionCoverRenderer(if (Graphics.lite) 720 else 1080).also { it.play(source) } }.getOrNull() }
        value = made
        // Closing waits for mpv to wind down; not on the thread that draws the window either.
        awaitDispose { if (made != null) Thread { runCatching { made.close() } }.apply { isDaemon = true }.start() }
    }
    val cover = renderer ?: return
    MotionCoverFrames(cover, playing, modifier, onStart, draw)
}

@Composable
private fun MotionCoverFrames(renderer: MotionCoverRenderer, playing: Boolean, modifier: Modifier, onStart: (org.jetbrains.skia.Image) -> Unit, draw: DrawScope.(org.jetbrains.skia.Image) -> Unit) {
    // The player stays composed while it's closed; the cover rests then rather than decoding unseen.
    val visible = LocalPlayerActive.current
    LaunchedEffect(renderer, playing, visible) { renderer.setPaused(!playing || !visible) }
    val started by remember(renderer) { derivedStateOf { renderer.frames.intValue > 0 } }
    LaunchedEffect(started) { if (started) renderer.current?.let(onStart) }
    val shown by animateFloatAsState(if (started) 1f else 0f, tween(700), label = "motion_cover")
    if (shown <= 0f) return
    Canvas(modifier.graphicsLayer { alpha = shown }) {
        // Read so every new frame redraws this, and only this.
        renderer.frames.intValue
        renderer.current?.let { draw(it) }
    }
}

/** The frame as it is, straight to Skia: its texture is reused until the next one arrives. */
private fun DrawScope.drawFrame(frame: org.jetbrains.skia.Image) = drawIntoCanvas { canvas ->
    canvas.skiaCanvas.drawImageRect(
        frame,
        org.jetbrains.skia.Rect.makeWH(frame.width.toFloat(), frame.height.toFloat()),
        org.jetbrains.skia.Rect.makeWH(size.width, size.height),
        org.jetbrains.skia.FilterMipmap(org.jetbrains.skia.FilterMode.LINEAR, org.jetbrains.skia.MipmapMode.NONE),
        null,
        true,
    )
}

@Composable
internal fun ProgressSection(state: PlayerState, player: DesktopPlayer, settings: Settings, height: Dp, times: TextUnit) {
    val duration = state.durationSeconds.coerceAtLeast(0.0)
    var preview by remember { mutableStateOf<Float?>(null) }
    val position by player.rememberPosition(LocalPlayerActive.current)
    val fraction = if (duration > 0) (position / duration).toFloat().coerceIn(0f, 1f) else 0f
    val shown = preview?.let { it * duration } ?: position.coerceIn(0.0, duration.takeIf { it > 0 } ?: Double.MAX_VALUE)

    GlassTrack(
        value = preview ?: fraction,
        onChange = { preview = it },
        onCommit = {
            preview = null
            player.seekTo(it * duration)
        },
        enabled = !state.isLoading && duration > 0,
        restHeight = height,
        ink = rememberCoverInk(state.current?.thumbnail, Color.White),
        modifier = Modifier.fillMaxWidth(),
        over = { MixGlow(player, Color.White, Modifier.fillMaxSize()) },
    )
    Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(formatTime(shown), style = stageType(times, FontWeight.Medium), color = Color.White.copy(alpha = 0.6f))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { QualityBadge(state, player, settings) }
        Text(if (duration > 0) "-" + formatTime(duration - shown) else "--:--", style = stageType(times, FontWeight.Medium), color = Color.White.copy(alpha = 0.6f))
    }
}

/** The full-screen lyrics bar's times and track. It follows the position itself, so only it updates as the song plays. */
@Composable
private fun RowScope.BarProgress(player: DesktopPlayer, state: PlayerState, duration: Double) {
    val position by player.rememberPosition(LocalPlayerActive.current)
    val elapsed = position.coerceIn(0.0, duration.takeIf { it > 0 } ?: Double.MAX_VALUE)
    Text(formatTime(elapsed), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.6f))
    GlassTrack(
        value = if (duration > 0) (elapsed / duration).toFloat() else 0f,
        onCommit = { player.seekTo(it * duration) },
        enabled = !state.isLoading && duration > 0,
        restHeight = 5.dp,
        ink = rememberCoverInk(state.current?.thumbnail, Color.White),
        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        over = { MixGlow(player, Color.White, Modifier.fillMaxSize()) },
    )
    Text(if (duration > 0) "-" + formatTime(duration - elapsed) else "--:--", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.6f))
}

/**
 * The line under the scrubber, as the reference design writes it: a glyph and a word in the scrubber's own
 * grey, Lossless on a small plate of its own. Lossless and Spatial Audio appear side by side when active.
 * Clicking it opens what the audio engine measures, and the choice of where the song plays from.
 */
@Composable
private fun QualityBadge(state: PlayerState, player: DesktopPlayer, settings: Settings) {
    val output by AudioOutputStatus.state.collectAsState()
    val spatial = settings.spatialAudio != "OFF" && output?.isSurround == true
    val immersive = state.immersive
    val ink = Color.White.copy(alpha = 0.6f)
    var showQualityInfo by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val over by interaction.collectIsHoveredAsState()

    Box {
    AudioInfoMenu(state, player, showQualityInfo, onDismiss = { showQualityInfo = false })
    Row(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .hoverable(interaction)
            .clickable(interaction, indication = null) { showQualityInfo = !showQualityInfo }
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.isLossless) LosslessQualityBadge(hiRes = state.isHiRes, lit = over || showQualityInfo)

        if (immersive != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(NavIcons.DolbyAtmos, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    immersive.label + if (state.passthrough) " · Passthrough" else "",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.1.sp,
                    color = ink,
                    maxLines = 1,
                )
            }
        } else if (spatial) {
            val dolbyIcon = if (DolbyAccess.isInstalled) NavIcons.DolbyAtmos else NavIcons.SpatialAudio
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(dolbyIcon, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    "Spatial Audio",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.1.sp,
                    color = ink,
                    maxLines = 1,
                )
            }
        } else if (!state.isLossless && state.streamInfo != null) {
            Text(
                state.streamInfo,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.1.sp,
                color = ink,
                maxLines = 1,
            )
        }
    }
    }
}

/** A small round button beside the title — ⋯, and the star's twin in shape. */
@Composable
internal fun TitleButton(icon: ImageVector, description: String, opens: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val scale by pressScale(pressed, pressedScale = 0.86f)
    Box(
        Modifier
            .size(32.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (hovered) 0.2f else 0.12f))
            .hoverable(interaction)
            .then(if (opens) Modifier.pressToOpen(interaction, onOpen = onClick) else Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun VolumeRow(state: PlayerState, player: DesktopPlayer, height: Dp) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (state.volume == 0) TransportIcons.VolumeOff else TransportIcons.VolumeDown,
            contentDescription = "Mute",
            tint = Color.White.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp).clip(CircleShape).clickable(onClick = player::toggleMute),
        )
        GlassTrack(
            value = state.volume / 100f,
            onChange = { player.setVolume((it * 100).roundToInt()) },
            onCommit = { player.setVolume((it * 100).roundToInt()) },
            restHeight = height,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Icon(TransportIcons.VolumeUp, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
    }
}

/**
 * A bare white glyph: no plate at rest; a soft disc blooms
 * behind it under the pointer, it dips when pressed, and skip glyphs nudge the way they point.
 */
@Composable
internal fun GlyphButton(size: Dp, onClick: () -> Unit, enabled: Boolean = true, nudge: Float = 0f, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val disc by animateFloatAsState(if (pressed) 1f else if (hovered && enabled) 0.6f else 0f, spring(0.8f, 600f), label = "glyph_disc")
    val scale by pressScale(pressed, pressedScale = 0.84f)
    val shift = remember { Animatable(0f) }
    Box(
        Modifier
            .size(size)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                if (nudge != 0f) {
                    scope.launch {
                        shift.animateTo(1f, tween(90))
                        shift.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 500f))
                    }
                }
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    alpha = disc
                    val s = 0.7f + 0.3f * disc
                    scaleX = s
                    scaleY = s
                }
                .background(Color.White.copy(alpha = 0.14f), CircleShape),
        )
        Box(
            Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = shift.value * nudge * 7.dp.toPx()
            },
        ) { content() }
    }
}

@Composable
private fun ToggleGlyph(icon: ImageVector, description: String, active: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, pressedScale = 0.86f)
    val fill by animateColorAsState(if (active) Color.White.copy(alpha = 0.2f) else Color.Transparent, label = "toggle_fill")
    val tint by animateColorAsState(if (active) Color.White else Color.White.copy(alpha = 0.55f), label = "toggle_tint")
    Box(
        Modifier
            .size(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(12.dp))
            .background(fill)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/**
 * A frosted pill that fills with light. It thickens under the pointer and more while dragged;
 * [onChange] follows the drag, [onCommit] lands it.
 */
@Composable
fun GlassTrack(
    value: Float,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onChange: ((Float) -> Unit)? = null,
    enabled: Boolean = true,
    restHeight: Dp = 7.dp,
    /** Colours for the filled part; white without. */
    ink: CoverInk? = null,
    over: (@Composable () -> Unit)? = null,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val height by animateDpAsState(
        when {
            drag != null -> restHeight * 2f
            hovered && enabled -> restHeight * 1.5f
            else -> restHeight
        },
        spring(0.6f, 500f),
        label = "track_height",
    )
    val fraction = (drag ?: value).coerceIn(0f, 1f)
    val latestChange by rememberUpdatedState(onChange)
    val latestCommit by rememberUpdatedState(onCommit)
    val shape = RoundedCornerShape(percent = 50)

    Box(
        modifier = modifier
            .height(26.dp)
            .hoverable(interaction)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures {
                    val f = (it.x / size.width).coerceIn(0f, 1f)
                    latestChange?.invoke(f)
                    latestCommit(f)
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = {
                        val f = (it.x / size.width).coerceIn(0f, 1f)
                        drag = f
                        latestChange?.invoke(f)
                    },
                    onDragEnd = {
                        drag?.let { latestCommit(it) }
                        drag = null
                    },
                    onDragCancel = { drag = null },
                ) { change, _ ->
                    change.consume()
                    val f = (change.position.x / size.width).coerceIn(0f, 1f)
                    drag = f
                    latestChange?.invoke(f)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // A plain translucent capsule, the elapsed part a brighter white that stops square inside it.
        Box(Modifier.fillMaxWidth().height(height).clip(shape).background(Color.White.copy(alpha = 0.2f))) {
            val strength = if (drag != null || hovered) 0.98f else 0.88f
            if (ink == null) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Color.White.copy(alpha = strength)))
            } else {
                Canvas(Modifier.fillMaxSize()) { drawRect(ink.brush(size.width), size = Size(size.width * fraction, size.height), alpha = strength) }
            }
            over?.invoke()
        }
    }
}

@Composable
private fun PlayerCircleButton(icon: ImageVector, description: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val scale by pressScale(pressed, hovered, pressedScale = 0.88f, hoverScale = 1.05f)
    val fill by animateColorAsState(if (active) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.04f), label = "player_button_fill")
    Box(
        modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .glassPlate(CircleShape, base = fill)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
internal fun QueuePanel(state: PlayerState, player: DesktopPlayer, modifier: Modifier) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (state.index - 1).coerceAtLeast(0))
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
            Text("Up Next", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.width(10.dp))
            Text("${state.queue.size} songs", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.5f), modifier = Modifier.padding(bottom = 3.dp))
            Spacer(Modifier.weight(1f))
            // Shuffle and repeat, where the Music app puts them: at the head of Up Next.
            ToggleGlyph(TransportIcons.Shuffle, "Shuffle", state.shuffle, player::toggleShuffle)
            Spacer(Modifier.width(4.dp))
            ToggleGlyph(
                if (state.repeat == RepeatMode.ONE) TransportIcons.RepeatOne else TransportIcons.Repeat,
                "Repeat",
                state.repeat != RepeatMode.OFF,
                player::cycleRepeat,
            )
            Spacer(Modifier.width(6.dp))
            // Only worth offering while something is actually waiting behind this song.
            if (state.index >= 0 && state.index < state.queue.size - 1) {
                Text(
                    "Clear",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { player.clearUpNext() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Box(Modifier.weight(1f)) {
            val reorder = rememberDragReorder(player::moveInQueue)
            var removed by remember { mutableStateOf<Pair<Int, SongItem>?>(null) }
            LaunchedEffect(removed) {
                if (removed != null) {
                    delay(5_000)
                    removed = null
                }
            }
            // A song can be in the queue twice, so a row is its song and which time round it is.
            val keys = remember(state.queue) {
                val seen = HashMap<String, Int>()
                state.queue.map { song -> "${song.id}#${seen.merge(song.id, 1, Int::plus)}" }
            }
            val rowHeight = with(LocalDensity.current) { QueueRowHeight.toPx() }
            LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 44.dp), modifier = Modifier.fillMaxSize().edgeFade()) {
                itemsIndexed(state.queue, key = { i, _ -> keys[i] }) { i, song ->
                    val key = keys[i]
                    QueueRow(
                        song,
                        current = i == state.index,
                        past = i < state.index,
                        playing = state.isPlaying,
                        onRemove = {
                            removed = i to song
                            player.removeFromQueue(i)
                        },
                        onClick = { player.skipTo(i) },
                        modifier = (if (reorder.dragged == key) Modifier else Modifier.animateItem()).reorderable(reorder, key),
                        handle = Modifier.reorderHandle(reorder, key, i, state.queue.lastIndex, rowHeight),
                    )
                }
            }
            AnimatedContent(
                removed,
                transitionSpec = { (fadeIn(tween(180)) + slideInVertically(spring(0.75f, 400f)) { it }) togetherWith (fadeOut(tween(160)) + slideOutVertically(tween(200)) { it }) },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
                label = "queue_undo",
            ) { gone ->
                if (gone != null) {
                    Row(Modifier.widthIn(max = 380.dp).pageGlass(CircleShape).padding(start = 18.dp, end = 6.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Removed “${gone.second.title}”", fontSize = 13.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text(
                            "Undo",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 8.dp).clip(CircleShape).clickable {
                                player.insertInQueue(gone.first, gone.second)
                                removed = null
                            }.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

private val QueueRowHeight = 60.dp

@Composable
private fun QueueRow(song: SongItem, current: Boolean, past: Boolean, playing: Boolean, onRemove: () -> Unit, onClick: () -> Unit, modifier: Modifier, handle: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(QueueRowHeight)
            .clip(shape)
            .background(if (current) Color.White.copy(alpha = 0.14f) else if (hovered) Color.White.copy(alpha = 0.07f) else Color.Transparent)
            .itemMenu(song)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .graphicsLayer { alpha = if (past) 0.5f else 1f },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
            AsyncImage(song.thumbnail.resizedThumbnail(226), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (current) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    if (playing) EqualizerBars(Color.White, Modifier.size(18.dp))
                    else Icon(TransportIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artists.joinToString { it.name }, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        song.duration?.let {
            Text(formatTime(it.toDouble()), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.5f))
        }
        // Takes this song out of the queue; the one playing hands over to whatever follows it.
        Box(Modifier.size(32.dp).padding(start = 6.dp), contentAlignment = Alignment.Center) {
            if (hovered) {
                Icon(
                    NavIcons.Delete,
                    contentDescription = "Remove from queue",
                    tint = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onRemove),
                )
            }
        }
        Box(handle.graphicsLayer { alpha = if (hovered) 1f else 0.45f })
    }
}

/** The player's ⋯: the song's menu, with the sleep timer, spatial audio, sound and speed opening in place. */
@Composable
internal fun PlayerMenu(song: SongItem, state: PlayerState, player: DesktopPlayer, expanded: Boolean, onDismiss: () -> Unit, onImmersive: (() -> Unit)? = null) {
    val settings = LocalSettings.current
    val sleepAt by player.sleepTimerEndsAt.collectAsState()
    val sleepAtEndOfSong by player.sleepAtEndOfSong.collectAsState()
    val now by produceState(System.currentTimeMillis(), sleepAt) {
        while (sleepAt != null) {
            value = System.currentTimeMillis()
            delay(1_000)
        }
    }
    // Open in YouTube Music goes to YouTube's page; what you copy to share is Exhale's link.
    val link = "https://music.youtube.com/watch?v=${song.id}"
    val shareLink = com.ozyern.exhale.desktop.data.ShareLinks.song(song.id)

    val nav = LocalNavigator.current
    val artists = song.artists.withPages()
    var choosing by remember(song.id) { mutableStateOf(false) }

    var open by remember { mutableStateOf<String?>(null) }
    val toggle: (String) -> Unit = { key -> open = if (open == key) null else key }
    LaunchedEffect(expanded) {
        if (!expanded) {
            open = null
            choosing = false
        }
    }
    OptionsMenu(expanded = expanded, onDismiss = onDismiss, width = 264.dp) {
        if (choosing) {
            ArtistChoice(artists, onBack = { choosing = false }, onDone = onDismiss)
            return@OptionsMenu
        }
        val favorite = remember(song.id) { DesktopPrefs.isFavorite(song.id) }
        OptionsHeader(favorite) {
            DesktopPrefs.toggleFavorite(song)
            onDismiss()
        }
        if (onImmersive != null) {
            OptionsMenuRow("Immersive Lyrics", NavIcons.Sparkles) {
                onDismiss()
                onImmersive()
            }
        }
        // Only offered when YouTube actually has a video of this — an official video, a live take.
        val videoAvailable by player.videoAvailable.collectAsState()
        val watching by player.videoMode.collectAsState()
        if (videoAvailable || watching) {
            OptionsMenuRow(if (watching) "Switch to audio" else "Switch to video", if (watching) NavIcons.New else NavIcons.Image) {
                player.setVideoMode(!watching)
                onDismiss()
            }
        }

        OptionsMenuRow("Start radio", NavIcons.Radio) {
            player.startRadio(song)
            onDismiss()
        }
        com.ozyern.exhale.desktop.ui.DownloadRow(listOf(song), onDismiss)
        if (nav != null && (artists.isNotEmpty() || song.album != null)) {
            song.album?.let { album ->
                OptionsMenuRow("Go to album", NavIcons.Library) {
                    nav.openAlbum(album.id, album.name, song.thumbnail)
                    onDismiss()
                }
            }
            artists.firstOrNull()?.let { artist ->
                OptionsMenuRow("Go to artist", NavIcons.Artists) {
                    if (artists.size > 1) {
                        choosing = true
                    } else {
                        nav.openArtist(artist.id!!, artist.name, null)
                        onDismiss()
                    }
                }
            }
        }

        val remaining = sleepAt?.let { ((it - now) / 1000).coerceAtLeast(0) }
        OptionsMenuSetting(
            "Sleep timer",
            NavIcons.Moon,
            when {
                sleepAtEndOfSong -> "End of Song"
                remaining != null -> formatTime(remaining.toDouble())
                else -> "Off"
            },
            open == "sleep",
            { toggle("sleep") },
        ) {
            val minutes = listOf(15, 30, 45, 60)
            val selected = when {
                sleepAtEndOfSong -> minutes.size + 1
                sleepAt != null -> -1
                else -> 0
            }
            Segmented(listOf("Off") + minutes.map { "$it" } + "Song", selected) { index ->
                when (index) {
                    0 -> player.setSleepTimer(null)
                    minutes.size + 1 -> player.setSleepTimer(0)
                    else -> player.setSleepTimer(minutes[index - 1])
                }
            }
        }
        val modes = listOf("OFF" to "Off", "SURROUND_51" to "5.1", "SURROUND_71" to "7.1")
        OptionsMenuSetting(
            "Spatial audio",
            NavIcons.Surround,
            modes.firstOrNull { it.first == settings.spatialAudio }?.second ?: "Off",
            open == "spatial",
            { toggle("spatial") },
        ) {
            Segmented(modes.map { it.second }, modes.indexOfFirst { it.first == settings.spatialAudio }) { index ->
                AppSettings.update { it.copy(spatialAudio = modes[index].first) }
            }
        }
        // One tap to a different sound, as on Android: the record-speed presets, with 8D beside them.
        val presets = com.ozyern.exhale.desktop.player.AudioEffects.SoundPresets
        val styles = listOf(PlayerStyleCover to "Cover", PlayerStyleVinyl to "Espresso Vinyl")
        OptionsMenuSetting("Player style", NavIcons.New, styles.firstOrNull { it.first == settings.playerStyle }?.second ?: "Cover", open == "style", { toggle("style") }) {
            Segmented(styles.map { it.second }, styles.indexOfFirst { it.first == settings.playerStyle }) { index ->
                AppSettings.update { it.copy(playerStyle = styles[index].first) }
            }
        }
        OptionsMenuSetting(
            "Sound",
            TransportIcons.Equalizer,
            listOfNotNull(
                presets.firstOrNull { it.first == settings.soundPreset }?.second?.takeIf { settings.soundPreset != "NORMAL" },
                "8D".takeIf { settings.eightD },
            ).joinToString(" · ").ifEmpty { "Normal" },
            open == "sound",
            { toggle("sound") },
        ) {
            Segmented(presets.map { it.second }, presets.indexOfFirst { it.first == settings.soundPreset }) { index ->
                AppSettings.update { it.copy(soundPreset = presets[index].first) }
            }
            Spacer(Modifier.height(6.dp))
            Segmented(listOf("8D Off", "8D On"), if (settings.eightD) 1 else 0) { index ->
                AppSettings.update { it.copy(eightD = index == 1) }
            }
        }
        val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        OptionsMenuSetting("Speed", NavIcons.Speed, "${settings.playbackSpeed}×", open == "speed", { toggle("speed") }) {
            Segmented(speeds.map { if (it == 1f) "1×" else "$it" }, speeds.indexOfFirst { it == settings.playbackSpeed }) { index ->
                AppSettings.update { it.copy(playbackSpeed = speeds[index]) }
            }
        }

        OptionsMenuRow("Mini player", NavIcons.Split) {
            com.ozyern.exhale.desktop.ui.floating.MiniPlayer.toggle()
            onDismiss()
        }
        OptionsMenuRow("Copy link", NavIcons.Link) {
            runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(shareLink), null) }
            onDismiss()
        }
        OptionsMenuRow("Open in YouTube Music", NavIcons.OpenInNew) {
            runCatching { Desktop.getDesktop().browse(URI(link)) }
            onDismiss()
        }
        OptionsMenuRow(if (DolbyAccess.isInstalled) "Open Dolby Access" else "Get Dolby Access", NavIcons.Headphones) {
            DolbyAccess.open()
            onDismiss()
        }
    }
}

/**
 * A segmented control: the selected pill slides to whatever was picked rather than the colour simply
 * jumping between chips. [selected] of -1 means none of them — a sleep timer counting down, say.
 */
@Composable
private fun Segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    // The Android app's liquid glass segmented control: click a segment, or drag the pill along.
    com.ozyern.exhale.desktop.ui.glass.LiquidSegmented(labels, selected, onSelect, accent = MaterialTheme.colorScheme.primary, fill = true)
}

