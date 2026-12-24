/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.car

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.db.entities.LocalItem
import com.ozyern.exhale.db.entities.PlaylistEntity
import com.ozyern.exhale.extensions.toMediaItem
import com.ozyern.exhale.playback.queues.PlaybackSource
import com.ozyern.exhale.utils.foldForSearch
import kotlinx.coroutines.flow.first

/** Turns a [VoiceRequest] into songs: the user's own lists by name, then the ranked search, then the library. */
internal class VoiceResolver(private val database: MusicDatabase, private val library: CarLibrary) {

    suspend fun resolve(request: VoiceRequest): CarSelection? = when (request) {
        VoiceRequest.Anything -> anything()
        VoiceRequest.Favorites -> shuffled(PlaylistEntity.LIKED_PLAYLIST_ID)
        VoiceRequest.Downloads -> library.selection(CarNodes.child(CarNodes.DOWNLOADS, CarNodes.SHUFFLE_ALL))
        is VoiceRequest.Playlist -> ownPlaylist(request.name) ?: search(request.name) { it is PlaylistItem }
        is VoiceRequest.Artist -> search(request.name) { it is ArtistItem } ?: ownArtist(request.name)
        is VoiceRequest.Album -> ownAlbum(request.title) ?: search(named(request.title, request.artist)) { it is AlbumItem }
        is VoiceRequest.Track -> search(named(request.title, request.artist)) { it is SongItem }
        is VoiceRequest.Search -> ownPlaylist(request.query) ?: ownAlbum(request.query) ?: search(request.query)
    }

    private fun named(title: String, artist: String?) = listOfNotNull(title, artist).joinToString(" ")

    private suspend fun anything(): CarSelection? =
        shuffled(PlaylistEntity.LIKED_PLAYLIST_ID)
            ?: library.selection(CarNodes.child(CarNodes.LISTEN_AGAIN, CarNodes.SHUFFLE_ALL))
            ?: library.selection(CarNodes.child(CarNodes.SONG, CarNodes.SHUFFLE_ALL))

    private suspend fun shuffled(playlistId: String) =
        library.selection("${CarNodes.PLAYLIST}/$playlistId/${CarNodes.SHUFFLE_ALL}")

    private fun <T : LocalItem> List<T>.called(name: String): T? {
        val wanted = foldForSearch(name)
        return if (wanted.isEmpty()) null else firstOrNull { foldForSearch(it.title) == wanted }
    }

    private suspend fun ownPlaylist(name: String): CarSelection? =
        database.playlistsByCreateDateAsc().first().called(name)
            ?.let { library.selection("${CarNodes.PLAYLIST}/${it.id}/${CarNodes.PLAY_ALL}") }

    /** An album in the library with more than a stray song or two of it saved. */
    private suspend fun ownAlbum(title: String): CarSelection? =
        database.allSearchableAlbums().first().called(title)
            ?.let { library.selection("${CarNodes.ALBUM}/${it.id}/${CarNodes.PLAY_ALL}") }
            ?.takeIf { it.items.size >= WHOLE_ALBUM }

    private suspend fun ownArtist(name: String): CarSelection? =
        database.allSearchableArtists().first().called(name)
            ?.let { library.selection("${CarNodes.ARTIST}/${it.id}/${CarNodes.SHUFFLE_ALL}") }

    /** The best answer of the kind asked for, else the best of any kind. */
    private suspend fun search(query: String, wanted: (YTItem) -> Boolean = { true }): CarSelection? {
        val found = library.results(query)
        if (found != null) {
            val all = listOfNotNull(found.top) + found.artists + found.albums + found.songs + found.playlists + found.videos
            val best = listOfNotNull(found.top).firstOrNull(wanted) ?: all.firstOrNull(wanted) ?: all.firstOrNull()
            best?.let { play(it) }?.let { return it }
        }
        val own = library.inLibraryNow(query)
        if (own.isEmpty()) return ownArtist(query)
        return CarSelection(null, own.map { it.toMediaItem() }, source = PlaybackSource.SEARCH)
    }

    private suspend fun play(item: YTItem): CarSelection? {
        val (type, id) = when (item) {
            is SongItem -> return CarSelection(null, listOf(item.toMediaItem()), source = PlaybackSource.SEARCH, radio = true)
            is AlbumItem -> CarNodes.ONLINE_ALBUM to item.browseId
            is ArtistItem -> CarNodes.ONLINE_ARTIST to item.id
            is PlaylistItem -> CarNodes.ONLINE_PLAYLIST to item.id
            else -> return null
        }
        val songs = library.onlineSongs(type, id)
        return if (songs.isEmpty()) null else CarSelection(item.title, songs.map { it.toMediaItem() })
    }

    private companion object {
        const val WHOLE_ALBUM = 3
    }
}
