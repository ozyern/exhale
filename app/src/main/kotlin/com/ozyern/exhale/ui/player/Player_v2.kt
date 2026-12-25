/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
// Apple Music player UI adapted from an open-source (GPL-3.0) base.

package com.ozyern.exhale.ui.player

import com.ozyern.exhale.ui.theme.holdTouches
import androidx.lifecycle.repeatOnLifecycle

import com.ozyern.exhale.ui.component.addPull
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.heroSideLiveBlur
import com.ozyern.exhale.ui.ios.compat.AppTheme

import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import org.koin.androidx.compose.koinViewModel
import coil3.compose.AsyncImage
import androidx.media3.common.C
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.playback.PlayerConnection
import com.ozyern.exhale.constants.PlayerBackgroundStyle
import com.ozyern.exhale.constants.PlayerBackgroundStyleKey
import com.ozyern.exhale.constants.PlayerLook
import com.ozyern.exhale.constants.PlayerLookKey
import com.ozyern.exhale.constants.PlayerStaticColorKey
import com.ozyern.exhale.constants.PlayerGradientStopsKey
import com.ozyern.exhale.ui.theme.decodeGradientStops
import androidx.compose.ui.graphics.luminance
import com.ozyern.exhale.constants.ShowPlayerThumbnailShadowKey
import com.ozyern.exhale.constants.PlayerThumbnailShadowElevationKey
import com.ozyern.exhale.constants.EnableGoogleCastKey
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.ui.component.BottomSheetState
import com.ozyern.exhale.ui.component.DjReadout
import com.ozyern.exhale.ui.component.LocalPooledGlass
import com.ozyern.exhale.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.ui.component.backdrop.backdrops.layerBackdrop
import com.ozyern.exhale.ui.component.heroFootLiveBlur
import com.ozyern.exhale.ui.component.PlayerSliderTrack
import com.ozyern.exhale.ui.theme.PlayerSliderColors
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.extensions.togglePlayPause
import com.ozyern.exhale.extensions.metadata
import com.ozyern.exhale.ui.component.Lyrics
import com.ozyern.exhale.ui.component.rememberBottomSheetState
import com.ozyern.exhale.ui.component.expandedAnchor
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import com.ozyern.exhale.constants.SwipeSensitivityKey
import com.ozyern.exhale.constants.SwipeThumbnailKey
import kotlin.math.roundToInt
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import com.ozyern.exhale.ui.component.LocalBottomSheetPageState
import com.ozyern.exhale.ui.component.LocalMenuState
import com.ozyern.exhale.ui.menu.LyricsMenu
import com.ozyern.exhale.ui.menu.PlayerMenu
import com.ozyern.exhale.ui.utils.ShowMediaInfo
import com.ozyern.exhale.ui.utils.ShowOffsetDialog
import com.ozyern.exhale.ui.utils.resize
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size as CoilSize
import com.ozyern.exhale.core.AudioDeviceMenu
import com.ozyern.exhale.core.ActiveAudioOutput
import com.ozyern.exhale.core.getActiveAudioOutput
import com.ozyern.exhale.R
import com.ozyern.exhale.utils.rememberPreference
import com.ozyern.exhale.constants.CompactPlayerInTabViewKey
import com.ozyern.exhale.LocalTabView
import com.ozyern.exhale.constants.ShowUpNextKey
import com.ozyern.exhale.constants.HideVolumeBarKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.ozyern.exhale.ui.player.customize.AbsoluteFrameDiyStickers
import com.ozyern.exhale.ui.player.customize.PlayerGlyph
import androidx.compose.ui.graphics.graphicsLayer
import com.ozyern.exhale.ui.utils.flamingoChrome
import com.ozyern.exhale.ui.player.customize.AnimatedPlayerGlyph
import com.ozyern.exhale.ui.player.customize.PlayerIconSlot
import com.ozyern.exhale.ui.player.customize.rememberDiyLayout
import com.ozyern.exhale.ui.player.customize.DiyOrientation
import com.ozyern.exhale.LocalPlayerConnection
import kotlinx.coroutines.launch
import com.ozyern.exhale.ui.utils.Motion

enum class PlayerInternalState { COVER, LYRICS, QUEUE }

/** Mirrors Player.kt's PARENT_SHEET_SETTLE_TIMEOUT_MS (private to that file). */
private const val V2_PARENT_SHEET_SETTLE_TIMEOUT_MS = 1_000L

// enabled flips instantly on hero-look/pause-state changes; animating the elevation
// (rather than adding/removing the shadow modifier on the raw boolean) is what makes
// it fade in/out instead of popping on in a single frame.
@Composable
private fun Modifier.customSoftShadow(elevation: androidx.compose.ui.unit.Dp, cornerRadius: androidx.compose.ui.unit.Dp, enabled: Boolean): Modifier {
    val animatedElevation by animateDpAsState(
        targetValue = if (enabled) elevation else 0.dp,
        label = "playerThumbnailShadowElevation",
    )
    return if (animatedElevation > 0.dp) shadow(animatedElevation, RoundedCornerShape(cornerRadius)) else this
}
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerV2(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier = Modifier,
    showDiyStickers: Boolean = true,
    forcedOrientation: DiyOrientation? = null,
    isPreviewOnly: Boolean = false,
    diyRootCoordinates: androidx.compose.ui.layout.LayoutCoordinates? = null,
    onCoverShowingChange: ((Boolean) -> Unit)? = null,
    /** Classic player uses these same squared panes, retaining its own cover. */
    auxiliaryPageState: PlayerAuxiliaryPageState? = null,
) {
    val deviceDensity = androidx.compose.ui.platform.LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = forcedOrientation?.let { it == DiyOrientation.LANDSCAPE } ?: (maxWidth > maxHeight)
        val referenceWidth = if (wide) 852f else 393f
        val referenceHeight = if (wide) 393f else 852f
        val scale = minOf(maxWidth.value / referenceWidth, maxHeight.value / referenceHeight).coerceAtLeast(0.1f)
        // One uniform viewport scale keeps glyphs, type and spacing in the same proportions.
        // The layer rule (see GlassPlates): glass samples everything that is NOT glass -- the
        // background (Player.kt records it as the page backdrop) plus this recording of the
        // player's content (artwork, title and artist, lyric line, seek bar, timestamps) -- and
        // is drawn above both, never into them, so glass never blurs other glass. The content
        // stays recorded all the while the player is open, so a menu's first frame is not empty.
        val overlayBackdrop = com.ozyern.exhale.ui.component.backdrop.backdrops.rememberLayerBackdrop()
        val glassPlates = remember { com.ozyern.exhale.ui.component.glass.GlassPlates() }
        val pageBackdrop = com.ozyern.exhale.ui.ios.foundation.currentIosBackdrop()
        val glassBackdrop = com.ozyern.exhale.ui.component.backdrop.backdrops.rememberCombinedBackdrop(
            pageBackdrop, overlayBackdrop,
        )
        CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(deviceDensity.density * scale, deviceDensity.fontScale),
            com.ozyern.exhale.ui.component.glass.LocalGlassPlates provides glassPlates,
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().layerBackdrop(overlayBackdrop)) {
                    PlayerV2Content(state, navController, Modifier, showDiyStickers, forcedOrientation,
                        isPreviewOnly, diyRootCoordinates, onCoverShowingChange, auxiliaryPageState)
                }
                CompositionLocalProvider(
                    com.ozyern.exhale.ui.component.glass.LocalGlassPalette provides glassPlates.palette,
                ) {
                    com.ozyern.exhale.ui.component.glass.GlassPlatesHost(glassPlates, glassBackdrop)
                }
            }
        }
    }
}

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun PlayerV2Content(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier = Modifier,
    showDiyStickers: Boolean = true,
    forcedOrientation: DiyOrientation? = null,
    isPreviewOnly: Boolean = false,
    /** See AbsoluteFrameDiyStickers' doc -- shared with classic Player.kt's own z < 0
     *  sticker band so both skins resolve stickers against the same frame. */
    diyRootCoordinates: androidx.compose.ui.layout.LayoutCoordinates? = null,
    /** Reports whether the cover is showing so Player.kt can hide its sticker overlay on Lyrics and Queue. */
    onCoverShowingChange: ((Boolean) -> Unit)? = null,
    auxiliaryPageState: PlayerAuxiliaryPageState? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    val playerConnection = LocalPlayerConnection.current ?: return
    val ui = rememberPlayerUiState(playerConnection)
    val mediaMetadata by ui.mediaMetadata
    val videoLookup by ui.rememberVideoStreamLookup()
    val availableVideo by playerConnection.videoAvailability.collectAsStateWithLifecycle()
    val canWatchVideo = availableVideo?.songId == mediaMetadata?.id && availableVideo != null
    val videoStream = (videoLookup as? com.ozyern.exhale.playback.VideoStreamLookup.Ready)
        ?.stream?.takeIf { it.mediaId == mediaMetadata?.id }
    val videoPresentation = LocalFullscreenVideo.current
    var previewWatchVideo by remember(mediaMetadata?.id) { mutableStateOf(false) }
    val watchVideo = if (isPreviewOnly || videoPresentation == null) previewWatchVideo else
        mediaMetadata?.id != null && videoPresentation.selectedVideoId == mediaMetadata?.id
    val selectVideo: (Boolean) -> Unit = { selected ->
        if (isPreviewOnly || videoPresentation == null) previewWatchVideo = selected
        // Picture only, as on Exhale master: the song keeps playing from its own stream (lossless
        // included). Switching used to stop it and restart it on standard audio, which was the
        // glitch every time Video was turned on or off.
        else videoPresentation.selectVideo(mediaMetadata?.id, selected)
    }
    LaunchedEffect(mediaMetadata?.id, state.isCollapsed, isPreviewOnly) {
        if (auxiliaryPageState != null) return@LaunchedEffect
        playerConnection.requestVideoAvailability(mediaMetadata?.id.takeIf { !state.isCollapsed && !isPreviewOnly })
    }
    DisposableEffect(playerConnection) {
        onDispose { if (auxiliaryPageState == null) playerConnection.requestVideoAvailability(null) }
    }
    LaunchedEffect(watchVideo, mediaMetadata?.id) {
        if (auxiliaryPageState != null) return@LaunchedEffect
        if (watchVideo) mediaMetadata?.id?.let(playerConnection::requestVideoStream)
        else playerConnection.clearVideoStreamRequest()
    }
    val isPlaying by ui.isPlaying
    // Delay pause transitions to avoid a false pause/play flash during player swaps or focus changes.
    var glyphPlaying by remember { mutableStateOf(isPlaying) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) delay(GLYPH_PAUSE_SETTLE_MS)
        glyphPlaying = isPlaying
    }
    // One canvas decoder for the whole V2 player, shared by the cover and the lyrics/queue
    // header (see PlayerV2Canvas.kt). Paused whenever the sheet is collapsed.
    val v2CrossfadeMs by ui.crossfadeDurationMs
    // Track-change ladder (TrackChoreography): cover -> words -> details -> ambience.
    val trackChoreography = rememberTrackChoreography(mediaMetadata)
    val artworkMetadata = trackChoreography.artwork.value
    val paneArtworkStore = remember { com.ozyern.artwork.ArtworkBitmapStore() }
    val textMetadata = trackChoreography.text.value
    val detailMetadata = trackChoreography.detail.value
    // Watching the video, it carries on in the dock while the player is closed (Exhale master).
    val videoInDock = watchVideo && videoStream != null && !isPreviewOnly
    DisposableEffect(videoInDock, mediaMetadata?.id) {
        CanvasPosterSource.dockedVideoFor = mediaMetadata?.id.takeIf { videoInDock }
        onDispose { if (videoInDock) CanvasPosterSource.dockedVideoFor = null }
    }
    val motionCovers by rememberPreference(com.ozyern.exhale.constants.MotionCoversKey, defaultValue = true)
    val canvasVideo = rememberCanvasVideoController(
        // With motion covers off the still artwork stays; a music video asked for still plays.
        mediaMetadata = trackChoreography.ambient.value.takeIf { motionCovers || watchVideo },
        isPlaying = isPlaying && (!state.isCollapsed || videoInDock),
        trackFadeMillis = ambientTransitionMillis(v2CrossfadeMs),
        videoStream = videoStream.takeIf { watchVideo },
        videoStartPositionMs = playerConnection.player.currentPosition,
    )
    val videoLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(canvasVideo, watchVideo, videoStream?.videoId, videoLifecycleOwner) {
        if (!watchVideo || videoStream == null) return@LaunchedEffect
        videoLifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            // Every 100 ms, as master checks it: small corrections often rather than large late ones.
            while (isActive) {
                canvasVideo.synchronizeTo(playerConnection.player)
                delay(100L)
            }
        }
    }
    // For the hero artwork's live swipe peek below: the neighbour thumbnail slides in from
    // whichever side the finger is dragging toward, tracking the drag itself rather than
    // only appearing once the gesture commits.
    val queueWindows by ui.queueWindows
    // Play-order index, not timeline order: queueWindows is built in play order
    // (PlayerExt.getQueueWindows), so ±1 here stays faithful on shuffle.
    val currentQueueIndex by ui.currentWindowIndex
    val nextMediaMetadata = queueWindows.getOrNull(currentQueueIndex + 1)?.mediaItem?.metadata
    val previousMediaMetadata = queueWindows.getOrNull(currentQueueIndex - 1)?.mediaItem?.metadata
    // Preload adjacent covers at the size ThumbnailImage will display.
    val heroPreloadUrls = remember(nextMediaMetadata?.thumbnailUrl, previousMediaMetadata?.thumbnailUrl) {
        listOfNotNull(
            nextMediaMetadata?.thumbnailUrl?.resize(1200, 1200),
            previousMediaMetadata?.thumbnailUrl?.resize(1200, 1200),
        )
    }
    val currentSong by ui.currentSong
    // Keep the previous like state until the database row for the new track arrives.
    val resolvedLike = currentSong?.song?.takeIf { it.id == detailMetadata?.id }?.let { it.id to it.liked }
    var lastResolvedLike by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val shownLike = resolvedLike ?: lastResolvedLike
    SideEffect { if (resolvedLike != null) lastResolvedLike = resolvedLike }
    val currentLyrics by ui.currentLyrics
    val menuState = LocalMenuState.current
    var showV2Options by remember { mutableStateOf(false) }
    // Where the finger opened the ⋯ pop-out. "More…" opens the full menu from there, so it unfolds
    // where the pop-out was; grown from the "More…" row itself, at the pop-out's left, it was
    // pinned against the left edge of the screen.
    var showRoutePopover by remember { mutableStateOf(false) }
    // Same condition as LyricsMenu's "Translate with AI" entry.
    val lyricsAiProvider by rememberPreference(com.ozyern.exhale.constants.AiProviderKey, com.ozyern.exhale.ai.AiDefaults.PROVIDER)
    val lyricsOpenRouterKey by rememberPreference(com.ozyern.exhale.constants.OpenRouterApiKey, "")
    val lyricsDeeplKey by rememberPreference(com.ozyern.exhale.constants.DeeplApiKey, "")
    val hasLyricsAiKey = if (lyricsAiProvider == "DeepL") lyricsDeeplKey.isNotBlank() else lyricsOpenRouterKey.isNotBlank()
    val bottomSheetPageState = LocalBottomSheetPageState.current
    val paneState: androidx.compose.runtime.MutableState<PlayerInternalState> =
        // Saved, so lyrics or the queue stay open through a rotation, a fold or the rail appearing.
        auxiliaryPageState ?: androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(PlayerInternalState.COVER) }
    var playerState by paneState
    // Mounted from the classic player the page has no inner transition to play (it starts on the
    // page), so lift its list in the way V2's own page change does.
    val auxMount = remember { Animatable(if (auxiliaryPageState != null) 0f else 1f) }
    LaunchedEffect(Unit) { auxMount.animateTo(1f, Motion.appear()) }
    val videoActive = watchVideo && videoStream != null && playerState == PlayerInternalState.COVER

    LaunchedEffect(playerState) {
        onCoverShowingChange?.invoke(playerState == PlayerInternalState.COVER)
    }

    // Shared by the swipe gesture and the neighboring-cover preview.
    val heroDragOffset = remember { Animatable(0f) }
    // Freeze the previewed cover during a skip so it cannot switch to the next neighbor.
    var committedPeek by remember { mutableStateOf<com.ozyern.exhale.models.MediaMetadata?>(null) }
    // Track that was current when the skip began; null means no skip is settling.
    var committedFromId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(committedFromId, artworkMetadata?.id) {
        val fromId = committedFromId ?: return@LaunchedEffect
        if ((artworkMetadata?.id ?: "") == fromId) {
            // If the skip fails, return the cover to its resting position.
            kotlinx.coroutines.delay(3_000)
            if (committedFromId == fromId) {
                committedPeek = null
                committedFromId = null
                heroDragOffset.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 300f))
            }
            return@LaunchedEffect
        }
        // Let the new cover draw for two frames before returning the card to rest.
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        heroDragOffset.snapTo(0f)
        committedPeek = null
        committedFromId = null
    }

    // Mini-player actions arrive through PlayerConnection.
    var lyricsIntroKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.isCollapsed) {
        if (!state.isCollapsed) lyricsIntroKey++
    }
    // Only the selected player skin should collect these requests; skip the editor preview.
    LaunchedEffect(isPreviewOnly) {
        if (isPreviewOnly || auxiliaryPageState != null) return@LaunchedEffect
        playerConnection.requestShowLyrics.collect { requested ->
            if (requested) {
                if (!state.isExpanded) {
                    withTimeoutOrNull(V2_PARENT_SHEET_SETTLE_TIMEOUT_MS) {
                        snapshotFlow { state.isExpanded }.first { it }
                    }
                }
                playerState = PlayerInternalState.LYRICS
                playerConnection.requestShowLyrics.value = false
            }
        }
    }
    LaunchedEffect(isPreviewOnly) {
        if (isPreviewOnly || auxiliaryPageState != null) return@LaunchedEffect
        playerConnection.requestShowQueue.collect { requested ->
            if (requested) {
                if (!state.isExpanded) {
                    withTimeoutOrNull(V2_PARENT_SHEET_SETTLE_TIMEOUT_MS) {
                        snapshotFlow { state.isExpanded }.first { it }
                    }
                }
                playerState = PlayerInternalState.QUEUE
                playerConnection.requestShowQueue.value = false
            }
        }
    }

    val listenTogetherManager = com.ozyern.exhale.LocalListenTogetherManager.current
    val listenTogetherRoleState = listenTogetherManager?.role?.collectAsStateWithLifecycle(initialValue = com.ozyern.exhale.listentogether.RoomRole.NONE)
    val isListenTogetherGuest = listenTogetherRoleState?.value == com.ozyern.exhale.listentogether.RoomRole.GUEST
    val isMuted by ui.isMuted
    val canSkipPrevious by ui.canSkipPrevious
    val canSkipNext by ui.canSkipNext

    var controlsVisible by remember { mutableStateOf(true) }
    var lastInteractionTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // The default lyrics put the controls away as the reader scrolls on through the lines and
    // bring them back on a scroll back or a tap low on the page; the other styles hide them on a timer.
    val lyricsStyle by com.ozyern.exhale.utils.rememberEnumPreference(
        com.ozyern.exhale.constants.LyricsAnimationStyleKey,
        com.ozyern.exhale.constants.DefaultLyricsAnimationStyle,
    )
    val lyricsDriveControls = lyricsStyle == com.ozyern.exhale.constants.LyricsAnimationStyle.STANDARD
    val lyricsDriveControlsNow by androidx.compose.runtime.rememberUpdatedState(lyricsDriveControls)

    LaunchedEffect(playerState, lastInteractionTime, showV2Options, menuState.isVisible, bottomSheetPageState.isVisible) {
        if (playerState == PlayerInternalState.LYRICS) {
            // The default lyrics move the controls themselves; this reran on every touch and put
            // them straight back while a scroll was putting them away.
            if (lyricsDriveControls) return@LaunchedEffect
            controlsVisible = true
            if (showV2Options || menuState.isVisible || bottomSheetPageState.isVisible) return@LaunchedEffect
            delay(3000)
            controlsVisible = false
        } else if (playerState != PlayerInternalState.QUEUE) {
            controlsVisible = true
        }
    }
    // Hide controls while scrolling down the queue and show them when scrolling up.
    LaunchedEffect(playerState) {
        if (playerState == PlayerInternalState.QUEUE) controlsVisible = true
    }
    // Require sustained movement to prevent finger jitter from toggling the controls.
    val queueControlsFlipPx = with(androidx.compose.ui.platform.LocalDensity.current) { 48.dp.toPx() }
    val queueControlsScroll = remember(queueControlsFlipPx) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            var travel = 0f
            override fun onPostScroll(
                consumed: androidx.compose.ui.geometry.Offset,
                available: androidx.compose.ui.geometry.Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): androidx.compose.ui.geometry.Offset {
                if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) {
                    val dy = consumed.y + available.y
                    val continuesCurrentRun = travel == 0f || (dy < 0f) == (travel < 0f)
                    travel = if (dy != 0f && continuesCurrentRun) travel + dy else dy
                    if (travel <= -queueControlsFlipPx) {
                        if (controlsVisible) controlsVisible = false
                        travel = 0f
                    } else if (travel >= queueControlsFlipPx) {
                        if (!controlsVisible) controlsVisible = true
                        travel = 0f
                    }
                }
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }

    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var sliderPosition by remember(mediaMetadata?.id) { mutableStateOf<Long?>(null) }

    val audioManager = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
    val maxSystemVolume = remember { audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() }

    var systemVolume by remember { mutableFloatStateOf(audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / maxSystemVolume) }
    // The PC's or a DAC's volume, while the sound is there.
    val outputLevel by com.ozyern.exhale.phoneconnect.OutputVolume.level.collectAsStateWithLifecycle()
    val animatedVolume by androidx.compose.animation.core.animateFloatAsState(
        targetValue = outputLevel ?: systemVolume,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = 150,
            easing = androidx.compose.animation.core.FastOutLinearInEasing
        ),
        label = "volumeAnimation"
    )
    // Refresh on resume because the system volume broadcast may be missed in the background.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(context, lifecycleOwner) {
        fun refresh() {
            systemVolume = audioManager.getStreamVolume(
                android.media.AudioManager.STREAM_MUSIC
            ).toFloat() / maxSystemVolume
        }
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context?, intent: android.content.Intent?) {
                if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") refresh()
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context,
            receiver,
            android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
        )
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        refresh()
        onDispose {
            context.unregisterReceiver(receiver)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val selectedLook by rememberEnumPreference(key = PlayerLookKey, defaultValue = com.ozyern.exhale.constants.DefaultPlayerLook)
    val playerLook = if (auxiliaryPageState != null) PlayerLook.SQUARED else selectedLook
    val isHeroLook = playerLook == PlayerLook.HERO
    // Full bleed chosen, whether or not lyrics or the queue have the hero squared away right now.
    val heroSelected = selectedLook == PlayerLook.HERO
    androidx.compose.runtime.DisposableEffect(Unit) {
        PlayerMorph.stayInPlace = false
        // Whatever it shows -- full bleed, the square cover, lyrics or the queue -- the sheet slides up
        // out of the dock fading in, and the mini player's cover flies to where the page has it.
        PlayerMorph.rise = true
        onDispose { PlayerMorph.rise = false }
    }
    val heroVideoFrame = remember(canvasVideo) { mutableIntStateOf(0) }
    val selectedBackground by rememberEnumPreference(PlayerBackgroundStyleKey, PlayerBackgroundStyle.GRADIENT)
    // Hero owns its artwork gradient. Squared follows the same background choice
    // as Player.kt, including contrast on static and custom gradient backgrounds.
    val playerBackground = if (isHeroLook) PlayerBackgroundStyle.GRADIENT else selectedBackground
    val showPlayerThumbnailShadow by rememberPreference(ShowPlayerThumbnailShadowKey, defaultValue = true)
    val showTotalDuration by rememberPreference(com.ozyern.exhale.constants.ShowTotalDurationKey, defaultValue = false)
    val showBestPart by rememberPreference(com.ozyern.exhale.constants.ShowBestPartKey, defaultValue = true)
    val showLyricPreview by rememberPreference(com.ozyern.exhale.constants.ShowLyricPreviewKey, defaultValue = true)
    val playerThumbnailShadowElevation by rememberPreference(PlayerThumbnailShadowElevationKey, defaultValue = 8f)
    val enableGoogleCast by rememberPreference(EnableGoogleCastKey, defaultValue = true)
    val (showUpNext) = rememberPreference(ShowUpNextKey, defaultValue = false)
    val (hideVolumeBar) = rememberPreference(HideVolumeBarKey, defaultValue = false)
    val diyLayout = rememberDiyLayout()
    // Use the preview's forced orientation when present; otherwise follow the device.
    val diyOrientation = forcedOrientation ?: if (
        LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    ) DiyOrientation.LANDSCAPE else DiyOrientation.PORTRAIT

    var showAudioDeviceBottomSheet by remember { mutableStateOf(false) }
    val sleepTimer = rememberSleepTimerState(playerConnection)
    SleepTimerDialogHost(playerConnection, sleepTimer)

    val audioDeviceIcons = com.ozyern.exhale.core.rememberAudioDeviceIcons()
    val audioDeviceNames = com.ozyern.exhale.core.rememberAudioDeviceNames()
    val audioOutput by produceState<ActiveAudioOutput?>(initialValue = getActiveAudioOutput(context)) {
        val am = context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
        val scope = this
        val updateDeviceState: () -> Unit = {
            scope.value = getActiveAudioOutput(context)
            scope.launch {
                kotlinx.coroutines.delay(500)
                scope.value = getActiveAudioOutput(context)
            }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, intent: Intent) {
                updateDeviceState()
            }
        }
        val callback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            object : android.media.AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    updateDeviceState()
                }
                override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    updateDeviceState()
                }
            }
        } else null

        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_HEADSET_PLUG)
            addAction("android.bluetooth.adapter.action.STATE_CHANGED")
            addAction("android.bluetooth.device.action.ACL_CONNECTED")
            addAction("android.bluetooth.device.action.ACL_DISCONNECTED")
            addAction("android.media.AUDIO_BECOMING_NOISY")
        }

        androidx.core.content.ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && callback != null) {
            am.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }

        awaitDispose {
            context.unregisterReceiver(receiver)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && callback != null) {
                am.unregisterAudioDeviceCallback(callback)
            }
        }
    }

    // Poll only while expanded; the mini player tracks playback separately.
    LaunchedEffect(isPlaying, state.isCollapsed, mediaMetadata?.id) {
        if (state.isCollapsed) return@LaunchedEffect
        while (isActive) {
            val rawDuration = playerConnection.player.duration
            position = playerConnection.player.currentPosition.coerceAtLeast(0L)
            // A file whose length ExoPlayer cannot work out (some MP3s) falls back to the library's duration,
            // so the seek bar stays usable.
            duration = if (rawDuration == C.TIME_UNSET || rawDuration < 0) {
                (mediaMetadata?.duration?.takeIf { it > 0 } ?: 0) * 1000L
            } else rawDuration
            delay(if (isPlaying) 50L else 500L)
        }
    }

    val staticColorInt by rememberPreference(PlayerStaticColorKey, defaultValue = 0xFF1A1A1A.toInt())
    val gradientStopsRaw by rememberPreference(PlayerGradientStopsKey, defaultValue = "")
    val gradientStops = remember(gradientStopsRaw) { decodeGradientStops(gradientStopsRaw) }
    val flatOnColor = remember(playerBackground, staticColorInt, gradientStops) {
        val luminance = when (playerBackground) {
            PlayerBackgroundStyle.CUSTOM_GRADIENT ->
                gradientStops.map { it.luminance() }.average().toFloat()
            else -> Color(staticColorInt).luminance()
        }
        if (luminance > 0.5f) Color.Black else Color.White
    }

    val adaptivePrimary by animateColorAsState(
        targetValue = when (playerBackground) {
            PlayerBackgroundStyle.DEFAULT -> AppTheme.colorScheme.onSurface
            PlayerBackgroundStyle.BLUR,
            PlayerBackgroundStyle.GRADIENT,
            PlayerBackgroundStyle.GLOW_ANIMATED,
            PlayerBackgroundStyle.STUDIO,
            PlayerBackgroundStyle.LIVE_MESH,
            PlayerBackgroundStyle.FLUID_MESH,
            PlayerBackgroundStyle.GLASS -> Color.White
            PlayerBackgroundStyle.STATIC,
            PlayerBackgroundStyle.CUSTOM_GRADIENT -> flatOnColor
        },
        label = "adaptivePrimary"
    )
    val additiveChrome = adaptivePrimary.luminance() > 0.5f
    val referenceBackground = playerBackground == PlayerBackgroundStyle.STUDIO ||
        playerBackground == PlayerBackgroundStyle.GRADIENT
    val referenceGradient by rememberNowPlayingGradient(
        artworkMetadata?.thumbnailUrl?.takeIf { referenceBackground }, isHeroLook,
        CanvasVideoLooks.forMedia(artworkMetadata?.id).takeIf { videoActive && referenceBackground },
    )
    val adaptiveSecondary by animateColorAsState(
        targetValue = when (playerBackground) {
            PlayerBackgroundStyle.DEFAULT -> AppTheme.colorScheme.onSurfaceVariant
            PlayerBackgroundStyle.BLUR -> Color.White.copy(alpha = FlamingoSecondaryAlpha)
            PlayerBackgroundStyle.GRADIENT -> Color.White.copy(alpha = FlamingoSecondaryAlpha)
            PlayerBackgroundStyle.GLOW_ANIMATED -> Color.White.copy(alpha = FlamingoSecondaryAlpha)
            PlayerBackgroundStyle.STUDIO -> Color.White.copy(alpha = FlamingoSecondaryAlpha)
            PlayerBackgroundStyle.LIVE_MESH -> Color.White.copy(alpha = FlamingoSecondaryAlpha)
            PlayerBackgroundStyle.FLUID_MESH -> Color.White.copy(alpha = FlamingoSecondaryAlpha)
            PlayerBackgroundStyle.GLASS -> Color.White.copy(alpha = FlamingoSecondaryAlpha)
            PlayerBackgroundStyle.STATIC,
            PlayerBackgroundStyle.CUSTOM_GRADIENT -> flatOnColor.copy(alpha = FlamingoSecondaryAlpha)
        },
        label = "adaptiveSecondary"
    )
    // Use lower contrast for playback time labels than for track metadata.
    val adaptiveTime = if (additiveChrome) {
        Color.White.copy(alpha = FlamingoTimeAlpha)
    } else {
        adaptiveSecondary
    }
    // Artist text is real metadata, not decorative chrome: color-dodge on the
    // grey ink disappears over dark artwork. Keep a strong contrast-safe tier.
    // The hero's artist is a softer grey under a larger title, as the reference design sets them.
    val artistLabelColor = if (additiveChrome) adaptivePrimary.copy(alpha = if (isHeroLook) 0.55f else 0.78f) else adaptiveSecondary
    // The quieter icons (volume, lyrics, output, queue) in the cover's colour on the hero.
    // Not animated: read up here, an animated colour recomposed the whole player on every frame of
    // a track change, which is when the artwork crossfade needs those frames most.
    val heroAccent = remember(referenceGradient, isHeroLook, additiveChrome, adaptivePrimary) {
        referenceGradient?.takeIf { isHeroLook && additiveChrome }?.let { nowPlayingAccent(it.top) }
            ?: adaptivePrimary.copy(alpha = 0.62f)
    }
    // The seek and volume bars run through the cover's own colours, whatever the theme.
    // From the still cover even while a moving one plays, whose first frame is often black.
    val openFullMenu = {
        menuState.show(large = true) {
            PlayerMenu(
                mediaMetadata = mediaMetadata,
                navController = navController,
                playerBottomSheetState = state,
                onShowDetailsDialog = {
                    mediaMetadata?.id?.let { id -> bottomSheetPageState.showFloating { ShowMediaInfo(id) } }
                },
                onDismiss = menuState::dismiss,
            )
        }
    }
    // The controls step back under an open menu; its glass still samples them, so they glow through it.
    val underMenu = androidx.compose.animation.core.animateFloatAsState(
        if (menuState.isVisible || bottomSheetPageState.isVisible) 0.5f else 1f,
        com.ozyern.exhale.ui.utils.ExhaleMotion.crisp(),
        label = "controlsUnderMenu",
    )
    val coverColours by rememberNowPlayingGradient(mediaMetadata?.thumbnailUrl, isHeroLook)
    // The controls take their colour from the artwork behind them. Over a near-black page there is
    // no light to take, and over a flat theme colour no artwork, so there they stay plain white.
    val blendControls = additiveChrome && playerBackground != PlayerBackgroundStyle.GLASS &&
        playerBackground != PlayerBackgroundStyle.DEFAULT && playerBackground != PlayerBackgroundStyle.STATIC &&
        playerBackground != PlayerBackgroundStyle.CUSTOM_GRADIENT && coverColours?.let(::lightsControls) == true
    val softenControls = playerBackground == PlayerBackgroundStyle.LIVE_MESH ||
        playerBackground == PlayerBackgroundStyle.FLUID_MESH || playerBackground == PlayerBackgroundStyle.GLOW_ANIMATED
    // The hero's title and artist, larger (the reference design's size); the square keeps the reference design's 17.
    val trackMetaStyle = AppTheme.typography.bodyLarge.copy(
        fontSize = if (isHeroLook) 22.sp else 17.sp,
        lineHeight = if (isHeroLook) 27.sp else 22.sp,
        letterSpacing = if (isHeroLook) (-0.35).sp else (-0.43).sp,
    )
    val adaptiveSurface by animateColorAsState(
        targetValue = when (playerBackground) {
            PlayerBackgroundStyle.DEFAULT -> AppTheme.colorScheme.surfaceVariant
            PlayerBackgroundStyle.BLUR,
            PlayerBackgroundStyle.GRADIENT,
            PlayerBackgroundStyle.GLOW_ANIMATED,
            PlayerBackgroundStyle.STUDIO,
            PlayerBackgroundStyle.LIVE_MESH,
            PlayerBackgroundStyle.FLUID_MESH,
            PlayerBackgroundStyle.GLASS -> Color.White.copy(alpha = 0.2f)
            PlayerBackgroundStyle.STATIC,
            PlayerBackgroundStyle.CUSTOM_GRADIENT -> flatOnColor.copy(alpha = 0.2f)
        },
        label = "adaptiveSurface"
    )

    val (compactPlayerInTabView) = rememberPreference(CompactPlayerInTabViewKey, false)
    // Low-power setting: the cover holds still rather than drifting under the glass every frame.
    val coverMotionReduced by rememberPreference(com.ozyern.exhale.constants.ReduceDynamicBlurKey, false)
    // A foldable half open on the table has a landscape window, but its bottom half lies flat: the
    // cover goes on the standing half and the controls on the flat one, stacked as on a phone. A
    // preview with a forced orientation is drawn on no real fold.
    val windowPosture = com.ozyern.exhale.ui.utils.LocalWindowPosture.current
    val tabletop = windowPosture.tabletop && forcedOrientation == null
    val isWidePlayerLayout =
        diyOrientation == DiyOrientation.LANDSCAPE &&
            !(LocalTabView.current && compactPlayerInTabView) &&
            !tabletop
    // The wide layout has room for the controls beside the pane, so lyrics and the queue never hide them.
    val controlsShown = controlsVisible || isWidePlayerLayout

    // The lyrics are their own layer over the pages, not part of the lyrics page: laid out
    // offscreen ahead of time, and shown only once the cover has landed in the header.
    // Whether the page change into the lyrics has finished; false again the moment it turns back.
    var lyricsLanded by remember { mutableStateOf(false) }
    // Where the lyrics page's header ends, in the pane's pixels; -1 until the page has laid out.
    // Read only while placing the layer, so the header folding away moves it without recomposing.
    val lyricsSlotTopPx = remember { mutableFloatStateOf(-1f) }
    // Song-scoped: a beat after a track settles, the lyrics are composed offscreen, so opening
    // them costs nothing while the cover is moving. Opening sooner composes them on landing.
    var lyricsPrewarmed by remember(mediaMetadata?.id) { mutableStateOf(false) }
    LaunchedEffect(mediaMetadata?.id, state.isCollapsed, isPreviewOnly) {
        if (state.isCollapsed || isPreviewOnly || isWidePlayerLayout) return@LaunchedEffect
        delay(LYRICS_PREWARM_DELAY_MS)
        lyricsPrewarmed = true
    }
    // Fades the layer up after the landing, on its own short curve, instead of over a cover still moving.
    val lyricsPanelFade = remember { Animatable(if (playerState == PlayerInternalState.LYRICS) 1f else 0f) }
    LaunchedEffect(Unit) {
        snapshotFlow { lyricsLanded }.collectLatest { landed ->
            lyricsPanelFade.animateTo(
                if (landed) 1f else 0f,
                tween(LYRICS_PANEL_FADE_MS, easing = FastOutSlowInEasing),
            )
        }
    }

    // One progress value, 0 the player to 1 lyrics or the queue, drives the whole page change on
    // the phone: the artwork, the title, every fade, the lyrics' reveal and the scrim. A new tap
    // mid-change turns it round from wherever it is.
    val pageProgress = remember { Animatable(if (playerState == PlayerInternalState.COVER) 0f else 1f) }
    // The page the header is for. Kept through a close, so what leaves is what was open.
    var pagePanel by remember {
        mutableStateOf(if (playerState == PlayerInternalState.QUEUE) PlayerInternalState.QUEUE else PlayerInternalState.LYRICS)
    }
    var pageOpening by remember { mutableStateOf(true) }
    val pageReturn = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(playerState, isWidePlayerLayout) {
        // The wide layout shows lyrics beside the cover, so that is no page change.
        val open = playerState != PlayerInternalState.COVER &&
            !(isWidePlayerLayout && playerState == PlayerInternalState.LYRICS)
        if (playerState != PlayerInternalState.COVER) pagePanel = playerState
        pageOpening = open
        pageProgress.animateTo(
            if (open) 1f else 0f,
            PageMorph.motion(),
        )
    }
    // Back from lyrics or the queue: the cover starts growing back under the finger. Registered again as
    // the sheet lands open, so it comes before the sheet's own, and off while the sheet is docked.
    androidx.compose.runtime.key(state.isExpanded) {
        androidx.activity.compose.PredictiveBackHandler(
            enabled = playerState != PlayerInternalState.COVER && state.takesBack,
        ) { events ->
            val from = pageProgress.value
            try {
                events.collect { event ->
                    if (from < PageMorph.BACK_PREVIEW) return@collect
                    pageOpening = false
                    pageProgress.snapTo(PageMorph.backPreview(from, event.progress))
                }
                playerState = PlayerInternalState.COVER
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                pageReturn.launch {
                    if (from < PageMorph.BACK_PREVIEW) return@launch
                    pageProgress.animateTo(1f, PageMorph.motion())
                    pageOpening = true
                }
                throw e
            }
        }
    }
    // Flips once per change, so the few things that cannot be drawn half-way recompose once.
    val onPage by remember { derivedStateOf { pageProgress.value > 0.5f } }
    // Lyrics to the queue and back with the header already up: a short crossfade, no travel.
    val queueSwap = animateFloatAsState(
        targetValue = if (pagePanel == PlayerInternalState.QUEUE) 1f else 0f,
        animationSpec = com.ozyern.exhale.ui.utils.ExhaleMotion.crisp(),
        label = "queueSwap",
    )
    // The header hides with the controls while reading lyrics; the artwork and title in it too.
    val pageHeaderShown = animateFloatAsState(
        targetValue = if (pagePanel != PlayerInternalState.LYRICS || controlsShown) 1f else 0f,
        animationSpec = com.ozyern.exhale.ui.utils.ExhaleMotion.crisp(),
        label = "pageHeaderShown",
    )

    // The light under the cover (NowPlayingBackground) needs to know where the cover is and which of
    // its edges faces the controls. Reported in this box's pixels, which are the background's too.
    val playerRoot = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    // The design previews run this player too, at a thumbnail's size: only the real one reports.
    androidx.compose.runtime.SideEffect { if (!isPreviewOnly) UnderArtStage.sideBySide = isWidePlayerLayout }
    androidx.compose.runtime.DisposableEffect(isPreviewOnly) {
        if (!isPreviewOnly) UnderArtStage.pageProgress = { pageProgress.value }
        onDispose {
            if (!isPreviewOnly) {
                UnderArtStage.cover = androidx.compose.ui.geometry.Rect.Zero
                UnderArtStage.pageProgress = { 0f }
            }
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onPlaced { playerRoot[0] = it }
            // The background stays the artwork's own; lyrics and the queue only darken it a little.
            .drawBehind { drawRect(Color.Black, alpha = PageMorph.SCRIM_MAX * pageProgress.value) }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (event.changes.any { it.pressed }) {
                            lastInteractionTime = System.currentTimeMillis()
                            // The default lyrics decide for themselves (a scroll puts the controls away, a
                            // tap low on the page or a pause brings them back); a touch here would undo that
                            // on the scroll's first frame.
                            val lyricsDecide = playerState == PlayerInternalState.LYRICS && lyricsDriveControlsNow
                            if (playerState != PlayerInternalState.QUEUE && !lyricsDecide) controlsVisible = true
                        }
                    }
                }
            }
    ) {
        CompositionLocalProvider(
            LocalPooledGlass provides null,
            // Open, the player's video surfaces outrank the dock's; closed, the dock takes the picture.
            LocalCanvasSurfacePriority provides if (state.isCollapsed) -1 else 1,
        ) {
        val systemBarsTopPadding = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()
        val wideLyrics = isWidePlayerLayout && playerState == PlayerInternalState.LYRICS
        // Title, artist, actions, then the credits block as a whole (it travels on the phone's page change)
        // and the DJ readout under it (it fades).
        val openArtist = rememberArtistOpener(navController, state::collapseSoft)
        val trackMetaRow: @Composable RowScope.(Modifier, Modifier, Modifier, Modifier, Modifier) -> Unit =
            { titleModifier, artistModifier, actionsModifier, creditsModifier, readoutModifier ->
        Column(modifier = Modifier.weight(1f)) {
            // The reference design's credits: the title in white, the artist at 55%, both 20sp, each scrolling
            // when it overflows, the artist a beat after the title. Cross-faded on a track change.
            androidx.compose.animation.Crossfade(
                targetState = Triple(
                    textMetadata?.title ?: "Unknown",
                    com.ozyern.exhale.phoneconnect.rememberArtistLine(textMetadata?.artists?.joinToString { it.name }.orEmpty()),
                    textMetadata?.explicit == true,
                ),
                animationSpec = tween(300),
                label = "playerCredits",
                modifier = creditsModifier,
            ) { (title, artist, explicit) ->
                var titleOverflowing by remember { mutableStateOf(false) }
                val titleStyle = AppTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                val explicitBadge: (@Composable () -> Unit)? = if (explicit) {
                    { ExplicitBadge(fontSize = titleStyle.fontSize, color = Color.White) }
                } else null
                Column {
                    com.ozyern.exhale.ui.player.controls.MarqueeText(
                        text = title,
                        style = titleStyle,
                        color = Color.White,
                        enabled = !state.isCollapsed,
                        leading = explicitBadge,
                        onOverflowChange = { titleOverflowing = it },
                        modifier = titleModifier.clickable {
                            state.collapseSoft()
                            mediaMetadata?.album?.id?.let { navController.navigate("album/$it") }
                        },
                    )
                    com.ozyern.exhale.ui.player.controls.MarqueeText(
                        text = artist,
                        style = AppTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.W500),
                        color = Color.White.copy(alpha = 0.55f),
                        enabled = !state.isCollapsed,
                        startDelayMillis = if (titleOverflowing) com.ozyern.exhale.ui.player.controls.MARQUEE_ARTIST_STAGGER_MS else 0L,
                        modifier = artistModifier.clickable { openArtist(mediaMetadata?.artists.orEmpty()) },
                    )
                }
            }
            DjReadout(
                modifier = readoutModifier.padding(top = 2.dp)
                    .flamingoChrome(additiveChrome)
                    .graphicsLayer { if (additiveChrome) alpha = AdditiveChromeContentAlpha },
                color = adaptiveSecondary,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = actionsModifier,
        ) {
            Spacer(Modifier.width(10.dp))
            androidx.compose.runtime.CompositionLocalProvider(
                com.ozyern.exhale.ui.component.glass.LocalGlassFade provides
                    remember { { PageMorph.playerChrome(pageProgress.value) } },
            ) {
            LikeGlyphSwap(shownLike) { liked, songId ->
                com.ozyern.exhale.ui.player.controls.FavouriteGlyph(
                    liked = liked,
                    songId = songId,
                    contentDescription = stringResource(if (liked) R.string.liked else R.string.action_like),
                    onClick = playerConnection::toggleLike,
                )
            }
            Box {
                mediaMetadata?.let {
                    V2OptionsMenuHost(
                        expanded = showV2Options,
                        onDismiss = { showV2Options = false },
                        mediaMetadata = it,
                        navController = navController,
                        playerBottomSheetState = state,
                        onMore = openFullMenu,
                        sleepTimerLabel = { sleepTimer.menuLabel },
                        onOpenSleepTimer = { sleepTimer.showDialog.value = true },
                        watchingVideo = watchVideo,
                        onToggleVideo = if (canWatchVideo) {
                            {
                                val selected = !watchVideo
                                if (selected && videoLookup is com.ozyern.exhale.playback.VideoStreamLookup.Unavailable) {
                                    mediaMetadata?.id?.let(playerConnection::requestVideoStream)
                                }
                                selectVideo(selected)
                            }
                        } else null,
                    )
                }
                com.ozyern.exhale.ui.player.controls.MoreGlyph(
                    open = showV2Options,
                    contentDescription = stringResource(R.string.more_options),
                    onClick = { showV2Options = true },
                    onLongClick = openFullMenu,
                )
            }
            }
        }
            }
        // The lyrics and queue header's menu button: the lyrics menu, or with the queue up the song's options.
        val pageMenuButton: @Composable (isQueue: Boolean) -> Unit = { isQueue ->
                                        IconButton(
                                            modifier = Modifier.size(40.dp),
                                            onClick = {
                                                if (isQueue) {
                                                    showV2Options = true
                                                } else {
                                                    mediaMetadata?.let { currentMetadata ->
                                                        menuState.show {
                                                            LyricsMenu(
                                                                lyricsProvider = { currentLyrics },
                                                                songProvider = { currentSong?.song },
                                                                mediaMetadataProvider = { currentMetadata },
                                                                onDismiss = menuState::dismiss,
                                                                onShowOffsetDialog = {
                                                                    bottomSheetPageState.show {
                                                                        ShowOffsetDialog(
                                                                            songProvider = { currentSong?.song }
                                                                        )
                                                                    }
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        ) {
                                            PlayerGlyph(
                                                slot = PlayerIconSlot.V2_MORE,
                                                fallback = R.drawable.flamingo_more,
                                                tint = adaptivePrimary,
                                                modifier = Modifier.size(28.dp),
                                                contentDescription = "Options",
                                            )
                                            if (isQueue) mediaMetadata?.let {
                                                V2OptionsMenuHost(
                                                    expanded = showV2Options,
                                                    onDismiss = { showV2Options = false },
                                                    mediaMetadata = it,
                                                    navController = navController,
                                                    playerBottomSheetState = state,
                                                    onMore = openFullMenu,
                                                    sleepTimerLabel = { sleepTimer.menuLabel },
                                                    onOpenSleepTimer = { sleepTimer.showDialog.value = true },
                                                    watchingVideo = watchVideo,
                                                    onToggleVideo = if (canWatchVideo) {
                                                        {
                                                            val selected = !watchVideo
                                                            if (selected && videoLookup is com.ozyern.exhale.playback.VideoStreamLookup.Unavailable) {
                                                                mediaMetadata?.id?.let(playerConnection::requestVideoStream)
                                                            }
                                                            selectVideo(selected)
                                                        }
                                                    } else null,
                                                )
                                            }
                                        }
        }
        val pageOptionsButton: @Composable (isQueue: Boolean) -> Unit = { isQueue ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isQueue) com.ozyern.exhale.ui.lyricsflow.immersive.ImmersiveLyricsButton(currentLyrics?.lyrics, tint = adaptivePrimary)
                pageMenuButton(isQueue)
            }
        }
        // The queue, as the queue page shows it.
        val queuePanel: @Composable () -> Unit = {
                                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                        val queueSheetState = rememberBottomSheetState(
                                            dismissedBound = 0.dp,
                                            expandedBound = maxHeight,
                                            initialAnchor = expandedAnchor,
                                            animateOnMount = false,
                                        )
                                        // Ignore a restored dismissed state until the queue has opened once.
                                        var queueOpened by remember { mutableStateOf(false) }
                                        LaunchedEffect(queueSheetState.isExpanded) {
                                            if (queueSheetState.isExpanded) queueOpened = true
                                        }
                                        LaunchedEffect(queueSheetState.isDismissed) {
                                            if (queueOpened && queueSheetState.isDismissed) {
                                                playerState = PlayerInternalState.COVER
                                            }
                                        }
                                        Box(modifier = Modifier.fillMaxSize()) {
                                            Queue(
                                                state = queueSheetState,
                                                playerBottomSheetState = state,
                                                navController = navController,
                                                background = Color.Transparent,
                                                onBackgroundColor = adaptivePrimary,
                                                TextBackgroundColor = adaptivePrimary,
                                                textButtonColor = adaptivePrimary,
                                                iconButtonColor = adaptivePrimary,
                                                pureBlack = false,
                                                showInlineLyrics = false,
                                                playerBackground = playerBackground,
                                                showHeaderRow = false,
                                                // Shuffle, repeat and the rest live in the bottom bar's pill.
                                                showTogglePills = false,
                                                // Not draggable: v2's queue is reached and left through
                                                // the header thumbnail / queue toggle only, never a
                                                // drag gesture nested inside the already-gestural
                                                // player sheet.
                                                sheetDraggable = false,
                                                handleBack = false,
                                                applyTopSystemInset = false,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        }
        }
        // The controls' colour-dodge ink: dodged into the cover behind them, brighter on the bottom
        // row, the bars tinted with the cover. Off over a near-black cover, where a dodge shows nothing.
        // Glass plates are drawn above the player (GlassPlatesHost), outside the controls' own
        // AnimatedVisibility, so they follow its fade through this value (same curves).
        val controlsGlassFade = animateFloatAsState(
            targetValue = if (controlsShown) 1f else 0f,
            animationSpec = if (controlsShown) ControlsShowSpec() else ControlsHideSpec(),
            label = "controlsGlassFade",
        )
        // The cover's colours, for the glass tint and its contrast floor.
        val glassPalette = remember(referenceGradient) {
            referenceGradient?.let {
                com.ozyern.exhale.ui.component.glass.GlassPalette.fromGradient(Color(it.top), Color(it.bottom))
            } ?: com.ozyern.exhale.ui.component.glass.GlassPalette.Neutral
        }
        val plates = com.ozyern.exhale.ui.component.glass.LocalGlassPlates.current
        androidx.compose.runtime.SideEffect { plates?.palette = glassPalette }
        androidx.compose.runtime.CompositionLocalProvider(
            // Only the controls below the cover blend (see blendControls); the rest of the page is plain white.
            com.ozyern.exhale.ui.player.controls.LocalPlayerChrome provides false,
            com.ozyern.exhale.ui.player.controls.LocalChromeSoftened provides false,
            com.ozyern.exhale.ui.component.glass.LocalGlassPalette provides glassPalette,
            com.ozyern.exhale.ui.component.glass.LocalGlassFade provides remember { { controlsGlassFade.value } },
        ) {
        PlayerV2Frame(
            isWide = isWidePlayerLayout,
            // Hero Blend reaches the top edge, so the handle floats over artwork instead of reserving an inset.
            overlayHandle = isHeroLook && !videoActive,
            bleedPane = isHeroLook && !videoActive,
            fillPane = isWidePlayerLayout && playerState == PlayerInternalState.QUEUE,
            hinge = windowPosture.hinge.takeIf { forcedOrientation == null && (tabletop || windowPosture.book) },
            modifier = Modifier
                .fillMaxSize()
                .padding(top = if (isHeroLook && !videoActive) 0.dp else systemBarsTopPadding)
                // Wide Hero Blend reaches the bottom edge, so center controls across the full height.
                .padding(bottom = if (isHeroLook && isWidePlayerLayout && !videoActive) 0.dp
                    else WindowInsets.systemBars.asPaddingValues().calculateBottomPadding())
                // Landscape: keep content out of side gesture bars/cutouts,
                // like the classic player's landscape branch does.
                .then(
                    if (isWidePlayerLayout) Modifier.windowInsetsPadding(
                        WindowInsets.systemBars.only(WindowInsetsSides.Horizontal)
                    ) else Modifier
                ),
            handle = {
            // Exhale master's strip over the cover: the grab handle stays put in the middle, and the
            // Song / Video pill sits at the right of the same strip when the track has a video.
            val videoSwitchEnabled by rememberPreference(com.ozyern.exhale.constants.ShowVideoSwitchKey, true)
            // Kept through the page change (fading on its progress) rather than cut on the tap.
            val showVideoSwitch = canWatchVideo && videoSwitchEnabled &&
                (playerState == PlayerInternalState.COVER || !onPage)
            val windowWidth = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toFloat()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        // White words over the cover's top edge: shaded just enough for a bright one.
                        // Wide, the strip only spans the artwork, but the shade still runs the whole top.
                        if (isHeroLook && !videoActive) Modifier.drawBehind {
                            val depth = size.height + 40.dp.toPx()
                            PlayerMorph.heroShadeDepth = depth
                            heroTopShade(top = 0f, depth = depth, strength = PageMorph.playerChrome(pageProgress.value), width = maxOf(size.width, windowWidth))
                        } else Modifier,
                    )
                    .padding(top = if (isHeroLook && !videoActive) systemBarsTopPadding + 16.dp else 16.dp, bottom = 8.dp),
            ) {
                if (showVideoSwitch) androidx.compose.runtime.CompositionLocalProvider(
                    com.ozyern.exhale.ui.component.glass.LocalGlassFade provides
                        remember { { PageMorph.playerChrome(pageProgress.value) } },
                ) {
                    VideoModePill(
                        watchingVideo = watchVideo,
                        loading = watchVideo && videoLookup is com.ozyern.exhale.playback.VideoStreamLookup.Loading,
                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp)
                            .graphicsLayer { alpha = PageMorph.playerChrome(pageProgress.value) },
                    ) {
                        val selected = !watchVideo
                        if (selected && videoLookup is com.ozyern.exhale.playback.VideoStreamLookup.Unavailable) {
                            mediaMetadata?.id?.let(playerConnection::requestVideoStream)
                        }
                        selectVideo(selected)
                    }
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                ) {
                Box(
                    modifier = Modifier
                        .width(54.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(adaptivePrimary.copy(alpha = 0.3f))
                        .clickable { state.collapseSoft() }
                )
                PlayingFromLabel(
                    playerConnection = playerConnection,
                    color = adaptivePrimary,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .widthIn(max = 240.dp)
                        .graphicsLayer { alpha = PageMorph.playerChrome(pageProgress.value) },
                )
                val partyViewModel: com.ozyern.exhale.viewmodels.JamViewModel = koinViewModel()
                val party by partyViewModel.session.collectAsStateWithLifecycle()
                party?.let { PartyChip(it.code, it.members.size, adaptivePrimary) { state.collapseSoft(); navController.navigate("listen_together/party") } }
                if (showVideoSwitch && watchVideo && videoLookup is com.ozyern.exhale.playback.VideoStreamLookup.Unavailable) {
                    Text(stringResource(R.string.video_unavailable), color = adaptiveSecondary, fontSize = 12.sp)
                }
                }
            }
            },
            pane = { paneModifier ->
            Box(paneModifier.fillMaxSize()) {
            val paneVideoStream = videoStream.takeIf { watchVideo }
            if (paneVideoStream != null) {
                YouTubeVideoPane(
                    stream = paneVideoStream,
                    connection = playerConnection,
                    videoController = canvasVideo,
                    visible = videoActive && !state.isCollapsed,
                    modifier = Modifier.fillMaxSize(),
                    onClose = { selectVideo(false) },
                )
            }
            // Always composed: in video mode the cover page holds only a frame-shaped anchor, so the
            // lyrics and queue headers morph out of the picture exactly like they do from artwork.
            val videoCover = watchVideo && videoStream != null
            // The phone's pages. Nothing is swapped: the player page, the header and the lyrics are
            // all laid out, and the one artwork and the one title travel between them on
            // pageProgress, read only while drawing.
            val usePageMorph = !isWidePlayerLayout && !videoCover && auxiliaryPageState == null
            if (usePageMorph) {
                val anchors = remember { PageMorphAnchors() }
                val density = androidx.compose.ui.platform.LocalDensity.current
                // The banner's dissolving foot, inverted: opaque where the banner fades out.
                val heroFootEraser = remember {
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        colorStops = Array(HeroMorphDissolveStops.size) { i ->
                            val (at, color) = HeroMorphDissolveStops[i]
                            at to Color.Black.copy(alpha = 1f - color.alpha)
                        },
                    )
                }
                val coverCornerPx = with(density) { (if (isHeroLook) 0.dp else 12.dp).toPx() }
                val thumbCornerPx = with(density) { HeaderArtworkCorner.toPx() }
                // Mid-change: the canvas video holds a still and the live drift and foot blur rest.
                val pageMoving by remember {
                    derivedStateOf { pageProgress.value > 0f && pageProgress.value < 1f }
                }
                val heroScale by animateFloatAsState(
                    targetValue = if (isPlaying || isHeroLook) 1f else 0.729f,
                    animationSpec = spring(
                        dampingRatio = if (isPlaying || isHeroLook) 0.6f else 0.95f,
                        stiffness = 160f,
                    ),
                    label = "heroScale",
                )
                // The paused card's resting scale, published without recomposing on its frames.
                LaunchedEffect(Unit) {
                    snapshotFlow { heroScale }.collect {
                        if (!PlayerMorph.active) artworkRestScaleState.floatValue = it
                    }
                }
                var heroWasUnsettled by remember { mutableStateOf(false) }
                LaunchedEffect(state.isExpanded, state.isCollapsed, state.isDragging) {
                    val settled = !state.isDragging && (state.isExpanded || state.isCollapsed)
                    if (!settled) {
                        heroWasUnsettled = true
                    } else if (heroWasUnsettled && !PlayerMorph.active) {
                        heroWasUnsettled = false
                        artworkRestScaleState.floatValue =
                            if (isHeroLook || playerConnection.player.playWhenReady) 1f else 0.729f
                    }
                }
                val heroCrossfadeMs by playerConnection.crossfadeDurationMs.collectAsStateWithLifecycle()
                val coverSettled = state.isExpanded && !state.isDragging && !PlayerMorph.active
                val coverDriftClock = rememberCoverDrift(playing = isPlaying && !coverMotionReduced, settled = coverSettled)
                val coverLive = animateFloatAsState(
                    targetValue = if (isHeroLook && coverSettled) 1f else 0f,
                    animationSpec = tween(if (coverSettled) 900 else 160),
                    label = "coverLive",
                )
                val coverPauseDepth = animateFloatAsState(
                    targetValue = if (isHeroLook && !isPlaying) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 170f),
                    label = "coverPauseDepth",
                )
                // The player's cover at rest (the paused card shrunk) and where the art is at p.
                fun restCover(): androidx.compose.ui.geometry.Rect =
                    anchors.cover.scaledAbout(if (isHeroLook) 1f else artworkRestScaleState.floatValue)
                fun artAt(p: Float): androidx.compose.ui.geometry.Rect {
                    val from = restCover()
                    val to = anchors.thumb.takeUnless { it.isEmpty } ?: from
                    return PageMorph.artRect(p, from, to)
                }

                Box(Modifier.fillMaxSize().onPlaced { anchors.pane = it }) {
                    // The squared card's shadow, under the art, letting go as it leaves.
                    if (!isHeroLook && showPlayerThumbnailShadow) {
                        Box(
                            Modifier
                                .layout { measurable, constraints ->
                                    val c = restCover()
                                    if (c.isEmpty) return@layout layout(0, 0) {}
                                    val placeable = measurable.measure(
                                        androidx.compose.ui.unit.Constraints.fixed(c.width.roundToInt(), c.height.roundToInt()),
                                    )
                                    layout(constraints.maxWidth, constraints.maxHeight) {
                                        placeable.place(c.left.roundToInt(), c.top.roundToInt())
                                    }
                                }
                                .graphicsLayer { alpha = 1f - PageMorph.art(pageProgress.value) }
                                .customSoftShadow(
                                    elevation = playerThumbnailShadowElevation.dp,
                                    cornerRadius = 12.dp,
                                    enabled = true,
                                ),
                        )
                    }
                    // The neighbouring cover a swipe brings in (the squared card only).
                    val peekSign by remember { derivedStateOf { kotlin.math.sign(heroDragOffset.value) } }
                    val peekMetadata = if (committedFromId != null) committedPeek
                        else if (peekSign > 0f) previousMediaMetadata else nextMediaMetadata
                    if (peekMetadata != null && peekSign != 0f && !onPage) {
                        val peekDirection = peekSign
                        val screenWidthPx = LocalConfiguration.current.screenWidthDp * density.density
                        Box(
                            modifier = Modifier
                                .layout { measurable, constraints ->
                                    val c = anchors.cover
                                    if (c.isEmpty) return@layout layout(0, 0) {}
                                    val placeable = measurable.measure(
                                        androidx.compose.ui.unit.Constraints.fixed(c.width.roundToInt(), c.height.roundToInt()),
                                    )
                                    layout(constraints.maxWidth, constraints.maxHeight) {
                                        placeable.place(c.left.roundToInt(), c.top.roundToInt())
                                    }
                                }
                                .graphicsLayer { carouselCard(heroDragOffset.value - screenWidthPx * peekDirection, screenWidthPx) }
                                .background(adaptiveSurface, RoundedCornerShape(if (isHeroLook) 0.dp else 12.dp))
                                .clip(RoundedCornerShape(if (isHeroLook) 0.dp else 12.dp)),
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(peekMetadata.thumbnailUrl?.resize(1200, 1200))
                                    .size(CoilSize.ORIGINAL)
                                    .build(),
                                contentDescription = "Cover Art",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }

                    // The one artwork. Laid out once as a square of the cover's longer side (what
                    // ContentScale.Crop shows of a square cover), scaled down into the header, with a
                    // rounded window that turns the hero's tall banner into the square thumbnail.
                    Box(
                        Modifier
                            .layout { measurable, constraints ->
                                val c = anchors.cover
                                if (c.isEmpty) return@layout layout(0, 0) {}
                                val side = maxOf(c.width, c.height).roundToInt()
                                val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(side, side))
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    placeable.place(
                                        (c.center.x - side / 2f).roundToInt(),
                                        (c.center.y - side / 2f).roundToInt(),
                                    )
                                }
                            }
                            .then(
                                rememberSwipeCardModifier(
                                    enabled = playerState == PlayerInternalState.COVER && !onPage && !isHeroLook &&
                                        playerBackground != PlayerBackgroundStyle.STUDIO &&
                                        !isListenTogetherGuest && committedFromId == null,
                                    playerConnection = playerConnection,
                                    offsetXAnimatable = heroDragOffset,
                                    onCommit = { forward ->
                                        committedFromId = artworkMetadata?.id ?: ""
                                        committedPeek = if (forward) nextMediaMetadata else previousMediaMetadata
                                    },
                                )
                            )
                            .then(
                                rememberDragToQueueModifier(
                                    enabled = playerState == PlayerInternalState.COVER && !onPage && !isListenTogetherGuest,
                                    state = state,
                                    onOpenQueue = { playerState = PlayerInternalState.QUEUE },
                                )
                            )
                            .graphicsLayer {
                                val cover = anchors.cover
                                if (cover.isEmpty) {
                                    alpha = 0f
                                    return@graphicsLayer
                                }
                                val p = pageProgress.value
                                val travel = PageMorph.art(p)
                                val square = maxOf(cover.width, cover.height)
                                val r = artAt(p)
                                val scale = maxOf(r.width, r.height) / square
                                scaleX = scale
                                scaleY = scale
                                translationX = r.center.x - cover.center.x
                                translationY = r.center.y - cover.center.y
                                val windowW = r.width / scale
                                val windowH = r.height / scale
                                val corner = androidx.compose.ui.util.lerp(coverCornerPx, thumbCornerPx, travel) / scale
                                shape = WindowShape(
                                    androidx.compose.ui.geometry.Rect(
                                        (square - windowW) / 2f, (square - windowH) / 2f,
                                        (square + windowW) / 2f, (square + windowH) / 2f,
                                    ),
                                    corner,
                                )
                                clip = true
                                // The hero's dissolving foot is drawn into this layer below.
                                compositingStrategy = if (isHeroLook && PageMorph.mask(p) > 0f) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                                // The dock-to-player flight carries its own copy of the cover meanwhile.
                                val morphAlpha = if (PlayerMorph.active) 0f else 1f
                                alpha = morphAlpha * androidx.compose.ui.util.lerp(1f, pageHeaderShown.value, travel)
                            }
                            .drawWithContent {
                                drawContent()
                                val p = pageProgress.value
                                val mask = if (isHeroLook) PageMorph.mask(p) else 0f
                                val cover = anchors.cover
                                if (mask <= 0f || cover.isEmpty) return@drawWithContent
                                // The banner's own fade (heroFadeBrush) over the window, eased out with p.
                                val r = artAt(p)
                                val scale = maxOf(r.width, r.height) / maxOf(cover.width, cover.height)
                                val windowW = r.width / scale
                                val windowH = r.height / scale
                                val left = (size.width - windowW) / 2f
                                val top = (size.height - windowH) / 2f
                                // Erases what the foot hides, scaled by what is left of it, so the top of
                                // the card is never dimmed on the way.
                                translate(left, top) {
                                    drawRect(
                                        brush = heroFootEraser,
                                        size = androidx.compose.ui.geometry.Size(windowW, windowH),
                                        alpha = mask,
                                        blendMode = BlendMode.DstOut,
                                    )
                                }
                            }
                            .then(if (!isHeroLook) Modifier.background(adaptiveSurface) else Modifier)
                            .clickable(
                                enabled = onPage,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { playerState = PlayerInternalState.COVER },
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val depth = coverPauseDepth.value.coerceIn(0f, 1f)
                                    coverDrift(
                                        t = coverDriftClock.value,
                                        live = coverLive.value * (1f - PageMorph.art(pageProgress.value)) * (1f - depth),
                                    )
                                }
                                .then(
                                    if (isHeroLook && !pageMoving && !onPage) {
                                        Modifier.heroFootLiveBlur(boxExtent = 1f, videoFrame = { heroVideoFrame.intValue })
                                    } else {
                                        Modifier
                                    }
                                ),
                        ) {
                            ThumbnailImage(
                                artworkUri = artworkMetadata?.thumbnailUrl?.resize(1200, 1200),
                                cropArtwork = true,
                                crossfadeMillis = heroCrossfadeMs.takeIf { it > 0 }?.toInt() ?: 200,
                                contentKey = artworkMetadata?.id,
                                preloadUrls = heroPreloadUrls,
                                morphOnChange = committedFromId == null,
                                bitmapStore = paneArtworkStore,
                                modifier = Modifier.fillMaxSize(),
                            )
                            CanvasVideoSurface(
                                controller = canvasVideo,
                                modifier = Modifier.fillMaxSize(),
                                onFrame = if (isHeroLook) ({ heroVideoFrame.intValue++ }) else null,
                                stillOnly = pageMoving,
                            )
                            if (isHeroLook) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            alpha = coverPauseDepth.value.coerceIn(0f, 1f) *
                                                (1f - PageMorph.art(pageProgress.value))
                                        }
                                        .background(Color.Black.copy(alpha = COVER_PAUSE_DIM)),
                                )
                            }
                        }
                    }

                    // The player page: where the cover rests, the Best Part pill and the credits row.
                    Box(Modifier.fillMaxSize()) {
                        if (showDiyStickers) {
                            Box(Modifier.fillMaxSize().graphicsLayer { alpha = PageMorph.playerChrome(pageProgress.value) }) {
                                AbsoluteFrameDiyStickers(
                                    rootCoordinates = diyRootCoordinates,
                                    orientation = diyOrientation,
                                    layout = diyLayout,
                                    zFilter = { it < 0 },
                                )
                            }
                        }
                        Column(Modifier.fillMaxSize()) {
                            if (!isHeroLook) Spacer(Modifier.weight(1f))
                            Box(
                                (if (isHeroLook) {
                                    Modifier
                                        .fillMaxWidth()
                                        .layout { measurable, constraints ->
                                            val overlap = (constraints.maxWidth * 33f / 393f).roundToInt()
                                            val artworkHeight = minOf(
                                                (constraints.maxWidth * HERO_COVER_ASPECT).roundToInt(),
                                                (constraints.maxHeight - (24.dp + CreditsHeight * fontScale).roundToPx() + overlap).coerceAtLeast(1),
                                            )
                                            val cover = measurable.measure(
                                                constraints.copy(minHeight = artworkHeight, maxHeight = artworkHeight),
                                            )
                                            layout(cover.width, (artworkHeight - overlap).coerceAtLeast(0)) {
                                                cover.placeRelative(0, 0)
                                            }
                                        }
                                } else {
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = PlayerGutter)
                                        .aspectRatio(1f)
                                })
                                    .onGloballyPositioned { coordinates ->
                                        anchors.boundsOf(coordinates)?.let { anchors.cover = it }
                                        if (!isPreviewOnly) reportUnderArtCover(playerRoot[0], coordinates)
                                    }
                                    // Where a dock-to-player flight lands while the player page is up.
                                    .then(
                                        if (!onPage) {
                                            if (isHeroLook) Modifier.fullArtworkMorphTarget(
                                                cornerRadiusPx = 0f,
                                                travels = true,
                                                heroMask = true,
                                                pauseShrinks = false,
                                            ) else Modifier.fullArtworkMorphTarget(
                                                cornerRadiusPx = coverCornerPx,
                                                shadowPx = with(density) {
                                                    if (showPlayerThumbnailShadow) playerThumbnailShadowElevation.dp.toPx() else 0f
                                                },
                                                pauseShrinks = true,
                                            )
                                        } else {
                                            Modifier
                                        }
                                    ),
                            )
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = if (isHeroLook) Alignment.BottomCenter else Alignment.TopCenter,
                            ) {
                                if (showBestPart) {
                                    val bestPartLines = remember(currentLyrics?.lyrics) {
                                        val raw = currentLyrics?.lyrics.orEmpty()
                                        if (!raw.trimStart().startsWith("[")) emptyList() else runCatching {
                                            com.ozyern.exhale.lyrics.LyricsUtils.parseLyrics(raw)
                                                .map { com.ozyern.exhale.bestpart.LyricLine(it.time, it.text) }
                                        }.getOrDefault(emptyList())
                                    }
                                    com.ozyern.exhale.ui.player.controls.BestPartPill(
                                        videoId = mediaMetadata?.id,
                                        durationMs = duration,
                                        lines = bestPartLines,
                                        positionMs = { position },
                                        mixing = false,
                                        onSeek = { target ->
                                            if (!isListenTogetherGuest) {
                                                playerConnection.player.seekTo(target)
                                                position = target
                                            }
                                        },
                                        modifier = (if (isHeroLook) {
                                            Modifier
                                                .wrapContentHeight(align = Alignment.Bottom, unbounded = true)
                                                .padding(bottom = 14.dp)
                                        } else {
                                            Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true)
                                        }).graphicsLayer {
                                            val v = PageMorph.playerChrome(pageProgress.value)
                                            alpha = v
                                            scaleX = 0.94f + 0.06f * v
                                            scaleY = 0.94f + 0.06f * v
                                        },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = PlayerGutter)
                                    .padding(top = if (isHeroLook) 8.dp else 0.dp, bottom = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val chromeModifier = Modifier.graphicsLayer {
                                    alpha = PageMorph.playerChrome(pageProgress.value)
                                }
                                trackMetaRow(
                                    Modifier,
                                    Modifier,
                                    // The player page's menu circle: gone before the header's arrives.
                                    chromeModifier,
                                    // The one title and artist: they ride under the travelling art and
                                    // rise beside the thumbnail once it has landed.
                                    Modifier
                                        .onGloballyPositioned { coordinates ->
                                            anchors.boundsOf(coordinates)?.let {
                                                anchors.creditsLeft = it.left
                                                anchors.creditsTop = it.top
                                            }
                                        }
                                        .graphicsLayer {
                                            val thumb = anchors.thumb
                                            val p = pageProgress.value
                                            if (p <= 0f || thumb.isEmpty || anchors.cover.isEmpty) return@graphicsLayer
                                            val travel = PageMorph.art(p)
                                            val scale = androidx.compose.ui.util.lerp(1f, PageMorph.HEADER_TITLE_SCALE, travel)
                                            val headerLeft = thumb.right + 12.dp.toPx()
                                            val headerTop = thumb.center.y - size.height * PageMorph.HEADER_TITLE_SCALE / 2f
                                            val (x, y) = PageMorph.titleTopLeft(
                                                p = p,
                                                restLeft = anchors.creditsLeft,
                                                restTop = anchors.creditsTop,
                                                art = artAt(p),
                                                headerTop = headerTop,
                                                gap = 8.dp.toPx(),
                                                sideGap = headerLeft - thumb.right,
                                            )
                                            transformOrigin = TransformOrigin(0f, 0f)
                                            scaleX = scale
                                            scaleY = scale
                                            translationX = x - anchors.creditsLeft
                                            translationY = y - anchors.creditsTop
                                            alpha = androidx.compose.ui.util.lerp(1f, pageHeaderShown.value, travel)
                                            // In the header the line stops short of the menu button.
                                            val room = anchors.headerEnd.takeUnless { it.isNaN() }
                                                ?.let { ((it - headerLeft - 8.dp.toPx()) / PageMorph.HEADER_TITLE_SCALE).coerceAtLeast(0f) }
                                                ?: size.width
                                            val width = androidx.compose.ui.util.lerp(size.width, minOf(size.width, room), travel)
                                            shape = WindowShape(
                                                androidx.compose.ui.geometry.Rect(0f, -size.height, width, size.height * 2f),
                                                0f,
                                            )
                                            clip = true
                                        },
                                    chromeModifier,
                                )
                            }
                        }
                    }

                    val pageHeaderTop = if (isHeroLook) systemBarsTopPadding + 51.dp else 24.dp
                    // Where the header's cover flies to the dock from, and back to. It stands apart
                    // from the header because that leaves the screen while the lyrics are read.
                    if (onPage) {
                        Box(
                            Modifier
                                .padding(top = pageHeaderTop, start = 30.dp)
                                .size(60.dp)
                                .fullArtworkMorphTarget(
                                    cornerRadiusPx = thumbCornerPx,
                                    shadowPx = with(density) {
                                        if (showPlayerThumbnailShadow) (playerThumbnailShadowElevation / 2f).dp.toPx() else 0f
                                    },
                                    fadeEndpoints = !heroSelected,
                                    shown = remember { { pageHeaderShown.value } },
                                ),
                        )
                    }

                    // The lyrics and queue header, and the slot under it.
                    Column(Modifier.fillMaxSize()) {
                        AnimatedVisibility(
                            visible = pagePanel != PlayerInternalState.LYRICS || controlsShown,
                            enter = fadeIn(ControlsShowSpec()) +
                                slideInVertically(ControlsShowSpec()) { -it / 3 } +
                                androidx.compose.animation.expandVertically(ControlsShowSpec(), expandFrom = Alignment.Top),
                            exit = fadeOut(ControlsHideSpec()) +
                                slideOutVertically(ControlsHideSpec()) { -it / 3 } +
                                androidx.compose.animation.shrinkVertically(ControlsHideSpec(), shrinkTowards = Alignment.Top),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        top = pageHeaderTop,
                                        start = 30.dp,
                                        end = 30.dp,
                                        bottom = 8.dp,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // Where the artwork lands; it is drawn by the artwork above.
                                Box(
                                    Modifier
                                        .size(60.dp)
                                        .onGloballyPositioned { coordinates ->
                                            anchors.boundsOf(coordinates)?.let { anchors.thumb = it }
                                        },
                                )
                                Spacer(Modifier.weight(1f))
                                Box(
                                    Modifier
                                        .onGloballyPositioned { coordinates ->
                                            anchors.boundsOf(coordinates)?.let { anchors.headerEnd = it.left }
                                        }
                                        .graphicsLayer { alpha = PageMorph.pageChrome(pageProgress.value) }
                                        .flamingoChrome(additiveChrome)
                                        .graphicsLayer { if (additiveChrome) alpha = AdditiveChromeContentAlpha },
                                ) {
                                    // Composed only on a page, so the player page has nothing to tap here.
                                    if (onPage) {
                                        androidx.compose.runtime.CompositionLocalProvider(
                                            com.ozyern.exhale.ui.component.glass.LocalGlassFade provides remember {
                                                { PageMorph.pageChrome(pageProgress.value) * pageHeaderShown.value }
                                            },
                                        ) {
                                            pageOptionsButton(pagePanel == PlayerInternalState.QUEUE)
                                        }
                                    } else {
                                        Spacer(Modifier.size(40.dp))
                                    }
                                }
                            }
                        }
                        val queueComposed by remember {
                            derivedStateOf { pagePanel == PlayerInternalState.QUEUE && pageProgress.value > 0f }
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .onGloballyPositioned { coordinates ->
                                    anchors.boundsOf(coordinates)?.let { anchors.slotTop = it.top }
                                }
                                .then(if (pagePanel == PlayerInternalState.QUEUE) Modifier.nestedScroll(queueControlsScroll) else Modifier),
                        ) {
                            if (queueComposed) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val shown = PageMorph.panel(pageProgress.value, pageOpening) * queueSwap.value
                                            alpha = shown
                                            translationY = (1f - shown) * 24.dp.toPx()
                                        },
                                ) {
                                    androidx.compose.runtime.CompositionLocalProvider(
                                        com.ozyern.exhale.ui.component.glass.LocalGlassFade provides remember {
                                            { PageMorph.panel(pageProgress.value, pageOpening) * queueSwap.value }
                                        },
                                    ) {
                                        queuePanel()
                                    }
                                }
                            }
                        }
                    }

                    // The lyrics: composed and following the song all the while the player is open, so
                    // opening them has nothing to load or lay out; drawn only as the change reveals them.
                    if (!state.isCollapsed) {
                        val reveal = remember {
                            com.ozyern.exhale.ui.lyricsflow.LyricsReveal { slot ->
                                PageMorph.lyricLine(pageProgress.value, pageOpening, slot) * (1f - queueSwap.value)
                            }
                        }
                        // Out of reach of touches until the reveal is under way.
                        val lyricsInReach by remember {
                            derivedStateOf { pagePanel == PlayerInternalState.LYRICS && pageProgress.value > 0.3f }
                        }
                        val estimatedSlotTop = if (isHeroLook) systemBarsTopPadding + 51.dp + 68.dp else 92.dp
                        Box(
                            Modifier
                                .fillMaxSize()
                                .layout { measurable, constraints ->
                                    val top = anchors.slotTop.takeIf { it >= 0f }?.roundToInt()
                                        ?: estimatedSlotTop.roundToPx()
                                    val height = (constraints.maxHeight - top).coerceAtLeast(0)
                                    val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, top) }
                                }
                                .offset { if (lyricsInReach) IntOffset.Zero else IntOffset(100_000, 0) }
                                .graphicsLayer {
                                    // The panel as a whole leads the lines a little, so a page with no
                                    // lines to stagger (no lyrics, still loading) comes in the same way.
                                    val panel = PageMorph.panel(pageProgress.value, pageOpening)
                                    alpha = (panel * 2f).coerceAtMost(1f) * (1f - queueSwap.value)
                                    // Closing, the lyrics sink as they fade (1 -> LYRICS_OUT_END) while
                                    // the art grows back: the opening run in reverse, not a cut.
                                    translationY = if (pageOpening) 0f else (1f - panel) * 32.dp.toPx()
                                },
                        ) {
                            CompositionLocalProvider(com.ozyern.exhale.ui.lyricsflow.LocalLyricsReveal provides reveal) {
                                Lyrics(
                                    sliderPositionProvider = { sliderPosition ?: position },
                                    showLyrics = true,
                                    introKey = lyricsIntroKey,
                                    controlsOpen = controlsVisible,
                                    onRevealControls = { if (playerState == PlayerInternalState.LYRICS) controlsVisible = true },
                                    onHideControls = { if (playerState == PlayerInternalState.LYRICS) controlsVisible = false },
                                    flowGutter = 30.dp,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            if (hasLyricsAiKey) {
                                val translationsOn by com.ozyern.exhale.lyrics.LyricsTranslationHelper.hasActiveTranslations.collectAsStateWithLifecycle()
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 32.dp, bottom = 12.dp)
                                        .size(34.dp)
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(Color.White.copy(alpha = if (translationsOn) 0.6f else 0.32f))
                                        .clickable {
                                            if (translationsOn) {
                                                com.ozyern.exhale.lyrics.LyricsTranslationHelper.triggerClearTranslations()
                                            } else {
                                                com.ozyern.exhale.lyrics.LyricsTranslationHelper.triggerManualTranslation()
                                            }
                                        },
                                ) {
                                    SymbolIcon(symbol = sf("character.bubble"), contentDescription = stringResource(R.string.ai_lyrics_translation), size = 18.dp, tint = Color(0xFFF5F5F5))
                                }
                            }
                        }
                    }
                }
            } else run {
            androidx.compose.animation.SharedTransitionLayout(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // In wide layout, keep artwork in the pane and show lyrics in the controls column.
                    val pageTarget = if (wideLyrics) PlayerInternalState.COVER else playerState
                    val pageTransitionState = remember { androidx.compose.animation.core.SeekableTransitionState(pageTarget) }
                    LaunchedEffect(pageTarget) {
                        if (pageTransitionState.currentState == pageTarget && pageTransitionState.targetState == pageTarget) return@LaunchedEffect
                        // The page being opened is built first, held at the start of the move, and the
                        // flight starts only once it has drawn. Building it is a heavy frame or more
                        // (the lyrics page, the cover with its video); started on the tap, the flight's
                        // clock ran on through that stall, so the cover sat still and then appeared
                        // most of the way to the header, where the reference glides the whole way.
                        // Mid-flight, a new tap turns the move round from where it is instead.
                        if (pageTransitionState.currentState == pageTransitionState.targetState) {
                            pageTransitionState.seekTo(0f, pageTarget)
                            androidx.compose.runtime.withFrameNanos {}
                            androidx.compose.runtime.withFrameNanos {}
                        }
                        pageTransitionState.animateTo(pageTarget)
                    }
                    LaunchedEffect(pageTransitionState) {
                        snapshotFlow {
                            pageTransitionState.currentState == PlayerInternalState.LYRICS &&
                                pageTransitionState.targetState == PlayerInternalState.LYRICS
                        }.collect { lyricsLanded = it }
                    }
                    androidx.compose.animation.core.rememberTransition(pageTransitionState, label = "InternalWindow").AnimatedContent(
                        transitionSpec = {
                            // One movement, as the reference player has it: the cover and the title
                            // travel into the header together on a single ease, and the pages only
                            // fade -- scaled as well, the page behind the travelling cover pulsed.
                            val enter = fadeIn(animationSpec = tween(PAGE_TRAVEL_MS / 2, delayMillis = PAGE_TRAVEL_MS / 4, easing = SeamlessEasing))
                            val exit = fadeOut(animationSpec = tween(PAGE_TRAVEL_MS / 2, easing = SeamlessEasing))
                            enter.togetherWith(exit).using(
                                androidx.compose.animation.SizeTransform(clip = false)
                            ).apply {
                                targetContentZIndex = if (targetState == PlayerInternalState.LYRICS || targetState == PlayerInternalState.QUEUE) 1f else 0f
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    ) { targetState ->
                        if (targetState == PlayerInternalState.COVER && videoCover) {
                            val frameRatio = videoStream?.let { it.width.coerceAtLeast(1).toFloat() / it.height.coerceAtLeast(1) } ?: (16f / 9f)
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(frameRatio)
                                        .sharedElement(
                                            rememberSharedContentState(key = "coverArt"),
                                            animatedVisibilityScope = this@AnimatedContent,
                                            boundsTransform = { _, _ -> pageMotion() },
                                        ),
                                )
                            }
                        } else if (targetState == PlayerInternalState.COVER) {
                            // Use the shared root coordinates so stickers align across both player skins.
                            Box(modifier = Modifier.fillMaxSize()) {
                            if (showDiyStickers) {
                                AbsoluteFrameDiyStickers(
                                    rootCoordinates = diyRootCoordinates,
                                    orientation = diyOrientation,
                                    layout = diyLayout,
                                    zFilter = { it < 0 },
                                )
                            }
                            Column(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                // Hero Blend starts flush from the top of the pane; Squared
                                // centres its card with a spacer above and below.
                                if (!isHeroLook) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }

                                // Cache the multi-stop fade brush because drawWithContent runs every frame.
                                // In wide layouts, artwork fades toward the controls column.
                                val heroFadeBrush = remember(isWidePlayerLayout) {
                                    if (isWidePlayerLayout) androidx.compose.ui.graphics.Brush.horizontalGradient(
                                        colorStops = com.ozyern.exhale.ui.component.heroFadeOutStops(0.6f, 1f).toTypedArray(),
                                    // The cover dissolves over its lower 42% into the mesh that carries on in its
                                    // colours, so there is no edge where the picture stops.
                                    ) else com.ozyern.exhale.ui.component.heroFadeOutBrush(start = 0.58f)
                                }
                                Box(
                                    modifier = if (isHeroLook) {
                                        Modifier
                                            .fillMaxWidth()
                                            .then(if (isWidePlayerLayout) {
                                                Modifier.fillMaxHeight()
                                            } else Modifier.layout { measurable, constraints ->
                                                val overlap = (constraints.maxWidth * 33f / 393f).roundToInt()
                                                // Reserve exactly the title row (8 + two 22pt lines + 16);
                                                // larger text grows it with fontScale.
                                                val artworkHeight = minOf(
                                                    // Taller than square, as the reference's hero: the cover owns the
                                                    // top of the screen, short only of the title row on a short one.
                                                    (constraints.maxWidth * HERO_COVER_ASPECT).roundToInt(),
                                                    (constraints.maxHeight - (24.dp + CreditsHeight * fontScale).roundToPx() + overlap).coerceAtLeast(1),
                                                )
                                                val cover = measurable.measure(constraints.copy(
                                                    minHeight = artworkHeight,
                                                    maxHeight = artworkHeight,
                                                ))
                                                layout(cover.width, (artworkHeight - overlap).coerceAtLeast(0)) {
                                                    cover.placeRelative(0, 0)
                                                }
                                            })
                                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                            .drawWithContent {
                                                drawContent()
                                                drawRect(
                                                    brush = heroFadeBrush,
                                                    blendMode = BlendMode.DstIn
                                                )
                                            }
                                    } else if (isWidePlayerLayout) {
                                        // In side-by-side layouts, size the artwork from height to keep it square.
                                        Modifier
                                            .fillMaxHeight()
                                            .padding(31.dp)
                                            .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                            .align(Alignment.CenterHorizontally)
                                    } else {
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = PlayerGutter)
                                            .aspectRatio(1f)
                                    }
                                ) {
                                    // Read only the drag direction here; the animated offset is read during placement.
                                    val peekSign by remember {
                                        androidx.compose.runtime.derivedStateOf { kotlin.math.sign(heroDragOffset.value) }
                                    }
                                    // Keep the committed preview fixed until the new track arrives.
                                    val peekMetadata = if (committedFromId != null) committedPeek
                                        else if (peekSign > 0f) previousMediaMetadata else nextMediaMetadata
                                    if (peekMetadata != null && peekSign != 0f) {
                                        val peekDirection = peekSign
                                        val screenWidthPx = LocalConfiguration.current.screenWidthDp *
                                            androidx.compose.ui.platform.LocalDensity.current.density
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    carouselCard(heroDragOffset.value - screenWidthPx * peekDirection, screenWidthPx)
                                                }
                                                .customSoftShadow(
                                                    elevation = playerThumbnailShadowElevation.dp,
                                                    cornerRadius = if (isHeroLook) 0.dp else 12.dp,
                                                    enabled = showPlayerThumbnailShadow && !isHeroLook
                                                )
                                                .background(adaptiveSurface, RoundedCornerShape(if (isHeroLook) 0.dp else 12.dp))
                                                .clip(RoundedCornerShape(if (isHeroLook) 0.dp else 12.dp))
                                        ) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(context)
                                                    .data(peekMetadata.thumbnailUrl?.resize(1200, 1200))
                                                    .size(CoilSize.ORIGINAL)
                                                    .build(),
                                                contentDescription = "Cover Art",
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .sharedElement(
                                                rememberSharedContentState(key = "coverArt"),
                                                animatedVisibilityScope = this@AnimatedContent,
                                                boundsTransform = { _, _ -> pageMotion() },
                                            )
                                            // Squared morphs into this card. Hero Bleed uses
                                            // its separate thumbnail beside the track title.
                                            .then(if (!isHeroLook) Modifier.fullArtworkMorphTarget(
                                                cornerRadiusPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                                                    12.dp.toPx()
                                                },
                                                shadowPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                                                    if (showPlayerThumbnailShadow) playerThumbnailShadowElevation.dp.toPx() else 0f
                                                },
                                                pauseShrinks = true,
                                            ) else Modifier.fullArtworkMorphTarget(
                                                // Rising, the mini cover flies up into the
                                                // edge-to-edge hero and dissolves at its foot
                                                // as it lands, as master's player does.
                                                cornerRadiusPx = 0f,
                                                travels = true,
                                                heroMask = true,
                                                pauseShrinks = false,
                                            ))
                                            // Keep this as a stable morph anchor; the animated child draws and scales the card.
                                            .then(
                                                rememberSwipeCardModifier(
                                                    enabled = (playerState == PlayerInternalState.COVER && !isHeroLook && playerBackground != PlayerBackgroundStyle.STUDIO && !isListenTogetherGuest && committedFromId == null),
                                                    playerConnection = playerConnection,
                                                    offsetXAnimatable = heroDragOffset,
                                                    onCommit = { forward ->
                                                        committedFromId = artworkMetadata?.id ?: ""
                                                        committedPeek = if (forward) nextMediaMetadata else previousMediaMetadata
                                                    },
                                                )
                                            )
                                            .then(
                                                rememberDragToQueueModifier(
                                                    enabled = (playerState == PlayerInternalState.COVER && !isListenTogetherGuest),
                                                    state = state,
                                                    onOpenQueue = { playerState = PlayerInternalState.QUEUE },
                                                )
                                            )
                                    ) {
                                    // Hero Blend is edge-to-edge and full-screen from the top --
                                    // shrinking it on pause would tear it away from that fixed
                                    // frame, so only Squared's floating card does the pause-shrink.
                                    val heroScale by animateFloatAsState(
                                        // Use more damping on pause to avoid overshoot.
                                        targetValue = if (isPlaying || isHeroLook) 1f else 0.729f,
                                        animationSpec = spring(
                                            dampingRatio = if (isPlaying || isHeroLook) 0.6f else 0.95f,
                                            stiffness = 160f,
                                        ),
                                        label = "heroScale",
                                    )
                                    // Use the shared artwork morph for DJ crossfades and a short dissolve otherwise.
                                    val heroCrossfadeMs by playerConnection.crossfadeDurationMs.collectAsStateWithLifecycle()
                                    // Publish the resting scale without recomposing this player on every animation frame.
                                    androidx.compose.runtime.LaunchedEffect(Unit) {
                                        snapshotFlow { heroScale }.collect {
                                            if (!PlayerMorph.active) artworkRestScaleState.floatValue = it
                                        }
                                    }
                                    // Re-apply the target after the sheet settles in case playback state lagged.
                                    var heroWasUnsettled by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                                    androidx.compose.runtime.LaunchedEffect(state.isExpanded, state.isCollapsed, state.isDragging) {
                                        val settled = !state.isDragging && (state.isExpanded || state.isCollapsed)
                                        if (!settled) {
                                            heroWasUnsettled = true
                                        } else if (heroWasUnsettled && !PlayerMorph.active) {
                                            heroWasUnsettled = false
                                            artworkRestScaleState.floatValue =
                                                if (isHeroLook || playerConnection.player.playWhenReady) 1f else 0.729f
                                        }
                                    }
                                    // Bounds morph separately from scale, so animate scale on the
                                    // same curve to avoid a visible jump when opening a pane paused.
                                    val coverMorphFrac = this@AnimatedContent.transition.animateFloat(
                                        transitionSpec = {
                                            pageMotion()
                                        },
                                        label = "coverMorphFrac",
                                    ) { if (it == EnterExitState.Visible) 0f else 1f }
                                    // Master's live cover. The drift breathes in once the player has
                                    // settled and out the moment it moves, so every flight into the
                                    // dock or a page header leaves from, and lands on, the still frame.
                                    val coverSettled = state.isExpanded && !state.isDragging && !PlayerMorph.active
                                    val coverDriftClock = rememberCoverDrift(playing = isPlaying && !coverMotionReduced, settled = coverSettled)
                                    val coverLive = animateFloatAsState(
                                        targetValue = if (isHeroLook && coverSettled) 1f else 0f,
                                        animationSpec = tween(if (coverSettled) 900 else 160),
                                        label = "coverLive",
                                    )
                                    val coverPauseDepth = animateFloatAsState(
                                        targetValue = if (isHeroLook && !isPlaying) 1f else 0f,
                                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 170f),
                                        label = "coverPauseDepth",
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                // Read the resting scale at draw time; freeze it during the morph.
                                                val rest = artworkRestScaleState.floatValue
                                                val s = rest + (1f - rest) * coverMorphFrac.value
                                                scaleX = s
                                                scaleY = s
                                                // The spring dips below 0 on its way back up.
                                                val depth = coverPauseDepth.value.coerceIn(0f, 1f)
                                                coverDrift(
                                                    t = coverDriftClock.value,
                                                    live = coverLive.value * (1f - coverMorphFrac.value) * (1f - depth),
                                                )
                                            }
                                            .customSoftShadow(
                                                elevation = playerThumbnailShadowElevation.dp,
                                                cornerRadius = if (isHeroLook) 0.dp else 12.dp,
                                                enabled = showPlayerThumbnailShadow && !isHeroLook
                                            )
                                            // Hero Blend's cover rounds into the header thumbnail's corners as it flies, and squares
                                            // off again as it lands, rather than taking the other end's corners on the first frame.
                                            .coverFlightClip(adaptiveSurface) { if (isHeroLook) androidx.compose.ui.unit.lerp(0.dp, HeaderArtworkCorner, coverMorphFrac.value) else 12.dp }
                                            // Flying back from a page header the cover is drawn in the
                                            // overlay, outside its frame's dissolve: it carries its own
                                            // there, gathering as it lands, and hands over to the frame's.
                                            .heroMorphDissolve {
                                                if (isHeroLook && isTransitionActive) heroFootStrength(coverMorphFrac.value) else 0f
                                            }
                                            // Hero Blend: the artist page's live progressive foot over the
                                            // art AND the canvas video (one blur of the real pixels), then
                                            // the frame's outer fade hands it to the gradient, which starts
                                            // from this art's own bottom-edge colour.
                                            .then(if (isHeroLook && isWidePlayerLayout) Modifier.heroSideLiveBlur()
                                                else if (isHeroLook) Modifier.heroFootLiveBlur(boxExtent = 1f,
                                                videoFrame = { heroVideoFrame.intValue }) else Modifier)
                                    ) {
                                        ThumbnailImage(
                                            artworkUri = artworkMetadata?.thumbnailUrl?.resize(1200, 1200),
                                            cropArtwork = true,
                                            crossfadeMillis = heroCrossfadeMs.takeIf { it > 0 }?.toInt() ?: 200,
                                            // Same-song URL rung change (fallback ladder) must not
                                            // melt the image into itself.
                                            contentKey = artworkMetadata?.id,
                                            preloadUrls = heroPreloadUrls,
                                            morphOnChange = committedFromId == null,
                                            bitmapStore = paneArtworkStore,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        CanvasVideoSurface(
                                            controller = canvasVideo,
                                            modifier = Modifier.fillMaxSize(),
                                            onFrame = if (isHeroLook) ({ heroVideoFrame.intValue++ }) else null,
                                            stillOnly = isTransitionActive,
                                        )
                                        // Paused, the cover sinks back and dims.
                                        if (isHeroLook) {
                                            Box(
                                                Modifier
                                                    .fillMaxSize()
                                                    .graphicsLayer { alpha = coverPauseDepth.value.coerceIn(0f, 1f) }
                                                    .background(Color.Black.copy(alpha = COVER_PAUSE_DIM)),
                                            )
                                        }
                                    }
                                    }
                                }

                                // Keep leftover pane height above the title to prevent overlap with the timeline.
                                // The Best Part pill floats here without taking layout space, so it never moves
                                // the title or the controls when it comes and goes. Squared hangs it from the top
                                // of the gap under its card; Hero Blend leaves no gap, so there it rises from
                                // the title row into the cover's dissolving foot instead of landing on the title.
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    contentAlignment = if (isHeroLook) Alignment.BottomCenter else Alignment.TopCenter,
                                ) {
                                    if (showBestPart && !isWidePlayerLayout) {
                                        val bestPartLines = remember(currentLyrics?.lyrics) {
                                            val raw = currentLyrics?.lyrics.orEmpty()
                                            if (!raw.trimStart().startsWith("[")) emptyList() else runCatching {
                                                com.ozyern.exhale.lyrics.LyricsUtils.parseLyrics(raw)
                                                    .map { com.ozyern.exhale.bestpart.LyricLine(it.time, it.text) }
                                            }.getOrDefault(emptyList())
                                        }
                                        // Held back until the cover has landed: shown during the flight it sat
                                        // alone mid-screen, over the lyrics leaving and under the title arriving.
                                        val pillReveal = this@AnimatedContent.transition.animateFloat(
                                            transitionSpec = {
                                                if (this.targetState == EnterExitState.Visible) {
                                                    tween(260, delayMillis = (PAGE_TRAVEL_MS * 0.8f).toInt(), easing = SeamlessEasing)
                                                } else {
                                                    tween(80)
                                                }
                                            },
                                            label = "bestPartReveal",
                                        ) { if (it == EnterExitState.Visible) 1f else 0f }
                                        com.ozyern.exhale.ui.player.controls.BestPartPill(
                                            videoId = mediaMetadata?.id,
                                            durationMs = duration,
                                            lines = bestPartLines,
                                            positionMs = { position },
                                            mixing = false,
                                            onSeek = { target ->
                                                if (!isListenTogetherGuest) {
                                                    playerConnection.player.seekTo(target)
                                                    position = target
                                                }
                                            },
                                            modifier = (if (isHeroLook) {
                                                Modifier
                                                    .wrapContentHeight(align = Alignment.Bottom, unbounded = true)
                                                    .padding(bottom = 14.dp)
                                            } else {
                                                Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true)
                                            }).graphicsLayer {
                                                val v = pillReveal.value
                                                alpha = v
                                                scaleX = 0.94f + 0.06f * v
                                                scaleY = 0.94f + 0.06f * v
                                            },
                                        )
                                    }
                                }

                                if (!isWidePlayerLayout) Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = PlayerGutter)
                                        .padding(top = if (isHeroLook) 8.dp else 0.dp, bottom = 16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    trackMetaRow(
                                        pageTextMorph("title", this@AnimatedContent),
                                        pageTextMorph("artist", this@AnimatedContent),
                                        pageTextMorph("actionButtons", this@AnimatedContent, alignment = Alignment.CenterEnd),
                                        Modifier,
                                        Modifier,
                                    )
                                    }
                                }
                            // The z >= 0 sticker band renders from Player.kt's overlayContent
                            // slot instead, a sibling of both player skins -- see that call
                            // site's comment.
                            }
                        } else if (targetState == PlayerInternalState.LYRICS || targetState == PlayerInternalState.QUEUE) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                AnimatedVisibility(
                                    visible = targetState != PlayerInternalState.LYRICS || controlsShown,
                                    enter = fadeIn(ControlsShowSpec()) +
                                        slideInVertically(ControlsShowSpec()) { -it / 3 } +
                                        androidx.compose.animation.expandVertically(ControlsShowSpec(), expandFrom = Alignment.Top),
                                    exit = fadeOut(ControlsHideSpec()) +
                                        slideOutVertically(ControlsHideSpec()) { -it / 3 } +
                                        androidx.compose.animation.shrinkVertically(ControlsHideSpec(), shrinkTowards = Alignment.Top),
                                ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            translationY = (1f - auxMount.value) * -24.dp.toPx()
                                            alpha = auxMount.value
                                        }
                                        .padding(
                                            top = if (isHeroLook) {
                                                systemBarsTopPadding + 51.dp
                                            } else {
                                                24.dp
                                            },
                                            start = 30.dp,
                                            end = 30.dp,
                                            bottom = 8.dp,
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val headerMorphFrac = this@AnimatedContent.transition.animateFloat(
                                        transitionSpec = {
                                            pageMotion()
                                        },
                                        label = "headerMorphFrac",
                                    ) { if (it == EnterExitState.Visible) 1f else 0f }
                                    // Both looks share the cover's bounds with the page header: the
                                    // cover itself shrinks into this thumbnail and grows back out of
                                    // it. Hero Bleed used to hold its cover still and fade a copy in
                                    // here, which read as a dissolve rather than the picture moving.
                                    val headerArtworkModifier = Modifier.sharedElement(
                                            rememberSharedContentState(key = "coverArt"),
                                            animatedVisibilityScope = this@AnimatedContent,
                                            boundsTransform = { _, _ -> pageMotion() },
                                        )
                                    Box(
                                        modifier = headerArtworkModifier
                                            .size(60.dp)
                                            .then(if (!isHeroLook || targetState == PlayerInternalState.COVER) Modifier.fullArtworkMorphTarget(
                                                cornerRadiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { 7.dp.toPx() },
                                                travels = !isHeroLook,
                                                shadowPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                                                    if (showPlayerThumbnailShadow) (playerThumbnailShadowElevation / 2f).dp.toPx() else 0f
                                                },
                                                videoPoster = !isHeroLook,
                                                // Rising, the flying cover lands on the header itself.
                                                fadeEndpoints = !isHeroLook && !heroSelected,
                                                fadeOnly = isHeroLook,
                                            ) else Modifier)
                                            .then(rememberDragToQueueModifier(
                                                enabled = true,
                                                state = state,
                                                onOpenQueue = {},
                                            ))
                                            .graphicsLayer {
                                                val rest = artworkRestScaleState.floatValue
                                                val s = rest + (1f - rest) * headerMorphFrac.value
                                                scaleX = s
                                                scaleY = s
                                            }
                                            .customSoftShadow(
                                                elevation = playerThumbnailShadowElevation.dp / 2f,
                                                cornerRadius = 7.dp,
                                                enabled = showPlayerThumbnailShadow
                                            )
                                            .coverFlightClip(adaptiveSurface) { if (isHeroLook) androidx.compose.ui.unit.lerp(0.dp, HeaderArtworkCorner, headerMorphFrac.value) else HeaderArtworkCorner }
                                            // Leaving the hero, the banner's dissolving foot lets go
                                            // as it shrinks, so the first frame is still the banner.
                                            .heroMorphDissolve { if (isHeroLook) heroFootStrength(headerMorphFrac.value) else 0f }
                                            // Over the lyrics or the queue, the cover leads back
                                            // to the player, growing out of the thumbnail again.
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) { playerState = PlayerInternalState.COVER }
                                    ) {
                                        ThumbnailImage(
                                            artworkUri = artworkMetadata?.thumbnailUrl?.resize(1200, 1200),
                                            cropArtwork = true,
                                            crossfadeMillis = 450,
                                            contentKey = artworkMetadata?.id,
                                            bitmapStore = paneArtworkStore,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        CanvasVideoSurface(
                                            controller = canvasVideo,
                                            modifier = Modifier.fillMaxSize(),
                                            stillOnly = isTransitionActive,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            textMetadata?.title ?: "Unknown",
                                            style = AppTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.43).sp),
                                            color = adaptivePrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = if (auxiliaryPageState != null && auxiliaryArtworkTransitionRunning()) {
                                                Modifier.auxiliaryBoundsMorph("title")
                                            } else pageTextMorph("title", this@AnimatedContent)
                                        )
                                        Text(
                                            com.ozyern.exhale.phoneconnect.rememberArtistLine(textMetadata?.artists?.joinToString { it.name }.orEmpty()),
                                            style = AppTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.43).sp),
                                            fontWeight = FontWeight.Normal,
                                            color = artistLabelColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = (if (auxiliaryPageState != null && auxiliaryArtworkTransitionRunning()) {
                                                Modifier.auxiliaryBoundsMorph("artist", inOverlay = false)
                                            } else pageTextMorph("artist", this@AnimatedContent))
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = pageTextMorph("actionButtons", this@AnimatedContent, alignment = Alignment.CenterEnd)
                                            .flamingoChrome(additiveChrome)
                                            .graphicsLayer { if (additiveChrome) alpha = AdditiveChromeContentAlpha }
                                    ) {
                                        pageOptionsButton(targetState == PlayerInternalState.QUEUE)
                                    }
                                }
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        // The lyrics layer sits where this slot is: reported before the
                                        // slide and fade below, so it is where the slot rests, not where it travels.
                                        .onGloballyPositioned { coordinates ->
                                            if (targetState == PlayerInternalState.LYRICS) {
                                                lyricsSlotTopPx.floatValue = coordinates.positionInParent().y
                                            }
                                        }
                                        .graphicsLayer {
                                            translationY = (1f - auxMount.value) * size.height
                                            alpha = auxMount.value
                                        }
                                        .animateEnterExit(
                                            enter = slideInVertically(animationSpec = Motion.appear()) { it } + fadeIn(Motion.appear()),
                                            // Leaving, the words go where they are and at once, before the
                                            // cover is a third of its way back; sliding down they hung
                                            // behind it for most of the flight.
                                            exit = fadeOut(animationSpec = tween(90)),
                                        )
                                        .then(
                                            if (targetState == PlayerInternalState.QUEUE) {
                                                Modifier.nestedScroll(queueControlsScroll)
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    // The lyrics page's own slot stays empty: the words are drawn by the
                                    // lyrics layer over the pages (see the end of the pane).
                                    if (targetState == PlayerInternalState.QUEUE) {
                                        queuePanel()
                                    }
                                }
                            }
                        }
                }
            }
            }
            // The lyrics layer. Kept composed offscreen once prewarmed so its layout is done before it
            // is needed, and drawn only after the cover has finished collapsing into the header;
            // fading words in under a cover still in flight showed the same movement twice at once.
            // Closing, the layer stays up and leaves on the page change's own progress (1 down to
            // LYRICS_OUT_END) while the cover grows back. It used to follow lyricsLanded, which
            // turns false on the first frame of a close, so the lyrics vanished before the art moved.
            val lyricsClosing by remember {
                derivedStateOf { !pageOpening && pagePanel == PlayerInternalState.LYRICS && pageProgress.value > PageMorph.LYRICS_OUT_END }
            }
            val lyricsPanelVisible = (lyricsLanded || lyricsClosing) && !wideLyrics
            if (!usePageMorph && (lyricsPanelVisible || (lyricsPrewarmed && !state.isCollapsed && !isWidePlayerLayout))) {
                // Until the lyrics page has laid out once: its header row's padding, thumbnail and gap.
                val estimatedSlotTop = if (isHeroLook) systemBarsTopPadding + 51.dp + 68.dp else 92.dp
                Box(
                    Modifier
                        .fillMaxSize()
                        .layout { measurable, constraints ->
                            val top = lyricsSlotTopPx.floatValue.takeIf { it >= 0f }?.roundToInt()
                                ?: estimatedSlotTop.roundToPx()
                            val height = (constraints.maxHeight - top).coerceAtLeast(0)
                            val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, top) }
                        }
                        // Measured but out of reach of touches and drawing until it is shown.
                        .offset { if (lyricsPanelVisible) IntOffset.Zero else IntOffset(100_000, 0) }
                        .graphicsLayer {
                            // Swiping the player down, the lines are gone by the time the header is halfway to
                            // the mini player, as Apple Music has it; they don't ride down over the page.
                            val sheet = ((state.progress - LYRICS_SHEET_FADE_FROM) / (1f - LYRICS_SHEET_FADE_FROM)).coerceIn(0f, 1f)
                            if (!lyricsPanelVisible) {
                                alpha = 0f
                            } else if (pageOpening) {
                                alpha = lyricsPanelFade.value * sheet
                                translationY = 0f
                            } else {
                                val panel = PageMorph.panel(pageProgress.value, opening = false)
                                alpha = panel * sheet
                                translationY = (1f - panel) * 32.dp.toPx()
                            }
                        },
                ) {
                    Lyrics(
                        sliderPositionProvider = { sliderPosition ?: position },
                        showLyrics = true,
                        introKey = lyricsIntroKey,
                        controlsOpen = controlsVisible,
                        // Only the shown layer may move the controls; the prewarmed one is out of sight.
                        onRevealControls = { if (lyricsPanelVisible) controlsVisible = true },
                        onHideControls = { if (lyricsPanelVisible) controlsVisible = false },
                        // Level with the header artwork's left edge, as the reference has it.
                        flowGutter = 30.dp,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Shares the lyrics menu setting; shown only when an AI provider is configured.
                    if (hasLyricsAiKey) {
                        val translationsOn by com.ozyern.exhale.lyrics.LyricsTranslationHelper.hasActiveTranslations.collectAsStateWithLifecycle()
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 32.dp, bottom = 12.dp)
                                .size(34.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(Color.White.copy(alpha = if (translationsOn) 0.6f else 0.32f))
                                .clickable {
                                    if (translationsOn) {
                                        com.ozyern.exhale.lyrics.LyricsTranslationHelper.triggerClearTranslations()
                                    } else {
                                        com.ozyern.exhale.lyrics.LyricsTranslationHelper.triggerManualTranslation()
                                    }
                                },
                        ) {
                            SymbolIcon(symbol = sf("character.bubble"), contentDescription = stringResource(R.string.ai_lyrics_translation), size = 18.dp, tint = Color(0xFFF5F5F5))
                        }
                    }
                }
            }
            }
            },
            controls = {
            androidx.compose.runtime.CompositionLocalProvider(
                com.ozyern.exhale.ui.player.controls.LocalPlayerChrome provides (blendControls && !videoActive),
                com.ozyern.exhale.ui.player.controls.LocalChromeSoftened provides softenControls,
            ) {
            if (videoActive || isWidePlayerLayout) {
                AnimatedVisibility(
                    visible = !wideLyrics || controlsShown,
                    enter = fadeIn(ControlsShowSpec()) +
                        slideInVertically(ControlsShowSpec()) { -it / 3 } +
                        androidx.compose.animation.expandVertically(ControlsShowSpec(), expandFrom = Alignment.Top),
                    exit = fadeOut(ControlsHideSpec()) +
                        slideOutVertically(ControlsHideSpec()) { -it / 3 } +
                        androidx.compose.animation.shrinkVertically(ControlsHideSpec(), shrinkTowards = Alignment.Top),
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = PlayerGutter).padding(top = 16.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    trackMetaRow(Modifier, Modifier, Modifier, Modifier, Modifier)
                }
                }
            }
            // Lyrics and the transport controls trade places by crossfade in one slot; the old
            // expand/shrink pair animated two weights against each other and stuttered.
            androidx.compose.animation.AnimatedContent(
                targetState = wideLyrics,
                transitionSpec = {
                    (fadeIn(androidx.compose.animation.core.tween(240)))
                        .togetherWith(fadeOut(androidx.compose.animation.core.tween(160)))
                        .using(androidx.compose.animation.SizeTransform(clip = false))
                },
                modifier = Modifier.fillMaxWidth().then(if (isWidePlayerLayout) Modifier.weight(1f, fill = false) else Modifier),
                label = "wide-lyrics-swap",
            ) { lyricsShown ->
            if (lyricsShown) {
                Box(Modifier.fillMaxSize()) {
                    com.ozyern.exhale.ui.utils.ProvideUnscaledDensity {
                        androidx.compose.runtime.CompositionLocalProvider(
                            com.ozyern.exhale.ui.player.controls.LocalPlayerChrome provides false,
                        ) {
                        Lyrics(
                            sliderPositionProvider = { sliderPosition ?: position },
                            showLyrics = true,
                            introKey = lyricsIntroKey,
                            flowGutter = 30.dp,
                            modifier = Modifier.fillMaxSize(),
                        )
                        }
                    }
                }
            } else
            AnimatedVisibility(
                    visible = controlsShown,
                    // Faded by controlsGlassFade below: a transition's own fade draws into a layer apart
                    // from the artwork, where the controls have nothing to blend with.
                    enter = slideInVertically(animationSpec = ControlsShowSpec()) { it / 2 } +
                            androidx.compose.animation.expandVertically(animationSpec = ControlsShowSpec()),
                    exit = slideOutVertically(animationSpec = ControlsHideSpec()) { it / 2 } +
                           androidx.compose.animation.shrinkVertically(animationSpec = ControlsHideSpec())
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .blendedFade { controlsGlassFade.value }
                            .holdTouches()
                            .padding(horizontal = PlayerGutter)
                    ) {
                    // Above the scrubber: the line being sung on the cover page, opening the lyrics
                    // on a tap; on the lyrics page, nothing.
                    if (playerState != PlayerInternalState.QUEUE) {
                        androidx.compose.animation.AnimatedContent(
                            targetState = playerState == PlayerInternalState.LYRICS,
                            // Gone at once, back only once the cover has landed: shown during the
                            // flight it came up on its placeholder line before the one being sung.
                            transitionSpec = {
                                fadeIn(tween(220, delayMillis = PAGE_TRAVEL_MS, easing = SeamlessEasing)) togetherWith
                                    fadeOut(tween(90))
                            },
                            label = "v2LyricStrip",
                        ) { onLyrics ->
                            if (onLyrics) {
                                // No provider credit on the lyrics page; the strip keeps its height so
                                // the scrubber stays put between the two pages.
                                Spacer(Modifier.fillMaxWidth().height(28.dp))
                            } else if (showLyricPreview) {
                                com.ozyern.exhale.ui.lyricsflow.CurrentLyricStrip(
                                    sliderPositionProvider = { sliderPosition ?: position },
                                    onClick = { playerState = PlayerInternalState.LYRICS },
                                    active = !state.isCollapsed,
                                )
                            }
                        }
                    }
                        // Studio timeline slider -- its own composable so the 20Hz position ticker
                    // recomposes only the bar and the two time labels, not the whole controls
                    // column (transport, volume, bottom row) on every tick. 120Hz panels.
                    // The reference design's scrubber, with the quality badge between the two times.
                    NowPlayingSeekBar(
                        playerConnection = playerConnection,
                        fraction = {
                            val d = duration
                            if (d > 0) ((sliderPosition ?: position).toFloat() / d).coerceIn(0f, 1f) else 0f
                        },
                        durationMs = duration,
                        showTotalDuration = showTotalDuration,
                        accent = null,
                        onScrub = { fraction ->
                            if (!isListenTogetherGuest) sliderPosition = (fraction * duration).toLong()
                        },
                        onScrubFinished = {
                            sliderPosition?.let { pos ->
                                playerConnection.player.seekTo(pos)
                                position = pos
                                sliderPosition = null
                            }
                        },
                        onOpenQualitySettings = {
                            state.collapseSoft()
                            navController.navigate("settings/player")
                        },
                    )

                    if (showUpNext) {
                        UpNextSong(
                            playerConnection = playerConnection,
                            titleColor = adaptivePrimary,
                            subtitleColor = adaptiveSecondary,
                            modifier = Modifier.padding(vertical = 4.dp),
                            additiveChrome = additiveChrome,
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // The reference design's transport. A Listen Together guest's middle button mutes, as before.
                    Box(Modifier.blendedFade { underMenu.value }) {
                    com.ozyern.exhale.ui.player.controls.TransportRow(
                        isPlaying = if (isListenTogetherGuest) !isMuted else glyphPlaying,
                        isLoading = false,
                        previousEnabled = !isListenTogetherGuest && canSkipPrevious,
                        nextEnabled = !isListenTogetherGuest && canSkipNext,
                        onPrevious = { playerConnection.requestSkip(forward = false) },
                        onPlayPause = {
                            if (isListenTogetherGuest) playerConnection.toggleMute()
                            else playerConnection.player.togglePlayPause()
                        },
                        onNext = { playerConnection.requestSkip(forward = true) },
                        wideSkips = true,
                    )
                    }

                    Spacer(modifier = Modifier.height(12.dp)) // The volume row's own touch target adds the rest.

                    // The reference design's volume bar.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .blendedFade { underMenu.value }
                            // Keep the row's layout space when hidden so DIY stickers do not jump.
                            .then(if (hideVolumeBar) Modifier.alpha(0f) else Modifier)
                            .then(if (hideVolumeBar) Modifier.clearAndSetSemantics {} else Modifier),
                    ) {
                        com.ozyern.exhale.ui.player.controls.VolumeRow(
                            value = { animatedVolume },
                            onValueChange = { newValue ->
                                if (outputLevel != null) {
                                    com.ozyern.exhale.phoneconnect.OutputVolume.set(newValue)
                                } else if (!hideVolumeBar) {
                                    systemVolume = newValue
                                    audioManager.setStreamVolume(
                                        android.media.AudioManager.STREAM_MUSIC,
                                        (newValue * maxSystemVolume).toInt(),
                                        0,
                                    )
                                }
                            },
                            onValueChangeFinished = {},
                            accent = null,
                        )
                    }
                    }
                }
            }
            // (Controls AnimatedVisibility closed above)

            // Bottom Utility Action Bar
            val bottomBarPad = if (isWidePlayerLayout) 0.dp else with(androidx.compose.ui.platform.LocalDensity.current) {
                (31.dp - WindowInsets.navigationBars.getBottom(this).toDp()).coerceAtLeast(4.dp)
            }
            AnimatedVisibility(
                visible = controlsShown,
                enter = slideInVertically(animationSpec = ControlsShowSpec()) { it / 2 } +
                        androidx.compose.animation.expandVertically(animationSpec = ControlsShowSpec()),
                exit = slideOutVertically(animationSpec = ControlsHideSpec()) { it / 2 } +
                       androidx.compose.animation.shrinkVertically(animationSpec = ControlsHideSpec())
            ) {
                // The reference design's bottom row: lyrics, the capsule, the queue. The capsule is Exhale's output
                // glyph (it follows the device: earbuds, speaker...) and, with the queue up, the queue's
                // modes with 8D beside them.
                val snapshot by playerConnection.playbackSnapshot.collectAsStateWithLifecycle()
                var keepPlaying by rememberPreference(com.ozyern.exhale.constants.AutoLoadMoreKey, defaultValue = true)
                var eightD by rememberPreference(com.ozyern.exhale.constants.EightDEnabledKey, defaultValue = false)
                val isLyricsActive = playerState == PlayerInternalState.LYRICS
                val isQueueActive = playerState == PlayerInternalState.QUEUE
                // The output line below the row takes the bottom inset in its place.
                val showOutputLabel = !isWidePlayerLayout
                Column(Modifier.fillMaxWidth().blendedFade { underMenu.value * controlsGlassFade.value }) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .holdTouches()
                        .padding(horizontal = PlayerGutter)
                        .padding(top = 6.dp, bottom = if (showOutputLabel) 16.dp else bottomBarPad),
                    contentAlignment = Alignment.Center,
                ) {
                    if (showRoutePopover) ExhaleSoundOutputPopup(
                        onDismiss = { showRoutePopover = false },
                        title = textMetadata?.title.orEmpty(),
                        artist = com.ozyern.exhale.phoneconnect.rememberArtistLine(textMetadata?.artists?.joinToString { it.name }.orEmpty()),
                        artworkUrl = artworkMetadata?.thumbnailUrl,
                        onMore = { showAudioDeviceBottomSheet = true },
                    )
                    com.ozyern.exhale.ui.player.controls.PlayerActionRow(
                        lyricsOpen = isLyricsActive,
                        queueOpen = isQueueActive,
                        shuffleEnabled = snapshot.shuffleEnabled,
                        repeatMode = when (snapshot.repeatMode) {
                            com.ozyern.exhale.playback.PlaybackRepeatMode.ONE -> androidx.media3.common.Player.REPEAT_MODE_ONE
                            com.ozyern.exhale.playback.PlaybackRepeatMode.ALL -> androidx.media3.common.Player.REPEAT_MODE_ALL
                            else -> androidx.media3.common.Player.REPEAT_MODE_OFF
                        },
                        autoplayEnabled = keepPlaying,
                        onToggleLyrics = { playerState = if (isLyricsActive) PlayerInternalState.COVER else PlayerInternalState.LYRICS },
                        onToggleQueue = { playerState = if (isQueueActive) PlayerInternalState.COVER else PlayerInternalState.QUEUE },
                        onToggleShuffle = { if (!isListenTogetherGuest) playerConnection.setShuffleEnabled(!snapshot.shuffleEnabled) },
                        onCycleRepeat = { if (!isListenTogetherGuest) playerConnection.cycleRepeatMode() },
                        onToggleAutoplay = { keepPlaying = !keepPlaying },
                        onOpenOutput = { showRoutePopover = true },
                        onListenTogether = {},
                        onOpenListenTogetherMembers = {},
                        eightDEnabled = eightD,
                        onToggleEightD = { eightD = !eightD },
                        queueBadges = true,
                        fineGlyphs = true,
                        outputSymbol = rememberRemoteOutputSymbol()
                            ?: audioOutput?.let { audioDeviceIcons.symbol(it.name, it.type) } ?: "airplayaudio",
                    )
                }
                if (showOutputLabel) {
                    OutputDeviceLabel(
                        playerConnection = playerConnection,
                        color = adaptivePrimary,
                        onOpenInAppPicker = { showAudioDeviceBottomSheet = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 48.dp)
                            .padding(bottom = bottomBarPad),
                        quiet = true,
                    )
                }
                }
            }
            }
            },
        )
        }

        if (showAudioDeviceBottomSheet) {
            AudioDeviceMenu(onDismiss = { showAudioDeviceBottomSheet = false })
        }
        }
    }
}

/** The page's side margin: the title, the bars and the bottom row all start on it. */
private val PlayerGutter = 30.dp

/** Whether a cover leaves enough light under the controls for them to take its colour. */
internal fun lightsControls(cover: NowPlayingGradient): Boolean {
    val ground = cover.bottom
    return maxOf((ground shr 16) and 0xFF, (ground shr 8) and 0xFF, ground and 0xFF) >= DARK_GROUND
}

private const val DARK_GROUND = 0x30

/** Fades each piece as it is drawn, so what blends with the artwork keeps doing so while it fades. */
private fun Modifier.blendedFade(alpha: () -> Float): Modifier = graphicsLayer {
    this.alpha = alpha()
    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
}

/**
 * Seek bar, playback times, and quality control for Player V2.
 *
 * Position is read inside this scope so playback progress does not recompose the parent.
 * [V2TimeText] only re-lays out when the displayed second changes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun V2SeekSection(
    positionProvider: () -> Long,
    durationProvider: () -> Long,
    enabled: Boolean,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    additiveChrome: Boolean,
    activeColor: Color,
    timeColor: Color,
    playerConnection: PlayerConnection,
    onOpenQualitySettings: () -> Unit,
) {
    val trackInteractionSource = remember { MutableInteractionSource() }
    val isTrackDragged by trackInteractionSource.collectIsDraggedAsState()
    val isTrackPressed by trackInteractionSource.collectIsPressedAsState()
    val trackHeight by animateDpAsState(
        targetValue = if (isTrackDragged || isTrackPressed) 12.dp else 7.dp,
        // Settles before the scrub gets going: a slow bouncy spring was still jiggling under the finger.
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium),
        label = "trackScale",
    )
    val duration = durationProvider().coerceAtLeast(0)
    // Keep a 23dp visual slot while the Slider retains its 48dp touch target.
    Box(Modifier.fillMaxWidth().height(23.dp), contentAlignment = Alignment.Center) {
    Slider(
        value = positionProvider().coerceIn(0, duration.coerceAtLeast(1)).toFloat(),
        valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
        onValueChange = { if (enabled) onScrub(it.toLong()) },
        onValueChangeFinished = { if (enabled) onScrubEnd() },
        enabled = enabled && duration > 0,
        interactionSource = trackInteractionSource,
        thumb = { Spacer(modifier = Modifier.size(0.dp)) },
        track = { sliderState ->
            PlayerSliderTrack(
                sliderState = sliderState,
                trackHeight = trackHeight,
                colors = PlayerSliderColors.getSliderColors(
                    activeColor = activeColor,
                    inactiveAlpha = if (additiveChrome) 0.05f else 0.3f,
                ),
                modifier = Modifier.flamingoChrome(additiveChrome).graphicsLayer {
                    if (additiveChrome) alpha = 0.45f
                },
            )
        },
        modifier = Modifier.fillMaxWidth().requiredHeight(48.dp),
    )
    }
    // Keep the quality badge centered between elapsed and remaining time.
    val ink = timeColor
    val timeModifier = Modifier.flamingoChrome(additiveChrome)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp), // Align with internal slider padding
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        V2TimeText({ elapsedPlaybackSeconds(positionProvider()) }, prefix = "", color = ink, modifier = timeModifier, animate = isTrackDragged || isTrackPressed)
        AudioQualityBadge(
            playerConnection,
            activeColor,
            chrome = additiveChrome,
            onOpenQualitySettings = onOpenQualitySettings,
        )
        V2TimeText(
            { remainingPlaybackSeconds(durationProvider(), positionProvider()) },
            prefix = "-",
            color = ink,
            modifier = timeModifier,
            animate = isTrackDragged || isTrackPressed,
        )
    }
}

/** Shown at the top of the player while this device is in a listening party; tapping opens it. */
@Composable
internal fun PartyChip(code: String, members: Int, color: Color, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(bottom = 8.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(color.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        SymbolIcon(symbol = sf("person.2.fill"), contentDescription = null, size = 14.dp, tint = color)
        Spacer(Modifier.width(6.dp))
        Text("$code · $members", color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * "Playing from …" under the grab handle, quiet enough to stay out of the artwork's way.
 * Nothing when the queue has no source worth naming (an untitled list).
 */
@Composable
internal fun PlayingFromLabel(playerConnection: PlayerConnection, color: Color, modifier: Modifier = Modifier) {
    val source by playerConnection.queueSource.collectAsStateWithLifecycle()
    val title by playerConnection.queueTitle.collectAsStateWithLifecycle()
    val text = when (source) {
        com.ozyern.exhale.playback.queues.PlaybackSource.SEARCH -> stringResource(R.string.playing_from_search)
        com.ozyern.exhale.playback.queues.PlaybackSource.ALBUM -> stringResource(R.string.playing_from_album)
        com.ozyern.exhale.playback.queues.PlaybackSource.RADIO -> stringResource(R.string.playing_from_radio)
        com.ozyern.exhale.playback.queues.PlaybackSource.COLLECTION ->
            title?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.playing_from, it) }
        null -> null
    } ?: return
    // A soft dark shadow under the letters keeps it legible over a bright cover, where the
    // half-alpha text alone washed out; no box, so it still reads as part of the page.
    Text(
        text = text,
        color = color.copy(alpha = 0.72f),
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = androidx.compose.ui.text.TextStyle(
            shadow = androidx.compose.ui.graphics.Shadow(
                color = Color.Black.copy(alpha = 0.45f),
                offset = androidx.compose.ui.geometry.Offset(0f, 1f),
                blurRadius = 8f,
            ),
        ),
        modifier = modifier,
    )
}

/**
 * The rounded "E" before an explicit song's title: as tall as the title's capitals, on a
 * muted fill so it reads as a tag on the title rather than a second word.
 */
@Composable
internal fun ExplicitBadge(fontSize: androidx.compose.ui.unit.TextUnit, color: Color) {
    val side = with(androidx.compose.ui.platform.LocalDensity.current) { (fontSize * EXPLICIT_CAP_HEIGHT).toDp() }
    val description = stringResource(R.string.explicit)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(side)
            .clip(RoundedCornerShape(side * 0.24f))
            .background(color.copy(alpha = 0.3f))
            .semantics { contentDescription = description },
    ) {
        Text(
            text = "E",
            color = color.copy(alpha = 0.92f),
            fontSize = fontSize * 0.5f,
            fontWeight = FontWeight.Bold,
            style = androidx.compose.ui.text.TextStyle(
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                    alignment = androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                    trim = androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                ),
            ),
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** Cap height of the player's title face, as a share of its font size. */
private const val EXPLICIT_CAP_HEIGHT = 0.72f

/** Draws a selected tab as a readable, softly tinted disc. */
@Composable
internal fun V2TabGlyph(active: Boolean, tint: Color, chrome: Modifier = Modifier, glyph: @Composable (Modifier, Color) -> Unit) {
    if (!active) {
        glyph(Modifier.size(32.dp).then(chrome), tint)
        return
    }
    // A real translucent fill stays visible over very dark art, where color-dodge
    // on mid-grey can collapse back into the background.
    val lightInk = tint.luminance() > 0.5f
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(41.dp)) {
        Box(
            Modifier
                .matchParentSize()
                .background(
                    if (lightInk) Color.White.copy(alpha = 0.34f) else tint.copy(alpha = 0.86f),
                    androidx.compose.foundation.shape.CircleShape,
                ),
        )
        glyph(Modifier.size(28.dp), if (lightInk) Color.Black.copy(alpha = 0.82f) else Color.White)
    }
}

/**
 * Hands the cover's bounds to [UnderArtStage], in the player root's pixels. Written only when they
 * really move, so the light under the cover redraws on a rotation or a fold, not on every pass.
 */
private fun reportUnderArtCover(
    root: androidx.compose.ui.layout.LayoutCoordinates?,
    cover: androidx.compose.ui.layout.LayoutCoordinates,
) {
    if (root == null || !root.isAttached || !cover.isAttached) return
    val bounds = runCatching { root.localBoundingBoxOf(cover, clipBounds = false) }.getOrNull() ?: return
    val known = UnderArtStage.cover
    val moved = kotlin.math.abs(known.left - bounds.left) > 1f || kotlin.math.abs(known.top - bounds.top) > 1f ||
        kotlin.math.abs(known.right - bounds.right) > 1f || kotlin.math.abs(known.bottom - bounds.bottom) > 1f
    if (moved) UnderArtStage.cover = bounds
}

/** Height the wide control stack is laid out for; shorter screens scale it down to fit. */
private val WideControlsDesignHeight = 380.dp

/** Elapsed or remaining time that updates once per displayed second. */
@Composable
private fun V2TimeText(seconds: () -> Long, prefix: String, color: Color, modifier: Modifier, animate: Boolean = false) {
    RollingPlaybackTime(seconds, prefix, color, modifier, animate = animate)
}

/**
 * The V17 player's outer frame, in one of two arrangements.
 *
 * Portrait stacks the pane over the controls, exactly as before. Landscape (and tab
 * view, unless it was set to stay compact) puts them side by side, which is what the
 * classic player already does at `Player.kt`'s `isLandscapeLayout` branch: artwork or
 * lyrics on one half, the whole control stack centred on the other. Stacking them on a
 * short, wide screen left the cover a letterbox strip and pushed the transport row off
 * the bottom.
 *
 * [pane] is handed the modifier that gives it its share of the space, because that is
 * `weight` in one arrangement and `fillMaxSize` inside a weighted Box in the other.
 */
@Composable
private fun PlayerV2Frame(
    isWide: Boolean,
    modifier: Modifier,
    handle: @Composable ColumnScope.() -> Unit,
    pane: @Composable (Modifier) -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
    // Hero Blend: the handle floats over the pane's own top edge instead of pushing it
    // down, so the artwork can bleed all the way to the true top of the screen.
    overlayHandle: Boolean = false,
    /** Wide Hero Blend: the pane covers the whole left side instead of a square. */
    bleedPane: Boolean = false,
    /** Lyrics and the queue are text, so they use the whole half instead of a cover-sized square. */
    fillPane: Boolean = false,
    /**
     * A foldable's fold, in window pixels, when it is bent or has a gap. Upright (a book) on the wide
     * layout, the pane ends at it and the controls start past it; across (on a table), the pane
     * takes the standing half and the controls the flat one. Nothing is laid across the fold.
     */
    hinge: androidx.compose.ui.geometry.Rect? = null,
) {
    val widePane = if (bleedPane || fillPane) Modifier.fillMaxSize() else Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true)
    // Where this frame sits in the window, so the fold can be measured in its own pixels. Written
    // only when it moves, which is a rotation, a fold or the insets changing.
    var origin by remember { mutableStateOf(Offset.Unspecified) }
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = modifier.then(
            if (hinge != null) Modifier.onGloballyPositioned {
                val at = it.positionInWindow()
                if (at != origin) origin = at
            } else Modifier,
        ),
    ) {
    val local = hinge?.takeIf { origin.isSpecified }?.translate(-origin)
    val frameWidth = constraints.maxWidth.toFloat()
    val frameHeight = constraints.maxHeight.toFloat()
    // Only a fold that actually crosses this frame changes the arrangement.
    val bookFold = local?.takeIf { isWide && it.height >= it.width && it.left > 0f && it.right < frameWidth }
    val tableFold = local?.takeIf { !isWide && it.width > it.height && it.top > 0f && it.bottom < frameHeight }
    val controlsWidth = if (bookFold != null) {
        with(density) { (frameWidth - bookFold.right).toDp() } - 21.dp
    } else {
        (maxWidth * 0.49f).coerceAtMost(417.dp)
    }
    // Beside a book fold the pane ends at the fold: the artwork never runs into the crease.
    val paneSlot: Modifier = if (bookFold != null) {
        Modifier.width(with(density) { bookFold.left.toDp() }).fillMaxHeight()
    } else {
        Modifier.fillMaxHeight()
    }
    val gap = if (bookFold != null) with(density) { bookFold.width.toDp() } else 13.dp
    val wideRow: @Composable (Modifier) -> Unit = { rowModifier ->
        // Right-align artwork beside controls, which are capped at 417dp.
        Row(
            modifier = rowModifier.padding(end = 21.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            Box(
                modifier = (if (bookFold != null) paneSlot else Modifier.weight(1f).then(paneSlot)),
                contentAlignment = Alignment.CenterEnd,
            ) {
                pane(widePane)
            }
            Column(
                modifier = Modifier.width(controlsWidth).fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                com.ozyern.exhale.ui.utils.ProvideFittedDensity(this@BoxWithConstraints.maxHeight - 48.dp, WideControlsDesignHeight) {
                    this@Column.controls()
                }
            }
        }
    }
    // On the table: the pane down to the fold, the controls fitted into the flat half below it.
    val stacked: @Composable ColumnScope.() -> Unit = {
        if (tableFold != null) {
            val above = with(density) { tableFold.top.toDp() }
            val below = with(density) { (frameHeight - tableFold.bottom).toDp() }
            pane(Modifier.fillMaxWidth().height(above))
            Spacer(Modifier.height(with(density) { tableFold.height.toDp() }))
            Column(
                modifier = Modifier.fillMaxWidth().height(below),
                verticalArrangement = Arrangement.Center,
            ) {
                com.ozyern.exhale.ui.utils.ProvideFittedDensity(below - 16.dp, WideControlsDesignHeight) {
                    this@Column.controls()
                }
            }
        } else {
            pane(Modifier.weight(1f))
            controls()
        }
    }
    if (overlayHandle) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (isWide) {
                wideRow(Modifier.fillMaxSize())
            } else {
                Column(modifier = Modifier.fillMaxSize(), content = stacked)
            }
            // Wide, the strip belongs to the artwork's half: centred on the whole screen, the
            // "Playing from" line landed on the title in the controls column.
            Column(
                modifier = Modifier.align(Alignment.TopStart).fillMaxWidth()
                    .then(if (isWide) Modifier.padding(end = controlsWidth + 34.dp) else Modifier),
                content = handle,
            )
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            handle()
            if (isWide) {
                wideRow(Modifier.weight(1f).fillMaxWidth())
            } else {
                stacked()
            }
        }
    }
    }
}

/** Tracks horizontal cover swipes and animates the next or previous card into place. */
@Composable
private fun rememberSwipeCardModifier(
    enabled: Boolean,
    playerConnection: PlayerConnection,
    // Hoisted so the caller can read the live drag position too, to slide the next/previous
    // song's own thumbnail in as a preview while the finger is still moving.
    offsetXAnimatable: Animatable<Float, AnimationVector1D>,
    onCommit: (forward: Boolean) -> Unit,
): Modifier {
    val (swipeThumbnail) = rememberPreference(SwipeThumbnailKey, true)
    val (swipeSensitivity) = rememberPreference(SwipeSensitivityKey, 0.73f)
    val coroutineScope = rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val configuration = LocalConfiguration.current
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    val travelPx = configuration.screenWidthDp * density
    val autoSwipeThreshold = remember(swipeSensitivity, configuration.screenWidthDp, density) {
        travelPx * (0.45f - 0.33f * swipeSensitivity.coerceIn(0f, 1f))
    }
    val currentOnCommit by rememberUpdatedState(onCommit)

    return Modifier
        .graphicsLayer { carouselCard(offsetXAnimatable.value, travelPx) }
        .then(
            if (enabled && swipeThumbnail) {
                Modifier.pointerInput(Unit) {
                    val velocityTracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    var rawX = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            velocityTracker.resetTracking()
                            rawX = offsetXAnimatable.value
                        },
                        onDragCancel = {
                            coroutineScope.launch { offsetXAnimatable.animateTo(0f, SwipeHomeSpring) }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            velocityTracker.addPointerInputChange(change)
                            val delta = if (layoutDirection == LayoutDirection.Rtl) -dragAmount else dragAmount
                            rawX += delta
                            val canSkipPrevious = playerConnection.player.previousMediaItemIndex != -1
                            val canSkipNext = playerConnection.player.nextMediaItemIndex != -1
                            // Nothing that way: follow at a third, like pulling on elastic.
                            val blocked = (rawX > 0f && !canSkipPrevious) || (rawX < 0f && !canSkipNext)
                            val shown = if (blocked) rawX * 0.3f else rubberBand(rawX, travelPx)
                            coroutineScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                                offsetXAnimatable.animateTo(shown, SwipeFollowSpring)
                            }
                        },
                        onDragEnd = {
                            val velocityX = velocityTracker.calculateVelocity().x.let {
                                if (layoutDirection == LayoutDirection.Rtl) -it else it
                            }
                            val current = offsetXAnimatable.value
                            val canSkipPrevious = playerConnection.player.previousMediaItemIndex != -1
                            val canSkipNext = playerConnection.player.nextMediaItemIndex != -1
                            val flung = kotlin.math.abs(velocityX) > SwipeFlingDpPerSecond * density &&
                                kotlin.math.sign(velocityX) == kotlin.math.sign(current)
                            val far = kotlin.math.abs(current) > autoSwipeThreshold
                            val forward = current < 0f
                            val allowed = if (forward) canSkipNext else canSkipPrevious
                            coroutineScope.launch {
                                if ((far || flung) && allowed && current != 0f) {
                                    currentOnCommit(forward)
                                    // Incoming card to centre = this card one travel away.
                                    offsetXAnimatable.animateTo(
                                        targetValue = if (forward) -travelPx else travelPx,
                                        animationSpec = SwipeLandSpring,
                                        initialVelocity = velocityX,
                                    )
                                    playerConnection.jumpBy(if (forward) 1 else -1)
                                } else {
                                    offsetXAnimatable.animateTo(0f, SwipeHomeSpring, initialVelocity = velocityX)
                                }
                            }
                        },
                    )
                }
            } else {
                Modifier
            }
        )
}

/** Past half a travel the card resists a little -- it feels held, not dragged on a rail. */
private fun rubberBand(x: Float, travelPx: Float): Float {
    val knee = travelPx * 0.5f
    val ax = kotlin.math.abs(x)
    return if (ax <= knee) x else kotlin.math.sign(x) * (knee + (ax - knee) * 0.55f)
}

/**
 * One card on the carousel wheel at horizontal offset [xPx]: a shallow arc -- dips, tilts
 * and shrinks a little with distance from centre. Visible, not theatrical.
 */
private fun androidx.compose.ui.graphics.GraphicsLayerScope.carouselCard(xPx: Float, travelPx: Float) {
    val t = if (travelPx > 0f) (xPx / travelPx).coerceIn(-1.4f, 1.4f) else 0f
    translationX = xPx
    translationY = CarouselDip.toPx() * t * t
    rotationZ = CarouselTiltDegrees * t
    val scale = 1f - 0.06f * kotlin.math.abs(t)
    scaleX = scale
    scaleY = scale
}

private const val GLYPH_PAUSE_SETTLE_MS = 120L
private val CarouselDip = 28.dp
private const val CarouselTiltDegrees = 7f
private const val SwipeFlingDpPerSecond = 450f
private val SwipeFollowSpring = spring<Float>(dampingRatio = 0.85f, stiffness = 1800f)
// Finish the landing when the card looks home instead of creeping through its last pixels.
private val SwipeLandSpring = spring<Float>(dampingRatio = 0.66f, stiffness = 240f, visibilityThreshold = 0.5f)
private val SwipeHomeSpring = spring<Float>(dampingRatio = 0.6f, stiffness = 380f)

/**
 * Opens the queue on an upward cover drag and moves the player sheet on a downward drag.
 * Separate horizontal and vertical detectors keep skip swipes from opening the queue.
 */
@Composable
internal fun rememberDragToQueueModifier(
    enabled: Boolean,
    state: BottomSheetState,
    onOpenQueue: () -> Unit,
): Modifier {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val openThresholdPx = remember(density) { with(density) { 80.dp.toPx() } }
    val openQueue by rememberUpdatedState(onOpenQueue)
    return if (enabled) {
        Modifier.pointerInput(state, openThresholdPx) {
            var dragged = 0f
            var closing = false
            val velocityTracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
            detectVerticalDragGestures(
                onDragStart = {
                    dragged = 0f
                    closing = false
                    velocityTracker.resetTracking()
                },
                onDragCancel = {
                    if (closing) {
                        state.dragClockNs[0] = 0L
                        state.performFling(0f, onDismiss = null)
                    }
                    dragged = 0f
                },
                onVerticalDrag = { change, dragAmount ->
                    dragged += dragAmount
                    // By distance pulled: the cover moves with the sheet, so positions inside it stand still.
                    velocityTracker.addPull(change, dragged)
                    if (!closing && dragged > 0f) {
                        closing = true
                        state.onDragStart(fromMiniPlayer = false)
                        state.dragClockNs[0] = System.nanoTime()
                        state.dispatchRawDelta(dragged)
                    } else if (closing) {
                        state.dragClockNs[0] = System.nanoTime()
                        state.dispatchRawDelta(dragAmount)
                    }
                    change.consume()
                },
                onDragEnd = {
                    if (closing) {
                        state.dragClockNs[0] = 0L
                        state.performFling(-velocityTracker.calculateVelocity().y, onDismiss = null)
                    } else if (dragged <= -openThresholdPx) {
                        openQueue()
                    }
                    dragged = 0f
                },
            )
        }
    } else {
        Modifier
    }
}

/** Reference utility icons and elapsed/remaining labels use the secondary tier. */
private const val FlamingoSecondaryAlpha = 0.35f

/** Elapsed/remaining under the seek bar — quieter again than the artist line. */
private const val FlamingoTimeAlpha = 0.3f

/**
 * Preserve the reference's content alpha when applying the additive treatment;
 * secondary text already carries its own opacity and must not be dimmed twice.
 */
private const val AdditiveChromeContentAlpha = 1f

/** Shows a translucent disc while pressed, then fades it after release. */
@Composable
private fun Modifier.transportPressDisc(
    interactionSource: MutableInteractionSource,
    color: androidx.compose.ui.graphics.Color,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val disc by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
            // Apply press feedback immediately, then ease it away after release.
        animationSpec = if (pressed) tween(60) else spring(dampingRatio = 1f, stiffness = 260f),
        label = "transportDisc",
    )
    return drawBehind {
        if (disc > 0f) {
            drawCircle(
                color = color,
                radius = size.minDimension / 2f * (0.85f + 0.15f * disc),
                alpha = disc,
            )
        }
    }
}

/**
 * Play/pause glyph under the finger: shrinks toward 0.2x over ~200ms while held; on release
 * the swapped glyph springs back up (AnimatedPlayerGlyph's enter). Same capture as above.
 */
@Composable
private fun Modifier.playGlyphPress(interactionSource: MutableInteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.2f else 1f,
        animationSpec = if (pressed) {
            tween(220, easing = FastOutSlowInEasing)
        } else {
            // A touch more give on the rebound: playful, still settles inside ~350ms.
            spring(dampingRatio = 0.6f, stiffness = 420f)
        },
        label = "playGlyphPress",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Skip glyph: dips slightly under the finger, and on release nudges in the skip direction
 * and back -- the reference's arrows step forward rather than scale.
 */
@Composable
private fun Modifier.skipGlyphPress(interactionSource: MutableInteractionSource, direction: Float): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 900f),
        label = "skipGlyphScale",
    )
    val nudge = remember { androidx.compose.animation.core.Animatable(0f) }
    var wasPressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (wasPressed && !pressed) {
            nudge.animateTo(0f, keyframes {
                durationMillis = 340
                0f at 0
                1f at 130 using SeamlessEasing
                0f at 340 using SeamlessEasing
            })
        }
        wasPressed = pressed
    }
    val nudgePx = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.toPx() }
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
        translationX = nudge.value * nudgePx * direction
    }
}

/**
 * The like glyph across a track change: crossfades (eased, no visible edges) only when the
 * SONG changes. Keyed on the song id, so tapping like on the same song recomposes in place
 * and the star's own animation plays.
 */
@Composable
internal fun LikeGlyphSwap(
    like: Pair<String, Boolean>?,
    content: @Composable (isLiked: Boolean, songId: String?) -> Unit,
) {
    androidx.compose.animation.AnimatedContent(
        targetState = like,
        contentKey = { it?.first },
        transitionSpec = {
            fadeIn(tween(320, easing = SeamlessEasing)) togetherWith fadeOut(tween(200, easing = SeamlessEasing))
        },
        label = "likeGlyphSwap",
    ) { state ->
        content(state?.second == true, state?.first)
    }
}

// Transport controls leaving / returning (queue scroll, lyrics idle), timed off
// 60fps.design apple-music-player-controls-collapse (60fps): hide runs ~217ms, show ~383ms.
// Slowed a little and eased at both ends so the tuck never reads as a snap.
internal fun <T> ControlsHideSpec(): FiniteAnimationSpec<T> = tween(300, easing = SeamlessEasing)
internal fun <T> ControlsShowSpec(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 200f)

/** Fades between track titles and scrolls text that does not fit on one line. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FadeSwapText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: androidx.compose.ui.graphics.Color,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier,
    // False while the sheet is collapsed: the player stays composed (alpha 0) under the
    // mini, and an unbounded marquee there kept a frame request alive forever -- the whole
    // app redrew every vsync on every screen, paused or not (traced: ~90fps idle).
    scroll: Boolean = true,
) {
    androidx.compose.animation.AnimatedContent(
        targetState = text,
        transitionSpec = {
            // Old line out, a short blank beat, new line in -- eased so neither edge shows.
            fadeIn(tween(380, delayMillis = 120, easing = SeamlessEasing)) togetherWith
                fadeOut(tween(180, easing = SeamlessEasing))
        },
        contentAlignment = Alignment.CenterStart,
        label = "fadeSwapText",
        modifier = modifier,
    ) { value ->
        Text(
            value,
            style = style,
            color = color,
            fontWeight = fontWeight,
            maxLines = 1,
            modifier = Modifier.basicMarquee(
                iterations = if (scroll) TitlePasses else 0,
                initialDelayMillis = 1200,
            ),
        )
    }
}

/** The hero's foot dissolve, alpha at each stop; [heroMorphDissolve] eases it in and out. */
private val HeroMorphDissolveStops = com.ozyern.exhale.ui.component.heroFadeOutStops(start = 0.58f)

/**
 * The hero cover's dissolving foot at [strength] (0 none, 1 the banner's own), for a cover drawn in
 * the shared-element overlay, outside the frame whose dissolve it normally sits in.
 */
private fun Modifier.heroMorphDissolve(strength: () -> Float): Modifier = this
    .graphicsLayer {
        compositingStrategy = if (strength() > 0.001f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithContent {
        drawContent()
        val m = strength().coerceIn(0f, 1f)
        if (m > 0.001f) {
            drawRect(
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    colorStops = Array(HeroMorphDissolveStops.size) { i ->
                        val (at, color) = HeroMorphDissolveStops[i]
                        at to Color.Black.copy(alpha = 1f - m * (1f - color.alpha))
                    },
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/**
 * How much of the hero's dissolving foot the travelling cover keeps at [travel] (0 at rest in the
 * player, 1 landed in a header). It lets go within the first quarter of the flight, so the cover
 * moves as a clean card instead of a half-faded picture.
 */
private fun heroFootStrength(travel: Float): Float {
    val left = (1f - travel.coerceIn(0f, 1f) * 4f).coerceAtLeast(0f)
    return left * left
}

/** How long after a track settles the lyrics are composed offscreen, clear of the track change itself. */
private const val LYRICS_PREWARM_DELAY_MS = 1_250L

/** The lyrics layer's fade, run once the cover has landed in the header. */
private const val LYRICS_PANEL_FADE_MS = 200

/** The cover, credits and header travel between the player and a page header on this one ease. */
private const val PAGE_COLLAPSE_MS = 420

/** The hero cover's height for its width: the reference's 524 × 393, where the bleed's seam is (heroSeamPx). */
private const val HERO_COVER_ASPECT = 524f / 393f

/** Room the hero cover leaves for the title and artist: two 20sp lines in the app's tallest font. */
private val CreditsHeight = 52.dp

/** The lyrics and queue header thumbnail's corner radius. */
private val HeaderArtworkCorner = 7.dp

/**
 * Fills and clips the travelling cover to a rounded rect whose [radius] is read each frame, so the
 * corners can follow the flight without recomposing.
 */
private fun Modifier.coverFlightClip(fill: Color, radius: () -> androidx.compose.ui.unit.Dp): Modifier =
    graphicsLayer {
        shape = RoundedCornerShape(radius().coerceAtLeast(0.dp))
        clip = true
    }.background(fill)

/** How long the cover takes to settle between the player and a page header; paces the fades. */
private const val PAGE_TRAVEL_MS = PAGE_COLLAPSE_MS

/**
 * Title, artist and buttons travelling between the player and a page header. Only the arriving
 * copy is drawn, fully opaque and scaled to the moving bounds, so the text rides the cover as one
 * line from the first frame to the last. Handing over between two faded copies left frames with
 * a ghost of both, or with neither, mid-flight.
 */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
private fun androidx.compose.animation.SharedTransitionScope.pageTextMorph(
    key: String,
    visibilityScope: androidx.compose.animation.AnimatedVisibilityScope,
    alignment: Alignment = Alignment.CenterStart,
): Modifier = Modifier.sharedBounds(
    rememberSharedContentState(key = key),
    animatedVisibilityScope = visibilityScope,
    enter = fadeIn(snap()),
    exit = fadeOut(snap()),
    boundsTransform = { _, _ -> pageMotion() },
    resizeMode = androidx.compose.animation.SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillHeight, alignment),
    // Over the travelling cover: on the same layer the cover hid the start of the title.
    zIndexInOverlay = 1f,
)

/**
 * The page change's one curve: the cover shrinking into the header, its corners and paused
 * shrink letting go, and the title, artist and buttons moving beside it all ride this single
 * ease, so the artwork and its credits travel as one block and land on the same frame.
 */
private fun <T> pageMotion(): FiniteAnimationSpec<T> = PageMorph.motion()

/** How open the player still is (0 to 1) when its lyrics have faded out while swiping it down. */
private const val LYRICS_SHEET_FADE_FROM = 0.5f
