/*
 * Exhale (2026, ozyern, GPL-3.0): where the lyrics share finds the song's animated covers and its
 * audio, with Exhale's own lookups.
 */

package com.ozyern.exhale.ui.component.share

import android.content.Context
import com.ozyern.exhale.applecanvas.AppleMusicCanvasProvider
import com.ozyern.exhale.canvas.CanvasArtwork
import com.ozyern.exhale.canvas.TidalCanvasProvider
import com.ozyern.exhale.constants.AudioQuality
import com.ozyern.exhale.exhalecanvas.ExhaleCanvasProvider
import com.ozyern.exhale.utils.SpotifyCanvasLookup
import com.ozyern.exhale.utils.YTPlayerUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * The song's animated covers, one per source that has one: Apple's motion artwork, Spotify's
 * Canvas (when a Spotify account is connected), and otherwise Tidal's or the community index's.
 * Looked up side by side; a source that fails is simply absent.
 */
internal suspend fun shareClipsFor(context: Context, song: LyricsShareSong): Map<ShareClipSource, ShareClip> =
    coroutineScope {
        val title = song.title
        val artist = song.artist
        if (title.isBlank() || artist.isBlank()) return@coroutineScope emptyMap()
        val storefront = Locale.getDefault().country.lowercase(Locale.ROOT).takeIf { it.length == 2 } ?: "us"
        val apple = async {
            runCatching { AppleMusicCanvasProvider.getBySongArtist(title, artist, song.album, storefront) }.getOrNull()
        }
        val spotify = async { runCatching { SpotifyCanvasLookup.getBySongArtist(context, title, artist) }.getOrNull() }
        val other = async {
            runCatching { ExhaleCanvasProvider.getBySongArtist(title, artist, song.album) }.getOrNull()
                ?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() }
                ?: runCatching { TidalCanvasProvider.getBySongArtist(title, artist, song.album) }.getOrNull()
        }
        buildMap {
            apple.await()?.toShareClip(ShareClipSource.APPLE)?.let { put(ShareClipSource.APPLE, it) }
            spotify.await()?.toShareClip(ShareClipSource.SPOTIFY)?.let { put(ShareClipSource.SPOTIFY, it) }
            other.await()?.toShareClip(ShareClipSource.OTHER)?.let { put(ShareClipSource.OTHER, it) }
        }
    }

private fun CanvasArtwork.toShareClip(source: ShareClipSource): ShareClip? {
    val url = preferredAnimationUrl?.takeIf { it.isNotBlank() } ?: return null
    return ShareClip(
        source = source,
        url = url,
        fallbackUrl = videoUrl?.takeIf { it.isNotBlank() && it != url },
    )
}

/**
 * The song's audio for the share video: the file itself for a song on the device, or the stream
 * Exhale's player would resolve for a YouTube one. Null when there's none to be had, which makes
 * the video silent rather than failing it.
 */
internal suspend fun shareAudioFor(context: Context, song: LyricsShareSong): String? {
    val id = song.id
    if (id.isBlank()) return null
    if (id.startsWith("content://") || id.startsWith("file://")) return id
    return withContext(Dispatchers.IO) {
        runCatching {
            YTPlayerUtils.playerResponseForPlayback(
                videoId = id,
                audioQuality = AudioQuality.AUTO,
                connectivityManager = context.getSystemService(android.net.ConnectivityManager::class.java)!!,
                context = context,
                allowLossless = false,
                requireYouTube = true,
                preferAac = true,
            ).getOrNull()?.streamUrl
        }.getOrNull()
    }
}
