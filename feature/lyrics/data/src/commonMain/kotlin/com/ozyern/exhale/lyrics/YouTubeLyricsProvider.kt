/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.lyrics

import kotlinx.coroutines.CancellationException

/**
 * YouTube Music's own lyrics tab and a video's captions, through whichever YouTube client the app
 * has (Android's and Windows' innertube modules differ). Set once at startup with [install].
 */
interface YouTubeLyricsBackend {
    /** The lyrics tab's text for [videoId], or null when the song has none. */
    suspend fun lyrics(videoId: String): String?

    /** The video's captions as timed lines, or null. */
    suspend fun captions(videoId: String): String? = null

    companion object {
        internal var current: YouTubeLyricsBackend? = null

        fun install(backend: YouTubeLyricsBackend) {
            current = backend
        }
    }
}

object YouTubeLyricsProvider : LyricsProvider {
    override val id = "YouTubeMusic"
    override val displayName = "YouTube Music"
    override val requiresVideoId = true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = try {
        val backend = YouTubeLyricsBackend.current ?: throw IllegalStateException("No YouTube client")
        Result.success(backend.lyrics(id)?.takeIf { it.isNotBlank() } ?: throw NoSuchElementException("No lyrics"))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }
}
