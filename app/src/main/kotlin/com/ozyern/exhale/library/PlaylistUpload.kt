/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.library

import com.music.innertube.YouTube
import com.ozyern.exhale.utils.reportException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Uploads a local playlist to YouTube Music: creates the remote playlist, links the local row to it
 * (so it syncs from then on and shows up in Exhale for Windows), then adds each song in order.
 *
 * [onProgress] gets the number of songs handled so far. Returns how many songs were added.
 * Throws when the remote playlist can't be created; per-song failures are reported and skipped.
 */
suspend fun uploadPlaylistToYouTube(
    playlistId: String,
    name: String,
    songIds: List<String>,
    playlistCommands: PlaylistCommands,
    onProgress: suspend (Int) -> Unit = {},
): Int = withContext(Dispatchers.IO) {
    val browseId = createRemotePlaylistWithRetry(name)
    playlistCommands.linkPlaylistToRemote(playlistId, browseId)
    var added = 0
    songIds.forEachIndexed { index, songId ->
        val result = YouTube.addToPlaylist(browseId, songId)
        if (result.isSuccess) added++ else result.exceptionOrNull()?.let(::reportException)
        onProgress(index + 1)
        delay(200)
    }
    added
}

private suspend fun createRemotePlaylistWithRetry(name: String): String {
    var attempts = 0
    while (true) {
        try {
            return YouTube.createPlaylist(name)
        } catch (e: Exception) {
            attempts++
            if (attempts >= 3) throw e
            delay(1000)
        }
    }
}
