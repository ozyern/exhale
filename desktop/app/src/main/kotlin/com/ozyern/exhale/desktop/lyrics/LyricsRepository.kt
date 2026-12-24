/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.lyrics

import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.WatchEndpoint
import com.ozyern.exhale.lyrics.FileLyricsCache
import com.ozyern.exhale.lyrics.LyricsEngine
import com.ozyern.exhale.lyrics.LyricsPick
import com.ozyern.exhale.lyrics.LyricsProvider
import com.ozyern.exhale.lyrics.LyricsProviderRegistry
import com.ozyern.exhale.lyrics.LyricsRequest
import com.ozyern.exhale.lyrics.YouTubeLyricsBackend
import com.ozyern.exhale.lyrics.systemNow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/**
 * Lyrics for Exhale for Windows: the shared engine (`feature/lyrics/data`, the Android app's
 * own), with Windows' YouTube client plugged in and its cache under `%APPDATA%\Exhale\lyrics`.
 * Sources, matching, scoring and timing are all the engine's; this only maps a [SongItem] in
 * and the stored lyrics out.
 */
object LyricsRepository {
    init {
        YouTubeLyricsBackend.install(object : YouTubeLyricsBackend {
            override suspend fun lyrics(videoId: String): String? =
                YouTube.next(WatchEndpoint(videoId = videoId)).getOrNull()?.lyricsEndpoint
                    ?.let { YouTube.lyrics(it).getOrNull() }
        })
    }

    private val engine = LyricsEngine(FileLyricsCache(File(DesktopPrefs.dataDir, "lyrics")), ::systemNow)

    /** Every source Windows offers, in the order they're asked out of the box (YouTube captions stay off). */
    val defaultOrder: List<String> = LyricsProviderRegistry.getDefaultProviderOrder()
        .filter(LyricsProviderRegistry::enabledByDefault)

    val providerNames = defaultOrder

    /** The name shown for a source in Settings. */
    fun displayName(id: String): String = LyricsProviderRegistry.getDisplayName(id)

    /** The sources' names before Windows shared the engine, as settings saved them. */
    private val legacyIds = mapOf(
        "lrc.red" to "LrcRed", "Binimum" to "BiniLyrics", "PaxSenix" to "Paxsenix", "LyricsPlus" to "YouLyPlus",
        "KuGou" to "Kugou", "LRCLIB" to "LrcLib", "YouTube Music" to "YouTubeMusic",
    )

    /** A saved source name as the engine's id; old names are carried over. */
    fun idFor(name: String): String = legacyIds[name] ?: name

    /** After a source is switched on or off or moved, so a cached answer doesn't stick. */
    fun clearCache() {
        kotlinx.coroutines.runBlocking { engine.clearCache() }
    }

    /** Songs whose lyrics the listener asked to have from one source, by song; kept until Exhale closes. */
    private val picked = MutableStateFlow<Map<String, String>>(emptyMap())
    val chosen: StateFlow<Map<String, String>> = picked.asStateFlow()

    /** [source] for this song alone, or null to choose among them all again. */
    fun choose(songId: String, source: String?) = picked.update { if (source == null) it - songId else it + (songId to source) }

    /** The sources switched on, in the listener's order. */
    fun enabledSources(): List<String> = providers().map { it.id }

    private fun request(song: SongItem, fallbackDurationSeconds: Int) = LyricsRequest(
        id = song.id,
        title = song.title,
        artist = song.artists.map { it.name }.filter { it.isNotBlank() }.joinToString(", "),
        // The player's length when the song came without one: half the sources match on it.
        durationSec = (song.duration?.takeIf { it > 0 } ?: fallbackDurationSeconds).coerceAtLeast(0),
        album = song.album?.name,
    )

    /** The listener's order (Lyrics → Sources), minus anything switched off. */
    private fun providers(): List<LyricsProvider> {
        val order = AppSettings.current.lyricsProviderOrder.map(::idFor)
        return (order + defaultOrder.filterNot { it in order }).distinct()
            .filter { DesktopPrefs.isLyricsProviderEnabled(it) && it in defaultOrder }
            .mapNotNull(LyricsProviderRegistry::getProvider)
    }

    private fun LyricsPick?.toLyrics(): Lyrics =
        this?.let { LyricsParser.toLyrics(it.lyrics, displayName(it.provider)) } ?: Lyrics.NotFound

    /** The final answer (cached, or once the lookup ends). */
    suspend fun lyricsFor(song: SongItem, fallbackDurationSeconds: Int): Lyrics =
        engine.lookup(request(song, fallbackDurationSeconds), providers()).toLyrics()

    /**
     * The lookup as it goes: null while nothing is in (the view's skeleton), the first good lyrics
     * the moment they arrive, better ones as they replace them, [Lyrics.NotFound] after three
     * seconds with nothing (a late source can still swap lyrics in).
     */
    fun updates(song: SongItem, fallbackDurationSeconds: Int): Flow<Lyrics?> = callbackFlow {
        val job = launch {
            val sources = picked.value[song.id]?.let(LyricsProviderRegistry::getProvider)?.let(::listOf) ?: providers()
            engine.lookup(request(song, fallbackDurationSeconds), sources) { progress ->
                when {
                    progress.pick != null -> send(progress.pick.toLyrics())
                    progress.settled -> send(Lyrics.NotFound)
                }
            }
            close()
        }
        awaitClose { job.cancel() }
    }
}
