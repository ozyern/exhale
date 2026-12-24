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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.lyrics.Lyrics
import com.ozyern.exhale.desktop.lyrics.LyricsRepository
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.OptionsIcons
import com.ozyern.exhale.desktop.ui.OptionsMenu
import com.ozyern.exhale.desktop.ui.OptionsMenuRow
import com.ozyern.exhale.desktop.ui.OptionsMenuTitle
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.fillIcon
import com.ozyern.exhale.desktop.ui.rememberArtworkColors
import com.ozyern.exhale.desktop.ui.rememberPosition
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.innertube.models.SongItem
import java.util.Locale

const val PlayerStyleCover = "COVER"
const val PlayerStyleVinyl = "ESPRESSO_VINYL"

/** Player style "Espresso Vinyl": the song on a turntable, its lyrics as the sleeve's notes. */
internal fun Settings.vinylPlayer(): Boolean = playerStyle == PlayerStyleVinyl

private val Coffee = Color(0xFF7A4B2A)

/** What the page is tinted with: the cover's own colour, held toward coffee. */
@Composable
internal fun rememberVinylTint(song: SongItem): Color {
    val colors by rememberArtworkColors(song.thumbnail.resizedThumbnail(120))
    return lerp(Coffee, colors.firstOrNull() ?: Coffee, 0.55f)
}

/** The lyrics as one page and what goes with them: the same for the player, the stage and full screen. */
internal class NotesSource(
    val state: PlayerState,
    val player: DesktopPlayer,
    val lyrics: Lyrics?,
    val position: State<Long>,
    val offsetMs: Long,
    val nudged: Boolean,
    val onNudge: (Long) -> Unit,
    val onResetNudge: () -> Unit,
) {
    fun seek(ms: Long) = player.seekTo(((ms - offsetMs) / 1000.0).coerceAtLeast(0.0))
}

@Composable
private fun NotesSource.lines(): List<NoteLine> = remember(lyrics) {
    when (lyrics) {
        is Lyrics.Synced -> NoteLine.of(lyrics.lines)
        is Lyrics.Plain -> NoteLine.plain(lyrics.lines)
        else -> emptyList()
    }
}

/**
 * The player as a record deck. Wide, the turntable and its controls take one side and the lyrics or
 * another panel the other; with nothing open the deck glides to the middle. Narrow, they stack.
 */
@Composable
internal fun EspressoVinylStage(
    source: NotesSource,
    metrics: StageMetrics,
    motion: StageMotion,
    panel: PlayerPanel,
    lyricsLeft: Boolean,
    dismissGesture: Modifier,
    onToggle: (PlayerPanel) -> Unit,
    onMore: () -> Unit,
    onFullLyrics: () -> Unit,
    onImmersive: () -> Unit,
    onVideo: (() -> Unit)?,
    onClose: () -> Unit,
    outputOpen: Boolean,
    onOutput: (Boolean) -> Unit,
) {
    val state = source.state
    val player = source.player
    val openNotes = { onToggle(PlayerPanel.Lyrics) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(dismissGesture))
        val notes: @Composable (Modifier) -> Unit = { modifier -> SleeveNotes(source, metrics.type(40f, 24f).value / 30f, modifier, onSolo = openNotes) }
        if (metrics.vinylBeside) {
            Deck(source, metrics, { motion.open }, panel == PlayerPanel.None, lyricsLeft, dismissGesture, onMore, openNotes)
            StagePanel(
                state, player, metrics, motion, panel, source.lyrics, source.position, source.offsetMs, source.nudged, source.onNudge, source.onResetNudge, lyricsLeft,
                onCloseArtist = { onToggle(PlayerPanel.Artist) },
                modifier = Modifier.align(if (lyricsLeft) Alignment.TopStart else Alignment.TopEnd),
                notes = { notes(Modifier.besideDeck(metrics, lyricsLeft)) },
            )
        } else {
            StackedDeck(source, metrics, panel, dismissGesture, onMore, openNotes) { which, modifier ->
                when (which) {
                    PlayerPanel.Artist -> ArtistInfoCard(state, player, { onToggle(PlayerPanel.Artist) }, modifier)
                    PlayerPanel.Queue -> QueuePanel(state, player, modifier)
                    else -> notes(modifier)
                }
            }
        }
        GrabPill(onClose, Modifier.align(Alignment.TopCenter).padding(top = metrics.bar).then(dismissGesture).reveal(0.4f, (-8).dp))
        StageFoot(state, player, metrics, motion, panel, onToggle, onFullLyrics, onImmersive, onVideo, outputOpen, onOutput)
    }
}

/** The same deck as one of the immersive stage's looks, on paper of its own. */
@Composable
internal fun EspressoVinylScene(source: NotesSource, metrics: StageMetrics, onMore: () -> Unit) {
    val song = source.state.current ?: return
    var open by remember { mutableStateOf(true) }
    val side = animateFloatAsState(if (open) 1f else 0f, spring(1f, 210f, 0.001f), label = "scene_open")
    Box(Modifier.fillMaxSize()) {
        LinerPaper(rememberVinylTint(song), LocalSettings.current.pureBlack)
        val toggle = { open = !open }
        if (metrics.vinylBeside) {
            Deck(source, metrics, side::value, !open, lyricsLeft = false, Modifier, onMore, toggle)
            if (open || side.value > 0.01f) {
                SleeveNotes(
                    source, metrics.type(40f, 24f).value / 30f,
                    Modifier.align(Alignment.TopEnd).besideDeck(metrics, left = false).graphicsLayer {
                        val t = ((side.value - 0.35f) / 0.65f).coerceIn(0f, 1f)
                        alpha = t * t
                    },
                    onSolo = toggle,
                )
            }
        } else {
            StackedDeck(source, metrics, if (open) PlayerPanel.Lyrics else PlayerPanel.None, Modifier, onMore, toggle) { _, modifier ->
                SleeveNotes(source, metrics.type(40f, 24f).value / 30f, modifier, onSolo = toggle)
            }
        }
    }
}

/** Room for two columns: anything wider than it is tall, down to the smallest window. */
private val StageMetrics.vinylBeside: Boolean get() = width >= 860.dp && width > height * 1.05f

private fun StageMetrics.deckInset(): Dp = (width * 0.05f).coerceAtMost(u(100))
private fun StageMetrics.deckWidth(): Dp = width * 0.48f - deckInset() - u(24)

/** Above the deck and the notes, clear of the window's buttons and the handle. */
private fun StageMetrics.deckTop(): Dp = bar + u(34).coerceAtLeast(26.dp)

/** Above the row of buttons at the window's foot. */
private fun StageMetrics.deckFoot(): Dp = u(52) + (u(56).coerceAtLeast(46.dp)) / 2 + u(20).coerceAtLeast(12.dp)

private fun Modifier.besideDeck(metrics: StageMetrics, left: Boolean): Modifier = with(metrics) {
    val inset = deckInset()
    this@besideDeck
        .padding(start = if (left) inset else 0.dp, end = if (left) 0.dp else inset, top = deckTop() + u(10), bottom = deckFoot())
        .width(width * 0.52f - inset - u(24))
        .fillMaxHeight()
}

@Composable
private fun Deck(
    source: NotesSource,
    metrics: StageMetrics,
    open: () -> Float,
    solo: Boolean,
    lyricsLeft: Boolean,
    dismissGesture: Modifier,
    onMore: () -> Unit,
    onOpenNotes: () -> Unit,
) {
    val across = metrics.deckWidth()
    val middle = (metrics.width - across) / 2
    val beside = if (lyricsLeft) metrics.width - metrics.deckInset() - across else metrics.deckInset()
    Column(
        Modifier
            .width(across)
            .fillMaxHeight()
            .graphicsLayer { translationX = lerp(middle, beside, open()).toPx() }
            .padding(top = metrics.deckTop(), bottom = metrics.deckFoot()),
    ) {
        Turntable(source, Modifier.weight(1f).fillMaxWidth().then(dismissGesture).reveal(0.3f, 28.dp))
        Spacer(Modifier.height(metrics.u(14)))
        DeckControls(source, metrics, solo, onMore, onOpenNotes)
    }
}

@Composable
private fun StackedDeck(
    source: NotesSource,
    metrics: StageMetrics,
    panel: PlayerPanel,
    dismissGesture: Modifier,
    onMore: () -> Unit,
    onOpenNotes: () -> Unit,
    content: @Composable (PlayerPanel, Modifier) -> Unit,
) {
    val room = metrics.height - metrics.deckTop() - metrics.deckFoot()
    // The controls under the record take what they need; an open panel leaves the record a third.
    val table by animateDpAsState(if (panel == PlayerPanel.None) room - metrics.u(330).coerceAtLeast(270.dp) else room * 0.30f, spring(1f, 210f), label = "table")
    Column(Modifier.fillMaxSize().padding(start = metrics.deckInset(), end = metrics.deckInset(), top = metrics.deckTop(), bottom = metrics.deckFoot())) {
        Turntable(source, Modifier.fillMaxWidth().height(table.coerceAtLeast(120.dp)).then(dismissGesture).reveal(0.3f, 28.dp))
        AnimatedContent(
            panel,
            transitionSpec = { fadeIn(tween(240, delayMillis = 60)) togetherWith fadeOut(tween(120)) },
            modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
            label = "stacked_panel",
        ) { which -> if (which != PlayerPanel.None) content(which, Modifier.fillMaxSize().padding(vertical = 10.dp)) else Spacer(Modifier.fillMaxSize()) }
        DeckControls(source, metrics, panel == PlayerPanel.None, onMore, onOpenNotes)
    }
}

@Composable
private fun Turntable(source: NotesSource, modifier: Modifier) {
    val state = source.state
    val song = state.current ?: return
    val settings = LocalSettings.current
    val active = LocalPlayerActive.current
    val at = source.player.rememberPosition(active)
    val duration by rememberUpdatedState(state.durationSeconds)
    val finish = settings.vinylFinish()
    // On pure black nothing lights the ground, so its pixels stay off.
    val glow = animateColorAsState(lerp(finish.accent, rememberVinylTint(song), 0.45f).copy(alpha = if (settings.pureBlack) 0f else 0.62f), tween(900), label = "vinyl_glow")
    VinylTurntable(
        song = song,
        index = state.index,
        progress = { if (duration > 0) (at.value / duration).toFloat() else 0f },
        playing = state.isPlaying && !state.isLoading && !state.isBuffering,
        visible = active,
        still = settings.reducedMotion,
        finish = finish,
        glow = glow::value,
        modifier = modifier,
    )
}

/** The title, what pressing it is, the line being sung while the notes are away, and the controls. */
@Composable
private fun DeckControls(source: NotesSource, metrics: StageMetrics, solo: Boolean, onMore: () -> Unit, onOpenNotes: () -> Unit) {
    val state = source.state
    val player = source.player
    val song = state.current ?: return
    AnimatedContent(
        targetState = song,
        contentKey = { it.id },
        transitionSpec = {
            (fadeIn(tween(240)) + slideInVertically(spring(0.8f, 320f)) { it / 3 }) togetherWith
                (fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it / 3 })
        },
        modifier = Modifier.reveal(0.45f, 18.dp),
        label = "deck_title",
    ) { current ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        current.title,
                        style = linerType(metrics.type(29f, 20f), FontWeight.Bold).copy(color = LinerInk.Cream),
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false).playerMarquee(),
                    )
                    if (current.explicit) {
                        Spacer(Modifier.width(metrics.u(8)))
                        ExplicitBadge(metrics.u(21), LinerInk.Cream, LinerInk.Walnut)
                    }
                }
                ArtistLine(current, linerType(metrics.type(22f, 15.5f), italic = true), LinerInk.Cream)
            }
            Spacer(Modifier.width(14.dp))
            FavoriteStar(current)
            Spacer(Modifier.width(8.dp))
            TitleButton(NavIcons.More, "More", opens = true, onClick = onMore)
        }
    }
    val lines = source.lines()
    val stripShown = solo && source.lyrics is Lyrics.Synced && lines.isNotEmpty()
    val strip by animateDpAsState(if (stripShown) metrics.u(44).coerceAtLeast(34.dp) else 0.dp, spring(1f, 260f), label = "strip_height")
    Box(Modifier.fillMaxWidth().height(strip), contentAlignment = Alignment.CenterStart) {
        if (stripShown) {
            LinerStrip(lines, { source.position.value + source.offsetMs }, metrics.type(21f, 16f), onOpenNotes, Modifier.fillMaxWidth().reveal(0.5f, 12.dp))
        }
    }
    Row(Modifier.fillMaxWidth().height(metrics.u(32).coerceAtLeast(24.dp)).reveal(0.48f, 16.dp), verticalAlignment = Alignment.CenterVertically) {
        val error = state.error
        if (error != null) PlaybackError(error, Modifier.weight(1f))
        else CatalogueStrip(catalogueLine(state), metrics.type(13.5f, 10.5f), Modifier.weight(1f))
        BestPartButton(song.id, (state.durationSeconds * 1000).toLong(), source.lyrics, source.position, player::seekTo)
    }
    Column(Modifier.reveal(0.5f, 20.dp)) { ProgressSection(state, player, LocalSettings.current, height = metrics.u(8), times = metrics.type(16f, 12f)) }
    StageTransport(state, player, metrics, LinerInk.Cream, Modifier.reveal(0.56f, 22.dp))
    Box(Modifier.reveal(0.62f, 22.dp)) { VolumeRow(state, player, height = metrics.u(5)) }
}

/** The lyrics page, and under it where the words came from, the turntable alone, and the timing. */
@Composable
internal fun SleeveNotes(source: NotesSource, scale: Float, modifier: Modifier, onSolo: (() -> Unit)?) {
    val settings = LocalSettings.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(modifier.hoverable(interaction)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val lines = source.lines()
            when {
                source.lyrics == null -> LyricsSkeleton(Modifier.align(Alignment.CenterStart))
                lines.isEmpty() -> BasicText(
                    "No lyrics for this song.",
                    style = linerType(24.sp, italic = true).copy(color = LinerInk.Cream.copy(alpha = 0.6f)),
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 14.dp),
                )
                else -> LinerNotes(
                    lines = lines,
                    synced = source.lyrics is Lyrics.Synced,
                    now = { source.position.value + source.offsetMs },
                    textSize = settings.lyricsTextSize * scale,
                    centred = settings.lyricsAlign == "CENTER",
                    onSeek = source::seek,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            source.state.current?.let { LyricsSourceChip(it, source.lyrics) }
            if (onSolo != null) {
                Spacer(Modifier.width(8.dp))
                PaneButton(TurntableIcon, "Turntable only", onSolo)
            }
            Spacer(Modifier.weight(1f))
            val shown by animateFloatAsState(if ((hovered || source.nudged) && source.lyrics is Lyrics.Synced) 1f else 0f, tween(220), label = "notes_sync")
            if (shown > 0.01f) SyncChip(source.offsetMs, source.nudged, source.onNudge, source.onResetNudge, Modifier.graphicsLayer { alpha = shown })
        }
    }
}

/** Dark wood with a cream edge, for what sits on the page. */
internal fun Modifier.espressoPane(shape: Shape): Modifier = this
    .clip(shape)
    .background(Brush.verticalGradient(listOf(LinerInk.Cream.copy(alpha = 0.13f), LinerInk.Cream.copy(alpha = 0.05f), LinerInk.Brass.copy(alpha = 0.09f))))
    .border(0.75.dp, Brush.verticalGradient(listOf(LinerInk.Cream.copy(alpha = 0.30f), LinerInk.Brass.copy(alpha = 0.16f))), shape)

/** Where these lyrics came from; a click offers the other sources for this song. */
@Composable
private fun LyricsSourceChip(song: SongItem, lyrics: Lyrics?) {
    var open by remember { mutableStateOf(false) }
    val chosen by LyricsRepository.chosen.collectAsState()
    val from = when (lyrics) {
        is Lyrics.Synced -> lyrics.source
        is Lyrics.Plain -> lyrics.source
        else -> chosen[song.id]?.let(LyricsRepository::displayName)
    }
    Box {
        OptionsMenu(open, onDismiss = { open = false }, width = 240.dp) {
            OptionsMenuTitle("Lyrics from")
            fun choose(id: String?) {
                LyricsRepository.choose(song.id, id)
                open = false
            }
            OptionsMenuRow("Automatic", OptionsIcons.Tick, checked = chosen[song.id] == null) { choose(null) }
            LyricsRepository.enabledSources().forEach { id ->
                OptionsMenuRow(LyricsRepository.displayName(id), checked = chosen[song.id] == id) { choose(id) }
            }
        }
        Row(
            Modifier.height(34.dp).espressoPane(CircleShape).clickable { open = !open }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(from ?: "Lyrics source", style = linerType(14.sp), color = LinerInk.Cream, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(SwitchIcon, contentDescription = null, tint = LinerInk.Gold, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun PaneButton(icon: ImageVector, description: String, onClick: () -> Unit) = StageHint(description) {
    Box(Modifier.size(34.dp).espressoPane(CircleShape).clickable(onClickLabel = description, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = LinerInk.Gold, modifier = Modifier.size(18.dp))
    }
}

/** What is printed under the title, from what is really being decoded. */
internal fun catalogueLine(state: PlayerState): String =
    catalogueLine(state.channels, state.codec, state.bitDepth.takeIf { state.isLossless }, state.sampleRate)

internal fun catalogueLine(channels: Int?, codec: String?, bitDepth: Int?, sampleRate: Int?): String {
    val rate = sampleRate?.takeIf { it > 0 }?.let { hz ->
        val khz = hz / 1000.0
        (if (hz % 1000 == 0) "${hz / 1000}" else String.format(Locale.ROOT, "%.1f", khz)) + " kHz"
    }
    val depth = bitDepth?.takeIf { it > 0 }?.let { "$it-bit" }
    return listOfNotNull(
        "33⅓ RPM",
        when (channels) {
            null, 0 -> null
            1 -> "MONO"
            2 -> "STEREO"
            else -> "$channels CHANNELS"
        },
        listOfNotNull(codec?.uppercase(Locale.ROOT)?.takeIf { it.isNotBlank() }, listOfNotNull(depth, rate).joinToString(" / ").ifEmpty { null }).joinToString(" ").ifEmpty { null },
    ).joinToString(" · ")
}

/** A record seen from above, its arm across it. */
private val TurntableIcon by lazy {
    fillIcon("Vinyl.Turntable", "M10.5,4a8.5,8.5 0 1,0 8.5,8.5h-2a6.5,6.5 0 1,1 -6.5,-6.5zM10.5,10a2.5,2.5 0 1,0 0,5 2.5,2.5 0 0,0 0,-5zM18.5,2.5a2,2 0 0,0 -1,3.73L17.5,9.2l-3,3.6 1.5,1.25L19.5,9.9V6.23A2,2 0 0,0 18.5,2.5z")
}

private val SwitchIcon by lazy { fillIcon("Vinyl.Switch", "M12,4l4.5,5h-9zM12,20l-4.5,-5h9z") }
