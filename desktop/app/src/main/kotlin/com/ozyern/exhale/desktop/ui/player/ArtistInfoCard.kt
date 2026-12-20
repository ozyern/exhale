/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.AppleArtistArt
import com.ozyern.exhale.desktop.data.AppleArtistArtRepository
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.LoadingRing
import com.ozyern.exhale.desktop.ui.LocalNavigator
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.lineIcon
import com.ozyern.exhale.desktop.ui.pages.isVideos
import com.ozyern.exhale.desktop.ui.pages.latestRelease
import com.ozyern.exhale.desktop.ui.playNow
import com.ozyern.exhale.desktop.ui.pressScale
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.AlbumReleaseType
import com.ozyern.exhale.innertube.models.Artist
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.pages.ArtistPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF17141A)

/** Who is singing: their photo melting into a pale card in its own colour, their newest release and top songs. */
@Composable
internal fun ArtistInfoCard(state: PlayerState, player: DesktopPlayer, onClose: () -> Unit, modifier: Modifier) {
    val artist = state.current?.artists?.firstOrNull()
    var page by remember(artist) { mutableStateOf<Result<ArtistPage>?>(null) }
    var art by remember(artist) { mutableStateOf<AppleArtistArt?>(artist?.name?.let(AppleArtistArtRepository::cached)) }
    LaunchedEffect(artist) { page = artist?.let { withContext(Dispatchers.IO) { runCatching { fetch(it) } } } ?: Result.failure(IllegalStateException("No artist")) }
    LaunchedEffect(artist) { if (artist != null) runCatching { AppleArtistArtRepository.artFor(artist.name) }.getOrNull()?.let { art = it } }

    // The card takes the photo's own ground, kept pale enough that it is always dark type on light.
    val ground by animateColorAsState(pale(art?.let { Color(it.background) } ?: Color(0xFFB9ACC4)), tween(400), label = "artist_card")
    val shape = RoundedCornerShape(34.dp)
    val found = page?.getOrNull()
    val nav = LocalNavigator.current

    Box(modifier.shadow(30.dp, shape).clip(shape).background(ground).clickable(remember { MutableInteractionSource() }, indication = null) { }) {
        if (found == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (page == null) LoadingRing(Modifier.size(30.dp), color = Ink.copy(alpha = 0.6f), stroke = 2.5.dp)
                else Text("Nothing found for this artist.", style = stageType(14.sp, FontWeight.Medium), color = Ink.copy(alpha = 0.6f), textAlign = TextAlign.Center)
            }
        } else {
            val sections = remember(found) { found.sections.filter { it.items.isNotEmpty() } }
            val songs = remember(sections) { sections.firstOrNull { s -> s.items.all { it is SongItem } && !s.isVideos() }?.items?.filterIsInstance<SongItem>().orEmpty() }
            val latest = remember(sections) { latestRelease(sections) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 18.dp)) {
                item(key = "photo") { Photo(found.artist, art, ground) }
                item(key = "actions") {
                    val theirs = state.current?.artists.orEmpty().any { it.id != null && it.id == found.artist.id }
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(17.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        CardButton(NavIcons.Info, "Open the artist's page", 35.dp, 20.dp, Ink.copy(alpha = 0.09f), Ink) { nav?.openArtist?.invoke(found.artist.id, found.artist.title, found.artist.thumbnail) }
                        CardButton(if (theirs && state.isPlaying) TransportIcons.Pause else TransportIcons.Play, if (theirs && state.isPlaying) "Pause" else "Play", 50.dp, 26.dp, Ink, Color.White) {
                            if (theirs) player.togglePlayPause() else if (songs.isNotEmpty()) player.play(songs, 0) else player.playNow(found.artist)
                        }
                        CardButton(TransportIcons.Shuffle, "Shuffle", 35.dp, 18.dp, Ink.copy(alpha = 0.09f), Ink) {
                            player.playItem(if (found.artist.shuffleEndpoint != null) found.artist.copy(radioEndpoint = null) else found.artist)
                        }
                    }
                }
                if (latest != null) item(key = "latest") { Latest(latest, onOpen = { nav?.openAlbum?.invoke(latest.id, latest.title, latest.thumbnail) }, onPlay = { player.playNow(latest) }) }
                if (songs.isNotEmpty()) {
                    item(key = "title") { Text("Top Songs", style = stageType(16.sp, FontWeight.Bold), color = Ink, modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp)) }
                    items(songs, key = { it.id }) { song ->
                        SongLine(song, found.artist.title, current = song.id == state.current?.id) {
                            if (song.id == state.current?.id) player.togglePlayPause() else player.play(songs, songs.indexOf(song))
                        }
                    }
                }
            }
        }
        CardButton(Cross, "Close", 30.dp, 13.dp, Color.Black.copy(alpha = 0.5f), Color.White, Modifier.align(Alignment.TopEnd).padding(11.dp), onClose)
    }
}

/** [color] lifted only as far as dark type needs; one that is nearly white comes back down so the card has an edge. */
private fun pale(color: Color): Color {
    val light = color.luminance()
    return when {
        light > 0.84f -> lerp(color, Color(0xFFDCD2E0), 0.45f)
        else -> lerp(color, Color.White, ((0.90f - light) / (1f - light)).coerceIn(0f, 0.9f))
    }
}

/** Songs from files and other catalogues name an artist without saying which page is theirs. */
private suspend fun fetch(artist: Artist): ArtistPage {
    val id = artist.id?.takeIf { it.startsWith("UC") || it.startsWith("MPLA") }
        ?: YouTube.search(artist.name, YouTube.SearchFilter.FILTER_ARTIST).getOrThrow().items
            .filterIsInstance<ArtistItem>().first { it.title.equals(artist.name, ignoreCase = true) }.id
    return YouTube.artist(id).getOrThrow()
}

@Composable
private fun Photo(artist: ArtistItem, art: AppleArtistArt?, ground: Color) {
    Box(Modifier.fillMaxWidth().aspectRatio(472f / 298f)) {
        AsyncImage(
            art?.heroUrl ?: artist.thumbnail?.resizedThumbnail(960),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize().padding(bottom = 18.dp),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.48f to ground.copy(alpha = 0f), 0.70f to ground.copy(alpha = 0.55f), 0.84f to ground, 1f to ground)))
        Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(artist.title, style = stageType(25.sp, FontWeight.Bold), color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            (artist.monthlyListenerCountText ?: artist.subscriberCountText)?.let {
                Text(it, style = stageType(11.5.sp, FontWeight.Medium), color = Ink.copy(alpha = 0.85f), maxLines = 1)
            }
        }
    }
}

@Composable
private fun Latest(album: AlbumItem, onOpen: () -> Unit, onPlay: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Ink.copy(alpha = 0.08f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
            .padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(album.thumbnail.resizedThumbnail(226), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(58.dp).clip(RoundedCornerShape(8.dp)))
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            album.year?.let { Text("$it", style = stageType(11.5.sp, FontWeight.Normal), color = Ink.copy(alpha = 0.75f)) }
            Text(album.title, style = stageType(13.5.sp, FontWeight.SemiBold), color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                when (album.releaseType) {
                    AlbumReleaseType.SINGLE -> "Single"
                    AlbumReleaseType.EP -> "EP"
                    else -> "Album"
                },
                style = stageType(11.5.sp, FontWeight.Normal), color = Ink.copy(alpha = 0.75f),
            )
        }
        Spacer(Modifier.width(10.dp))
        CardButton(TransportIcons.Play, "Play ${album.title}", 31.dp, 15.dp, Ink.copy(alpha = 0.1f), Ink, onClick = onPlay)
    }
}

@Composable
private fun SongLine(song: SongItem, artist: String, current: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .height(54.dp)
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Ink.copy(alpha = if (hovered) 0.06f else 0f))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(song.thumbnail.resizedThumbnail(120), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(39.dp).clip(RoundedCornerShape(6.dp)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(song.title, style = stageType(13.5.sp, FontWeight.SemiBold), color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (song.explicit) {
                    Spacer(Modifier.width(5.dp))
                    ExplicitBadge(10.dp, Ink.copy(alpha = 0.85f), Color.White)
                }
            }
            val others = song.artists.filterNot { it.name.equals(artist, ignoreCase = true) }.joinToString { it.name }
            Text(song.album?.name ?: others.ifBlank { artist }, style = stageType(11.5.sp, FontWeight.Normal), color = Ink.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (current) {
            Spacer(Modifier.width(8.dp))
            Icon(TransportIcons.VolumeUp, "Playing", tint = Ink, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun CardButton(icon: ImageVector, description: String, side: Dp, glyph: Dp, plate: Color, ink: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val scale by pressScale(pressed, hovered, pressedScale = 0.88f, hoverScale = 1.06f)
    Box(
        modifier
            .size(side)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(plate)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = ink, modifier = Modifier.size(glyph))
    }
}

private val Cross: ImageVector by lazy { lineIcon("Exhale.Cross", "M4.5,4.5L19.5,19.5M19.5,4.5L4.5,19.5", 3f) }
