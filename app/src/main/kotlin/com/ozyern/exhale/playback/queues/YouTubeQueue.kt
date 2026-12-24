/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.playback.queues

import androidx.media3.common.MediaItem
import com.music.innertube.YouTube
import com.music.innertube.models.WatchEndpoint
import com.ozyern.exhale.extensions.metadata
import com.ozyern.exhale.extensions.toMediaItem
import com.ozyern.exhale.models.MediaMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext

class YouTubeQueue(
    @Volatile private var endpoint: WatchEndpoint,
    override val preloadItem: MediaMetadata? = null,
    @Volatile private var continuation: String? = null,
    private var restoredStatus: Queue.Status? = null,
    // A watch endpoint with no list, or on a generated mix ("RD…"), plays as a radio.
    override val source: PlaybackSource =
        if (endpoint.playlistId.let { it.isNullOrEmpty() || it.startsWith("RD") }) PlaybackSource.RADIO
        else PlaybackSource.COLLECTION,
    /**
     * The song this mix was started for. Set, every page leaves out that song's other versions
     * and anything already queued (see [MixCleanup]).
     */
    mixOf: MediaMetadata? = null,
    /** Played instead when the mix cannot be fetched at all. */
    private val fallback: Queue.Status? = null,
) : Queue {
    private var retryCount = 0
    private val maxRetries = 3
    private val origin = mixOf?.let { MixCleanup.identify(it.title, it.artists.map { artist -> artist.name }) }
    private val queuedKeys = HashSet<String>()

    override suspend fun getInitialStatus(): Queue.Status {
        restoredStatus?.let {
            restoredStatus = null
            return it
        }
        val status = mixOrFallback(fallback) { fetchInitialStatus() }
        return if (origin == null) status else cleaned(status)
    }

    private suspend fun fetchInitialStatus(): Queue.Status = withContext(IO) {
        var lastException: Throwable? = null

        for (attempt in 0..maxRetries) {
            try {
                val nextResult = YouTube.next(endpoint, continuation).getOrThrow()
                endpoint = nextResult.endpoint
                continuation = nextResult.continuation
                retryCount = 0
                val status = Queue.Status(
                    title = nextResult.title,
                    items = nextResult.items.map { it.toMediaItem() },
                    mediaItemIndex = nextResult.currentIndex ?: 0,
                )
                return@withContext studioMix(status) ?: status
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastException = e
                if (attempt == 0 && endpoint.videoId != null && endpoint.playlistId == null) {
                    endpoint = WatchEndpoint(
                        videoId = endpoint.videoId,
                        playlistId = "RDAMVM${endpoint.videoId}"
                    )
                }
            }
        }
        throw lastException ?: Exception("Failed to get initial status")
    }

    /** The same mix built from the seed's studio recording, when the seed is a music video. */
    private suspend fun studioMix(videoMix: Queue.Status): Queue.Status? {
        if (source != PlaybackSource.RADIO) return null
        val seed = videoMix.items.getOrNull(videoMix.mediaItemIndex) ?: return null
        if (endpoint.playlistId?.let { it != "RDAMVM${seed.mediaId}" } == true) return null
        val studioId = seed.metadata?.let { StudioAudio.of(it) } ?: return null
        val mix = YouTube.next(WatchEndpoint(videoId = studioId, playlistId = "RDAMVM$studioId")).getOrNull()
            ?.takeIf { it.items.size > 1 } ?: return null
        endpoint = mix.endpoint
        continuation = mix.continuation
        // The song that was picked keeps playing; only what follows it changes.
        val following = mix.items.filter { it.id != studioId && it.id != seed.mediaId }.map { it.toMediaItem() }
        return Queue.Status(title = mix.title ?: videoMix.title, items = listOf(seed) + following, mediaItemIndex = 0)
    }

    override fun hasNextPage(): Boolean = continuation != null

    fun persistenceData() = endpoint to continuation

    override suspend fun nextPage(): List<MediaItem> {
        val items = withContext(IO) {
            var lastException: Throwable? = null
            val pageContinuation = continuation

            for (attempt in 0..maxRetries) {
                try {
                    val nextResult = YouTube.next(endpoint, pageContinuation).getOrThrow()
                    endpoint = nextResult.endpoint
                    continuation = nextResult.continuation
                    retryCount = 0
                    return@withContext nextResult.items.map { it.toMediaItem() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastException = e
                    retryCount++
                    if (retryCount >= maxRetries) {
                        continuation = null
                    }
                }
            }
            throw lastException ?: Exception("Failed to get next page")
        }
        if (origin == null) return items
        return synchronized(queuedKeys) {
            MixCleanup.clean(items, keepIndex = -1, origin = origin, track = ::trackOf, seen = queuedKeys).items
        }
    }

    private fun cleaned(status: Queue.Status): Queue.Status = synchronized(queuedKeys) {
        val result = MixCleanup.clean(status.items, status.mediaItemIndex, origin, ::trackOf, queuedKeys)
        status.copy(items = result.items, mediaItemIndex = result.keptIndex)
    }

    private fun trackOf(item: MediaItem): MixCleanup.Track? =
        item.metadata?.let { MixCleanup.identify(it.title, it.artists.map { artist -> artist.name }) }

    companion object {
        fun radio(song: MediaMetadata): YouTubeQueue {
            return YouTubeQueue(
                WatchEndpoint(videoId = song.id),
                song
            )
        }
    }
}

/** The mix, or [fallback] when it cannot be fetched; with no fallback the failure stands. */
internal suspend fun mixOrFallback(fallback: Queue.Status?, fetchMix: suspend () -> Queue.Status): Queue.Status =
    try {
        fetchMix()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        fallback ?: throw e
    }
