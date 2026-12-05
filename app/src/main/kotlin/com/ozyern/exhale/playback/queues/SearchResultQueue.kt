/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.playback.queues

import com.ozyern.exhale.extensions.metadata
import com.ozyern.exhale.extensions.toMediaItem
import com.ozyern.exhale.models.toMediaMetadata
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem

/** What follows a song tapped in search. */
enum class SearchQueueMode {
    /** The song's own mix: songs like it, extended as it runs low. */
    SONG_MIX,

    /** The other songs the search turned up, in their order. */
    SEARCH_RESULTS,
}

/**
 * The queue for a song tapped in search. By default the song's mix, with the other results
 * kept only as a last resort for when the mix cannot be fetched; with
 * [SearchQueueMode.SEARCH_RESULTS], the results themselves. Either way the song's other
 * versions and repeated tracks are left out.
 */
fun searchResultQueue(
    song: SongItem,
    siblings: List<YTItem>,
    title: String? = null,
    mode: SearchQueueMode = SearchQueueMode.SONG_MIX,
): Queue {
    val metadata = song.toMediaMetadata()
    val songs = siblings.filterIsInstance<SongItem>().distinctBy { it.id }
    val startIndex = songs.indexOfFirst { it.id == song.id }
    val results = if (songs.size > 1 && startIndex >= 0) {
        val origin = MixCleanup.identify(metadata.title, metadata.artists.map { it.name })
        val cleaned = MixCleanup.clean(
            items = songs.map { it.toMediaItem() },
            keepIndex = startIndex,
            origin = origin,
            track = { item -> item.metadata?.let { MixCleanup.identify(it.title, it.artists.map { artist -> artist.name }) } },
            seen = HashSet(),
        )
        Queue.Status(title, cleaned.items, cleaned.keptIndex)
    } else {
        null
    }
    return if (mode == SearchQueueMode.SEARCH_RESULTS && results != null) {
        ListQueue(
            title = results.title,
            items = results.items,
            startIndex = results.mediaItemIndex,
            source = PlaybackSource.SEARCH,
        )
    } else {
        YouTubeQueue(
            endpoint = WatchEndpoint(videoId = song.id),
            preloadItem = metadata,
            source = PlaybackSource.SEARCH,
            mixOf = metadata,
            fallback = results,
        )
    }
}
