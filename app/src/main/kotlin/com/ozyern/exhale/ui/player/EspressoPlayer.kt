/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.navigation.NavController
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.AutoLoadMoreKey
import com.ozyern.exhale.constants.EightDEnabledKey
import com.ozyern.exhale.constants.LyricsAnimationStyle
import com.ozyern.exhale.constants.PureBlackKey
import com.ozyern.exhale.constants.ShowLyricPreviewKey
import com.ozyern.exhale.constants.UnderArtGlow
import com.ozyern.exhale.constants.UnderArtGlowKey
import com.ozyern.exhale.core.AudioDeviceMenu
import com.ozyern.exhale.db.entities.FormatEntity
import com.ozyern.exhale.extensions.togglePlayPause
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.ui.component.BottomSheetState
import com.ozyern.exhale.ui.component.LocalBottomSheetPageState
import com.ozyern.exhale.ui.component.LocalMenuState
import com.ozyern.exhale.ui.component.rememberLyricsStyle
import com.ozyern.exhale.ui.lyricsflow.CurrentLyricStrip
import com.ozyern.exhale.ui.lyricsflow.LinerPaper
import com.ozyern.exhale.ui.lyricsflow.LocalLinerHeading
import com.ozyern.exhale.ui.menu.PlayerMenu
import com.ozyern.exhale.ui.player.controls.BarGradient
import com.ozyern.exhale.ui.player.controls.FavouriteGlyph
import com.ozyern.exhale.ui.player.controls.MarqueeText
import com.ozyern.exhale.ui.player.controls.MoreGlyph
import com.ozyern.exhale.ui.player.controls.PlayerActionRow
import com.ozyern.exhale.ui.player.controls.TransportRow
import com.ozyern.exhale.ui.utils.LocalWindowPosture
import com.ozyern.exhale.ui.utils.ShowMediaInfo
import com.ozyern.exhale.ui.utils.resize
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference
import kotlinx.coroutines.delay

private enum class EspressoPanel { Cover, Lyrics, Queue }

/**
 * Espresso, the vinyl player: the song as a record on a turntable, with its title, seek bar and controls
 * under it, or beside it where the window is wider than it is tall. Lyrics and the queue open where
 * the record was.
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
    currentFormat: FormatEntity?,
    positionProvider: () -> Long,
    durationProvider: () -> Long,
    sliderPositionProvider: () -> Long?,
    onSliderValueChange: (Long) -> Unit,
    onSliderValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    val bottomSheetPageState = LocalBottomSheetPageState.current
    val currentSong by playerConnection.currentSong.collectAsStateWithLifecycle(initialValue = null)
    val liked = currentSong?.song?.liked == true
    val snapshot by playerConnection.playbackSnapshot.collectAsStateWithLifecycle()
    val pureBlack by rememberPreference(PureBlackKey, false)
    var keepPlaying by rememberPreference(AutoLoadMoreKey, true)
    var eightD by rememberPreference(EightDEnabledKey, false)
    val glowLevel by rememberEnumPreference(UnderArtGlowKey, UnderArtGlow.SOFT)
    var panel by remember { mutableStateOf(EspressoPanel.Cover) }
    var showOutput by remember { mutableStateOf(false) }
    val finish = rememberVinylFinish()
    val palette = rememberArtworkPalette(mediaMetadata.thumbnailUrl)
    val glow = animateColorAsState(palette.accent, tween(900), label = "vinylGlow")
    val shown = !playerSheetState.isCollapsed
    val showLyricPreview by rememberPreference(ShowLyricPreviewKey, true)
    val lyricsStyle by rememberLyricsStyle()
    // The sleeve notes bring their own paper, ink and heading.
    val linerNotes = panel == EspressoPanel.Lyrics && lyricsStyle == LyricsAnimationStyle.VINTAGE_VINYL
    val paper = animateFloatAsState(if (linerNotes) 1f else 0f, tween(420), label = "linerPaper")
    val paperShown by remember { derivedStateOf { paper.value > 0f } }
    val spinning = isPlaying || (playbackState == Player.STATE_BUFFERING && playerConnection.player.playWhenReady)

    BackHandler(enabled = shown && panel != EspressoPanel.Cover) { panel = EspressoPanel.Cover }

    // The playhead, a few times a second: the bar and the arm read it as they draw.
    val head = remember { mutableFloatStateOf(0f) }
    val position by rememberUpdatedState(positionProvider)
    val duration by rememberUpdatedState(durationProvider)
    val scrub by rememberUpdatedState(sliderPositionProvider)
    LaunchedEffect(isPlaying, shown, mediaMetadata.id) {
        do {
            val length = duration()
            head.floatValue = if (length > 0) (position().toFloat() / length).coerceIn(0f, 1f) else 0f
            delay(100)
        } while (shown)
    }
    val fraction: () -> Float = {
        val length = duration()
        val held = scrub()
        if (held != null && length > 0) (held.toFloat() / length).coerceIn(0f, 1f) else head.floatValue
    }

    val openMenu: () -> Unit = {
        menuState.show(large = true) {
            PlayerMenu(
                mediaMetadata = mediaMetadata,
                navController = navController,
                playerBottomSheetState = playerSheetState,
                onShowDetailsDialog = { bottomSheetPageState.show { ShowMediaInfo(mediaMetadata.id) } },
                onDismiss = menuState::dismiss,
            )
        }
    }

    val stage: @Composable (Modifier) -> Unit = { stageModifier ->
        AnimatedContent(
            targetState = panel,
            transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) },
            label = "vinylPanel",
            modifier = stageModifier,
        ) { page ->
            when (page) {
                EspressoPanel.Cover -> VinylStage(
                    artwork = mediaMetadata.thumbnailUrl?.resize(720, 720),
                    trackKey = mediaMetadata.id,
                    progress = fraction,
                    playing = spinning,
                    visible = shown,
                    finish = finish,
                    pressing = pressingFor(mediaMetadata),
                    glow = { glow.value.copy(alpha = vinylGlow(glowLevel)) },
                    onSwipe = { forward ->
                        if (if (forward) canSkipNext else canSkipPrevious) playerConnection.requestSkip(forward)
                    },
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                )
                EspressoPanel.Lyrics -> CompositionLocalProvider(LocalLinerHeading provides true) {
                    com.ozyern.exhale.ui.component.Lyrics(
                        sliderPositionProvider = sliderPositionProvider,
                        showLyrics = true,
                        textSizeOverride = 24f,
                        flowGutter = if (lyricsStyle == LyricsAnimationStyle.VINTAGE_VINYL) 12.dp else 0.dp,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    )
                }
                EspressoPanel.Queue -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    val queueSheet = com.ozyern.exhale.ui.component.rememberBottomSheetState(
                        dismissedBound = 0.dp,
                        expandedBound = maxHeight,
                        initialAnchor = com.ozyern.exhale.ui.component.expandedAnchor,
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
                        sheetDraggable = false,
                        handleBack = false,
                        applyTopSystemInset = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    val controls: @Composable (Modifier, Boolean) -> Unit = { controlsModifier, compact ->
        Column(
            if (linerNotes) controlsModifier.padding(horizontal = 14.dp).espressoPane(RoundedCornerShape(26.dp)).padding(horizontal = 16.dp).padding(top = 10.dp)
            else controlsModifier.padding(horizontal = 30.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (linerNotes) {
                    Box(Modifier.weight(1f)) { LyricsSourceChip(mediaMetadata) }
                } else Column(Modifier.weight(1f)) {
                    val openArtist = rememberArtistOpener(navController, playerSheetState::collapseSoft)
                    MarqueeText(
                        text = mediaMetadata.title,
                        style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        enabled = shown,
                    )
                    MarqueeText(
                        text = mediaMetadata.artists.joinToString { it.name },
                        style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Medium),
                        color = Color.White.copy(alpha = 0.62f),
                        enabled = shown,
                        modifier = Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            enabled = mediaMetadata.artists.any { !it.id.isNullOrBlank() },
                        ) { openArtist(mediaMetadata.artists) },
                    )
                }
                FavouriteGlyph(
                    liked = liked,
                    songId = mediaMetadata.id,
                    contentDescription = stringResource(if (liked) R.string.liked else R.string.action_like),
                    onClick = playerConnection::toggleLike,
                )
                MoreGlyph(open = false, contentDescription = stringResource(R.string.more_options), onClick = openMenu)
            }
            if (showLyricPreview && panel != EspressoPanel.Lyrics) {
                Box(Modifier.fillMaxWidth().height(34.dp), contentAlignment = Alignment.CenterStart) {
                    CurrentLyricStrip(
                        sliderPositionProvider = sliderPositionProvider,
                        onClick = { panel = EspressoPanel.Lyrics },
                        active = shown,
                    )
                }
            } else {
                Spacer(Modifier.height(if (compact) 6.dp else 12.dp))
            }
            NowPlayingSeekBar(
                playerConnection = playerConnection,
                fraction = fraction,
                durationMs = durationProvider(),
                showTotalDuration = false,
                accent = BarGradient(finish.light, finish.accent),
                onScrub = { onSliderValueChange((it * duration()).toLong()) },
                onScrubFinished = onSliderValueChangeFinished,
                onOpenQualitySettings = {
                    playerSheetState.collapseSoft()
                    navController.navigate("settings/player")
                },
            )
            Spacer(Modifier.height(if (compact) 2.dp else 10.dp))
            TransportRow(
                isPlaying = isPlaying,
                isLoading = false,
                previousEnabled = canSkipPrevious,
                nextEnabled = canSkipNext,
                onPrevious = { playerConnection.requestSkip(forward = false) },
                onPlayPause = { playerConnection.player.togglePlayPause() },
                onNext = { playerConnection.requestSkip(forward = true) },
                compact = compact,
                animationsActive = shown,
            )
            Box(Modifier.fillMaxWidth().padding(top = if (compact) 4.dp else 14.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
                if (showOutput) ExhaleSoundOutputPopup(
                    onDismiss = { showOutput = false },
                    title = mediaMetadata.title,
                    artist = mediaMetadata.artists.joinToString { it.name },
                    artworkUrl = mediaMetadata.thumbnailUrl,
                    onMore = { menuState.show { AudioDeviceMenu(onDismiss = menuState::dismiss) } },
                )
                PlayerActionRow(
                    lyricsOpen = panel == EspressoPanel.Lyrics,
                    queueOpen = panel == EspressoPanel.Queue,
                    shuffleEnabled = snapshot.shuffleEnabled,
                    repeatMode = when (snapshot.repeatMode) {
                        com.ozyern.exhale.playback.PlaybackRepeatMode.ONE -> Player.REPEAT_MODE_ONE
                        com.ozyern.exhale.playback.PlaybackRepeatMode.ALL -> Player.REPEAT_MODE_ALL
                        else -> Player.REPEAT_MODE_OFF
                    },
                    autoplayEnabled = keepPlaying,
                    onToggleLyrics = { panel = if (panel == EspressoPanel.Lyrics) EspressoPanel.Cover else EspressoPanel.Lyrics },
                    onToggleQueue = { panel = if (panel == EspressoPanel.Queue) EspressoPanel.Cover else EspressoPanel.Queue },
                    onToggleShuffle = { playerConnection.setShuffleEnabled(!snapshot.shuffleEnabled) },
                    onCycleRepeat = { playerConnection.cycleRepeatMode() },
                    onToggleAutoplay = { keepPlaying = !keepPlaying },
                    onOpenOutput = { showOutput = true },
                    onListenTogether = {},
                    onOpenListenTogetherMembers = {},
                    eightDEnabled = eightD,
                    onToggleEightD = { eightD = !eightD },
                )
            }
        }
    }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        if (!pureBlack) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                LiveArtworkBackdrop(mediaMetadata.thumbnailUrl, palette, heroHeight = maxHeight * 0.55f)
            }
            Spacer(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.30f),
                        0.5f to Color.Black.copy(alpha = 0.46f),
                        1f to Color.Black.copy(alpha = 0.72f),
                    ),
                ),
            )
        }
        if (paperShown) {
            LinerPaper(glow.value, pureBlack, Modifier.graphicsLayer { alpha = paper.value })
        }
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
            val posture = LocalWindowPosture.current
            val beside = !posture.tabletop && (posture.book || maxWidth > maxHeight * 1.05f)
            Column(
                Modifier.fillMaxSize().graphicsLayer {
                    val arrived = ((playerSheetState.progress - 0.3f) / 0.6f).coerceIn(0f, 1f)
                    alpha = arrived
                    translationY = 22.dp.toPx() * (1f - arrived) * (1f - arrived)
                },
            ) {
                Box(Modifier.fillMaxWidth().height(28.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(48.dp, 5.dp)
                            .graphicsLayer {
                                val pulled = ((1f - playerSheetState.progress) / 0.22f).coerceIn(0f, 1f)
                                scaleX = 1f + 0.45f * pulled
                                alpha = 0.5f + 0.5f * pulled
                            }
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.7f))
                            .clickable { playerSheetState.collapseSoft() },
                    )
                }
                if (beside) {
                    Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        stage(Modifier.weight(1f).fillMaxHeight())
                        controls(Modifier.weight(1f).widthIn(max = 520.dp), true)
                    }
                } else {
                    stage(Modifier.weight(1f).fillMaxWidth())
                    controls(
                        if (posture.tabletop) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth().padding(top = 6.dp),
                        posture.tabletop,
                    )
                }
            }
        }
    }
}
