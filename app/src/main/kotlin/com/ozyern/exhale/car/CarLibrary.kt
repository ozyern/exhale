/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.car

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.SongSortType
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.db.entities.Album
import com.ozyern.exhale.db.entities.Artist
import com.ozyern.exhale.db.entities.Playlist
import com.ozyern.exhale.db.entities.PlaylistEntity
import com.ozyern.exhale.db.entities.Song
import com.ozyern.exhale.extensions.toMediaItem
import com.ozyern.exhale.playback.queues.PlaybackSource
import com.ozyern.exhale.search.CatalogueResults
import com.ozyern.exhale.search.CatalogueSearch
import com.ozyern.exhale.search.ContentFilters
import com.ozyern.exhale.ui.screens.words
import com.ozyern.exhale.utils.RequestCache
import com.ozyern.exhale.viewmodels.TopPick
import com.ozyern.exhale.viewmodels.TopPickKind
import com.ozyern.exhale.viewmodels.TopPicks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.File

/** Songs to play, in order, and where to start. [radio] keeps similar songs coming after them. */
internal data class CarSelection(
    val title: String?,
    val items: List<MediaItem>,
    val index: Int = 0,
    val positionMs: Long = C.TIME_UNSET,
    val source: PlaybackSource = PlaybackSource.COLLECTION,
    val radio: Boolean = false,
)

/** What is on the phone and plays with no signal. */
internal interface OfflineSongs {
    fun downloadedIds(): Set<String>

    suspend fun cached(): List<Song>
}

/**
 * The car's four tabs and everything under them. Lists come from the phone's own library; the few that
 * need the network have a short limit and are left out when it runs over.
 */
@OptIn(UnstableApi::class)
internal class CarLibrary(
    private val context: Context,
    private val database: MusicDatabase,
    private val offline: OfflineSongs,
    private val search: CatalogueSearch,
    private val online: () -> Boolean,
) {
    private val playlists = RequestCache<List<PlaylistItem>>(maxSize = 1, ttlMs = MIXES_TTL_MS)
    private val songLists = RequestCache<List<SongItem>>(maxSize = 24, ttlMs = MIXES_TTL_MS)
    private val searches = RequestCache<CatalogueResults>(maxSize = 12, ttlMs = MIXES_TTL_MS)

    fun root(): MediaItem = MediaItem.Builder()
        .setMediaId(CarNodes.ROOT)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(context.getString(R.string.app_name))
                .setIsPlayable(false)
                .setIsBrowsable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build(),
        ).build()

    fun tabs(): List<MediaItem> = listOf(
        folder(CarNodes.HOME, R.string.home, R.drawable.car_home, playable = GRID),
        folder(CarNodes.LIBRARY, R.string.filter_library, R.drawable.car_library),
        folder(CarNodes.DOWNLOADS, R.string.car_downloads, R.drawable.car_download),
        folder(CarNodes.QUEUE, R.string.queue, R.drawable.car_queue),
    )

    /** [upNext] is read from the player by the caller, which owns the thread it lives on. */
    suspend fun children(parentId: String, upNext: suspend () -> List<IndexedValue<MediaItem>>): List<MediaItem> {
        val node = CarNodes.parse(parentId)
        return when (node.type) {
            CarNodes.ROOT -> tabs()
            CarNodes.HOME -> home()
            CarNodes.LIBRARY -> library()
            CarNodes.DOWNLOADS -> downloads()
            CarNodes.QUEUE -> queue(upNext())
            CarNodes.ARTIST -> if (node.container == null) artists() else collection(parentId, node)
            CarNodes.ALBUM -> if (node.container == null) albums() else collection(parentId, node)
            CarNodes.PLAYLIST -> if (node.container == null) allPlaylists() else collection(parentId, node)
            CarNodes.SEARCH -> node.container?.let { searchResults(it) }.orEmpty()
            CarNodes.SONG, CarNodes.ONLINE_ALBUM, CarNodes.ONLINE_ARTIST, CarNodes.ONLINE_PLAYLIST ->
                collection(parentId, node)
            else -> emptyList()
        }
    }

    suspend fun item(mediaId: String): MediaItem? {
        val node = CarNodes.parse(mediaId)
        if (mediaId == CarNodes.ROOT) return root()
        tabs().firstOrNull { it.mediaId == mediaId }?.let { return it }
        library().firstOrNull { it.mediaId == mediaId }?.let { return it }
        if (node.leaf == null) {
            val id = node.container
            return when {
                id == null -> songRow(CarNodes.SONG, mediaId)
                node.type == CarNodes.ARTIST -> database.artist(id).first()?.row()
                node.type == CarNodes.ALBUM -> database.album(id).first()?.card()
                node.type == CarNodes.PLAYLIST -> database.playlist(id).first()?.card()
                else -> null
            }
        }
        val parent = mediaId.removeSuffix("/${node.leaf}")
        return when (node.leaf) {
            CarNodes.PLAY_ALL -> playAll(parent)
            CarNodes.SHUFFLE_ALL -> shuffleAll(parent)
            else -> songRow(parent, node.leaf)
                ?: (songs(node).firstOrNull { it.mediaId == node.leaf })?.asRow(parent)
        }
    }

    private suspend fun songRow(parent: String, songId: String) = database.song(songId).first()?.row(parent)

    /** The songs behind [mediaId], as the player takes them; null when there is nothing to play. */
    suspend fun selection(mediaId: String, positionMs: Long = C.TIME_UNSET): CarSelection? {
        val node = CarNodes.parse(mediaId)
        if (node.type == CarNodes.TOP_PICK) return node.leaf?.toIntOrNull()?.let { topPick(it) }
        if (node.type == CarNodes.SEARCH) return searchSelection(node)
        val title = titleOf(node)
        val songs = songs(node)
        if (songs.isEmpty()) return database.song(node.leaf ?: mediaId).first()?.let { single(it) }
        return when (node.leaf) {
            null, CarNodes.PLAY_ALL -> CarSelection(title, songs)
            CarNodes.SHUFFLE_ALL -> CarSelection(title, songs.shuffled())
            else -> {
                val index = songs.indexOfFirst { it.mediaId == node.leaf }
                if (index >= 0) CarSelection(title, songs, index, positionMs)
                else database.song(node.leaf).first()?.let { single(it) }
            }
        }
    }

    private fun single(song: Song) = CarSelection(null, listOf(song.toMediaItem()), source = PlaybackSource.RADIO, radio = true)

    private suspend fun searchSelection(node: CarNode): CarSelection? {
        val leaf = node.leaf ?: return null
        val found = searchSongs(node.container.orEmpty())
        val song = found.firstOrNull { it.mediaId == leaf } ?: database.song(leaf).first()?.toMediaItem() ?: return null
        if (online()) return CarSelection(null, listOf(song), source = PlaybackSource.SEARCH, radio = true)
        return CarSelection(null, found.ifEmpty { listOf(song) }, found.indexOf(song).coerceAtLeast(0), source = PlaybackSource.SEARCH)
    }

    private suspend fun titleOf(node: CarNode): String? = when (node.type) {
        CarNodes.SONG -> context.getString(R.string.songs)
        CarNodes.DOWNLOADS -> context.getString(R.string.downloaded_songs)
        CarNodes.CACHED -> context.getString(R.string.cached_playlist)
        CarNodes.LISTEN_AGAIN -> context.getString(R.string.home_listen_again)
        CarNodes.QUICK_PICKS -> context.getString(R.string.top_picks_for_you)
        CarNodes.RECENT -> context.getString(R.string.radio_recent_tracks)
        CarNodes.PLAYLIST -> when (val id = node.container) {
            null -> null
            PlaylistEntity.LIKED_PLAYLIST_ID -> context.getString(R.string.car_favorite_songs)
            PlaylistEntity.DOWNLOADED_PLAYLIST_ID -> context.getString(R.string.downloaded_songs)
            else -> database.playlist(id).first()?.playlist?.name
        }
        CarNodes.ALBUM -> node.container?.let { database.album(it).first()?.album?.title }
        CarNodes.ARTIST -> node.container?.let { database.artist(it).first()?.artist?.name }
        else -> null
    }

    /** Every song of the list [node] belongs to. */
    private suspend fun songs(node: CarNode): List<MediaItem> {
        val id = node.container
        return when (node.type) {
            CarNodes.SONG -> database.songsByCreateDateAsc().first().asReversed().playable()
            CarNodes.DOWNLOADS -> downloadedSongs().playable()
            CarNodes.CACHED -> offline.cached().playable()
            CarNodes.LISTEN_AGAIN -> listenAgain().playable()
            CarNodes.QUICK_PICKS -> quickPicks().playable()
            CarNodes.RECENT -> recent().playable()
            CarNodes.ARTIST -> id?.let { database.artistSongsByCreateDateAsc(it).first() }.orEmpty().playable()
            CarNodes.ALBUM -> id?.let { database.albumSongs(it).first() }.orEmpty().playable()
            CarNodes.PLAYLIST -> id?.let { playlistSongs(it) }.orEmpty().playable()
            CarNodes.ONLINE_PLAYLIST, CarNodes.ONLINE_ALBUM, CarNodes.ONLINE_ARTIST ->
                id?.let { onlineSongs(node.type, it) }.orEmpty().map { it.toMediaItem() }
            else -> emptyList()
        }
    }

    suspend fun playlistSongs(playlistId: String): List<Song> = when (playlistId) {
        PlaylistEntity.LIKED_PLAYLIST_ID -> database.likedSongs(SongSortType.CREATE_DATE, descending = true).first()
        PlaylistEntity.DOWNLOADED_PLAYLIST_ID -> downloadedSongs()
        else -> database.playlistSongs(playlistId).first().map { it.song }
    }

    private suspend fun List<Song>.playable(): List<MediaItem> = shown().map { it.toMediaItem() }

    private suspend fun List<Song>.shown(): List<Song> {
        val filters = ContentFilters.read(context)
        return filterNot { (filters.hideExplicit && it.song.explicit) || (filters.hideVideos && it.song.isVideo) }
    }

    suspend fun onlineSongs(type: String, id: String): List<SongItem> {
        if (!online()) return emptyList()
        val songs = network {
            songLists.get("$type/$id") {
                when (type) {
                    CarNodes.ONLINE_ALBUM -> YouTube.album(id).getOrNull()?.songs
                    CarNodes.ONLINE_ARTIST -> YouTube.artist(id).getOrNull()
                        ?.sections?.flatMap { it.items }?.filterIsInstance<SongItem>()?.distinctBy { it.id }
                    else -> YouTube.playlist(id).getOrNull()?.songs
                }?.ifEmpty { null }
            }
        }.orEmpty()
        return ContentFilters.read(context).apply(songs)
    }

    // Home

    private suspend fun home(): List<MediaItem> {
        val again = context.getString(R.string.home_listen_again)
        val picks = context.getString(R.string.top_picks_for_you)
        val recently = context.getString(R.string.radio_recent_tracks)
        val since = System.currentTimeMillis() - LISTEN_AGAIN_DAYS * DAY_MS
        val albums = database.mostPlayedAlbums(since, limit = 4).first().filter { !it.album.isLocal }.map { it.card(again) }
        val songs = listenAgain().shown().map { it.row(CarNodes.LISTEN_AGAIN, GRID, again) }
        val cards = if (online()) topPicks().mapIndexed { i, pick -> pick.card(i, picks) } else emptyList()
        val top = cards.ifEmpty { quickPicks().shown().map { it.row(CarNodes.QUICK_PICKS, GRID, picks) } }
        val recent = recent().shown().map { it.row(CarNodes.RECENT, LIST, recently) }
        return ((songs.take(HOME_SONGS) + albums) + top + recent).ifEmpty { listOf(notice(R.string.car_home_empty)) }
    }

    private suspend fun listenAgain(): List<Song> =
        database.mostPlayedSongs(System.currentTimeMillis() - LISTEN_AGAIN_DAYS * DAY_MS, limit = 20).first()

    private suspend fun quickPicks(): List<Song> =
        (database.quickPicks().first() + database.forgottenFavorites().first()).distinctBy { it.id }.take(20)

    private suspend fun recent(): List<Song> =
        database.recentEvents(RECENT_EVENTS).first().map { it.song }.distinctBy { it.id }.take(RECENT_SONGS)

    private fun topPicks(): List<TopPick> =
        TopPicks.read(File(context.filesDir, "top_picks.json"))
            ?.takeIf { it.listener == YouTube.cookie?.hashCode()?.toString() }?.picks.orEmpty()

    private suspend fun topPick(index: Int): CarSelection? {
        val pick = topPicks().getOrNull(index) ?: return null
        val album = pick.albumId
        val songs = network {
            if (pick.kind == TopPickKind.LATEST_RELEASE && album != null) YouTube.album(album).getOrNull()?.songs
            else TopPicks.queue(pick)
        }.orEmpty()
        val items = ContentFilters.read(context).apply(songs).distinctBy { it.id }.map { it.toMediaItem() }
        return if (items.isEmpty()) null else CarSelection(pick.words().first, items)
    }

    private fun TopPick.words(): Pair<String, String> {
        val artist = artistName.orEmpty()
        return when (kind) {
            TopPickKind.PERSONAL_STATION ->
                context.getString(R.string.top_pick_your_station) to context.getString(R.string.top_pick_made_for_you)
            TopPickKind.DISCOVERY_STATION ->
                context.getString(R.string.top_pick_discovery_station) to context.getString(R.string.top_pick_made_for_you)
            TopPickKind.MOOD -> mood?.words()?.let { (name, line) -> context.getString(name) to context.getString(line) }
                ?: (context.getString(R.string.top_pick_mood_for_you) to "")
            TopPickKind.ARTIST_AND_SIMILAR ->
                context.getString(R.string.top_pick_and_similar, artist) to context.getString(R.string.top_pick_featuring, artist)
            TopPickKind.LATEST_RELEASE -> title to artist
            else -> title.ifEmpty { artist } to subtitle
        }
    }

    private fun TopPick.card(index: Int, group: String): MediaItem {
        val (title, subtitle) = words()
        return playable(
            id = CarNodes.child(CarNodes.TOP_PICK, index.toString()),
            title = title,
            subtitle = subtitle,
            artwork = CarArtwork.uri(context, images.firstOrNull()) ?: drawable(R.drawable.car_mix_art),
            style = GRID,
            group = group,
            type = MediaMetadata.MEDIA_TYPE_RADIO_STATION,
        )
    }

    // Library

    private suspend fun library(): List<MediaItem> = listOf(
        category(
            CarNodes.child(CarNodes.PLAYLIST, PlaylistEntity.LIKED_PLAYLIST_ID),
            R.string.car_favorite_songs, R.drawable.car_favorite, countOf(database.likedSongsCount().first()),
        ),
        category(CarNodes.PLAYLIST, R.string.playlists, R.drawable.car_queue),
        category(CarNodes.ALBUM, R.string.albums, R.drawable.car_album),
        category(CarNodes.ARTIST, R.string.artists, R.drawable.car_artist),
        category(CarNodes.SONG, R.string.songs, R.drawable.car_song),
    )

    private suspend fun artists() = database.artistsByNameAsc().first().take(LIST_LIMIT).map { it.row() }
        .ifEmpty { listOf(notice(R.string.car_library_empty)) }

    private suspend fun albums() = database.albumsByCreateDateAsc().first().asReversed().take(LIST_LIMIT).map { it.card() }
        .ifEmpty { listOf(notice(R.string.car_library_empty)) }

    private suspend fun allPlaylists() = database.playlistsByCreateDateAsc().first().asReversed().take(LIST_LIMIT).map { it.card() }
        .ifEmpty { listOf(notice(R.string.car_library_empty)) }

    private suspend fun collection(parentId: String, node: CarNode): List<MediaItem> {
        val rows = songs(node).take(LIST_LIMIT).map { it.asRow(parentId) }
        if (rows.isEmpty()) return listOf(notice(if (online()) R.string.car_list_empty else R.string.car_offline))
        return listOf(shuffleAll(parentId), playAll(parentId)) + rows
    }

    // Downloads

    private suspend fun downloadedSongs(): List<Song> {
        val finished = offline.downloadedIds()
        val marked = database.downloadedSongsByCreateDateAsc().first()
        val known = marked.mapTo(HashSet()) { it.id }
        val missing = (finished - known).chunked(SQL_CHUNK).flatMap { database.songsByIds(it).first() }
        return (marked.asReversed() + missing).distinctBy { it.id }
    }

    private suspend fun downloads(): List<MediaItem> {
        val songs = downloadedSongs()
        val onPhone = songs.mapTo(HashSet()) { it.id }
        val lists = database.playlistsByCreateDateAsc().first().asReversed().filter { playlist ->
            playlist.songCount > 0 && onPhone.isNotEmpty() && database.playlistSongIds(playlist.id).all { it in onPhone }
        }
        val rows = songs.shown().take(LIST_LIMIT)
        val cached = offline.cached().shown().filter { it.id !in onPhone }.take(CACHED_LIMIT)
        val actions = if (rows.isEmpty()) emptyList() else listOf(shuffleAll(CarNodes.DOWNLOADS), playAll(CarNodes.DOWNLOADS))
        return (
            actions +
                lists.map { it.card(context.getString(R.string.playlists)) } +
                rows.map { it.row(CarNodes.DOWNLOADS, LIST, context.getString(R.string.songs), onPhone = true) } +
                cached.map { it.row(CarNodes.CACHED, LIST, context.getString(R.string.cached_playlist), onPhone = true) }
            ).ifEmpty { listOf(notice(R.string.car_downloads_empty)) }
    }

    // Queue and mixes

    private suspend fun queue(upNext: List<IndexedValue<MediaItem>>): List<MediaItem> {
        val group = context.getString(R.string.up_next)
        val rows = upNext.map { (index, item) -> item.asRow("${CarNodes.QUEUE}/$index", group) }
        val mixes = if (online()) {
            network {
                playlists.get(CarNodes.QUEUE) {
                    YouTube.home().getOrNull()?.sections?.flatMap { it.items }?.filterIsInstance<PlaylistItem>()
                        ?.distinctBy { it.id }?.take(MIXES)
                }
            }.orEmpty()
        } else {
            emptyList()
        }
        return (rows + mixes.mapNotNull { it.card(context.getString(R.string.car_mixes)) })
            .ifEmpty { listOf(notice(R.string.car_queue_empty)) }
    }

    // Search

    suspend fun results(query: String): CatalogueResults? {
        if (query.isBlank() || !online()) return null
        return withTimeoutOrNull(SEARCH_LIMIT_MS) {
            searches.get(query) {
                try {
                    search.search(query).first()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag("CarLibrary").w("Search unavailable: ${e.message}")
                    null
                }
            }
        }
    }

    suspend fun inLibrary(query: String): List<Song> = search.inLibrary(query, OFFLINE_RESULTS)

    /** Offline, only what is on the phone; everything in the library when nothing there matches. */
    suspend fun inLibraryNow(query: String): List<Song> {
        val found = inLibrary(query)
        if (online()) return found
        val here = offline.downloadedIds()
        return found.filter { it.song.isLocal || it.song.isDownloaded || it.id in here }.ifEmpty { found }
    }

    private suspend fun searchSongs(query: String): List<MediaItem> {
        val found = results(query) ?: return inLibraryNow(query).map { it.toMediaItem() }
        return (
            listOfNotNull(found.top as? SongItem).map { it.toMediaItem() } +
                found.library.map { it.toMediaItem() } + (found.songs + found.videos).map { it.toMediaItem() }
            ).distinctBy { it.mediaId }
    }

    suspend fun searchResults(query: String): List<MediaItem> {
        val parent = CarNodes.search(query)
        val rows = searchSongs(query).map { it.asRow(parent, context.getString(R.string.songs)) }
        val found = results(query) ?: return rows
        val top: YTItem? = found.top.takeIf { it !is SongItem }
        val others = listOfNotNull(top?.card(context.getString(R.string.top_result))) +
            rows +
            found.artists.mapNotNull { it.card(context.getString(R.string.artists)) } +
            found.albums.mapNotNull { it.card(context.getString(R.string.albums)) } +
            found.playlists.mapNotNull { it.card(context.getString(R.string.playlists)) }
        return others.distinctBy { it.mediaId }
    }

    private suspend fun <T> network(load: suspend () -> T?): T? = withTimeoutOrNull(NETWORK_LIMIT_MS) {
        try {
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("CarLibrary").w("Could not load: ${e.message}")
            null
        }
    }

    // Rows and cards

    private fun shuffleAll(parent: String) = action(parent, CarNodes.SHUFFLE_ALL, R.string.car_shuffle_all, R.drawable.car_shuffle)

    private fun playAll(parent: String) = action(parent, CarNodes.PLAY_ALL, R.string.play_all, R.drawable.car_play)

    private fun action(parent: String, leaf: String, @StringRes title: Int, @DrawableRes icon: Int) =
        playable(CarNodes.child(parent, leaf), context.getString(title), null, drawable(icon), CATEGORY_LIST)

    private fun Song.row(parent: String, style: Int = LIST, group: String? = null, onPhone: Boolean = song.isDownloaded) =
        playable(
            id = CarNodes.child(parent, id),
            title = song.title,
            subtitle = artists.joinToString { it.name },
            artwork = CarArtwork.uri(context, song.thumbnailUrl),
            style = style,
            group = group,
            explicit = song.explicit,
            onPhone = onPhone,
        )

    private fun MediaItem.asRow(parent: String, group: String? = null) = playable(
        id = CarNodes.child(parent, mediaId),
        title = mediaMetadata.title?.toString().orEmpty(),
        subtitle = mediaMetadata.artist?.toString(),
        artwork = CarArtwork.uri(context, mediaMetadata.artworkUri?.toString()),
        style = LIST,
        group = group,
        onPhone = mediaId in offline.downloadedIds(),
    )

    private fun Artist.row() = browsable(
        "${CarNodes.ARTIST}/$id", artist.name, countOf(songCount),
        CarArtwork.uri(context, artist.thumbnailUrl), LIST, MediaMetadata.MEDIA_TYPE_ARTIST,
    )

    private fun Album.card(group: String? = null) = browsable(
        "${CarNodes.ALBUM}/$id", album.title, artists.joinToString { it.name },
        CarArtwork.uri(context, album.thumbnailUrl), GRID, MediaMetadata.MEDIA_TYPE_ALBUM, group,
    )

    private fun Playlist.card(group: String? = null) = browsable(
        "${CarNodes.PLAYLIST}/$id", playlist.name, countOf(songCount),
        CarArtwork.uri(context, thumbnails.firstOrNull()) ?: drawable(R.drawable.car_mix_art),
        GRID, MediaMetadata.MEDIA_TYPE_PLAYLIST, group,
    )

    private fun YTItem.card(group: String): MediaItem? = when (this) {
        is AlbumItem -> browsable(
            "${CarNodes.ONLINE_ALBUM}/$browseId", title, artists?.joinToString { it.name },
            CarArtwork.uri(context, thumbnail), GRID, MediaMetadata.MEDIA_TYPE_ALBUM, group,
        )
        is ArtistItem -> browsable(
            "${CarNodes.ONLINE_ARTIST}/$id", title, null,
            CarArtwork.uri(context, thumbnail), GRID, MediaMetadata.MEDIA_TYPE_ARTIST, group,
        )
        is PlaylistItem -> browsable(
            "${CarNodes.ONLINE_PLAYLIST}/$id", title, author?.name,
            CarArtwork.uri(context, thumbnail), GRID, MediaMetadata.MEDIA_TYPE_PLAYLIST, group,
        )
        else -> null
    }

    private fun countOf(songs: Int) = context.resources.getQuantityString(R.plurals.n_song, songs, songs)

    private fun folder(id: String, @StringRes title: Int, @DrawableRes icon: Int, playable: Int = LIST) = browsable(
        id, context.getString(title), null, drawable(icon), CATEGORY_LIST, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, playableStyle = playable,
    )

    private fun category(id: String, @StringRes title: Int, @DrawableRes icon: Int, subtitle: String? = null) = browsable(
        id, context.getString(title), subtitle, drawable(icon), CATEGORY_LIST, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
    )

    /** A line of text where a list would be. */
    private fun notice(@StringRes text: Int) = MediaItem.Builder()
        .setMediaId(CarNodes.child(CarNodes.NOTICE, context.resources.getResourceEntryName(text)))
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(context.getString(text)).setIsPlayable(false).setIsBrowsable(false).build(),
        ).build()

    private fun playable(
        id: String,
        title: String,
        subtitle: String?,
        artwork: Uri?,
        style: Int,
        group: String? = null,
        explicit: Boolean = false,
        onPhone: Boolean = false,
        type: Int = MediaMetadata.MEDIA_TYPE_MUSIC,
    ) = MediaItem.Builder().setMediaId(id).setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title).setSubtitle(subtitle).setArtist(subtitle).setArtworkUri(artwork)
            .setIsPlayable(true).setIsBrowsable(false).setMediaType(type)
            .setExtras(
                extras(style, group).apply {
                    if (explicit) putLong(MediaConstants.EXTRAS_KEY_IS_EXPLICIT, MediaConstants.EXTRAS_VALUE_ATTRIBUTE_PRESENT)
                    if (onPhone) putLong(MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS, MediaConstants.EXTRAS_VALUE_STATUS_DOWNLOADED)
                },
            ).build(),
    ).build()

    private fun browsable(
        id: String,
        title: String,
        subtitle: String?,
        artwork: Uri?,
        style: Int,
        type: Int,
        group: String? = null,
        playableStyle: Int = LIST,
    ) = MediaItem.Builder().setMediaId(id).setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title).setSubtitle(subtitle).setArtworkUri(artwork)
            .setIsPlayable(false).setIsBrowsable(true).setMediaType(type)
            .setExtras(
                extras(style, group).apply {
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, GRID)
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, playableStyle)
                },
            ).build(),
    ).build()

    private fun extras(style: Int, group: String?) = Bundle().apply {
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM, style)
        group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) }
    }

    private fun drawable(@DrawableRes id: Int): Uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(context.packageName)
        .appendPath(context.resources.getResourceTypeName(id))
        .appendPath(context.resources.getResourceEntryName(id))
        .build()

    companion object {
        const val LIST = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        const val GRID = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
        private const val CATEGORY_LIST = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM
        private const val DAY_MS = 86_400_000L
        private const val LISTEN_AGAIN_DAYS = 14
        private const val HOME_SONGS = 8
        private const val RECENT_EVENTS = 60
        private const val RECENT_SONGS = 25
        private const val LIST_LIMIT = 500
        private const val CACHED_LIMIT = 100
        private const val OFFLINE_RESULTS = 25
        private const val SQL_CHUNK = 500
        private const val MIXES = 12
        private const val MIXES_TTL_MS = 30 * 60_000L
        private const val NETWORK_LIMIT_MS = 5_000L
        private const val SEARCH_LIMIT_MS = 6_000L
    }
}
