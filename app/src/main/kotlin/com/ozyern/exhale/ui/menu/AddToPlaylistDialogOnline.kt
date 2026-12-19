/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.menu

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import org.koin.androidx.compose.koinViewModel
import com.music.innertube.SearchFilter
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.ozyern.exhale.LocalDatabase
import com.ozyern.exhale.LocalSyncUtils
import com.ozyern.exhale.R
import com.ozyern.exhale.db.entities.Song
import com.ozyern.exhale.models.toMediaMetadata
import com.ozyern.exhale.ui.component.CreatePlaylistDialog
import com.ozyern.exhale.ui.component.ListItem
import com.ozyern.exhale.utils.reportException
import com.ozyern.exhale.viewmodels.PlaylistsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable

@Composable
fun AddToPlaylistDialogOnline(
    isVisible: Boolean,
    allowSyncing: Boolean = true,
    initialTextFieldValue: String? = null,
    songs: SnapshotStateList<Song>, // list of song ids. Songs should be inserted to database in this function.
    onDismiss: () -> Unit,
    onProgressStart: (Boolean) -> Unit,
    onPercentageChange: (Int) -> Unit,
    viewModel: PlaylistsViewModel = koinViewModel()
) {
    val database = LocalDatabase.current.get()
    val syncUtils = LocalSyncUtils.current.get()
    val coroutineScope = rememberCoroutineScope()
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()

    var showCreatePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }


    if (isVisible) {
        PlaylistPickerSheet(
            playlists = playlists,
            onCreate = { showCreatePlaylistDialog = true },
            onPick = { playlist ->
                coroutineScope.launch(Dispatchers.IO) {
                    onDismiss()
                    val songsTot = songs.count().toDouble()
                    var  songsIdx = 0.toDouble()
                    onProgressStart(true)
                    songs.reversed().forEach{
                            song ->
                        var allArtists = ""
                        song.artists.forEach {
                                artist ->
                            allArtists += " ${URLDecoder.decode(artist.name, StandardCharsets.UTF_8.toString())}"
                        }
                        val query = "${song.title} - $allArtists"

                        coroutineScope.launch {
                            try {
                                YouTube.search(query, SearchFilter.FILTER_SONG)
                                    .onSuccess { result ->
                                        val items = result.items.distinctBy { it.id }
                                        if (items.isNotEmpty()) {
                                            // Use this coroutine's result directly; a shared map
                                            // allowed concurrent searches to overwrite each other.
                                            val firstSong = items.firstOrNull() as? SongItem
                                            if (firstSong != null) {
                                                val firstSongMedia = firstSong.toMediaMetadata()
                                                val ids = listOf(firstSong.id)
                                                withContext(Dispatchers.IO) {
                                                    try {
                                                        database.insert(firstSongMedia)
                                                    } catch (e: Exception) {
                                                        Timber.tag("Exception inserting song in database:")
                                                            .e(e.toString())
                                                    }
                                                    viewModel.addSongs(playlist.id, ids)
                                                    syncUtils.uploadPlaylistToYouTube(playlist.id, ids)
                                                }
                                            }
                                        }
                                        songsIdx += 1
                                    }
                                    .onFailure {
                                        reportException(it)
                                        songsIdx += 1
                                    }

                                if (songsIdx.toInt() == songsTot.toInt() - 1) {
                                    onProgressStart(false)
                                }
                                onPercentageChange(((songsIdx / songsTot) * 100).toInt())

                            } catch (e: Exception){
                                Timber.tag("ERROR").v(e.toString())
                            }

                        }

                    }

                }
            },
            onDismiss = onDismiss,
            footer = {
                item {
                    ListItem(
                        modifier = Modifier.clickable {
                            coroutineScope.launch(Dispatchers.IO) {
                                onDismiss()
                                val songsTot = songs.count().toDouble()
                                var  songsIdx = 0.toDouble()
                                onProgressStart(true)
                                songs.reversed().forEach{
                                        song ->
                                    var allArtists = ""
                                    song.artists.forEach {
                                            artist ->
                                        allArtists += " ${URLDecoder.decode(artist.name, StandardCharsets.UTF_8.toString())}"
                                    }
                                    val query = "${song.title} - $allArtists"

                                    coroutineScope.launch {
                                        try {
                                            YouTube.search(query, SearchFilter.FILTER_SONG)
                                                .onSuccess { result ->
                                                    val items = result.items.distinctBy { it.id }
                                                    if (items.isNotEmpty()) {
                                                        // Same shared-map race as the add-to-playlist branch
                                                        // above — read this coroutine's own result directly.
                                                        val firstSong = items.firstOrNull() as? SongItem
                                                        if (firstSong != null) {
                                                            val firstSongMedia = firstSong.toMediaMetadata()
                                                            val firstSongEnt = firstSong.toMediaMetadata().toSongEntity()
                                                            withContext(Dispatchers.IO) {
                                                                try {
                                                                    database.insert(firstSongMedia)
                                                                    database.query {
                                                                        update(firstSongEnt.toggleLike())
                                                                    }
                                                                } catch (e: Exception) {
                                                                    Timber.tag("Exception inserting song in database:")
                                                                        .e(e.toString())
                                                                }
                                                            }
                                                        }
                                                    }
                                                    songsIdx += 1
                                                }
                                                .onFailure {
                                                    reportException(it)
                                                    songsIdx += 1
                                                }

                                            if (songsIdx.toInt() == songsTot.toInt() - 1) {
                                                onProgressStart(false)
                                            }
                                            onPercentageChange(((songsIdx / songsTot) * 100).toInt())

                                        } catch (e: Exception){
                                            Timber.tag("ERROR").v(e.toString())
                                        }

                                    }

                                }

                            }
                        },
                        title = stringResource(R.string.liked_songs),
                        thumbnailContent = {
                            Image(
                                painter = painterResource(id = R.drawable.favorite),
                                contentDescription = null,
                                modifier = Modifier.size(40.dp),
                                colorFilter = ColorFilter.tint(AppTheme.colorScheme.onBackground),
                            )
                        },
                        trailingContent = {}
                    )
                }

                item {
                    Text(
                        text = stringResource(R.string.playlist_add_local_to_synced_note),
                        fontSize = TextUnit(12F, TextUnitType.Sp),
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            },
        )
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            initialTextFieldValue = initialTextFieldValue,
            allowSyncing = allowSyncing
        )
    }

}
