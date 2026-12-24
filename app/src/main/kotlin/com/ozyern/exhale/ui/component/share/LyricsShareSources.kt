/*
 * Exhale (2026, ozyern, GPL-3.0): where the lyrics share finds the song's animated covers and its
 * audio, with Exhale's own lookups.
 */

package com.ozyern.exhale.ui.component.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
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
 * The song's animated covers, one per source that has one: the catalogue's motion artwork, Spotify's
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

/**
 * One frame of [clip], for the still card: the first that a source of it gives up. MP4 renditions
 * are tried before HLS ones, which the platform's retriever can't open. Null when none can be read.
 */
internal suspend fun clipStill(clip: ShareClip): Bitmap? = withContext(Dispatchers.IO) {
    listOfNotNull(clip.url, clip.fallbackUrl)
        .distinct()
        .sortedBy { it.substringBefore('?').endsWith(".m3u8", ignoreCase = true) }
        .firstNotNullOfOrNull { url ->
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(url, HashMap())
                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
}

/**
 * [card] (drawn transparent) over [frame], cropped to fill it, blurred and dimmed the way the
 * video draws its clip, so the image and the video of the same look match.
 */
internal fun composeOnStill(frame: Bitmap, card: Bitmap): Bitmap {
    val width = card.width
    val height = card.height
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(android.graphics.Color.BLACK)
    // Crop the frame to the card's shape, then blur by shrinking it and drawing it back up.
    val cardRatio = width.toFloat() / height
    val frameRatio = frame.width.toFloat() / frame.height
    val src = if (frameRatio > cardRatio) {
        val w = (frame.height * cardRatio).toInt()
        Rect((frame.width - w) / 2, 0, (frame.width + w) / 2, frame.height)
    } else {
        val h = (frame.width / cardRatio).toInt()
        Rect(0, (frame.height - h) / 2, frame.width, (frame.height + h) / 2)
    }
    val small = Bitmap.createBitmap(
        (width / STILL_BLUR_DIVISOR).coerceAtLeast(1),
        (height / STILL_BLUR_DIVISOR).coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    val filter = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    Canvas(small).drawBitmap(frame, src, Rect(0, 0, small.width, small.height), filter)
    canvas.drawBitmap(small, null, Rect(0, 0, width, height), filter)
    small.recycle()
    // 60% bright, as the video's clip.
    canvas.drawColor(0x66000000)
    canvas.drawBitmap(card, 0f, 0f, null)
    return out
}

/** The frame shrunk this much and drawn back up: about the blur the video gives its clip. */
private const val STILL_BLUR_DIVISOR = 16
