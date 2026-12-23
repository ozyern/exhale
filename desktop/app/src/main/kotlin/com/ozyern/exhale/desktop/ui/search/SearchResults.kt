/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.CatalogueResults
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.CardShelf
import com.ozyern.exhale.desktop.ui.EqualizerBars
import com.ozyern.exhale.desktop.ui.ItemActionsMenu
import com.ozyern.exhale.desktop.ui.ItemCard
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.OptionsIcons
import com.ozyern.exhale.desktop.ui.ShelfHeader
import com.ozyern.exhale.desktop.ui.SongActionsMenu
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.feedIntro
import com.ozyern.exhale.desktop.ui.formatTime
import com.ozyern.exhale.desktop.ui.glass.GlassChip
import com.ozyern.exhale.desktop.ui.glass.pointerGlow
import com.ozyern.exhale.desktop.ui.glass.specularRim
import com.ozyern.exhale.desktop.ui.itemMenu
import com.ozyern.exhale.desktop.ui.playNow
import com.ozyern.exhale.desktop.ui.pressScale
import com.ozyern.exhale.desktop.ui.rememberArtworkColors
import com.ozyern.exhale.desktop.ui.rememberItemOpener
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.desktop.ui.subtitle
import com.ozyern.exhale.desktop.ui.thumbnailSizeFor
import com.ozyern.exhale.desktop.ui.withSongsOf
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.PlaylistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem
import com.ozyern.exhale.innertube.models.isMusicVideo

internal val ResultRowHeight = 54.dp

/** Songs beside the top result; its card is as tall as they are together. */
internal const val BesideTop = 5
private val TopHeight = ResultRowHeight * BesideTop

/**
 * All: the best answer beside the songs that go with it, then a shelf for each other kind of thing found.
 * The listener's own copies come after the catalogue's answer, never in front of it.
 */
@Composable
internal fun AllResults(page: CatalogueResults?, query: String, player: DesktopPlayer, state: PlayerState, padding: PaddingValues, onScope: (SearchTab) -> Unit) {
    page ?: return
    val intro = rememberIntro(query)
    val open = rememberItemOpener(player)
    val scope = rememberCoroutineScope()
    if (page.isEmpty) {
        Hint("Nothing found for “$query”.", Modifier.padding(padding))
        return
    }
    fun LazyListScope.shelf(title: String, items: List<YTItem>, order: Float, tab: SearchTab?, wide: Boolean = false) {
        if (items.isEmpty()) return
        item(key = "shelf:$title", contentType = "shelf") {
            CardShelf(
                title, items, key = { _, item -> item.id },
                modifier = Modifier.padding(top = 26.dp).feedIntro(order, intro),
                least = if (wide) 212.dp else 158.dp,
                onMore = tab?.let { { onScope(it) } },
            ) { item, width ->
                ItemCard(item, isActive = item.id == state.current?.id, onClick = { open(item) }, artSize = width, onPlay = { player.playNow(item) })
            }
        }
    }

    LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
        item(key = "top") {
            val top = page.top
            BesideOrBelow(
                Modifier.feedIntro(0f, intro),
                lead = top?.let { best ->
                    {
                        TopResult(
                            Found(
                                kind = typeLabel(best),
                                title = best.title,
                                byline = best.byline(),
                                image = best.thumbnail,
                                round = best is ArtistItem,
                                playing = best.id == state.current?.id && state.isPlaying,
                                open = { if (best is SongItem) player.playNow(best) else open(best) },
                                play = { if (best.id == state.current?.id) player.togglePlayPause() else player.playNow(best) },
                                shuffle = {
                                    if (best is SongItem) player.play((listOf(best) + page.songs).shuffled(), 0) else scope.withSongsOf(best) { player.play(it.shuffled(), 0) }
                                },
                                queue = { if (best is SongItem) player.addToQueue(best) else scope.withSongsOf(best) { player.addToQueue(it) } },
                            ),
                            Modifier.itemMenu(best),
                        ) { shown, dismiss -> ItemActionsMenu(best, player, expanded = shown, onDismiss = dismiss) }
                    }
                },
                songs = page.songs,
                onMore = { onScope(SearchTab.Songs) },
                onPlayAll = { player.play(listOfNotNull(top as? SongItem) + page.songs, 0) },
            ) { song -> ResultRow(song, state, player) { player.playItem(song) } }
        }
        shelf("From the Lyrics", page.fromLyrics, 1f, null)
        shelf("Albums", page.albums, 1f, SearchTab.Albums)
        shelf("Artists", page.artists, 2f, SearchTab.Artists)
        shelf("Playlists", page.playlists, 3f, SearchTab.Playlists)
        shelf("Videos", page.videos, 4f, SearchTab.Videos, wide = true)
        if (page.library.isNotEmpty()) {
            item(key = "library") {
                CardShelf(
                    "In Your Library", page.library, key = { _, song -> song.id },
                    modifier = Modifier.padding(top = 26.dp).feedIntro(5f, intro),
                    least = 236.dp, gap = 12.dp,
                ) { song, _ -> LibraryPill(song, state) { player.playItem(song) } }
            }
        }
    }
}

/** What the big card shows and does, whichever catalogue it came from. */
internal class Found(
    val kind: String,
    val title: String,
    val byline: String,
    val image: String?,
    val round: Boolean,
    val playing: Boolean,
    val open: () -> Unit,
    val play: () -> Unit,
    val shuffle: () -> Unit,
    val queue: () -> Unit,
)

/** The card and its songs share a line, 42 to 58, and one height; on a narrow page the songs go under. */
@Composable
internal fun BesideOrBelow(
    modifier: Modifier,
    lead: (@Composable () -> Unit)?,
    songs: List<SongItem>,
    onMore: (() -> Unit)?,
    onPlayAll: () -> Unit,
    row: @Composable (SongItem) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val beside = maxWidth >= 720.dp
        val card: @Composable (Modifier) -> Unit = { at ->
            if (lead != null) Column(at) {
                ShelfHeader("Top Result")
                Spacer(Modifier.height(8.dp))
                lead()
            }
        }
        val list: @Composable (Modifier) -> Unit = { at ->
            if (songs.isNotEmpty()) Column(at) {
                ShelfHeader("Songs", onMore = onMore, onPlayAll = onPlayAll)
                Spacer(Modifier.height(8.dp))
                songs.take(BesideTop).forEach { row(it) }
            }
        }
        if (beside) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                card(Modifier.weight(if (songs.isEmpty()) 1f else 0.42f))
                list(Modifier.weight(if (lead == null) 1f else 0.58f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                card(Modifier.fillMaxWidth())
                list(Modifier.fillMaxWidth())
            }
        }
    }
}

/** The best answer, large, lit by its own artwork. */
@Composable
internal fun TopResult(found: Found, modifier: Modifier = Modifier, menu: @Composable (Boolean, () -> Unit) -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, pressedScale = 0.985f)
    val colors by rememberArtworkColors(found.image?.resizedThumbnail(120))
    val first by animateColorAsState(colors.firstOrNull() ?: Color(0xFF3A3238), tween(450), label = "top_first")
    val second by animateColorAsState(colors.getOrNull(1) ?: colors.firstOrNull() ?: Color(0xFF1E1A1D), tween(450), label = "top_second")
    var menuOpen by remember { mutableStateOf(false) }
    val art = 164.dp
    Column(
        modifier
            .fillMaxWidth()
            .height(TopHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .drawBehind {
                drawRect(Color.Black.copy(alpha = 0.30f))
                drawRect(Brush.linearGradient(listOf(first.copy(alpha = 0.58f), second.copy(alpha = 0.20f)), Offset.Zero, Offset(size.width, size.height)))
                drawRect(Brush.radialGradient(listOf(first.copy(alpha = 0.45f), Color.Transparent), center = Offset(size.width * 0.18f, size.height * 0.30f), radius = size.height * 0.95f))
            }
            .specularRim(shape, 0.7f)
            .pointerGlow(shape, radius = 200.dp)
            .clickable(interaction, indication = null, onClick = found.open)
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val artShape = if (found.round) CircleShape else RoundedCornerShape(14.dp)
            AsyncImage(
                found.image?.resizedThumbnail(thumbnailSizeFor(art.value * LocalDensity.current.density)),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(art).clip(artShape).background(Color.White.copy(alpha = 0.08f)).specularRim(artShape, 0.6f),
            )
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    found.kind,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 3.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text(found.title, fontSize = 25.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (found.byline.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(found.byline, fontSize = 13.5.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.72f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        BoxWithConstraints {
            // On a narrow card the queue button keeps its icon and gives up its words.
            val roomy = maxWidth >= 356.dp
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassChip(if (found.playing) "Pause" else "Play", selected = true, icon = if (found.playing) TransportIcons.Pause else TransportIcons.Play, onClick = found.play)
                GlassChip("Shuffle", selected = false, icon = TransportIcons.Shuffle, onClick = found.shuffle)
                GlassChip(if (roomy) "Add to Queue" else null, selected = false, icon = TransportIcons.Queue, onClick = found.queue)
                Box {
                    GlassChip(null, selected = false, icon = NavIcons.More) { menuOpen = true }
                    menu(menuOpen) { menuOpen = false }
                }
            }
        }
    }
}

/** One song: its cover, name and artist, how long it is, and under the pointer what can be done with it. */
@Composable
internal fun ResultRow(song: SongItem, state: PlayerState, player: DesktopPlayer, onClick: () -> Unit) {
    val active = song.id == state.current?.id
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val wash by animateFloatAsState(if (active) 0.09f else if (hovered) 0.07f else 0f, tween(110), label = "row_wash")
    var menuOpen by remember { mutableStateOf(false) }
    val ink = MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(ResultRowHeight)
            .clip(shape)
            .drawBehind { if (wash > 0f) drawRect(ink.copy(alpha = wash)) }
            .hoverable(interaction)
            .itemMenu(song)
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongArt(song, active, state.isPlaying, hovered)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    song.title,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (active) MaterialTheme.colorScheme.primary else ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (song.explicit) {
                    Spacer(Modifier.width(6.dp))
                    Icon(NavIcons.Explicit, contentDescription = "Explicit", tint = ink.copy(alpha = 0.5f), modifier = Modifier.size(13.dp))
                }
            }
            Text(song.artists.joinToString { it.name }, fontSize = 12.5.sp, lineHeight = 16.sp, color = ink.copy(alpha = 0.58f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Box(contentAlignment = Alignment.CenterEnd) {
            if (hovered || menuOpen) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val favorites by DesktopPrefs.favorites.collectAsState()
                    val liked = remember(favorites, song.id) { favorites.any { it.id == song.id } }
                    RowButton(if (liked) OptionsIcons.HeartFill else OptionsIcons.Heart, if (liked) "Remove from favourites" else "Favourite", lit = liked) { DesktopPrefs.toggleFavorite(song) }
                    RowButton(TransportIcons.Queue, "Add to queue") { player.addToQueue(song) }
                    RowButton(NavIcons.More, "More") { menuOpen = true }
                }
            } else {
                song.duration?.let { Text(formatTime(it.toDouble()), fontSize = 12.5.sp, color = ink.copy(alpha = 0.55f), modifier = Modifier.padding(end = 6.dp)) }
            }
            SongActionsMenu(song, player, expanded = menuOpen, onDismiss = { menuOpen = false })
        }
    }
}

@Composable
private fun SongArt(song: SongItem, active: Boolean, playing: Boolean, hovered: Boolean) {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.07f)), contentAlignment = Alignment.Center) {
        AsyncImage(
            song.thumbnail.resizedThumbnail(thumbnailSizeFor(44f * LocalDensity.current.density)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (active || hovered) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.46f)), contentAlignment = Alignment.Center) {
                if (active && playing && !hovered) EqualizerBars(Color.White, Modifier.size(16.dp))
                else Icon(TransportIcons.Play, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun RowButton(icon: ImageVector, description: String, lit: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val ink = if (lit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (hovered) 0.12f else 0f))
            .hoverable(interaction)
            .clickable(interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = ink.copy(alpha = if (hovered || lit) 1f else 0.72f), modifier = Modifier.size(16.dp))
    }
}

/** A song already kept or played here, small enough for a row of them to be a footnote. */
@Composable
private fun LibraryPill(song: SongItem, state: PlayerState, onClick: () -> Unit) {
    val active = song.id == state.current?.id
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = if (hovered) 0.11f else 0.06f))
            .specularRim(shape, 0.35f)
            .hoverable(interaction)
            .itemMenu(song)
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongArt(song, active, state.isPlaying, hovered)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(end = 6.dp)) {
            Text(song.title, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artists.joinToString { it.name }, fontSize = 12.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun typeLabel(item: YTItem): String = when (item) {
    is SongItem -> if (item.isMusicVideo) "Music Video" else "Song"
    is ArtistItem -> "Artist"
    is AlbumItem -> "Album"
    is PlaylistItem -> "Playlist"
}

private fun YTItem.byline(): String = when (this) {
    is SongItem -> listOfNotNull(artists.joinToString { it.name }, album?.name?.takeIf { it != title }).filter { it.isNotBlank() }.joinToString(" · ")
    is ArtistItem -> subtitle()?.takeIf { it != "Artist" }.orEmpty()
    else -> subtitle().orEmpty()
}
