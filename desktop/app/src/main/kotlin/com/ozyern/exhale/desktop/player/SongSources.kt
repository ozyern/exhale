/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.openflac.OpenFlac
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.StreamSource
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/** Where a song plays from, for the player and for downloads alike. */
object SongSources {
    private const val LosslessLookupMs = 8_000L

    /** How long a song already being listened to on another device waits to hear of a lossless copy on this PC. */
    private const val CarryOnMs = 400L

    /** A source this slow gives way to whichever of the others has already answered. */
    private const val SaavnPatienceMs = 4_000L

    private val _picked = MutableStateFlow<Map<String, StreamSource>>(emptyMap())

    /** Songs whose source was chosen by hand in the player, until Exhale closes. */
    val picked = _picked.asStateFlow()

    /** Plays [songId] from [source] and nothing else; null goes back to the order in Settings. */
    fun pick(songId: String, source: StreamSource?) = _picked.update { if (source == null) it - songId else it + (songId to source) }

    /**
     * Each source in the listener's order (Settings, or first-run setup), all asked at once, so a later
     * choice is ready the moment an earlier one comes up empty or takes too long. A lossless copy that
     * arrives after that isn't wasted: the player moves onto it.
     *
     * With [carryOn], the song is being listened to already and must not go quiet: a lossless copy on some
     * server, which can take many seconds to reach the middle of a song, is left for the player to move onto.
     */
    suspend fun choose(song: SongItem, carryOn: Boolean = false): Result<ResolvedStream> {
        val only = _picked.value[song.id] ?: return Downloads.streamFor(song.id)?.let { Result.success(it) } ?: inOrder(song, carryOn)
        val chosen = when (only) {
            StreamSource.LOSSLESS -> LosslessLibrary.lookup(song)?.let { withTimeoutOrNull(LosslessLookupMs * 2) { it.await() } }
            StreamSource.SAAVN -> runCatching { SaavnStreams.match(song) }.getOrNull()
            StreamSource.YOUTUBE -> return StreamResolver.resolve(song.id)
        }
        if (chosen != null) return Result.success(chosen)
        StreamLog.add("Exhale: ${song.id} isn't on ${only.label}, playing it from the usual sources")
        pick(song.id, null)
        return inOrder(song, carryOn)
    }

    /**
     * Where [stream] is read from. A remote lossless file goes through [LosslessRangeProxy]: one
     * connection to those hosts is slower than the music. YouTube's own FLAC is only served in the
     * shape MediaProxy asks for, so it stays as it is.
     */
    fun address(stream: ResolvedStream): String =
        if (stream.lossless && LosslessRangeProxy.wants(stream.url) && !StreamResolver.isYouTubeMedia(stream.url)) {
            LosslessRangeProxy.serve(stream.url, stream.headers)
        } else {
            OpenFlac.fastUrl(stream.url)
        }

    private suspend fun inOrder(song: SongItem, carryOn: Boolean): Result<ResolvedStream> = coroutineScope {
        val settings = AppSettings.current
        val lookup = if (settings.preferLossless) LosslessLibrary.lookup(song) else null
        val saavn = if (settings.saavnStreaming) async { runCatching { SaavnStreams.match(song) }.getOrNull() } else null
        val youtube = async { StreamResolver.resolve(song.id) }
        // Saavn-or-nothing: a song JioSaavn hasn't got isn't swapped for YouTube's audio.
        val youtubeAllowed = saavn == null || settings.saavnFallbackToYouTube

        fun settle(stream: ResolvedStream): Result<ResolvedStream> {
            youtube.cancel()
            saavn?.cancel()
            return Result.success(stream)
        }
        for (source in StreamSource.order(settings.sourceOrder)) {
            val chosen = when (source) {
                StreamSource.LOSSLESS -> lookup?.let {
                    withTimeoutOrNull(if (carryOn) CarryOnMs else LosslessLookupMs) { it.await()?.takeUnless { copy -> carryOn && LosslessRangeProxy.wants(copy.url) } ?: youtube.await().getOrNull()?.takeIf { s -> s.lossless } }
                }
                StreamSource.SAAVN -> saavn?.orElseAnyReady(youtube.takeIf { youtubeAllowed })
                StreamSource.YOUTUBE -> if (youtubeAllowed) youtube.await().getOrNull() else null
            }
            if (chosen != null) return@coroutineScope settle(chosen)
        }
        // Nothing in order had it: a copy that turns up late is still better than no song at all.
        saavn?.await()?.let { return@coroutineScope settle(it) }
        lookup?.let { withTimeoutOrNull(LosslessLookupMs) { it.await() } }?.let { return@coroutineScope settle(it) }
        if (!youtubeAllowed) return@coroutineScope Result.failure(IllegalStateException("Not on JioSaavn, and YouTube is turned off for it"))
        youtube.await()
    }

    /** JioSaavn's answer, unless it is dragging its feet while YouTube's stream is already in hand. */
    private suspend fun Deferred<ResolvedStream?>.orElseAnyReady(youtube: Deferred<Result<ResolvedStream>>?): ResolvedStream? {
        withTimeoutOrNull(SaavnPatienceMs) { return@withTimeoutOrNull Result.success(await()) }?.let { return it.getOrNull() }
        return if (youtube != null) youtube.await().getOrNull() ?: await() else await()
    }
}
