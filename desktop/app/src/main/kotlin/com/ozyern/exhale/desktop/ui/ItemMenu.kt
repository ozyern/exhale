/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.Pin
import com.ozyern.exhale.desktop.data.ShareLinks
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.PlaylistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem
import com.ozyern.exhale.innertube.utils.completed
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LocalItemMenu = staticCompositionLocalOf<((YTItem) -> Unit)?> { null }

/** The menu of whatever under the pointer was right-clicked: one for the whole window, so cards carry none. */
@Composable
fun ItemMenuHost(player: DesktopPlayer, content: @Composable () -> Unit) {
    var item by remember { mutableStateOf<YTItem?>(null) }
    var expanded by remember { mutableStateOf(false) }
    val open = remember<(YTItem) -> Unit> { { item = it; expanded = true } }
    CompositionLocalProvider(LocalItemMenu provides open) {
        content()
        item?.let { ItemActionsMenu(it, player, expanded, onDismiss = { expanded = false }) }
    }
}

/** Right-click opens [item]'s menu where the pointer is. */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.itemMenu(item: YTItem?): Modifier = composed {
    val open = LocalItemMenu.current
    val current by rememberUpdatedState(item)
    if (open == null) return@composed this
    onPointerEvent(PointerEventType.Press) { event -> if (event.buttons.isSecondaryPressed) current?.let(open) }
}

/** The ⋯ menu of any kind of item: a song's own, or play, queue, share and pin for a collection. */
@Composable
fun ItemActionsMenu(item: YTItem, player: DesktopPlayer, expanded: Boolean, onDismiss: () -> Unit) {
    if (item is SongItem) return SongActionsMenu(item, player, expanded, onDismiss)
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val artists = (item as? AlbumItem)?.artists.orEmpty().withPages()
    var choosing by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(expanded) { if (!expanded) choosing = false }
    OptionsMenu(expanded = expanded, onDismiss = onDismiss) {
        if (choosing) {
            ArtistChoice(artists, onBack = { choosing = false }, onDone = onDismiss)
            return@OptionsMenu
        }
        fun withSongs(act: (List<SongItem>) -> Unit) {
            scope.withSongsOf(item, act)
            onDismiss()
        }
        if (item !is ArtistItem) {
            OptionsMenuRow("Play", OptionsIcons.Play) { withSongs { player.play(it, 0) } }
            OptionsMenuRow("Shuffle", OptionsIcons.Shuffle) { withSongs { player.play(it.shuffled(), 0) } }
            OptionsMenuRow("Play next", OptionsIcons.PlayNext) { withSongs(player::playNext) }
            OptionsMenuRow("Add to queue", OptionsIcons.Queue) { withSongs(player::addToQueue) }
            OptionsMenuRow("Download", NavIcons.Download) { withSongs(com.ozyern.exhale.desktop.player.Downloads::add) }
        }
        val pin = remember(item.id) { pinOf(item) }
        val pinned = remember(item.id, expanded) { DesktopPrefs.isPinned(pin.id) }
        OptionsMenuRow(if (pinned) "Unpin" else "Pin", OptionsIcons.Pin) {
            DesktopPrefs.togglePin(pin)
            onDismiss()
        }
        OptionsMenuRow("Share", OptionsIcons.Share) {
            val link = when (item) {
                is AlbumItem -> ShareLinks.album(item.playlistId)
                is ArtistItem -> ShareLinks.artist(item.id)
                else -> ShareLinks.playlist(item.id)
            }
            runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(link), null) }
            onDismiss()
        }
        when (item) {
            is ArtistItem -> OptionsMenuRow("View artist", OptionsIcons.Artist) { nav?.openArtist(item.id, item.title, item.thumbnail); onDismiss() }
            is AlbumItem -> {
                OptionsMenuRow("View album", OptionsIcons.Album) { nav?.openAlbum(item.id, item.title, item.thumbnail); onDismiss() }
                artists.firstOrNull()?.let { artist ->
                    OptionsMenuRow("View artist", OptionsIcons.Artist) {
                        if (artists.size > 1) {
                            choosing = true
                        } else {
                            nav?.openArtist(artist.id!!, artist.name, null)
                            onDismiss()
                        }
                    }
                }
            }
            else -> Unit
        }
    }
}

private fun pinOf(item: YTItem): Pin = when (item) {
    is AlbumItem -> Pin(Pin.Kind.Album, item.id, item.title, item.artists?.joinToString { it.name }, item.thumbnail)
    is ArtistItem -> Pin(Pin.Kind.Artist, item.id, item.title, null, item.thumbnail)
    is PlaylistItem -> Pin(Pin.Kind.Playlist, item.id, item.title, item.author?.name, item.thumbnail)
    else -> Pin(Pin.Kind.Song, item.id, item.title, null, item.thumbnail)
}

internal fun CoroutineScope.withSongsOf(item: YTItem, act: (List<SongItem>) -> Unit) = launch {
    val songs = withContext(Dispatchers.IO) {
        when (item) {
            is AlbumItem -> YouTube.album(item.id).getOrNull()?.songs
            is PlaylistItem -> YouTube.playlist(item.id).completed().getOrNull()?.songs
            is ArtistItem -> YouTube.artist(item.id).getOrNull()?.sections?.firstOrNull { it.items.firstOrNull() is SongItem }?.items?.filterIsInstance<SongItem>()
            else -> null
        }
    }.orEmpty()
    if (songs.isNotEmpty()) act(songs)
}
