/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import com.ozyern.exhale.desktop.player.Downloads
import com.ozyern.exhale.desktop.player.DownloadState
import com.ozyern.exhale.desktop.player.OpenFlacSongs
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.ozyern.exhale.desktop.data.AccountSession
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.Artist
import com.ozyern.exhale.innertube.models.PlaylistItem
import com.ozyern.exhale.innertube.utils.completed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.Pin
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.innertube.models.SongItem
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/**
 * What you can do with a song without opening it, laid out as the Android app's ⋯ menu: the song with
 * its heart at the head, Play next / Add / Share across the top, then Start radio and Add to queue,
 * Pin, and the ways to its artist and album. Right-click any song, or use the ⋯ that appears under the
 * pointer.
 */
@Composable
fun SongActionsMenu(song: SongItem, player: DesktopPlayer, expanded: Boolean, onDismiss: () -> Unit) {
    val nav = LocalNavigator.current
    val artists = song.artists.withPages()
    var picking by remember(song.id) { mutableStateOf(false) }
    var choosing by remember(song.id) { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (!expanded) {
            picking = false
            choosing = false
        }
    }
    OptionsMenu(expanded = expanded, onDismiss = onDismiss) {
        var liked by remember(song.id, expanded) { mutableStateOf(DesktopPrefs.isFavorite(song.id)) }
        if (picking) {
            PlaylistPicker(song, onBack = { picking = false }, onDone = onDismiss)
            return@OptionsMenu
        }
        if (choosing) {
            ArtistChoice(artists, onBack = { choosing = false }, onDone = onDismiss)
            return@OptionsMenu
        }
        OptionsHeader(liked) {
            DesktopPrefs.toggleFavorite(song)
            liked = !liked
        }
        OptionsQuickActions(
            listOf(
                OptionsAction(OptionsIcons.PlayNext, "Play next") {
                    player.playNext(song)
                    onDismiss()
                },
                // Android's Add puts the song in one of your playlists; that needs an account.
                OptionsAction(OptionsIcons.Add, "Add to playlist", enabled = AccountSession.isSignedIn) { picking = true },
                OptionsAction(OptionsIcons.Share, "Share") {
                    copyToClipboard(com.ozyern.exhale.desktop.data.ShareLinks.song(song.id))
                    onDismiss()
                },
            ),
        )
        OptionsGroup(
            listOf(
                OptionsItem(OptionsIcons.Radio, "Start radio") {
                    player.startRadio(song)
                    onDismiss()
                },
                OptionsItem(OptionsIcons.Queue, "Add to queue") {
                    player.addToQueue(song)
                    onDismiss()
                },
            ),
        )
        DownloadRow(listOf(song), onDismiss)
        val pinned = remember(song.id, expanded) { DesktopPrefs.isPinned(song.id) }
        OptionsGroup(
            listOf(
                OptionsItem(OptionsIcons.Pin, if (pinned) "Unpin" else "Pin") {
                    DesktopPrefs.togglePin(Pin(Pin.Kind.Song, song.id, song.title, song.artists.joinToString { it.name }.ifBlank { null }, song.thumbnail))
                    onDismiss()
                },
            ),
        )
        val album = song.album
        if (nav != null) {
            OptionsGroup(
                listOfNotNull(
                    artists.firstOrNull()?.let {
                        OptionsItem(OptionsIcons.Artist, "View artist") {
                            if (artists.size > 1) {
                                choosing = true
                            } else {
                                nav.openArtist(it.id!!, it.name, null)
                                onDismiss()
                            }
                        }
                    },
                    album?.let {
                        OptionsItem(OptionsIcons.Album, "View album") {
                            nav.openAlbum(it.id, it.name, song.thumbnail)
                            onDismiss()
                        }
                    },
                ),
            )
        }
    }
}

/**
 * Add, in place: your own playlists listed in the panel, as Android's playlist chooser lists them,
 * with a way back to the menu at the top.
 */
@Composable
private fun PlaylistPicker(song: SongItem, onBack: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val playlists by produceState<List<PlaylistItem>?>(null) {
        value = withContext(Dispatchers.IO) {
            YouTube.library("FEmusic_liked_playlists").completed().getOrNull()?.items.orEmpty()
                .filterIsInstance<PlaylistItem>()
                .filter { it.isEditable && it.id.isNotBlank() }
        }
    }
    var adding by remember { mutableStateOf<String?>(null) }
    OptionsGroup(
        buildList {
            add(OptionsItem(NavIcons.Back, "Back", onClick = onBack))
            playlists?.forEach { playlist ->
                add(
                    OptionsItem(OptionsIcons.Queue, if (adding == playlist.id) "Adding…" else playlist.title) {
                        if (adding != null) return@OptionsItem
                        adding = playlist.id
                        scope.launch {
                            withContext(Dispatchers.IO) { YouTube.addToPlaylist(playlist.id, song.id) }
                            adding = null
                            onDone()
                        }
                    },
                )
            }
        },
    )
    when {
        playlists == null -> OptionsNote("Loading your playlists…")
        playlists!!.isEmpty() -> OptionsNote("You don't have any playlists you can add to.")
    }
}

@Composable
private fun OptionsNote(text: String) {
    Text(text, fontSize = 12.sp, color = OptionsMenuStyle.SecondaryLabel, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
}

private fun copyToClipboard(text: String) {
    runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
}

/** The artists who have a page of their own, each once. */
internal fun List<Artist>.withPages(): List<Artist> = filter { it.id != null }.distinctBy { it.id }

/** Which of a song's artists to open, in place of the menu that asked. */
@Composable
internal fun ArtistChoice(artists: List<Artist>, onBack: () -> Unit, onDone: () -> Unit) {
    val nav = LocalNavigator.current
    OptionsGroup(
        listOf(OptionsItem(NavIcons.Back, "Back", onClick = onBack)) + artists.map { artist ->
            OptionsItem(OptionsIcons.Artist, artist.name) {
                nav?.openArtist?.invoke(artist.id!!, artist.name, null)
                onDone()
            }
        },
    )
}

/** Keep these songs on this PC, or let them go again. */
@Composable
internal fun DownloadRow(songs: List<SongItem>, onDismiss: () -> Unit) {
    val all by Downloads.all.collectAsState()
    val wanted = songs.filterNot { OpenFlacSongs.isFlacId(it.id) }
    if (wanted.isEmpty()) return
    val kept = all.associateBy { it.id }
    val missing = wanted.filter { kept[it.id].let { d -> d == null || d.state == DownloadState.FAILED } }
    val coming = wanted.any { kept[it.id]?.state in setOf(DownloadState.WAITING, DownloadState.RUNNING) }
    val title = when {
        missing.isNotEmpty() -> "Download"
        coming -> "Cancel download"
        else -> "Remove download"
    }
    OptionsMenuRow(title, if (missing.isNotEmpty()) NavIcons.Download else NavIcons.Delete) {
        if (missing.isNotEmpty()) Downloads.add(missing) else wanted.forEach { Downloads.remove(it.id) }
        onDismiss()
    }
}

/**
 * The ⋯ on an album or playlist page, in the same Android layout as a song's: the collection at the
 * head, Play next / Shuffle / Share across the top, then Add to queue, Pin, and its artist.
 */
@Composable
fun CollectionActionsMenu(
    songs: List<SongItem>,
    pin: Pin?,
    artists: List<Artist>,
    link: String?,
    player: DesktopPlayer,
    expanded: Boolean,
    onDismiss: () -> Unit,
) {
    val nav = LocalNavigator.current
    val canPlay = songs.isNotEmpty()
    val pages = artists.withPages()
    var choosing by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) { if (!expanded) choosing = false }
    OptionsMenu(expanded = expanded, onDismiss = onDismiss) {
        if (choosing) {
            ArtistChoice(pages, onBack = { choosing = false }, onDone = onDismiss)
            return@OptionsMenu
        }
        OptionsQuickActions(
            listOf(
                OptionsAction(OptionsIcons.PlayNext, "Play next", enabled = canPlay) {
                    player.playNext(songs)
                    onDismiss()
                },
                OptionsAction(OptionsIcons.Shuffle, "Shuffle", enabled = canPlay) {
                    player.play(songs.shuffled(), 0)
                    onDismiss()
                },
                OptionsAction(OptionsIcons.Share, "Share", enabled = link != null) {
                    link?.let(::copyToClipboard)
                    onDismiss()
                },
            ),
        )
        OptionsGroup(
            listOfNotNull(
                if (canPlay) {
                    OptionsItem(OptionsIcons.Queue, "Add to queue") {
                        player.addToQueue(songs)
                        onDismiss()
                    }
                } else {
                    null
                },
                pin?.let {
                    val pinned = remember(it.id, expanded) { DesktopPrefs.isPinned(it.id) }
                    OptionsItem(OptionsIcons.Pin, if (pinned) "Unpin" else "Pin") {
                        DesktopPrefs.togglePin(it)
                        onDismiss()
                    }
                },
            ),
        )
        if (canPlay) DownloadRow(songs, onDismiss)
        val artist = pages.firstOrNull()
        if (nav != null && artist != null) {
            OptionsGroup(
                listOf(
                    OptionsItem(OptionsIcons.Artist, "View artist") {
                        if (pages.size > 1) {
                            choosing = true
                        } else {
                            nav.openArtist(artist.id!!, artist.name, null)
                            onDismiss()
                        }
                    },
                ),
            )
        }
    }
}
