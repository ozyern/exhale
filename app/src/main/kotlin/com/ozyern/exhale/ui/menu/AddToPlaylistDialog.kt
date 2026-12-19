/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.menu

import androidx.compose.foundation.layout.size
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.compat.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import org.koin.androidx.compose.koinViewModel
import com.music.innertube.YouTube
import com.music.innertube.utils.parseCookieString
import com.ozyern.exhale.LocalDatabase
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.InnerTubeCookieKey
import com.ozyern.exhale.db.entities.Playlist
import com.ozyern.exhale.ui.component.CreatePlaylistDialog
import com.ozyern.exhale.ui.component.DefaultDialog
import com.ozyern.exhale.utils.rememberPreference
import com.ozyern.exhale.viewmodels.PlaylistsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable

@Composable
fun AddToPlaylistDialog(
    isVisible: Boolean,
    allowSyncing: Boolean = true,
    initialTextFieldValue: String? = null,
    onGetSong: suspend (Playlist) -> List<String>, // list of song ids. Songs should be inserted to database in this function.
    onDismiss: () -> Unit,
    viewModel: PlaylistsViewModel = koinViewModel()
) {
    val database = LocalDatabase.current.get()
    val coroutineScope = rememberCoroutineScope()
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    val (innerTubeCookie) = rememberPreference(InnerTubeCookieKey, "")
    val isLoggedIn = remember(innerTubeCookie) {
        "SAPISID" in parseCookieString(innerTubeCookie)
    }
    var showCreatePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    var showDuplicateDialog by remember {
        mutableStateOf(false)
    }
    var selectedPlaylistId by remember {
        mutableStateOf<String?>(null)
    }
    var songIds by remember {
        mutableStateOf<List<String>?>(null) // list is not saveable
    }
    var duplicates by remember {
        mutableStateOf(emptyList<String>())
    }

    if (isVisible) {
        PlaylistPickerSheet(
            playlists = playlists,
            onCreate = { showCreatePlaylistDialog = true },
            onPick = { playlist ->
                selectedPlaylistId = playlist.id
                coroutineScope.launch(Dispatchers.IO) {
                    val roomPlaylist = database.playlist(playlist.id).firstOrNull() ?: return@launch
                    val playlistSongIds = songIds ?: onGetSong(roomPlaylist).also { songIds = it }
                    duplicates = viewModel.duplicateSongIds(playlist.id, playlistSongIds)
                    if (duplicates.isNotEmpty()) {
                        showDuplicateDialog = true
                    } else {
                        onDismiss()
                        viewModel.addSongs(playlist.id, playlistSongIds)

                        roomPlaylist.playlist.browseId?.let { plist ->
                            playlistSongIds.forEach {
                                YouTube.addToPlaylist(plist, it)
                            }
                        }
                    }
                }
            },
            onDismiss = onDismiss,
        )
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            initialTextFieldValue = initialTextFieldValue,
            allowSyncing = allowSyncing,
            onPlaylistCreated = { playlistId ->
                coroutineScope.launch(Dispatchers.IO) {
                    val newPlaylist = database.playlist(playlistId).first() ?: return@launch
                    val ids = songIds ?: onGetSong(newPlaylist)
                    viewModel.addSongs(newPlaylist.id, ids)
                    // A synced playlist is empty on YouTube; without this the next sync drops the songs.
                    newPlaylist.playlist.browseId?.let { remote -> ids.forEach { YouTube.addToPlaylist(remote, it) } }
                    onDismiss()
                }
            }
        )
    }

    // duplicate songs warning
        if (showDuplicateDialog) {
            DefaultDialog(
                title = { Text(stringResource(R.string.duplicates)) },
                buttons = {
                    TextButton(
                        onClick = {
                            showDuplicateDialog = false
                        }
                    ) {
                        Text(stringResource(android.R.string.cancel))
                    }

                    TextButton(
                        onClick = {
                            showDuplicateDialog = false
                            onDismiss()
                            selectedPlaylistId?.let { playlistId ->
                                songIds?.let { playlistSongIds ->
                                    coroutineScope.launch(Dispatchers.IO) {
                                        viewModel.addSongs(
                                            playlistId,
                                            playlistSongIds.filterNot { it in duplicates },
                                        )
                                    }
                                }
                            }
                        }
                    ) {
                        Text(stringResource(R.string.skip_duplicates))
                    }

                    TextButton(
                        onClick = {
                            showDuplicateDialog = false
                            onDismiss()
                            selectedPlaylistId?.let { playlistId ->
                                songIds?.let { playlistSongIds ->
                                    coroutineScope.launch(Dispatchers.IO) {
                                        viewModel.addSongs(playlistId, playlistSongIds)
                                    }
                                }
                            }
                        }
                    ) {
                        Text(stringResource(R.string.add_anyway))
                    }
                },
                onDismiss = {
                    showDuplicateDialog = false
                }
            ) {
                Text(
                    text = if (duplicates.size == 1) {
                        stringResource(R.string.duplicates_description_single)
                    } else {
                        stringResource(R.string.duplicates_description_multiple, duplicates.size)
                    },
                    textAlign = TextAlign.Start,
                    modifier = Modifier.align(Alignment.Start)
                )
            }
        }
}
