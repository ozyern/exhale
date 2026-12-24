package com.ozyern.exhale.playback.queues

import com.music.innertube.YouTube
import com.music.innertube.SearchFilter
import com.music.innertube.models.SongItem
import com.ozyern.exhale.models.MediaMetadata
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The studio recording behind a music video. A mix started from a video is made of other videos,
 * with their spoken intros and live cuts; started from the recording, it is made of recordings.
 */
internal object StudioAudio {

    suspend fun of(video: MediaMetadata): String? {
        val artist = video.artists.firstOrNull()?.name.orEmpty()
        if (!video.isVideoSong || video.isPodcastEpisode || artist.isBlank()) return null
        val found = withTimeoutOrNull(LOOKUP_MS) {
            YouTube.search("${video.title} $artist", SearchFilter.FILTER_SONG).getOrNull()
        } ?: return null
        return found.items.filterIsInstance<SongItem>().take(CANDIDATES).firstOrNull { matches(video, it) }?.id
    }

    fun matches(video: MediaMetadata, song: SongItem): Boolean {
        if (song.isVideoSong || song.id == video.id) return false
        val wanted = MixCleanup.identify(video.title, video.artists.map { it.name })
        val offered = MixCleanup.identify(song.title, song.artists.map { it.name })
        // A live or remixed video has no studio twin; the plain song would be a different recording.
        if (wanted.alternate || offered.alternate) return false
        if (offered.baseTitle.isEmpty() || !wanted.isTitled(offered.baseTitle)) return false
        if (wanted.artist != offered.artist && offered.artist != wanted.baseTitle) return false
        val length = song.duration ?: return true
        return video.duration <= 0 || length in (video.duration - VIDEO_EXTRA_S)..(video.duration + SONG_EXTRA_S)
    }

    private const val LOOKUP_MS = 4_000L
    private const val CANDIDATES = 5

    /** Videos run long, with intros and credits; the recording is rarely the longer of the two. */
    private const val VIDEO_EXTRA_S = 180
    private const val SONG_EXTRA_S = 30
}
