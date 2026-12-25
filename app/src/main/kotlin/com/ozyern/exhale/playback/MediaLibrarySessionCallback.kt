/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.playback

import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.ozyern.exhale.car.CarCallers
import com.ozyern.exhale.car.CarLibrary
import com.ozyern.exhale.car.CarNodes
import com.ozyern.exhale.car.CarSelection
import com.ozyern.exhale.car.OfflineSongs
import com.ozyern.exhale.car.VoiceRequest
import com.ozyern.exhale.car.VoiceResolver
import com.ozyern.exhale.constants.MediaSessionConstants
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.db.entities.Song
import com.ozyern.exhale.extensions.toMediaItem
import com.ozyern.exhale.extensions.toggleRepeatMode
import com.ozyern.exhale.search.CatalogueSearch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@androidx.annotation.OptIn(UnstableApi::class)
class MediaLibrarySessionCallback(
    val context: Context,
    val database: MusicDatabase,
    val downloadUtil: DownloadUtil,
    private val catalogueSearch: CatalogueSearch,
    private val playerCache: SimpleCache,
) : MediaLibrarySession.Callback {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    var toggleLike: () -> Unit = {}
    var toggleStartRadio: () -> Unit = {}
    var toggleLibrary: () -> Unit = {}
    internal var adoptSelection: (CarSelection) -> Unit = {}
    internal var isOnline: () -> Boolean = { false }

    /** The queue playback would continue with, or null when nothing was ever played. */
    internal var resumeSelection: suspend () -> CarSelection? = { null }

    private val offlineSongs = object : OfflineSongs {
        override fun downloadedIds(): Set<String> =
            downloadUtil.downloads.value.filterValues { it.state == Download.STATE_COMPLETED }.keys

        override suspend fun cached(): List<Song> {
            // Cache keys carry suffixes ("id#aac"), so one song may own several.
            val keys = playerCache.keys.groupBy { it.substringBefore('#') }
            return keys.keys.chunked(SQL_CHUNK).flatMap { database.getSongsByIds(it) }.filter { song ->
                val length = song.format?.contentLength?.takeIf { it > 0 } ?: return@filter false
                keys[song.id].orEmpty().any { playerCache.isCached(it, 0, length) }
            }.sortedByDescending { it.song.dateDownload }
        }
    }
    private val library by lazy { CarLibrary(context, database, offlineSongs, catalogueSearch) { isOnline() } }
    private val voice by lazy { VoiceResolver(database, library) }

    /** This outlives the service, so a new one finds the scope still usable. */
    fun release() {
        scope.coroutineContext.cancelChildren()
        LockScreenLyrics.carControllers.clear()
        toggleLike = {}
        toggleStartRadio = {}
        toggleLibrary = {}
        adoptSelection = {}
        isOnline = { false }
        resumeSelection = { null }
    }

    /** Tells the car which open lists have gone stale: the queue with each song, the rest as they change. */
    @OptIn(FlowPreview::class)
    fun watch(session: MediaLibrarySession, playing: Flow<String?>) {
        fun Flow<Any?>.refresh(vararg nodes: String) = scope.launch {
            distinctUntilChanged().drop(1).debounce(REFRESH_SETTLE_MS).collect {
                nodes.forEach { session.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
            }
        }
        playing.refresh(CarNodes.QUEUE, CarNodes.HOME)
        database.likedSongsCount().refresh(CarNodes.LIBRARY, "${CarNodes.PLAYLIST}/${com.ozyern.exhale.db.entities.PlaylistEntity.LIKED_PLAYLIST_ID}")
        downloadUtil.downloads.map { offlineSongs.downloadedIds() }.refresh(CarNodes.DOWNLOADS)
    }

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        val trusted = CarCallers.isTrusted(context, controller)
        if (trusted && CarCallers.isCar(controller)) LockScreenLyrics.carControllers += controller
        val connectionResult = super.onConnect(session, controller)
        val commands = CarCallers.sessionCommands(trusted, connectionResult.availableSessionCommands).buildUpon()
            .add(MediaSessionConstants.CommandToggleLike)
            .add(MediaSessionConstants.CommandToggleStartRadio)
            .add(MediaSessionConstants.CommandToggleLibrary)
            .add(MediaSessionConstants.CommandToggleShuffle)
            .add(MediaSessionConstants.CommandToggleRepeatMode)
        if (controller.packageName == context.packageName) commands.add(MediaSessionConstants.CommandPlatformToken)
        return MediaSession.ConnectionResult.accept(commands.build(), connectionResult.availablePlayerCommands)
    }

    override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
        LockScreenLyrics.carControllers -= controller
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        when (customCommand.customAction) {
            MediaSessionConstants.ACTION_TOGGLE_LIKE -> toggleLike()
            MediaSessionConstants.ACTION_TOGGLE_START_RADIO -> toggleStartRadio()
            MediaSessionConstants.ACTION_TOGGLE_LIBRARY -> toggleLibrary()
            MediaSessionConstants.ACTION_TOGGLE_SHUFFLE -> session.player.shuffleModeEnabled =
                !session.player.shuffleModeEnabled

            MediaSessionConstants.ACTION_TOGGLE_REPEAT_MODE -> session.player.toggleRepeatMode()
            MediaSessionConstants.ACTION_PLATFORM_TOKEN -> return Futures.immediateFuture(
                SessionResult(
                    SessionResult.RESULT_SUCCESS,
                    Bundle().apply { putParcelable(MediaSessionConstants.EXTRA_PLATFORM_TOKEN, session.platformToken) },
                ),
            )
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    /** Only answers what would play next; the player starts when the caller pressed play, not before. */
    @Deprecated("Deprecated in MediaLibrarySession.Callback")
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
        resumeSelection()?.toResult() ?: throw UnsupportedOperationException("Nothing was played yet")
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(library.root(), params.withContentStyleHints()))

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
        val children = library.children(parentId) { withContext(Dispatchers.Main) { session.player.upNext() } }
        LibraryResult.ofItemList(children.paginate(page, pageSize), params.withContentStyleHints())
    }

    /** The playing song and what follows, in play order, each with its place in the queue. */
    private fun Player.upNext(): List<IndexedValue<MediaItem>> {
        val timeline = currentTimeline
        if (timeline.isEmpty) return emptyList()
        val upcoming = ArrayList<IndexedValue<MediaItem>>()
        var index = currentMediaItemIndex
        while (index != C.INDEX_UNSET && upcoming.size < QUEUE_ROWS) {
            upcoming += IndexedValue(index, getMediaItemAt(index))
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffleModeEnabled)
        }
        return upcoming
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = scope.future(Dispatchers.IO) {
        library.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        scope.launch {
            val found = withContext(Dispatchers.IO) { library.searchResults(VoiceRequest.clean(query)) }
            session.notifySearchResultChanged(browser, query, found.size, params)
        }
        return Futures.immediateFuture(LibraryResult.ofVoid())
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
        val words = VoiceRequest.clean(query)
        val found = if (words.isEmpty()) emptyList() else library.searchResults(words)
        LibraryResult.ofItemList(found.paginate(page, pageSize), params.withContentStyleHints())
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> = scope.future(Dispatchers.IO) {
        mediaItems.mapNotNullTo(ArrayList()) { item ->
            if (item.localConfiguration != null) item
            else library.selection(item.mediaId)?.let { it.items.getOrNull(it.index) }
        }
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
        val asked = mediaItems.firstOrNull() ?: throw UnsupportedOperationException("Nothing asked for")
        CarNodes.parse(asked.mediaId).let { node ->
            if (node.type == CarNodes.QUEUE) {
                // Already loaded: go to it, rather than load the same queue again.
                node.container?.toIntOrNull()?.takeIf { it < mediaSession.player.mediaItemCount }?.let {
                    mediaSession.player.seekToDefaultPosition(it)
                    mediaSession.player.play()
                }
                throw UnsupportedOperationException("The queue is already playing")
            }
        }
        val selection = withContext(Dispatchers.IO) {
            when {
                mediaItems.size > 1 -> several(mediaItems, startIndex, startPositionMs)
                asked.mediaId == MediaItem.DEFAULT_MEDIA_ID -> voice.resolve(asked.voiceRequest())
                else -> library.selection(asked.mediaId, startPositionMs)
            }
        } ?: throw UnsupportedOperationException("Nothing found to play")
        adoptSelection(selection)
        selection.toResult()
    }

    private suspend fun several(items: List<MediaItem>, startIndex: Int, positionMs: Long): CarSelection? {
        val songs = items.mapNotNull { item ->
            if (item.localConfiguration != null) item
            else database.song(CarNodes.parse(item.mediaId).leaf ?: item.mediaId).first()?.toMediaItem()
        }
        return if (songs.isEmpty()) null else CarSelection(null, songs, startIndex.coerceIn(songs.indices), positionMs)
    }

    private fun MediaItem.voiceRequest(): VoiceRequest {
        val extras = requestMetadata.extras
        return VoiceRequest.parse(
            query = requestMetadata.searchQuery,
            focus = extras?.getString(MediaStore.EXTRA_MEDIA_FOCUS),
            title = extras?.getString(MediaStore.EXTRA_MEDIA_TITLE),
            artist = extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST),
            album = extras?.getString(MediaStore.EXTRA_MEDIA_ALBUM),
            playlist = extras?.getString(PLAYLIST_NAME),
        )
    }

    private fun CarSelection.toResult() = MediaItemsWithStartPosition(items, index, positionMs)

    private fun MediaLibraryService.LibraryParams?.withContentStyleHints(): MediaLibraryService.LibraryParams {
        val extras = Bundle(this?.extras ?: Bundle()).apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, CarLibrary.GRID)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, CarLibrary.LIST)
        }
        return MediaLibraryService.LibraryParams.Builder()
            .setOffline(this?.isOffline ?: false)
            .setRecent(this?.isRecent ?: false)
            .setSuggested(this?.isSuggested ?: false)
            .setExtras(extras)
            .build()
    }

    private companion object {
        const val PLAYLIST_NAME = "android.intent.extra.playlist"
        const val QUEUE_ROWS = 50
        const val SQL_CHUNK = 500
        const val REFRESH_SETTLE_MS = 700L
    }
}

internal fun <T> List<T>.paginate(page: Int, pageSize: Int): List<T> {
    if (page < 0 || pageSize < 1 || isEmpty()) return emptyList()
    if (pageSize == Int.MAX_VALUE) return this
    val from = page.toLong() * pageSize
    if (from >= size) return emptyList()
    return subList(from.toInt(), minOf(from + pageSize, size.toLong()).toInt())
}
