/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ozyern.exhale.BuildConfig
import com.ozyern.exhale.LocalDatabase
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.DefaultPlayerLook
import com.ozyern.exhale.constants.HideVolumeBarKey
import com.ozyern.exhale.constants.PlayerArtworkStyle
import com.ozyern.exhale.constants.PlayerArtworkStyleKey
import com.ozyern.exhale.constants.PlayerBackgroundStyle
import com.ozyern.exhale.constants.PlayerBackgroundStyleKey
import com.ozyern.exhale.constants.PlayerGradientAngleKey
import com.ozyern.exhale.constants.PlayerGradientStopsKey
import com.ozyern.exhale.constants.PlayerLook
import com.ozyern.exhale.constants.PlayerLookKey
import com.ozyern.exhale.constants.PlayerStaticColorKey
import com.ozyern.exhale.constants.PureBlackKey
import com.ozyern.exhale.constants.ShowPlayerThumbnailShadowKey
import com.ozyern.exhale.constants.ShowUpNextKey
import com.ozyern.exhale.constants.SliderStyle
import com.ozyern.exhale.constants.SliderStyleKey
import com.ozyern.exhale.constants.UnderArtGlow
import com.ozyern.exhale.constants.UnderArtGlowKey
import com.ozyern.exhale.constants.UseStudioPlayerKey
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.player.PhoneAspect
import com.ozyern.exhale.ui.player.PlayerDesign
import com.ozyern.exhale.ui.player.PlayerLookSpec
import com.ozyern.exhale.ui.player.PlayerPhonePreview
import com.ozyern.exhale.ui.player.PlayerSeekBarSample
import com.ozyern.exhale.ui.player.PreviewTrack
import com.ozyern.exhale.ui.player.controls.rememberIsForeground
import com.ozyern.exhale.ui.player.controls.rememberPlayerHaptics
import com.ozyern.exhale.ui.player.controls.rememberPressMotion
import com.ozyern.exhale.ui.player.controls.tactileScale
import com.ozyern.exhale.ui.player.rememberPreviewPalette
import com.ozyern.exhale.ui.player.rememberPreviewPosition
import com.ozyern.exhale.ui.theme.decodeGradientStops
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs

/** The choices made on the page. They touch the player only once they are applied. */
internal data class DesignDraft(
    val background: PlayerBackgroundStyle,
    val slider: SliderStyle,
    val look: PlayerLook,
    val shadow: Boolean,
    val glow: UnderArtGlow,
    val upNext: Boolean,
    val volumeBar: Boolean,
)

/** The background [design] ends up with when [chosen] is picked: some designs paint their own. */
internal fun backgroundFor(design: PlayerDesign, chosen: PlayerBackgroundStyle): PlayerBackgroundStyle = when {
    design == PlayerDesign.STUDIO -> PlayerBackgroundStyle.STUDIO
    design == PlayerDesign.STUDIO_V2 || chosen != PlayerBackgroundStyle.STUDIO -> chosen
    else -> PlayerBackgroundStyle.GRADIENT
}

internal fun designInUse(useV2: Boolean, background: PlayerBackgroundStyle, artwork: PlayerArtworkStyle): PlayerDesign = when {
    useV2 -> PlayerDesign.STUDIO_V2
    background == PlayerBackgroundStyle.STUDIO -> PlayerDesign.STUDIO
    artwork == PlayerArtworkStyle.VINYL -> PlayerDesign.VINYL
    artwork == PlayerArtworkStyle.CLOVER -> PlayerDesign.CLOVER
    else -> PlayerDesign.CARD
}

internal enum class DesignTool(val title: String, val symbol: String) {
    Layout("Layout", "rectangle.portrait"),
    Artwork("Artwork", "photo"),
    Controls("Controls", "slider.horizontal.3"),
    Backdrop("Backdrop", "paintpalette"),
}

/** The tools that change something on [design]. */
internal fun toolsFor(design: PlayerDesign, look: PlayerLook): List<DesignTool> = buildList {
    val v2 = design == PlayerDesign.STUDIO_V2
    val classic = design == PlayerDesign.CARD || design == PlayerDesign.CLOVER
    if (v2) add(DesignTool.Layout)
    if (design != PlayerDesign.STUDIO) add(DesignTool.Artwork)
    if (design != PlayerDesign.VINYL) add(DesignTool.Controls)
    if (classic || (v2 && look == PlayerLook.SQUARED)) add(DesignTool.Backdrop)
}

internal val PlayerDesign.title
    get() = when (this) {
        PlayerDesign.CARD -> "Classic"
        PlayerDesign.VINYL -> "Espresso"
        PlayerDesign.CLOVER -> "Clover"
        PlayerDesign.STUDIO -> "Studio"
        PlayerDesign.STUDIO_V2 -> "Immersive"
    }

private val PlayerDesign.subtitle
    get() = when (this) {
        PlayerDesign.CARD -> "The cover as a card"
        PlayerDesign.VINYL -> "A record on the turntable"
        PlayerDesign.CLOVER -> "A turning four-leaf cover"
        PlayerDesign.STUDIO -> "The cover melts into the page"
        PlayerDesign.STUDIO_V2 -> "Glass controls, moving light"
    }

private val Ink = Color.White
private val DimInk = Color.White.copy(alpha = 0.58f)

/** Covers the app with the page while [open]. Mounted at the root, above the bars and the mini player. */
@Composable
internal fun PlayerDesignHost(open: Boolean, onClose: () -> Unit, onMoreOptions: () -> Unit) {
    AnimatedVisibility(
        visible = open,
        enter = fadeIn(tween(220)) + slideInVertically(spring(0.92f, 320f, IntOffsetThreshold)) { it / 7 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(240)) { it / 9 },
    ) { PlayerDesignScreen(onClose, onMoreOptions) }
}

private val IntOffsetThreshold = androidx.compose.ui.unit.IntOffset(1, 1)

/**
 * The player's looks side by side, each in a phone running the song that is playing. Swipe to
 * compare, open a tool to adjust the one in the middle, and apply it.
 */
@Composable
internal fun PlayerDesignScreen(onClose: () -> Unit, onMoreOptions: () -> Unit) {
    var artworkStyle by rememberEnumPreference(PlayerArtworkStyleKey, PlayerArtworkStyle.CARD)
    var background by rememberEnumPreference(PlayerBackgroundStyleKey, PlayerBackgroundStyle.GRADIENT)
    var slider by rememberEnumPreference(SliderStyleKey, SliderStyle.DEFAULT)
    var useV2 by rememberPreference(UseStudioPlayerKey, true)
    var look by rememberEnumPreference(PlayerLookKey, DefaultPlayerLook)
    var shadow by rememberPreference(ShowPlayerThumbnailShadowKey, false)
    var upNext by rememberPreference(ShowUpNextKey, false)
    var hideVolume by rememberPreference(HideVolumeBarKey, false)
    var glow by rememberEnumPreference(UnderArtGlowKey, UnderArtGlow.SOFT)
    val (staticColor) = rememberPreference(PlayerStaticColorKey, 0xFF1A1A1A.toInt())
    val (stopsRaw) = rememberPreference(PlayerGradientStopsKey, "")
    val (gradientAngle) = rememberPreference(PlayerGradientAngleKey, 90f)
    val (pureBlack) = rememberPreference(PureBlackKey, false)

    val saved = DesignDraft(background, slider, look, shadow, glow, upNext, !hideVolume)
    val inUse = designInUse(useV2, background, artworkStyle)
    // Null until something is touched, so the page follows the saved look and never holds a stale one.
    var edited by remember { mutableStateOf<DesignDraft?>(null) }
    val draft = edited ?: saved
    val stops = remember(stopsRaw) { runCatching { decodeGradientStops(stopsRaw) }.getOrDefault(emptyList()) }

    val designs = PlayerDesign.entries
    val pager = rememberPagerState(initialPage = inUse.ordinal.coerceIn(0, designs.lastIndex)) { designs.size }
    val shown = designs[pager.currentPage.coerceIn(0, designs.lastIndex)]
    val active = shown == inUse && draft == saved
    val haptics = rememberPlayerHaptics()
    val scope = rememberCoroutineScope()
    var tool by remember { mutableStateOf<DesignTool?>(null) }
    val tools = toolsFor(shown, draft.look)
    if (tool != null && tool !in tools) tool = null

    var showNotes by remember { mutableStateOf(false) }

    fun specFor(design: PlayerDesign) = PlayerLookSpec(
        design = design,
        background = backgroundFor(design, draft.background),
        sliderStyle = draft.slider,
        look = draft.look,
        staticColor = Color(staticColor),
        gradientStops = stops,
        gradientAngle = gradientAngle,
        thumbnailShadow = draft.shadow,
        showUpNext = draft.upNext,
        showVolumeBar = draft.volumeBar,
        glow = draft.glow,
        pureBlack = pureBlack,
        lyricsOpen = showNotes,
    )

    fun apply() {
        useV2 = shown == PlayerDesign.STUDIO_V2
        artworkStyle = when (shown) {
            PlayerDesign.VINYL -> PlayerArtworkStyle.VINYL
            PlayerDesign.CLOVER -> PlayerArtworkStyle.CLOVER
            PlayerDesign.CARD -> PlayerArtworkStyle.CARD
            else -> artworkStyle
        }
        background = backgroundFor(shown, draft.background)
        slider = draft.slider
        look = draft.look
        shadow = draft.shadow
        glow = draft.glow
        upNext = draft.upNext
        hideVolume = !draft.volumeBar
        // The draft stays until the saved look catches up with it, so nothing flickers back.
        edited = draft
        haptics.primary()
    }

    BackHandler { if (tool != null) tool = null else onClose() }
    LightSystemBars()
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.distinctUntilChanged().drop(1).collect { haptics.light() }
    }

    val playerConnection = LocalPlayerConnection.current
    val playing = rememberPlayingTrack()
    val track = playing ?: SampleTrack
    val songPlaying by remember(playerConnection) { playerConnection?.isPlaying ?: MutableStateFlow(false) }.collectAsStateWithLifecycle()
    val foreground = rememberIsForeground()
    val position = rememberPreviewPosition(
        { if (playing?.live == true) playerConnection?.player?.currentPosition?.coerceAtLeast(0L) ?: 0L else track.durationMs * 2 / 5 },
        songPlaying && foreground,
    )
    val nextTitle = remember(playerConnection, track.id) {
        runCatching {
            playerConnection?.player?.let { p ->
                p.nextMediaItemIndex.takeIf { it in 0 until p.mediaItemCount }?.let { p.getMediaItemAt(it).mediaMetadata.title?.toString() }
            }
        }.getOrNull() ?: "Afterglow"
    }

    val tint = IosTheme.tint
    val ground = Modifier.drawBehind {
        drawRect(Color.Black)
        if (!pureBlack) {
            drawRect(
                Brush.radialGradient(
                    listOf(lerp(Color.Black, tint, 0.26f), lerp(Color.Black, tint, 0.08f), Color(0xFF060607)),
                    center = Offset(size.width / 2f, size.height * 0.30f),
                    radius = size.maxDimension * 0.72f,
                ),
            )
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .then(ground)
            // Nothing behind the page takes a touch that misses its controls.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
    ) {
        val beside = maxWidth > maxHeight * 1.05f
        val stage: @Composable (Modifier) -> Unit = { m ->
            PhoneRow(
                pager = pager,
                designs = designs,
                shrunk = tool != null && !beside,
                rim = tint,
                modifier = m,
                onTap = { page -> scope.launch { pager.animateScrollToPage(page) } },
            ) { design, centred, width ->
                PlayerPhonePreview(
                    spec = specFor(design),
                    track = track,
                    positionMs = position,
                    isPlaying = centred && foreground,
                    upNext = nextTitle,
                    width = width,
                )
            }
        }
        val options: @Composable (DesignTool) -> Unit = { open ->
            ToolOptions(open, shown, draft, track, Color(staticColor), stops, onMoreOptions, showNotes, { showNotes = it }) { edited = it }
        }
        if (beside) {
            Row(Modifier.fillMaxSize()) {
                stage(Modifier.weight(1.1f).fillMaxHeight().padding(vertical = 10.dp))
                Column(Modifier.weight(1f).fillMaxHeight().padding(end = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    TopBar(shown, active, onClose, ::apply)
                    Dots(pager, designs.size)
                    Column(
                        Modifier.weight(1f).widthIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.Center,
                    ) { (tool ?: tools.firstOrNull())?.let { Tray(it, options) } }
                    Tools(tools, tool ?: tools.firstOrNull()) { tool = it }
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                TopBar(shown, active, onClose, ::apply)
                stage(Modifier.weight(1f).fillMaxWidth())
                Dots(pager, designs.size)
                AnimatedVisibility(
                    visible = tool != null,
                    enter = expandVertically(TraySpring, expandFrom = Alignment.Top) + fadeIn(tween(200, 60)),
                    exit = shrinkVertically(TraySpring, shrinkTowards = Alignment.Top) + fadeOut(tween(110)),
                ) {
                    // The last tool stays drawn while the tray closes.
                    var last by remember { mutableStateOf(tool ?: DesignTool.Artwork) }
                    tool?.let { last = it }
                    Box(Modifier.widthIn(max = 520.dp).padding(horizontal = 16.dp, vertical = 8.dp)) { Tray(last, options) }
                }
                Tools(tools, tool) { tool = if (tool == it) null else it }
            }
        }
    }
}

private val TraySpring = spring(0.84f, 380f, IntSize.VisibilityThreshold)

/** White system icons over the dark stage, whatever the app's theme; put back on the way out. */
@Composable
private fun LightSystemBars() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val status = bars?.isAppearanceLightStatusBars ?: false
        val nav = bars?.isAppearanceLightNavigationBars ?: false
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            bars?.isAppearanceLightStatusBars = status
            bars?.isAppearanceLightNavigationBars = nav
        }
    }
}

/** Shown when nothing has ever been played: a song of the page's own. */
internal val SampleTrack = PreviewTrack(
    id = "sample",
    title = "First Light",
    artist = "Exhale Sessions",
    artworkUrl = "android.resource://${BuildConfig.APPLICATION_ID}/${R.drawable.preview_cover}",
    durationMs = 214_000L,
    live = false,
)

/** The song playing now, else the last one played, else null. */
@Composable
private fun rememberPlayingTrack(): PreviewTrack? {
    val playerConnection = LocalPlayerConnection.current
    val playing by remember(playerConnection) { playerConnection?.mediaMetadata ?: MutableStateFlow(null) }.collectAsStateWithLifecycle()
    val database = LocalDatabase.current
    val recent by remember(database) {
        database.get().recentEvents(1).map { it.firstOrNull()?.song }.catch { emit(null) }
    }.collectAsState(initial = null)
    playing?.let { m ->
        return remember(m) {
            PreviewTrack(m.id, m.title, m.artists.joinToString { it.name }, m.thumbnailUrl ?: SampleTrack.artworkUrl, m.duration.coerceAtLeast(0) * 1000L)
        }
    }
    return recent?.let { s ->
        remember(s) {
            PreviewTrack(s.id, s.song.title, s.artists.joinToString { it.name }, s.song.thumbnailUrl ?: SampleTrack.artworkUrl, s.song.duration.coerceAtLeast(0) * 1000L, live = false)
        }
    }
}

/**
 * The phones. Their size, shade and lift follow the swipe while drawing, so a swipe composes
 * nothing; only the phone that settles in the middle runs.
 */
@Composable
private fun PhoneRow(
    pager: PagerState,
    designs: List<PlayerDesign>,
    shrunk: Boolean,
    rim: Color,
    modifier: Modifier,
    onTap: (Int) -> Unit,
    phone: @Composable (design: PlayerDesign, centred: Boolean, width: Dp) -> Unit,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Sized for the open stage once: opening the tray scales the drawing instead of laying the phones out again.
        var open by remember(maxWidth) { mutableStateOf(maxHeight) }
        if (!shrunk && maxHeight > open) open = maxHeight
        val width = min(maxWidth * 0.74f, (open - 28.dp) / PhoneAspect).coerceIn(60.dp, 420.dp)
        val height = width * PhoneAspect
        // The tray springs open, and the phone shrinks by exactly the room it takes.
        val scale = ((maxHeight - 16.dp) / height).coerceIn(0.2f, 1f)
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = ((maxWidth - width) / 2).coerceAtLeast(0.dp)),
            pageSpacing = 4.dp,
            beyondViewportPageCount = 1,
            key = { designs[it].name },
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale },
        ) { page ->
            val far = { abs(pager.getOffsetDistanceInPages(page)).coerceIn(0f, 1f) }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .unboundedHeight()
                        .graphicsLayer {
                            val d = far()
                            val s = 1f - 0.14f * d
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(if (pager.getOffsetDistanceInPages(page) > 0f) 0.85f else 0.15f, 0.5f)
                        }
                        .drawWithContent {
                            drawContent()
                            val d = far()
                            val corner = CornerRadius(size.width * 0.13f)
                            if (d > 0f) drawRoundRect(Color.Black.copy(alpha = 0.62f * d), cornerRadius = corner)
                            if (d < 1f) {
                                val line = 1.dp.toPx()
                                drawRoundRect(
                                    Brush.linearGradient(
                                        listOf(Color.White.copy(alpha = 0.72f), rim.copy(alpha = 0.45f), Color.White.copy(alpha = 0.10f)),
                                        end = Offset(size.width, size.height),
                                    ),
                                    topLeft = Offset(line / 2f, line / 2f),
                                    size = androidx.compose.ui.geometry.Size(size.width - line, size.height - line),
                                    cornerRadius = corner,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(line),
                                    alpha = 1f - d,
                                )
                            }
                        }
                        .clickable(interactionSource = null, indication = null) { if (page != pager.currentPage) onTap(page) }
                        .semantics { contentDescription = designs[page].title },
                ) { phone(designs[page], page == pager.settledPage, width) }
            }
        }
    }
}

/** Lets a phone keep its height while the tray has taken some of the stage; the stage scales instead. */
private fun Modifier.unboundedHeight() = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

@Composable
private fun TopBar(design: PlayerDesign, active: Boolean, onClose: () -> Unit, onApply: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp)) {
        GlassButton(Modifier.align(Alignment.CenterStart).size(44.dp), CircleShape, "Close", onClose) {
            SymbolIcon(symbol = sf("xmark"), contentDescription = null, size = 16.dp, tint = Ink)
        }
        AnimatedContent(
            targetState = design,
            transitionSpec = {
                (fadeIn(tween(200)) + scaleIn(tween(220), 0.94f)) togetherWith fadeOut(tween(110))
            },
            label = "designTitle",
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 98.dp),
        ) { d ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(d.title, style = IosTheme.typography.headline, color = Ink, maxLines = 1)
                Text(
                    d.subtitle,
                    style = IosTheme.typography.caption.copy(lineBreak = LineBreak.Heading),
                    color = DimInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
        val tint = IosTheme.tint
        val fill by animateColorAsState(if (active) Color.White.copy(alpha = 0.10f) else tint, tween(220), label = "applyFill")
        val ink = if (active) DimInk else if (tint.brightness() > 0.62f) Color.Black else Color.White
        val source = remember { MutableInteractionSource() }
        val press = rememberPressMotion(source)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .tactileScale(press, 0.92f)
                .height(36.dp)
                .widthIn(min = 76.dp)
                .clip(CircleShape)
                .background(fill)
                .glassRim(CircleShape)
                .clickable(source, null, enabled = !active, role = Role.Button, onClick = onApply)
                .padding(horizontal = 14.dp),
        ) {
            if (active) SymbolIcon(symbol = sf("checkmark"), contentDescription = null, size = 12.dp, tint = ink)
            Text(if (active) "Active" else "Apply", style = IosTheme.typography.subheadline, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
        }
    }
}

private fun Color.brightness() = 0.299f * red + 0.587f * green + 0.114f * blue

private fun Modifier.glassRim(shape: Shape) = border(
    1.dp,
    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f))),
    shape,
)

@Composable
private fun GlassButton(modifier: Modifier, shape: Shape, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    Box(
        modifier
            .tactileScale(press, 0.88f)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.10f))
            .glassRim(shape)
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** One dot a design; the lit one stretches along with the swipe. */
@Composable
private fun Dots(pager: PagerState, count: Int) {
    Spacer(
        Modifier
            .padding(vertical = 10.dp)
            .size(width = (count * 14 + 10).dp, height = 6.dp)
            .drawBehind {
                val dot = 6.dp.toPx()
                val step = 14.dp.toPx()
                val at = pager.currentPage + pager.currentPageOffsetFraction
                var x = 0f
                repeat(count) { i ->
                    val near = (1f - abs(at - i)).coerceIn(0f, 1f)
                    val wide = dot + 12.dp.toPx() * near
                    drawRoundRect(Color.White.copy(alpha = 0.26f + 0.70f * near), Offset(x, 0f), androidx.compose.ui.geometry.Size(wide, dot), CornerRadius(dot / 2f))
                    x += step + (wide - dot)
                }
            },
    )
}

@Composable
private fun Tools(tools: List<DesignTool>, open: DesignTool?, onPick: (DesignTool) -> Unit) {
    val haptics = rememberPlayerHaptics()
    Row(
        Modifier
            .padding(bottom = 12.dp, top = 2.dp)
            .heightIn(min = 52.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .glassRim(CircleShape)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (tools.isEmpty()) {
            Text("This design dresses itself", style = IosTheme.typography.footnote, color = DimInk, modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp))
        }
        tools.forEach { tool ->
            val lit by animateFloatAsState(if (tool == open) 1f else 0f, spring(0.8f, 420f), label = "toolLit")
            val source = remember { MutableInteractionSource() }
            val press = rememberPressMotion(source)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .tactileScale(press, 0.94f)
                    .clip(CircleShape)
                    .drawBehind { drawRect(Color.White.copy(alpha = 0.16f * lit)) }
                    .clickable(source, null, role = Role.Tab) { haptics.light(); onPick(tool) }
                    .semantics { selected = tool == open }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                SymbolIcon(symbol = sf(tool.symbol), contentDescription = null, size = 15.dp, tint = lerp(DimInk, Ink, lit))
                Text(tool.title, style = IosTheme.typography.footnote, fontWeight = FontWeight.SemiBold, color = lerp(DimInk, Ink, lit), maxLines = 1)
            }
        }
    }
}

@Composable
private fun Tray(tool: DesignTool, options: @Composable (DesignTool) -> Unit) {
    val shape = ContinuousRoundedRectangle(26.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xF0161618))
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.02f))))
            .glassRim(shape),
    ) {
        AnimatedContent(tool, transitionSpec = { fadeIn(tween(180, 50)) togetherWith fadeOut(tween(90)) }, label = "tray") { options(it) }
    }
}

@Composable
private fun ToolOptions(
    tool: DesignTool,
    design: PlayerDesign,
    draft: DesignDraft,
    track: PreviewTrack,
    solid: Color,
    stops: List<Color>,
    onMoreOptions: () -> Unit,
    showNotes: Boolean,
    onShowNotes: (Boolean) -> Unit,
    onEdit: (DesignDraft) -> Unit,
) {
    val hero = design == PlayerDesign.STUDIO || (design == PlayerDesign.STUDIO_V2 && draft.look == PlayerLook.HERO)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        when (tool) {
            DesignTool.Layout -> OptionRow("Artwork") {
                PlayerLook.entries.forEach { option ->
                    Chip(if (option == PlayerLook.HERO) "Full bleed" else "Square", draft.look == option) { onEdit(draft.copy(look = option)) }
                }
            }
            DesignTool.Artwork -> {
                if (!hero && design != PlayerDesign.VINYL) OptionRow("Shadow") {
                    OnOff(draft.shadow) { onEdit(draft.copy(shadow = it)) }
                }
                if (design == PlayerDesign.VINYL) OptionRow("Preview") {
                    Chip("Turntable", !showNotes) { onShowNotes(false) }
                    Chip("Lyrics", showNotes) { onShowNotes(true) }
                }
                if (design == PlayerDesign.STUDIO_V2 || design == PlayerDesign.VINYL) OptionRow("Glow") {
                    UnderArtGlow.entries.forEach { level ->
                        Chip(level.name.lowercase().replaceFirstChar { it.uppercase() }, draft.glow == level) { onEdit(draft.copy(glow = level)) }
                    }
                }
            }
            DesignTool.Controls -> {
                if (design == PlayerDesign.CARD || design == PlayerDesign.CLOVER) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                        items(SliderStyle.entries) { style ->
                            Swatch(sliderLabel(style), draft.slider == style, { onEdit(draft.copy(slider = style)) }) {
                                PlayerSeekBarSample(style, isPlaying = false, modifier = Modifier.size(118.dp, 50.dp).background(Color(0xFF232326)))
                            }
                        }
                    }
                }
                OptionRow("Volume bar") { OnOff(draft.volumeBar) { onEdit(draft.copy(volumeBar = it)) } }
                OptionRow("Next song") { OnOff(draft.upNext) { onEdit(draft.copy(upNext = it)) } }
                MoreRow("More player options", onMoreOptions)
            }
            DesignTool.Backdrop -> {
                val colors = rememberPreviewPalette(track.artworkUrl)
                val current = backgroundFor(design, draft.background)
                val styles = PlayerBackgroundStyle.entries
                    .filter { (it != PlayerBackgroundStyle.BLUR && it != PlayerBackgroundStyle.GLASS) || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
                    .filter { it != PlayerBackgroundStyle.STUDIO || design == PlayerDesign.STUDIO_V2 }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                    items(styles) { style ->
                        Swatch(backgroundLabel(style), current == style, { onEdit(draft.copy(background = style)) }) {
                            Box(Modifier.size(58.dp, 74.dp).background(swatchBrush(style, colors, solid, stops)))
                        }
                    }
                }
                if (current == PlayerBackgroundStyle.STATIC || current == PlayerBackgroundStyle.CUSTOM_GRADIENT) {
                    MoreRow(if (current == PlayerBackgroundStyle.STATIC) "Edit colour" else "Edit gradient", onMoreOptions)
                }
            }
        }
    }
}

@Composable
private fun OptionRow(title: String, content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(start = 18.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = IosTheme.typography.subheadline, color = Ink, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
private fun OnOff(on: Boolean, onChange: (Boolean) -> Unit) {
    Chip("Off", !on) { onChange(false) }
    Chip("On", on) { onChange(true) }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val lit by animateFloatAsState(if (selected) 1f else 0f, spring(0.82f, 480f), label = "chip")
    val haptics = rememberPlayerHaptics()
    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    Text(
        label,
        style = IosTheme.typography.footnote,
        fontWeight = FontWeight.SemiBold,
        color = lerp(DimInk, Color.Black, lit.coerceIn(0f, 1f)),
        maxLines = 1,
        modifier = Modifier
            .tactileScale(press, 0.93f)
            .clip(CircleShape)
            .drawBehind { drawRect(Color.White.copy(alpha = 0.08f + 0.86f * lit.coerceIn(0f, 1f))) }
            .clickable(source, null, role = Role.RadioButton) { if (!selected) haptics.light(); onClick() }
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

@Composable
private fun Swatch(label: String, selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val ring by animateColorAsState(if (selected) Color.White else Color.White.copy(alpha = 0.10f), tween(180), label = "swatch")
    val haptics = rememberPlayerHaptics()
    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    val shape = ContinuousRoundedRectangle(14.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .tactileScale(press, 0.95f)
            .clickable(source, null, role = Role.RadioButton) { if (!selected) haptics.light(); onClick() }
            .semantics { this.selected = selected },
    ) {
        Box(Modifier.clip(shape).border(if (selected) 2.dp else 1.dp, ring, shape)) { content() }
        Text(label, style = IosTheme.typography.caption, color = if (selected) Ink else DimInk, maxLines = 1)
    }
}

@Composable
private fun MoreRow(title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = IosTheme.typography.subheadline, color = DimInk, modifier = Modifier.weight(1f))
        SymbolIcon(symbol = sf("chevron.right"), contentDescription = null, size = 12.dp, tint = DimInk)
    }
}

/** A backdrop as a still swatch in the cover's own colours. */
private fun swatchBrush(style: PlayerBackgroundStyle, cover: List<Color>, solid: Color, stops: List<Color>): Brush {
    val a = cover.getOrElse(0) { Color(0xFF6C3A5E) }
    val b = cover.getOrElse(1) { lerp(a, Color.Black, 0.4f) }
    val c = cover.getOrElse(2) { lerp(a, Color.White, 0.25f) }
    return when (style) {
        PlayerBackgroundStyle.DEFAULT -> Brush.verticalGradient(listOf(Color(0xFF2A2A2E), Color(0xFF161618)))
        PlayerBackgroundStyle.GRADIENT -> Brush.verticalGradient(listOf(a, b, Color.Black))
        PlayerBackgroundStyle.BLUR -> Brush.linearGradient(listOf(lerp(a, c, 0.4f), lerp(a, b, 0.5f)))
        PlayerBackgroundStyle.GLOW_ANIMATED -> Brush.radialGradient(listOf(c, a, Color(0xFF050505)))
        PlayerBackgroundStyle.STUDIO -> Brush.verticalGradient(0f to c, 0.55f to a, 1f to lerp(b, Color.Black, 0.5f))
        PlayerBackgroundStyle.LIVE_MESH -> Brush.sweepGradient(listOf(a, c, b, a))
        PlayerBackgroundStyle.FLUID_MESH -> Brush.linearGradient(listOf(c, b, a, c))
        PlayerBackgroundStyle.STATIC -> Brush.linearGradient(listOf(solid, solid))
        PlayerBackgroundStyle.CUSTOM_GRADIENT -> Brush.verticalGradient(if (stops.size > 1) stops else listOf(Color(0xFF3A1C71), Color(0xFFD76D77)))
        PlayerBackgroundStyle.GLASS -> Brush.linearGradient(listOf(lerp(a, Color.White, 0.35f), lerp(b, Color.White, 0.12f)))
    }
}

private fun backgroundLabel(style: PlayerBackgroundStyle) = when (style) {
    PlayerBackgroundStyle.DEFAULT -> "Theme"
    PlayerBackgroundStyle.GRADIENT -> "Gradient"
    PlayerBackgroundStyle.BLUR -> "Blur"
    PlayerBackgroundStyle.GLOW_ANIMATED -> "Glow"
    PlayerBackgroundStyle.STUDIO -> "Melt"
    PlayerBackgroundStyle.LIVE_MESH -> "Live"
    PlayerBackgroundStyle.FLUID_MESH -> "Mesh"
    PlayerBackgroundStyle.STATIC -> "Solid"
    PlayerBackgroundStyle.CUSTOM_GRADIENT -> "Custom"
    PlayerBackgroundStyle.GLASS -> "Glass"
}

private fun sliderLabel(style: SliderStyle) = when (style) {
    SliderStyle.DEFAULT -> "Default"
    SliderStyle.WAVY -> "Wavy"
    SliderStyle.SLIM -> "Slim"
    SliderStyle.WAVEFORM -> "Waveform"
}
