/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.lyrics

import kotlinx.coroutines.CancellationException

/**
 * A video's captions. Off by default: YouTube's transcript endpoint now refuses the request the
 * app could build (HTTP 400 on every song), and song uploads rarely carry captions at all, so it
 * only cost a request per song. Left switchable for the occasional video that has them.
 */
object YouTubeSubtitleLyricsProvider : LyricsProvider {
    override val id = "YouTubeSubtitle"
    override val displayName = "YouTube Subtitle"
    override val requiresVideoId = true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = try {
        val backend = YouTubeLyricsBackend.current ?: throw IllegalStateException("No YouTube client")
        Result.success(backend.captions(id)?.takeIf { it.isNotBlank() } ?: throw NoSuchElementException("No captions"))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }
}
