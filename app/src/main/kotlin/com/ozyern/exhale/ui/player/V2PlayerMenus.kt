/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.player

import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import com.composables.sfsymbols.SfSymbol
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.component.MoreMenuItem

/**
 * The Now Playing ellipsis menu's rows, as DrizL Music's floating popup has them: what a listener
 * reaches for mid-song, then More options for every other player action (holding the button goes there too). Shown
 * by the app's glass menu host, which samples the open player, so each row closes it, then acts.
 */
@Composable
private fun V2OptionsMenuRows(
    close: () -> Unit,
    onViewAlbum: (() -> Unit)?,
    onAddToPlaylist: () -> Unit,
    sleepTimerLabel: String?,
    onOpenSleepTimer: () -> Unit,
    watchingVideo: Boolean,
    /** Null when the song has no music video to switch to. */
    onToggleVideo: (() -> Unit)?,
    /** Looks the song's video up instead; null for a file on the device. */
    onSearchVideo: (() -> Unit)?,
    onMore: () -> Unit,
) {
    fun closeThen(action: () -> Unit): () -> Unit = { close(); action() }
    onViewAlbum?.let {
        MoreMenuItem(com.ozyern.exhale.ui.component.MenuGlyphs.Disc, stringResource(R.string.view_album), closeThen(it))
    }
    MoreMenuItem(com.ozyern.exhale.ui.component.MenuGlyphs.Playlist, stringResource(R.string.add_to_playlist), closeThen(onAddToPlaylist))
    MoreMenuItem(
        "timer",
        if (sleepTimerLabel == null) stringResource(R.string.sleep_timer) else "${stringResource(R.string.sleep_timer)} · $sleepTimerLabel",
        closeThen(onOpenSleepTimer),
    )
    onToggleVideo?.let {
        MoreMenuItem(
            if (watchingVideo) "music.note.list" else "play.rectangle.fill",
            stringResource(if (watchingVideo) R.string.v2_menu_show_song else R.string.v2_menu_watch_video),
            closeThen(it),
        )
    } ?: onSearchVideo?.let {
        MoreMenuItem("play.rectangle.fill", stringResource(R.string.v2_menu_search_video), closeThen(it))
    }
    MoreMenuItem("ellipsis.circle", stringResource(R.string.more_options), closeThen(onMore))
}

/**
 * Everything behind V2's ellipsis: the floating menu and the add-to-playlist dialog. Owns its own
 * state so each call site is one line plus an `expanded` flag, which it hands straight back
 * ([onDismiss]) once the menu host has the menu.
 */
@Composable
fun V2OptionsMenuHost(
    expanded: Boolean,
    onDismiss: () -> Unit,
    mediaMetadata: com.ozyern.exhale.models.MediaMetadata,
    navController: androidx.navigation.NavController,
    playerBottomSheetState: com.ozyern.exhale.ui.component.BottomSheetState,
    onMore: () -> Unit,
    sleepTimerLabel: () -> String?,
    onOpenSleepTimer: () -> Unit,
    watchingVideo: Boolean = false,
    onToggleVideo: (() -> Unit)? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val database = com.ozyern.exhale.LocalDatabase.current.get()
    val menuState = com.ozyern.exhale.ui.component.LocalMenuState.current
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    var showAddToPlaylist by remember { mutableStateOf(false) }

    if (expanded) {
        val label = sleepTimerLabel()
        val onViewAlbum = mediaMetadata.album?.let { album ->
            {
                navController.navigate("album/${album.id}")
                playerBottomSheetState.collapseSoft()
            }
        }
        val onSearchVideo: (() -> Unit)? = if (mediaMetadata.isLocalFile) null else {
            {
                val query = "${mediaMetadata.title} ${mediaMetadata.artists.joinToString(" ") { it.name }}"
                navController.navigate("search/${android.net.Uri.encode(query)}")
                playerBottomSheetState.collapseSoft()
            }
        }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            menuState.showQuick {
                V2OptionsMenuRows(
                    close = menuState::dismiss,
                    onViewAlbum = onViewAlbum,
                    onAddToPlaylist = { showAddToPlaylist = true },
                    sleepTimerLabel = label,
                    onOpenSleepTimer = onOpenSleepTimer,
                    watchingVideo = watchingVideo,
                    onToggleVideo = onToggleVideo,
                    onSearchVideo = onSearchVideo,
                    onMore = onMore,
                )
            }
            onDismiss()
        }
    }
    com.ozyern.exhale.ui.menu.AddToPlaylistDialog(
        isVisible = showAddToPlaylist,
        onGetSong = { playlist ->
            database.transaction { insert(mediaMetadata) }
            coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                playlist.playlist.browseId?.let { com.music.innertube.YouTube.addToPlaylist(it, mediaMetadata.id) }
            }
            listOf(mediaMetadata.id)
        },
        onDismiss = { showAddToPlaylist = false },
    )
}

/**
 * The output button's glyph while another device plays this player's music: a computer for the
 * paired PC, a watch while the watch is the speaker. Null while the sound is on this phone.
 */
@Composable
internal fun rememberRemoteOutputSymbol(): String? {
    val pc by com.ozyern.exhale.phoneconnect.PcMirror.device.collectAsState()
    val onWatch by com.ozyern.exhale.wear.WatchHandoff.onWatch.collectAsState()
    // sf() throws on a name the bundled set lacks, so each falls back along its list.
    return when {
        pc != null -> listOf("desktopcomputer", "laptopcomputer", "display").firstOrNull { SfSymbol.named(it) != null }
        onWatch -> listOf("applewatch", "applewatch.radiowaves.left.and.right").firstOrNull { SfSymbol.named(it) != null }
        else -> null
    }
}
