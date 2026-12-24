/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.ozyern.exhale.desktop.ui.Command
import com.ozyern.exhale.desktop.ui.KeyMap
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.lyrics.Lyrics
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.LoadingRing
import com.ozyern.exhale.desktop.ui.LocalNavigator
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.PlayPauseIcon
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.glass.pageGlass
import com.ozyern.exhale.desktop.ui.pressScale
import com.ozyern.exhale.desktop.ui.pressToOpen
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The player's proportions, for a window [width] by [height] whose caption buttons take the top [bar].
 * Everything is set out on a 1660 × 1080 sheet and scaled to the window by [unit].
 */
internal class StageMetrics(val width: Dp, val height: Dp, val bar: Dp) {
    val unit: Float = minOf(width.value / 1660f, height.value / 1080f).coerceIn(0.72f, 1.4f)
    val inset: Dp = u(100)
    val column: Dp = minOf(u(632), width * 0.56f - inset - u(44))
    val artist: Dp = u(472)

    fun u(sheet: Int): Dp = (sheet * unit).dp

    /** Type follows the sheet, but never down to where it can't be read. */
    fun type(sheet: Float, least: Float = 11f): TextUnit = (sheet * unit).coerceAtLeast(least).sp

    /** A height on the sheet, held to the window's foot as the controls are. */
    fun fromFoot(sheet: Int): Dp = height - u(1080 - sheet)

    /** Where the lyrics and Up Next start across the window. */
    val panelStart: Dp get() = width * 0.56f

    /** The clock over the cover, then small in the corner; clear of the caption buttons either way. */
    val clockY: Dp get() = maxOf(u(100), bar + 34.dp)
    val cornerClockY: Dp get() = maxOf(u(49), bar + 14.dp)

    /** The middle of the line being sung. */
    val sungY: Dp get() = maxOf(u(108), cornerClockY + u(58))

    /** How far the cover and the controls move aside for [panel]. */
    fun shift(panel: PlayerPanel, left: Boolean): Dp {
        val aside = when (panel) {
            PlayerPanel.None -> 0.dp
            PlayerPanel.Artist -> -(inset + artist) / 2
            else -> inset - (width - column) / 2
        }
        return if (left) -aside else aside
    }
}

/** The one movement of the stage: cover, controls, clock and panel all read it, so they travel together. */
internal class StageMotion(private val fraction: State<Float>, private val aside: State<Dp>, private val edge: State<Float>) {
    /** 0 with the cover alone, 1 with a panel open. */
    val open: Float get() = fraction.value
    val shift: Dp get() = aside.value
    /** Where across the window the panel's soft ground starts to come in. */
    val panelFrom: Float get() = edge.value
}

@Composable
internal fun rememberStageMotion(metrics: StageMetrics, panel: PlayerPanel, left: Boolean): StageMotion {
    val reduced = LocalSettings.current.reducedMotion
    val open = animateFloatAsState(if (panel == PlayerPanel.None) 0f else 1f, if (reduced) tween(160) else spring(1f, 210f, 0.001f), label = "stage_open")
    val shift = animateDpAsState(metrics.shift(panel, left), if (reduced) tween(160) else spring(1f, 210f, 0.2.dp), label = "stage_shift")
    val edge = animateFloatAsState(if (panel == PlayerPanel.Artist) 0.50f else 0.39f, spring(1f, 210f), label = "stage_edge")
    return remember(open, shift, edge) { StageMotion(open, shift, edge) }
}

/** Sets the middle of what it holds [y] down from the top of its box. */
private fun Modifier.middleAt(y: Dp): Modifier = layout { measurable, constraints ->
    val placed = measurable.measure(constraints.copy(minHeight = 0))
    val top = (y.toPx() - placed.height / 2f).roundToInt()
    layout(placed.width, top + placed.height) { placed.place(0, top) }
}

/**
 * The player as it opens: the cover is the window, and on it the time, what's playing, its controls, where
 * the sound goes and the three panels. Opening one slides the cover and the controls aside together and
 * the time up into the corner.
 */
@Composable
internal fun PlayerStage(
    state: PlayerState,
    player: DesktopPlayer,
    metrics: StageMetrics,
    motion: StageMotion,
    panel: PlayerPanel,
    lyrics: Lyrics?,
    position: State<Long>,
    lyricOffset: Long,
    nudged: Boolean,
    onNudge: (Long) -> Unit,
    onResetNudge: () -> Unit,
    lyricsLeft: Boolean,
    dismissGesture: Modifier,
    onArtworkBounds: (Rect) -> Unit,
    artworkAlpha: () -> Float,
    onToggle: (PlayerPanel) -> Unit,
    onMore: () -> Unit,
    onFullLyrics: () -> Unit,
    onImmersive: () -> Unit,
    onVideo: (() -> Unit)?,
    onClose: () -> Unit,
    outputOpen: Boolean,
    onOutput: (Boolean) -> Unit,
) {
    val song = state.current ?: return
    Box(Modifier.fillMaxSize()) {
        // The cover itself is what you pull down to put the player away.
        Box(Modifier.fillMaxSize().then(dismissGesture))

        Box(
            Modifier
                .align(Alignment.TopCenter)
                .width(metrics.column)
                .fillMaxHeight()
                .graphicsLayer { translationX = motion.shift.toPx() },
        ) {
            Controls(state, player, song, metrics, lyrics, position, dismissGesture, onArtworkBounds, artworkAlpha, onMore)
        }

        StagePanel(
            state, player, metrics, motion, panel, lyrics, position, lyricOffset, nudged, onNudge, onResetNudge, lyricsLeft,
            onCloseArtist = { onToggle(PlayerPanel.Artist) },
            modifier = Modifier.align(if (lyricsLeft) Alignment.TopStart else Alignment.TopEnd),
        )

        StageClock(metrics, motion, lyricsLeft, Modifier.reveal(0.4f, (-10).dp))
        GrabPill(onClose, Modifier.align(Alignment.TopCenter).padding(top = metrics.bar).then(dismissGesture).reveal(0.4f, (-8).dp))

        StageFoot(state, player, metrics, motion, panel, onToggle, onFullLyrics, onImmersive, onVideo, outputOpen, onOutput)
    }
}

/** The buttons along the window's foot: where the sound goes, the video, and the panels. */
@Composable
internal fun BoxScope.StageFoot(
    state: PlayerState,
    player: DesktopPlayer,
    metrics: StageMetrics,
    motion: StageMotion,
    panel: PlayerPanel,
    onToggle: (PlayerPanel) -> Unit,
    onFullLyrics: () -> Unit,
    onImmersive: () -> Unit,
    onVideo: (() -> Unit)?,
    outputOpen: Boolean,
    onOutput: (Boolean) -> Unit,
) {
    val foot = Modifier.fillMaxWidth().padding(start = metrics.inset, end = metrics.inset).middleAt(metrics.fromFoot(1028)).reveal(0.6f, 20.dp)
    if (outputOpen) {
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) { onOutput(false) })
    }
    Row(foot, verticalAlignment = Alignment.CenterVertically) {
        val button = maxOf(metrics.u(56), 46.dp)
        StageButton(rememberOutputIcon(player), "Sound output", button, active = outputOpen, opens = true) { onOutput(!outputOpen) }
        if (onVideo != null) {
            Spacer(Modifier.width(12.dp))
            StageButton(NavIcons.Video, "Watch the video", button, onClick = onVideo)
        }
        Spacer(Modifier.weight(1f))
        if (panel == PlayerPanel.Lyrics) {
            Row(Modifier.graphicsLayer { alpha = ((motion.open - 0.5f) * 2f).coerceIn(0f, 1f) }) {
                StageButton(NavIcons.Fullscreen, "Full-screen lyrics", button, onClick = onFullLyrics)
                Spacer(Modifier.width(10.dp))
            }
        }
        PanelSwitch(panel, button, onToggle, onImmersive)
    }
    SoundOutputPopup(player, state, metrics, outputOpen)
}

/** Title, artist, scrubber, transport and volume, each at its own height above the window's foot. */
@Composable
private fun BoxScope.Controls(
    state: PlayerState,
    player: DesktopPlayer,
    song: SongItem,
    metrics: StageMetrics,
    lyrics: Lyrics?,
    position: State<Long>,
    dismissGesture: Modifier,
    onArtworkBounds: (Rect) -> Unit,
    artworkAlpha: () -> Float,
    onMore: () -> Unit,
) {
    val settings = LocalSettings.current
    if (!settings.fullBleedCover()) {
        // The other backgrounds leave the cover as a cover, in the room between the time and the title.
        val top = metrics.clockY + metrics.u(48)
        val room = metrics.fromFoot(634) - top
        val side = minOf(room, metrics.column)
        Box(Modifier.align(Alignment.TopCenter).padding(top = top + (room - side) / 2)) {
            Artwork(song, side, playing = state.isPlaying || state.isLoading, modifier = dismissGesture, onBounds = onArtworkBounds, alpha = artworkAlpha)
        }
    }

    Row(Modifier.middleAt(metrics.fromFoot(618)).fillMaxWidth().reveal(0.6f, 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val error = state.error
        if (error != null) PlaybackError(error, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
        BestPartButton(song.id, (state.durationSeconds * 1000).toLong(), lyrics, position, player::seekTo)
    }

    AnimatedContent(
        targetState = song,
        contentKey = { it.id },
        transitionSpec = {
            (fadeIn(tween(240)) + slideInVertically(spring(0.8f, 320f)) { it / 3 }) togetherWith
                (fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it / 3 })
        },
        modifier = Modifier.middleAt(metrics.fromFoot(688)).reveal(0.45f, 18.dp),
        label = "player_title",
    ) { current ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        current.title,
                        style = stageType(metrics.type(26f, 18f), FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false).playerMarquee(),
                    )
                    if (current.explicit) {
                        Spacer(Modifier.width(metrics.u(7)))
                        ExplicitBadge(metrics.u(23), Color.White, Color.Black)
                    }
                }
                ArtistLine(current, stageType(metrics.type(25f, 17f), FontWeight.Normal))
            }
            Spacer(Modifier.width(14.dp))
            FavoriteStar(current)
            Spacer(Modifier.width(8.dp))
            TitleButton(NavIcons.More, "More", opens = true, onClick = onMore)
        }
    }

    Column(Modifier.middleAt(metrics.fromFoot(781)).reveal(0.5f, 20.dp)) {
        ProgressSection(state, player, settings, height = metrics.u(9), times = metrics.type(17f, 12f))
    }

    StageTransport(state, player, metrics, Color.White, Modifier.middleAt(metrics.fromFoot(858)).reveal(0.56f, 22.dp))

    Box(Modifier.middleAt(metrics.fromFoot(944)).reveal(0.62f, 22.dp)) { VolumeRow(state, player, height = metrics.u(5)) }
}

/** Previous, play and next. */
@Composable
internal fun StageTransport(state: PlayerState, player: DesktopPlayer, metrics: StageMetrics, tint: Color, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The wedges fill five sixths of their own box, the bars just over half of theirs.
        val skip = metrics.u(68)
        val play = metrics.u(76)
        val gap = metrics.u(121) - (skip + play) / 2 - metrics.u(10)
        GlyphButton(skip + metrics.u(10), onClick = player::previous, nudge = -1f) {
            Icon(TransportIcons.Previous, "Previous", tint = tint, modifier = Modifier.size(skip))
        }
        Spacer(Modifier.width(gap))
        GlyphButton(play + metrics.u(10), onClick = player::togglePlayPause, enabled = !state.isLoading) {
            if ((state.isLoading || state.isBuffering) && LocalPlayerActive.current) {
                LoadingRing(Modifier.size(metrics.u(46)), color = tint, stroke = 3.dp)
            } else {
                PlayPauseIcon(state.isPlaying, tint, Modifier.size(play))
            }
        }
        Spacer(Modifier.width(gap))
        GlyphButton(skip + metrics.u(10), onClick = player::next, enabled = state.hasNext, nudge = 1f) {
            Icon(TransportIcons.Next, "Next", tint = tint.copy(alpha = if (state.hasNext) 1f else 0.35f), modifier = Modifier.size(skip))
        }
    }
}

/** The sheet's type: Inter set tight, as SF is at these sizes. */
@Composable
internal fun stageType(size: TextUnit, weight: FontWeight): TextStyle =
    MaterialTheme.typography.titleMedium.copy(fontSize = size, fontWeight = weight, lineHeight = size * 1.3f, letterSpacing = (-0.018).em)

@Composable
internal fun ExplicitBadge(side: Dp, plate: Color, ink: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(side).clip(RoundedCornerShape(side * 0.24f)).background(plate), contentAlignment = Alignment.Center) {
        val size = with(LocalDensity.current) { (side * 0.7f).toSp() }
        Text("E", fontSize = size, lineHeight = size, fontWeight = FontWeight.Bold, color = ink)
    }
}

/** The artists and the album, each a link to its page; the player folds away as one opens. */
@Composable
internal fun ArtistLine(song: SongItem, style: TextStyle, ink: Color = Color.White) {
    val nav = LocalNavigator.current
    Text(
        remember(song, nav, ink) {
            buildAnnotatedString {
                val hover = TextLinkStyles(hoveredStyle = SpanStyle(color = ink, textDecoration = TextDecoration.Underline))
                song.artists.forEachIndexed { i, artist ->
                    if (i > 0) append(if (i == song.artists.lastIndex) " & " else ", ")
                    val id = artist.id
                    if (id != null && nav != null) {
                        withLink(LinkAnnotation.Clickable("artist:$id", hover) { nav.openArtist(id, artist.name, null) }) { append(artist.name) }
                    } else {
                        append(artist.name)
                    }
                }
                song.album?.let { album ->
                    if (song.artists.isNotEmpty()) append(" — ")
                    if (nav != null) {
                        withLink(LinkAnnotation.Clickable("album:${album.id}", hover) { nav.openAlbum(album.id, album.name, song.thumbnail) }) { append(album.name) }
                    } else {
                        append(album.name)
                    }
                }
            }
        },
        style = style,
        color = ink.copy(alpha = 0.66f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun StagePanel(
    state: PlayerState,
    player: DesktopPlayer,
    metrics: StageMetrics,
    motion: StageMotion,
    panel: PlayerPanel,
    lyrics: Lyrics?,
    position: State<Long>,
    lyricOffset: Long,
    nudged: Boolean,
    onNudge: (Long) -> Unit,
    onResetNudge: () -> Unit,
    left: Boolean,
    onCloseArtist: () -> Unit,
    modifier: Modifier,
    /** Lyrics of the player style's own, in place of the usual page. */
    notes: (@Composable () -> Unit)? = null,
) {
    var shown by remember { mutableStateOf(PlayerPanel.None) }
    if (panel != PlayerPanel.None && shown != panel) shown = panel
    if (panel == PlayerPanel.None && motion.open <= 0.01f) shown = PlayerPanel.None
    if (shown == PlayerPanel.None) return

    Box(
        modifier
            .fillMaxHeight()
            .reveal(0.5f, 16.dp)
            .graphicsLayer {
                // In over the second half of the slide, rising the last few pixels into place.
                val t = ((motion.open - 0.35f) / 0.65f).coerceIn(0f, 1f)
                alpha = t * t
                translationY = (1f - t) * 14.dp.toPx()
            },
    ) {
        AnimatedContent(
            targetState = shown,
            transitionSpec = { fadeIn(tween(240, delayMillis = 60)) togetherWith fadeOut(tween(120)) },
            contentAlignment = if (left) Alignment.TopStart else Alignment.TopEnd,
            label = "stage_panel",
        ) { which ->
            val edge = if (left) Modifier.padding(start = metrics.inset) else Modifier.padding(end = metrics.inset)
            when (which) {
                PlayerPanel.Artist -> ArtistInfoCard(
                    state, player, onCloseArtist,
                    edge.padding(top = maxOf(metrics.u(82), metrics.cornerClockY + metrics.u(28)), bottom = metrics.u(102)).width(metrics.artist).fillMaxHeight(),
                )
                PlayerPanel.Queue -> QueuePanel(
                    state, player,
                    edge.padding(top = metrics.cornerClockY + metrics.u(34), bottom = metrics.u(92)).width(metrics.width - metrics.panelStart - metrics.inset + 12.dp).fillMaxHeight(),
                )
                else -> if (notes != null) notes() else {
                    // The lines carry their own padding; pull out by it so the type itself sits on the line.
                    val height = metrics.height - metrics.u(92)
                    val scale = 44f * metrics.unit / 30f
                    LyricsPanel(
                        lyrics = lyrics,
                        position = position,
                        onSeek = player::seekTo,
                        modifier = (if (left) Modifier.padding(start = metrics.inset - 14.dp) else edge).padding(bottom = metrics.u(92)).width(metrics.width - metrics.panelStart - metrics.inset + 14.dp).fillMaxHeight(),
                        scale = scale,
                        anchor = ((metrics.sungY - metrics.u(26) - 8.dp) / height).coerceIn(0.02f, 0.5f),
                        spread = metrics.u(45) - 26.dp,
                        head = (metrics.cornerClockY / height).coerceIn(0f, 0.3f),
                        offsetMs = lyricOffset,
                        nudged = nudged,
                        onNudge = onNudge,
                        onResetNudge = onResetNudge,
                    )
                }
            }
        }
    }
}

/** The time and the day: large over the cover, and the same two words small in the corner beside a panel. */
@Composable
private fun StageClock(metrics: StageMetrics, motion: StageMotion, left: Boolean, modifier: Modifier) {
    val now = rememberMinute()
    Row(
        modifier.graphicsLayer {
            val open = motion.open
            val corner = 0.5f.coerceAtLeast(13f / (38f * metrics.unit))
            val scale = 1f + (corner - 1f) * open
            val from = (metrics.width.toPx() - size.width) / 2f
            val to = if (left) metrics.inset.toPx() else metrics.width.toPx() - metrics.inset.toPx() - size.width * corner
            val y = metrics.clockY.toPx() + (metrics.cornerClockY - metrics.clockY).toPx() * open
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = scale
            scaleY = scale
            translationX = from + (to - from) * open
            translationY = y - size.height * scale / 2f
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = stageType(metrics.type(38f, 26f), FontWeight.SemiBold)
        Text(StageTime.time(now), style = style, color = Color.White, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(metrics.u(20)))
        Text(StageTime.day(now), style = style, color = Color.White.copy(alpha = 0.62f), maxLines = 1, softWrap = false)
    }
}

/** Now, to the minute; moves on as the minute does, and only while the player is on screen. */
@Composable
internal fun rememberMinute(): LocalDateTime {
    val active = LocalPlayerActive.current
    val now by produceState(LocalDateTime.now(), active) {
        while (active) {
            value = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L + 20L)
        }
    }
    return now
}

/** The PC's own way of writing the time: 24-hour where Windows' region is. */
internal object StageTime {
    private val locale: Locale = Locale.getDefault(Locale.Category.FORMAT)
    private val twelveHour = runCatching {
        DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, FormatStyle.SHORT, IsoChronology.INSTANCE, locale).contains('a')
    }.getOrDefault(false)
    // A hair space before AM or PM, as the menu bar has it.
    private val time = DateTimeFormatter.ofPattern(if (twelveHour) "h:mm\u200Aa" else "HH:mm", locale)
    private val bare = DateTimeFormatter.ofPattern(if (twelveHour) "hh:mm" else "HH:mm", locale)
    private val day = DateTimeFormatter.ofPattern("EEE, d MMM", locale)

    fun time(at: LocalDateTime): String = time.format(at).let { if (twelveHour) it.uppercase(locale) else it }
    fun digits(at: LocalDateTime): String = bare.format(at)
    fun day(at: LocalDateTime): String = day.format(at)
}

/** The handle at the top: click it, or pull it down, and the player goes back to the dock. */
@Composable
internal fun GrabPill(onClose: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val wide by animateDpAsState(if (hovered) 64.dp else 48.dp, spring(0.7f, 500f), label = "grab_width")
    val ink by animateColorAsState(Color.White.copy(alpha = if (hovered) 0.7f else 0.32f), label = "grab_ink")
    Box(
        modifier.width(120.dp).height(22.dp).hoverable(interaction).clickable(interaction, indication = null, onClickLabel = "Close player", onClick = onClose),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.padding(top = 4.dp).width(wide).height(6.dp).clip(CircleShape).background(ink))
    }
}

/** A round pane of clear glass with one glyph in it. */
@Composable
internal fun StageButton(icon: ImageVector, description: String, side: Dp, active: Boolean = false, opens: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val scale by pressScale(pressed, hovered, pressedScale = 0.9f, hoverScale = 1.05f)
    val lit by animateFloatAsState(if (active || hovered) 0.14f else 0.05f, label = "stage_button")
    Box(
        Modifier
            .size(side)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pageGlass(CircleShape, tintAlpha = 0.12f)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = lit))
            .hoverable(interaction)
            .then(if (opens) Modifier.pressToOpen(interaction, onOpen = onClick) else Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = Color.White, modifier = Modifier.size(side * 0.46f))
    }
}

/** Lyrics, the immersive stage, Up Next and the artist in one capsule of glass; the open one is a white disc with its glyph dark in it. */
@Composable
private fun PanelSwitch(panel: PlayerPanel, height: Dp, onToggle: (PlayerPanel) -> Unit, onImmersive: () -> Unit) {
    val pitch = height * 0.86f
    Row(
        Modifier.height(height).pageGlass(CircleShape, tintAlpha = 0.12f).clip(CircleShape).background(Color.White.copy(alpha = 0.05f)).padding(horizontal = height * 0.08f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelSegment(TransportIcons.Lyrics, TransportIcons.LyricsFilled, "Lyrics", panel == PlayerPanel.Lyrics, pitch, height) { onToggle(PlayerPanel.Lyrics) }
        StageHint("Immersive Lyrics" + (KeyMap.hint(Command.OpenStage)?.let { " ($it)" } ?: "")) {
            PanelSegment(NavIcons.Sparkles, NavIcons.Sparkles, "Immersive Lyrics", false, pitch, height, onImmersive)
        }
        PanelSegment(TransportIcons.Queue, TransportIcons.Queue, "Up Next", panel == PlayerPanel.Queue, pitch, height) { onToggle(PlayerPanel.Queue) }
        PanelSegment(TransportIcons.Artist, TransportIcons.Artist, "Artist", panel == PlayerPanel.Artist, pitch, height) { onToggle(PlayerPanel.Artist) }
    }
}

@Composable
private fun PanelSegment(icon: ImageVector, filled: ImageVector, description: String, active: Boolean, pitch: Dp, height: Dp, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val press by pressScale(pressed, pressedScale = 0.88f)
    val on by animateFloatAsState(if (active) 1f else 0f, spring(0.82f, 420f), label = "segment")
    val tint by animateColorAsState(if (active) Color(0xFF1B1A19) else Color.White.copy(alpha = if (hovered) 1f else 0.82f), tween(140), label = "segment_tint")
    Box(
        Modifier.width(pitch).fillMaxHeight().hoverable(interaction).clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(height * 0.81f)
                .graphicsLayer {
                    alpha = on.coerceIn(0f, 1f)
                    scaleX = 0.7f + 0.3f * on
                    scaleY = 0.7f + 0.3f * on
                }
                .background(Color.White.copy(alpha = 0.92f), CircleShape),
        )
        Icon(
            if (active) filled else icon,
            description,
            tint = tint,
            modifier = Modifier.size(height * 0.46f).graphicsLayer {
                scaleX = press
                scaleY = press
            },
        )
    }
}
