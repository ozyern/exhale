/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import androidx.compose.ui.layout.onPlaced
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.navigation.NavController
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.bestpart.LyricLine
import com.ozyern.exhale.constants.AutoLoadMoreKey
import com.ozyern.exhale.constants.EightDEnabledKey
import com.ozyern.exhale.constants.HideVolumeBarKey
import com.ozyern.exhale.constants.LyricsAnimationStyle
import com.ozyern.exhale.constants.PureBlackKey
import com.ozyern.exhale.constants.ShowBestPartKey
import com.ozyern.exhale.constants.ShowLyricPreviewKey
import com.ozyern.exhale.constants.ShowTotalDurationKey
import com.ozyern.exhale.constants.ShowUpNextKey
import com.ozyern.exhale.constants.ShowVideoSwitchKey
import com.ozyern.exhale.constants.UnderArtGlow
import com.ozyern.exhale.constants.UnderArtGlowKey
import com.ozyern.exhale.core.AudioDeviceMenu
import com.ozyern.exhale.extensions.togglePlayPause
import com.ozyern.exhale.lyrics.LyricsUtils
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.phoneconnect.OutputVolume
import com.ozyern.exhale.phoneconnect.rememberArtistLine
import com.ozyern.exhale.playback.PlaybackRepeatMode
import com.ozyern.exhale.ui.component.BottomSheetState
import com.ozyern.exhale.ui.component.DjReadout
import com.ozyern.exhale.ui.component.LocalBottomSheetPageState
import com.ozyern.exhale.ui.component.LocalMenuState
import com.ozyern.exhale.ui.component.Lyrics
import com.ozyern.exhale.ui.component.expandedAnchor
import com.ozyern.exhale.ui.component.rememberBottomSheetState
import com.ozyern.exhale.ui.component.rememberLyricsStyle
import com.ozyern.exhale.ui.lyricsflow.CurrentLyricStrip
import com.ozyern.exhale.ui.lyricsflow.immersive.ImmersiveLyricsButton
import com.ozyern.exhale.ui.menu.LyricsMenu
import com.ozyern.exhale.ui.menu.PlayerMenu
import com.ozyern.exhale.ui.utils.ShowOffsetDialog
import com.ozyern.exhale.ui.player.controls.BarGradient
import com.ozyern.exhale.ui.player.controls.BestPartPill
import com.ozyern.exhale.ui.player.controls.FavouriteGlyph
import com.ozyern.exhale.ui.player.controls.MARQUEE_ARTIST_STAGGER_MS
import com.ozyern.exhale.ui.player.controls.MarqueeText
import com.ozyern.exhale.ui.player.controls.MoreGlyph
import com.ozyern.exhale.ui.player.controls.PlayerActionRow
import com.ozyern.exhale.ui.player.controls.TransportRow
import com.ozyern.exhale.ui.player.controls.VolumeRow
import com.ozyern.exhale.ui.utils.ExhaleMotion
import com.ozyern.exhale.ui.utils.LocalWindowPosture
import com.ozyern.exhale.ui.utils.ShowMediaInfo
import com.ozyern.exhale.ui.utils.resize
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

/**
 * Espresso, the vinyl player: the song as a record on a turntable, over the same controls every other
 * player has. The dock's cover becomes the record's label as the player opens ([RecordMorphOverlay]);
 * for lyrics and the queue the record itself shrinks into the page's header.
 */
@Composable
internal fun EspressoPlayerScreen(
    playerSheetState: BottomSheetState,
    navController: NavController,
    mediaMetadata: MediaMetadata,
    playbackState: Int,
    isPlaying: Boolean,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    /** False while someone else in a listening party drives the music. */
    mayControl: Boolean,
    video: ClassicVideo,
    volume: SystemVolume,
    sleepTimer: SleepTimerState,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    val pageState = LocalBottomSheetPageState.current
    val density = LocalDensity.current
    val currentSong by playerConnection.currentSong.collectAsStateWithLifecycle(initialValue = null)
    val currentLyrics by playerConnection.currentLyrics.collectAsStateWithLifecycle(initialValue = null)
    val snapshot by playerConnection.playbackSnapshot.collectAsStateWithLifecycle()
    val isMuted by playerConnection.isMuted.collectAsStateWithLifecycle()
    val pureBlack by rememberPreference(PureBlackKey, false)
    var keepPlaying by rememberPreference(AutoLoadMoreKey, true)
    var eightD by rememberPreference(EightDEnabledKey, false)
    val glowLevel by rememberEnumPreference(UnderArtGlowKey, UnderArtGlow.SOFT)
    val showLyricPreview by rememberPreference(ShowLyricPreviewKey, true)
    val showBestPart by rememberPreference(ShowBestPartKey, true)
    val showUpNext by rememberPreference(ShowUpNextKey, false)
    val showTotalDuration by rememberPreference(ShowTotalDurationKey, false)
    val hideVolumeBar by rememberPreference(HideVolumeBarKey, false)
    val videoSwitch by rememberPreference(ShowVideoSwitchKey, true)
    val lyricsStyle by rememberLyricsStyle()

    var page by rememberSaveable { mutableStateOf(PlayerInternalState.COVER) }
    var showOutput by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    val finish = rememberVinylFinish()
    val palette = rememberArtworkPalette(mediaMetadata.thumbnailUrl)
    val glow = animateColorAsState(palette.accent, tween(COLOUR_MS), label = "vinylGlow")
    val coverColours by rememberNowPlayingGradient(mediaMetadata.thumbnailUrl, false)
    val bar = remember(coverColours, finish) { coverColours?.let(::coverBarGradient) ?: BarGradient(finish.light, finish.accent) }
    val shown = !playerSheetState.isCollapsed
    val spinning = isPlaying || (playbackState == Player.STATE_BUFFERING && playerConnection.player.playWhenReady)
    // A player swap or a focus change can pause for a moment; the button waits it out.
    var glyphPlaying by remember { mutableStateOf(isPlaying) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) delay(PAUSE_SETTLE_MS)
        glyphPlaying = isPlaying
    }

    val clock = rememberPlayhead(isPlaying, shown, mediaMetadata)
    val held: () -> Long? = { clock.held }

    val dockPage = remember { PlayerPage() }
    val posture = LocalWindowPosture.current

    // 0 the turntable, 1 lyrics or the queue; the record, the titles and the page all follow it.
    val opened = remember { Animatable(if (page == PlayerInternalState.COVER) 0f else 1f) }
    var panel by remember { mutableStateOf(if (page == PlayerInternalState.QUEUE) page else PlayerInternalState.LYRICS) }
    LaunchedEffect(page) {
        if (page != PlayerInternalState.COVER) panel = page
        opened.animateTo(if (page == PlayerInternalState.COVER) 0f else 1f, PageMorph.motion())
    }
    val scope = rememberCoroutineScope()
    key(playerSheetState.isExpanded) {
        PredictiveBackHandler(enabled = page != PlayerInternalState.COVER && playerSheetState.takesBack) { events ->
            val from = opened.value
            try {
                events.collect { if (from >= PageMorph.BACK_PREVIEW) opened.snapTo(PageMorph.backPreview(from, it.progress)) }
                page = PlayerInternalState.COVER
            } catch (e: CancellationException) {
                scope.launch { opened.animateTo(1f, PageMorph.motion()) }
                throw e
            }
        }
    }
    PageRequests(playerSheetState) { page = it }

    // The controls leave while the lyrics are read or the queue scrolled, and come back on a scroll up.
    var controlsWanted by remember { mutableStateOf(true) }
    var touchedAt by remember { mutableLongStateOf(0L) }
    val lyricsDecide = lyricsStyle == LyricsAnimationStyle.STANDARD
    val covered = showOptions || menuState.isVisible || pageState.isVisible
    LaunchedEffect(page, touchedAt, covered, lyricsDecide) {
        if (page == PlayerInternalState.LYRICS && lyricsDecide && touchedAt != 0L) return@LaunchedEffect
        if (page == PlayerInternalState.QUEUE && touchedAt != 0L) return@LaunchedEffect
        controlsWanted = true
        if (page != PlayerInternalState.LYRICS || lyricsDecide || covered) return@LaunchedEffect
        delay(READING_MS)
        controlsWanted = false
    }
    LaunchedEffect(page) {
        controlsWanted = true
    }
    val flip = with(density) { 48.dp.toPx() }
    val queueScroll = remember(flip) { ScrollAway(flip) { controlsWanted = it } }

    val openFullMenu: () -> Unit = {
        menuState.show(large = true) {
            PlayerMenu(
                mediaMetadata = mediaMetadata,
                navController = navController,
                playerBottomSheetState = playerSheetState,
                onShowDetailsDialog = { pageState.showFloating { ShowMediaInfo(mediaMetadata.id) } },
                onDismiss = menuState::dismiss,
            )
        }
    }
    val toggleVideo: () -> Unit = {
        val selected = !video.watch
        if (selected && video.unavailable) video.requestStream()
        video.select(selected)
        if (selected) page = PlayerInternalState.COVER
    }
    val resolvedLike = currentSong?.song?.takeIf { it.id == mediaMetadata.id }?.let { it.id to it.liked }

    val moreButton: @Composable () -> Unit = {
        Box {
            V2OptionsMenuHost(
                expanded = showOptions,
                onDismiss = { showOptions = false },
                mediaMetadata = mediaMetadata,
                navController = navController,
                playerBottomSheetState = playerSheetState,
                onMore = openFullMenu,
                sleepTimerLabel = { sleepTimer.menuLabel },
                onOpenSleepTimer = { sleepTimer.showDialog.value = true },
                watchingVideo = video.watch,
                onToggleVideo = toggleVideo.takeIf { video.canWatch },
            )
            MoreGlyph(
                open = showOptions,
                contentDescription = stringResource(R.string.more_options),
                onClick = { showOptions = true },
                onLongClick = openFullMenu,
            )
        }
    }
    val credits: @Composable (Modifier, Boolean) -> Unit = { creditsModifier, inHeader ->
        val openArtist = rememberArtistOpener(navController, playerSheetState::collapseSoft)
        val artistLine = rememberArtistLine(mediaMetadata.artists.joinToString { it.name })
        Crossfade(
            Triple(mediaMetadata.title, artistLine, mediaMetadata.explicit),
            animationSpec = tween(300),
            label = "vinylCredits",
            modifier = creditsModifier,
        ) { (title, artist, explicit) ->
            var long by remember { mutableStateOf(false) }
            val size = if (inHeader) 17.sp else 21.sp
            Column {
                MarqueeText(
                    text = title,
                    style = TextStyle(fontSize = size, lineHeight = size * 1.24f, fontWeight = FontWeight.Bold),
                    color = Color.White,
                    enabled = shown,
                    leading = if (explicit) ({ ExplicitBadge(fontSize = size, color = Color.White) }) else null,
                    onOverflowChange = { long = it },
                    modifier = Modifier.clickable(interactionSource = null, indication = null) {
                        mediaMetadata.album?.id?.let {
                            playerSheetState.collapseSoft()
                            navController.navigate("album/$it")
                        }
                    },
                )
                MarqueeText(
                    text = artist,
                    style = TextStyle(fontSize = if (inHeader) 15.sp else 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium),
                    color = Color.White.copy(alpha = 0.62f),
                    enabled = shown,
                    startDelayMillis = if (long) MARQUEE_ARTIST_STAGGER_MS else 0L,
                    modifier = Modifier.clickable(interactionSource = null, indication = null) { openArtist(mediaMetadata.artists) },
                )
                if (!inHeader) DjReadout(Modifier.padding(top = 2.dp), color = Color.White.copy(alpha = 0.5f))
            }
        }
    }
    val titleRow: @Composable (Modifier) -> Unit = { rowModifier ->
        Row(rowModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            credits(Modifier.weight(1f), false)
            Spacer(Modifier.width(8.dp))
            LikeGlyphSwap(resolvedLike) { liked, songId ->
                FavouriteGlyph(
                    liked = liked,
                    songId = songId,
                    contentDescription = stringResource(if (liked) R.string.liked else R.string.action_like),
                    onClick = playerConnection::toggleLike,
                )
            }
            moreButton()
        }
    }

    val stage: @Composable (Modifier, (() -> Float)?) -> Unit = { stageModifier, inHeader ->
        val stream = video.stream.takeIf { video.watch }
        if (stream != null) {
            YouTubeVideoPane(
                stream = stream,
                connection = playerConnection,
                videoController = video.controller,
                visible = page == PlayerInternalState.COVER && shown,
                modifier = stageModifier.graphicsLayer { alpha = PageMorph.playerChrome(opened.value) },
                onClose = { video.select(false) },
            )
        } else {
            val thumb = with(density) { Rect(Offset(HeaderEdge.toPx(), HeaderTop.toPx()), Size(HeaderRecord.toPx(), HeaderRecord.toPx())) }
            VinylStage(
                artwork = mediaMetadata.thumbnailUrl?.resize(720, 720),
                trackKey = mediaMetadata.id,
                progress = clock.fraction,
                playing = spinning,
                visible = shown,
                finish = finish,
                pressing = pressingFor(mediaMetadata),
                glow = { glow.value.copy(alpha = if (pureBlack) 0f else vinylGlow(glowLevel)) },
                dockPage = dockPage,
                gutter = 12.dp,
                inHeader = inHeader ?: { 0f },
                headerPlace = thumb,
                onSwipe = if (page != PlayerInternalState.COVER) null else { forward ->
                    if (mayControl && if (forward) canSkipNext else canSkipPrevious) playerConnection.requestSkip(forward)
                },
                modifier = stageModifier.then(
                    rememberDragToQueueModifier(
                        enabled = page == PlayerInternalState.COVER,
                        state = playerSheetState,
                        onOpenQueue = { page = PlayerInternalState.QUEUE },
                    ),
                ),
            )
        }
    }

    // The lyrics are laid out a moment after a song settles, so opening them builds nothing mid-flight.
    var lyricsReady by remember(mediaMetadata.id) { mutableStateOf(false) }
    LaunchedEffect(mediaMetadata.id, shown) {
        if (!shown) return@LaunchedEffect
        delay(LYRICS_READY_MS)
        lyricsReady = true
    }
    var introKey by remember { mutableStateOf(0) }
    LaunchedEffect(shown) { if (shown) introKey++ }
    val pageUp by remember { derivedStateOf { opened.value > 0.01f } }
    val landed by remember { derivedStateOf { opened.value > 0.6f } }
    val pageBody: @Composable (Modifier) -> Unit = { bodyModifier ->
        Box(bodyModifier) {
            val lyricsUp = panel == PlayerInternalState.LYRICS && pageUp
            if (lyricsReady || (lyricsUp && landed)) {
                Lyrics(
                    sliderPositionProvider = held,
                    showLyrics = true,
                    introKey = introKey,
                    controlsOpen = controlsWanted,
                    onRevealControls = { if (lyricsUp) controlsWanted = true },
                    onHideControls = { if (lyricsUp) controlsWanted = false },
                    flowGutter = 30.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .outOfReach { !lyricsUp }
                        .graphicsLayer {
                            val up = PageMorph.panel(opened.value, page == PlayerInternalState.LYRICS)
                            alpha = up
                            translationY = (1f - up) * 32.dp.toPx()
                        },
                )
            }
            if (panel == PlayerInternalState.QUEUE && pageUp) {
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .nestedScroll(queueScroll)
                        .graphicsLayer {
                            val up = PageMorph.panel(opened.value, page == PlayerInternalState.QUEUE)
                            alpha = up
                            translationY = (1f - up) * 32.dp.toPx()
                        },
                ) {
                    val queueSheet = rememberBottomSheetState(
                        dismissedBound = 0.dp,
                        expandedBound = maxHeight,
                        initialAnchor = expandedAnchor,
                        animateOnMount = false,
                    )
                    Queue(
                        state = queueSheet,
                        playerBottomSheetState = playerSheetState,
                        navController = navController,
                        background = Color.Transparent,
                        onBackgroundColor = Color.White,
                        TextBackgroundColor = Color.White,
                        textButtonColor = Color.White,
                        iconButtonColor = Color.White,
                        pureBlack = false,
                        showInlineLyrics = false,
                        showHeaderRow = false,
                        showTogglePills = false,
                        sheetDraggable = false,
                        handleBack = false,
                        applyTopSystemInset = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    val underMenu = animateFloatAsState(if (covered) 0.5f else 1f, ExhaleMotion.crisp(), label = "controlsUnderMenu")
    val outputLevel by OutputVolume.level.collectAsStateWithLifecycle()
    val controls: @Composable (Modifier, Boolean, Boolean) -> Unit = { controlsModifier, tight, roomForVolume ->
        androidx.compose.runtime.CompositionLocalProvider(com.ozyern.exhale.ui.player.controls.LocalBarHeights provides SlimBars) { Column(controlsModifier) {
            NowPlayingSeekBar(
                playerConnection = playerConnection,
                fraction = clock.fraction,
                durationMs = clock.lengthMs,
                showTotalDuration = showTotalDuration,
                accent = bar,
                onScrub = { if (mayControl) clock.held = (it * clock.lengthMs).toLong() },
                onScrubFinished = {
                    clock.held?.let {
                        playerConnection.player.seekTo(it)
                        clock.positionMs = it
                    }
                    clock.held = null
                },
                onOpenQualitySettings = {
                    playerSheetState.collapseSoft()
                    navController.navigate("settings/player")
                },
            )
            if (showUpNext && !tight) {
                UpNextSong(playerConnection, titleColor = Color.White, subtitleColor = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 4.dp))
            }
            Spacer(Modifier.height(if (tight) 2.dp else 8.dp))
            Box(Modifier.graphicsLayer { alpha = underMenu.value }) {
                TransportRow(
                    isPlaying = if (mayControl) glyphPlaying else !isMuted,
                    isLoading = false,
                    previousEnabled = mayControl && canSkipPrevious,
                    nextEnabled = mayControl && canSkipNext,
                    onPrevious = { playerConnection.requestSkip(forward = false) },
                    onPlayPause = { if (mayControl) playerConnection.player.togglePlayPause() else playerConnection.toggleMute() },
                    onNext = { playerConnection.requestSkip(forward = true) },
                    compact = tight,
                    animationsActive = shown,
                )
            }
            if (!hideVolumeBar && roomForVolume) {
                Spacer(Modifier.height(if (tight) 4.dp else 12.dp))
                VinylVolume(volume, outputLevel, bar, Modifier.graphicsLayer { alpha = underMenu.value })
            }
            Box(
                Modifier.fillMaxWidth().padding(top = if (tight) 4.dp else 10.dp, bottom = 2.dp).graphicsLayer { alpha = underMenu.value },
                contentAlignment = Alignment.Center,
            ) {
                if (showOutput) ExhaleSoundOutputPopup(
                    onDismiss = { showOutput = false },
                    title = mediaMetadata.title,
                    artist = rememberArtistLine(mediaMetadata.artists.joinToString { it.name }),
                    artworkUrl = mediaMetadata.thumbnailUrl,
                    onMore = { showDevices = true },
                )
                val output by rememberActiveAudioOutput()
                val icons = com.ozyern.exhale.core.rememberAudioDeviceIcons()
                PlayerActionRow(
                    lyricsOpen = page == PlayerInternalState.LYRICS,
                    queueOpen = page == PlayerInternalState.QUEUE,
                    shuffleEnabled = snapshot.shuffleEnabled,
                    repeatMode = when (snapshot.repeatMode) {
                        PlaybackRepeatMode.ONE -> Player.REPEAT_MODE_ONE
                        PlaybackRepeatMode.ALL -> Player.REPEAT_MODE_ALL
                        else -> Player.REPEAT_MODE_OFF
                    },
                    autoplayEnabled = keepPlaying,
                    onToggleLyrics = { page = if (page == PlayerInternalState.LYRICS) PlayerInternalState.COVER else PlayerInternalState.LYRICS },
                    onToggleQueue = { page = if (page == PlayerInternalState.QUEUE) PlayerInternalState.COVER else PlayerInternalState.QUEUE },
                    onToggleShuffle = { if (mayControl) playerConnection.setShuffleEnabled(!snapshot.shuffleEnabled) },
                    onCycleRepeat = { if (mayControl) playerConnection.cycleRepeatMode() },
                    onToggleAutoplay = { keepPlaying = !keepPlaying },
                    onOpenOutput = { showOutput = true },
                    onListenTogether = {},
                    onOpenListenTogetherMembers = {},
                    eightDEnabled = eightD,
                    onToggleEightD = { eightD = !eightD },
                    outputSymbol = rememberRemoteOutputSymbol() ?: output?.let { icons.symbol(it.name, it.type) } ?: "airplayaudio",
                )
            }
            if (!tight) {
                OutputDeviceLabel(
                    playerConnection = playerConnection,
                    color = Color.White,
                    onOpenInAppPicker = { showDevices = true },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 6.dp),
                )
            }
        } }
    }
    val lyricStrip: @Composable () -> Unit = {
        if (showLyricPreview) {
            CurrentLyricStrip(sliderPositionProvider = held, onClick = { page = PlayerInternalState.LYRICS }, active = shown && page == PlayerInternalState.COVER)
        }
    }
    val bestPart: @Composable (Modifier) -> Unit = { pillModifier ->
        if (showBestPart && !video.active) {
            val lines = remember(currentLyrics?.lyrics) {
                val raw = currentLyrics?.lyrics.orEmpty()
                if (!raw.trimStart().startsWith("[")) emptyList()
                else runCatching { LyricsUtils.parseLyrics(raw).map { LyricLine(it.time, it.text) } }.getOrDefault(emptyList())
            }
            BestPartPill(
                videoId = mediaMetadata.id,
                durationMs = clock.lengthMs,
                lines = lines,
                positionMs = { clock.positionMs },
                mixing = false,
                onSeek = {
                    if (mayControl) {
                        playerConnection.player.seekTo(it)
                        clock.positionMs = it
                    }
                },
                modifier = pillModifier,
            )
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .onPlaced { dockPage.sheet = it }
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) if (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed && !it.previousPressed }) {
                        touchedAt = System.currentTimeMillis()
                    }
                }
            },
    ) {
        if (!pureBlack) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                LiveArtworkBackdrop(mediaMetadata.thumbnailUrl, palette, heroHeight = maxHeight * 0.55f)
            }
            Spacer(
                Modifier.fillMaxSize().background(GroundShade).drawBehind {
                    drawRect(Color.Black, alpha = PageMorph.SCRIM_MAX * opened.value)
                },
            )
        }
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
            val beside = !posture.tabletop && (posture.book || maxWidth > maxHeight * 1.05f)
            val low = maxHeight < 380.dp
            val tight = beside && maxHeight < 480.dp || posture.tabletop
            val chrome = animateFloatAsState(
                if (controlsWanted || beside || posture.tabletop) 1f else 0f,
                if (controlsWanted) ControlsShowSpec() else ControlsHideSpec(),
                label = "vinylControls",
            )
            Column(Modifier.fillMaxSize()) {
                TopStrip(
                    sheet = playerSheetState,
                    navController = navController,
                    video = video.takeIf { videoSwitch && it.canWatch },
                    coverShare = { PageMorph.playerChrome(opened.value) },
                    interactive = page == PlayerInternalState.COVER,
                    onToggleVideo = toggleVideo,
                    bestPart = { if (page == PlayerInternalState.COVER) bestPart(it) },
                )
                if (beside) {
                    Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            stage(
                                Modifier.fillMaxSize().graphicsLayer {
                                    alpha = PageMorph.playerChrome(opened.value)
                                    val scale = androidx.compose.ui.util.lerp(PageMorph.STAGE_SCALE, 1f, alpha)
                                    scaleX = scale
                                    scaleY = scale
                                },
                                null,
                            )
                            pageBody(Modifier.fillMaxSize())
                        }
                        Column(Modifier.weight(1f).widthIn(max = 520.dp).padding(horizontal = 26.dp)) {
                            titleRow(Modifier)
                            if (!low) lyricStrip() else Spacer(Modifier.height(6.dp))
                            controls(Modifier, tight, !tight)
                        }
                    }
                } else {
                    StackedPages(
                        chrome = { chrome.value },
                        halves = posture.tabletop,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        cover = {
                            Column(Modifier.fillMaxSize()) {
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    stage(
                                        Modifier.fillMaxSize().graphicsLayer { alpha = if (opened.value > 0f) headerShare(opened.value, chrome.value) else 1f },
                                    ) { opened.value }
                                }
                                Column(
                                    Modifier
                                        .outOfReach { landed }
                                        .graphicsLayer { alpha = PageMorph.playerChrome(opened.value) }
                                        .padding(horizontal = SideEdge),
                                ) {
                                    titleRow(Modifier)
                                    lyricStrip()
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                        },
                        page = {
                            Column(Modifier.fillMaxSize().outOfReach { !pageUp }) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .layout { measurable, constraints ->
                                            val row = measurable.measure(constraints)
                                            val height = (row.height * chrome.value).roundToInt()
                                            layout(row.width, height) { row.place(0, height - row.height) }
                                        }
                                        .height(HeaderTop + HeaderRecord + 10.dp)
                                        .graphicsLayer { alpha = PageMorph.pageChrome(opened.value) * chrome.value }
                                        .padding(start = HeaderEdge, end = 14.dp, top = HeaderTop, bottom = 10.dp),
                                ) {
                                    Spacer(
                                        Modifier.size(HeaderRecord).clip(CircleShape).clickable(interactionSource = null, indication = null) {
                                            page = PlayerInternalState.COVER
                                        },
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    credits(Modifier.weight(1f), true)
                                    if (panel == PlayerInternalState.LYRICS) {
                                        ImmersiveLyricsButton(currentLyrics?.lyrics, tint = Color.White)
                                        MoreGlyph(
                                            open = false,
                                            contentDescription = stringResource(R.string.more_options),
                                            onClick = {
                                                menuState.show {
                                                    LyricsMenu(
                                                        lyricsProvider = { currentLyrics },
                                                        songProvider = { currentSong?.song },
                                                        mediaMetadataProvider = { mediaMetadata },
                                                        onDismiss = menuState::dismiss,
                                                        onShowOffsetDialog = { pageState.show { ShowOffsetDialog(songProvider = { currentSong?.song }) } },
                                                    )
                                                }
                                            },
                                        )
                                    } else if (pageUp) moreButton()
                                }
                                pageBody(Modifier.weight(1f).fillMaxWidth())
                            }
                        },
                        controls = {
                            Column(Modifier.padding(horizontal = SideEdge)) {
                                if (page == PlayerInternalState.LYRICS) {
                                    Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
                                        LyricsSourceChip(mediaMetadata)
                                    }
                                }
                                controls(Modifier, posture.tabletop, !posture.tabletop)
                            }
                        },
                    )
                }
            }
        }
    }
    if (showDevices) AudioDeviceMenu(onDismiss = { showDevices = false })
}

/** The record's own presence in a page's header: it folds away with the header, not before it has got there. */
private fun headerShare(opened: Float, chrome: Float): Float = 1f - opened.coerceIn(0f, 1f) * (1f - chrome.coerceIn(0f, 1f))

/**
 * The turntable page and the lyrics or queue page in one place, over the controls. As the controls
 * leave ([chrome] running to 0) the page grows into their room; the turntable never changes size.
 */
@Composable
private fun StackedPages(
    chrome: () -> Float,
    halves: Boolean,
    cover: @Composable () -> Unit,
    page: @Composable () -> Unit,
    controls: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        contents = listOf({ Box { controls() } }, { Box { cover() } }, { Box { page() } }),
        modifier = modifier,
    ) { (controlParts, coverParts, pageParts), constraints ->
        val width = constraints.maxWidth
        val total = constraints.maxHeight
        val foot = controlParts.first().measure(Constraints(minWidth = width, maxWidth = width, maxHeight = if (halves) total / 2 else total))
        val footHeight = if (halves) total / 2 else foot.height
        val shown = chrome().coerceIn(0f, 1f)
        val rest = (total - footHeight).coerceAtLeast(0)
        val turntable = coverParts.first().measure(Constraints.fixed(width, rest))
        val sheet = pageParts.first().measure(Constraints.fixed(width, (total - footHeight * shown).roundToInt().coerceAtLeast(rest)))
        layout(width, total) {
            turntable.place(0, 0)
            sheet.place(0, 0)
            if (shown > 0.01f) foot.placeWithLayer(0, rest + ((1f - shown) * foot.height / 2f).roundToInt()) { alpha = shown }
        }
    }
}

/** Kept laid out but out of sight and touch while [away]. */
private fun Modifier.outOfReach(away: () -> Boolean): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { placeable.place(if (away()) OUT_OF_REACH_PX else 0, 0) }
}

/** The grab handle, what the song is playing from, a listening party, and the song or its video. */
@Composable
private fun TopStrip(
    sheet: BottomSheetState,
    navController: NavController,
    video: ClassicVideo?,
    coverShare: () -> Float,
    interactive: Boolean,
    onToggleVideo: () -> Unit,
    bestPart: @Composable (Modifier) -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)) {
        Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(48.dp, 5.dp)
                    .graphicsLayer {
                        val pulled = ((1f - sheet.progress) / 0.22f).coerceIn(0f, 1f)
                        scaleX = 1f + 0.45f * pulled
                        alpha = 0.5f + 0.5f * pulled
                    }
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.7f))
                    .clickable { sheet.collapseSoft() },
            )
            PlayingFromLabel(
                playerConnection = playerConnection,
                color = Color.White,
                modifier = Modifier.padding(top = 8.dp).widthIn(max = 132.dp).graphicsLayer { alpha = coverShare() },
            )
            val party by koinViewModel<com.ozyern.exhale.viewmodels.JamViewModel>().session.collectAsStateWithLifecycle()
            party?.let {
                PartyChip(it.code, it.members.size, Color.White) {
                    sheet.collapseSoft()
                    navController.navigate("listen_together/party")
                }
            }
        }
        if (interactive) bestPart(Modifier.align(Alignment.TopStart).padding(start = 14.dp).graphicsLayer { alpha = coverShare() })
        if (video != null && interactive) {
            VideoModePill(
                watchingVideo = video.watch,
                loading = video.watch && video.stream == null && !video.unavailable,
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 14.dp).graphicsLayer { alpha = coverShare() },
                onToggle = onToggleVideo,
            )
        }
    }
}

/** The phone's volume, or the output's own while the sound is there. */
@Composable
private fun VinylVolume(volume: SystemVolume, outputLevel: Float?, accent: BarGradient, modifier: Modifier) {
    var held by remember { mutableStateOf<Float?>(null) }
    val system by volume.volume
    val level = animateFloatAsState(held ?: outputLevel ?: system, tween(150), label = "vinylVolume")
    Box(modifier.fillMaxWidth()) {
        VolumeRow(
            value = { level.value },
            onValueChange = {
                held = it
                if (outputLevel != null) OutputVolume.set(it)
                else volume.audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (it * volume.max).roundToInt(), 0)
            },
            onValueChangeFinished = { held = null },
            accent = accent,
        )
    }
}

/** Opens the page another part of the app asked for, once the player is up. */
@Composable
private fun PageRequests(sheet: BottomSheetState, onOpen: (PlayerInternalState) -> Unit) {
    val connection = LocalPlayerConnection.current ?: return
    val open by rememberUpdatedState(onOpen)
    LaunchedEffect(connection) {
        for ((request, page) in listOf(
            connection.requestShowLyrics to PlayerInternalState.LYRICS,
            connection.requestShowQueue to PlayerInternalState.QUEUE,
        )) launch {
            request.collect { wanted ->
                if (!wanted) return@collect
                if (!sheet.isExpanded) withTimeoutOrNull(SHEET_SETTLE_MS) { snapshotFlow { sheet.isExpanded }.first { it } }
                open(page)
                request.value = false
            }
        }
    }
}

/** Turns a scroll into showing (back up) or hiding (on down) once it has gone [distance] one way. */
private class ScrollAway(private val distance: Float, private val onShow: (Boolean) -> Unit) : NestedScrollConnection {
    private var travel = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        val dy = consumed.y + available.y
        travel = if (dy != 0f && (travel == 0f || (dy < 0f) == (travel < 0f))) travel + dy else dy
        if (travel <= -distance || travel >= distance) {
            onShow(travel > 0f)
            travel = 0f
        }
        return Offset.Zero
    }
}

/** Where the song is, looked at ten times a second while the player is open. */
private class Playhead {
    var positionMs by mutableLongStateOf(0L)
    var lengthMs by mutableLongStateOf(0L)

    /** Where a finger is holding the bar, until it lets go. */
    var held by mutableStateOf<Long?>(null)
    val fraction: () -> Float = {
        if (lengthMs > 0) ((held ?: positionMs).toFloat() / lengthMs).coerceIn(0f, 1f) else 0f
    }
}

@Composable
private fun rememberPlayhead(playing: Boolean, shown: Boolean, song: MediaMetadata): Playhead {
    val player = LocalPlayerConnection.current?.player
    val head = remember { Playhead() }
    LaunchedEffect(song.id) { head.held = null }
    LaunchedEffect(player, playing, shown, song.id) {
        if (player == null) return@LaunchedEffect
        do {
            head.positionMs = player.currentPosition.coerceAtLeast(0L)
            // Some files never report a length; the library's stands in.
            head.lengthMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: (song.duration.coerceAtLeast(0) * 1000L)
            delay(if (playing) 100 else 500)
        } while (shown)
    }
    return head
}

private val GroundShade = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.30f),
    0.5f to Color.Black.copy(alpha = 0.46f),
    1f to Color.Black.copy(alpha = 0.72f),
)
private val SideEdge: Dp = 30.dp
private val HeaderEdge = 26.dp
private val HeaderTop = 6.dp
private val HeaderRecord = 54.dp
private val SlimBars = 4.dp to 8.dp
private const val COLOUR_MS = 350
private const val PAUSE_SETTLE_MS = 120L
private const val READING_MS = 3_000L
private const val LYRICS_READY_MS = 1_250L
private const val SHEET_SETTLE_MS = 1_000L
private const val OUT_OF_REACH_PX = 100_000
