/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.lyrics

import android.content.Context
import android.util.LruCache
import com.ozyern.exhale.constants.LyricsProviderOrderKey
import com.ozyern.exhale.constants.PreferredLyricsProvider
import com.ozyern.exhale.constants.PreferredLyricsProviderKey
import com.ozyern.exhale.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import com.ozyern.exhale.extensions.toEnum
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.utils.NetworkConnectivityObserver
import com.ozyern.exhale.utils.dataStore
import com.ozyern.exhale.utils.reportException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class LyricsHelper(
    private val context: Context,
    private val networkConnectivity: NetworkConnectivityObserver,
    private val providerRepository: LyricsProviderRepository,
) {
    /**
     * Resolves the ordered list of lyrics providers from the user's saved priority order.
     * Falls back to migrating the legacy [PreferredLyricsProvider] enum if the new order
     * preference has not been written yet, ensuring a smooth upgrade for existing users.
     */
    private suspend fun resolveLyricsProviders(): List<LyricsProvider> {
        val preferences = context.dataStore.data.first()
        val orderString = preferences[LyricsProviderOrderKey].orEmpty()

        if (orderString.isNotBlank()) {
            return LyricsProviderRegistry.getOrderedProviders(orderString)
        }

        // Use the legacy provider only when the user explicitly saved it; an unset key must keep
        // the LrcLib-first default instead of putting the slower YouLyPlus chain first.
        val preferredEnum = preferences[PreferredLyricsProviderKey]
            ?.let { it.toEnum(PreferredLyricsProvider.YOULYPLUS) }
            ?.let(LyricsProviderSettings::idForLegacyPreference)
            ?: return LyricsProviderRegistry.getDefaultProviderOrder()
                .mapNotNull(LyricsProviderRegistry::getProvider)

        val defaultOrder = LyricsProviderRegistry.getDefaultProviderOrder()
        val migratedOrder = listOf(preferredEnum) + defaultOrder.filter { it != preferredEnum }
        return migratedOrder.mapNotNull(LyricsProviderRegistry::getProvider)
    }

    private val cache = LruCache<String, List<LyricsResult>>(MAX_CACHE_SIZE)
    private var currentLyricsJob: Job? = null

    /**
     * Lyrics for [mediaMetadata], from the shared engine ([LyricsEngine], the same one Exhale for
     * Windows uses): every enabled source in the listener's order, six at a time, three seconds
     * each, the first good lyrics passed to [onUpgrade] the moment they are in and better ones as
     * they arrive. Repeat plays come from the engine's cache, offline too.
     *
     * [durationFallbackSec] is the player's own length for the song, used when its metadata has
     * none (half the sources match on length). [onNotFound] fires after three seconds with nothing,
     * so the screen can say "no lyrics" while a late source may still answer. [useCache] false asks
     * again (the listener chose Refetch).
     */
    suspend fun getLyrics(
        mediaMetadata: MediaMetadata,
        initialLyrics: LyricsWithProvider? = null,
        onUpgrade: suspend (LyricsWithProvider) -> Unit = {},
        durationFallbackSec: Int = 0,
        onNotFound: suspend () -> Unit = {},
        useCache: Boolean = true,
    ): LyricsWithProvider {

        // A file on the phone may carry its own lyrics. Timed ones end the lookup there; plain
        // ones are kept for when no source has anything better, and still work offline.
        val embedded = if (isLocalSong(mediaMetadata.id)) {
            EmbeddedLyrics.forUri(context, mediaMetadata.id)
        } else {
            null
        }
        if (embedded != null && EmbeddedLyrics.isSynced(embedded)) {
            return LyricsWithProvider(embedded, EMBEDDED_PROVIDER)
        }

        val song = mediaMetadata.takeIf { it.duration > 0 || durationFallbackSec <= 0 }
            ?: mediaMetadata.copy(duration = durationFallbackSec)
        val providers = resolveLyricsProviders().usableFor(isLocalSong(song.id))
            .filter { LyricsProviderSettings.isEnabled(context, it) }
        val request = LyricsRequest(
            id = song.id,
            title = song.title,
            artist = song.artists.joinToString { it.name },
            durationSec = song.duration.coerceAtLeast(0),
            album = song.album?.title,
        )
        val notFound = LyricsWithProvider(LYRICS_NOT_FOUND, "Unknown")
        val fallback = embedded?.let { LyricsWithProvider(it, EMBEDDED_PROVIDER) } ?: notFound

        // Offline: whatever the cache holds is still good.
        if (!hasNetworkConnection()) {
            val cached = if (useCache) engine.cached(request, providers) else null
            return cached?.pick?.let { LyricsWithProvider(it.lyrics, it.provider) } ?: fallback
        }

        var verdictSent = false
        val pick = engine.lookup(
            request = request,
            providers = providers,
            fetch = { provider, timeoutMs -> providerRepository.fetch(provider, song, timeoutMs) },
            initial = initialLyrics
                ?.takeIf { it.lyrics.isNotBlank() && it.lyrics != LYRICS_NOT_FOUND }
                ?.let { it.provider to it.lyrics },
            useCache = useCache,
        ) { progress ->
            val found = progress.pick
            when {
                found != null -> if (LyricsProviderSettings.isEnabled(context, found.provider)) {
                    onUpgrade(LyricsWithProvider(found.lyrics, found.provider))
                }
                progress.settled && !progress.done && !verdictSent && embedded == null -> {
                    verdictSent = true
                    onNotFound()
                }
            }
        }
        return pick?.let { LyricsWithProvider(it.lyrics, it.provider) } ?: fallback
    }

    /**
     * Looks the song up ahead of time (the next one in the queue) so it starts with its lyrics
     * already in the cache. Nothing is shown or stored; a lookup already running is joined.
     */
    suspend fun prefetch(mediaMetadata: MediaMetadata) {
        if (isLocalSong(mediaMetadata.id) || mediaMetadata.duration <= 0 || !hasNetworkConnection()) return
        try {
            getLyrics(mediaMetadata)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /** Forgets cached lookups (sources switched on or off, or reordered, are already part of the key). */
    suspend fun clearCache() = engine.clearCache()

    suspend fun getAllLyrics(
        mediaId: String,
        songTitle: String,
        songArtists: String,
        duration: Int,
        album: String? = null,
        callback: (LyricsResult) -> Unit,
    ) {
        currentLyricsJob?.cancel()

        val providers = resolveLyricsProviders().usableFor(isLocalSong(mediaId))
            .filter { LyricsProviderSettings.isEnabled(context, it) }
        // Priority and enabled state are part of the cache identity. Otherwise a
        // previously cached result silently ignores a changed provider order.
        val cacheKey = listOf(mediaId, songArtists, songTitle, duration.toString(), album.orEmpty(),
            providers.joinToString(",") { it.id }).joinToString("|")
        cache.get(cacheKey)?.let { results ->
            results.forEach {
                callback(it)
            }
            return
        }

        if (!hasNetworkConnection()) return

        val allResult = mutableListOf<LyricsResult>()
        currentLyricsJob = CoroutineScope(SupervisorJob()).launch {
            providers.forEach { provider ->
                    try {
                        LyricsProviderSettings.initialize(context, provider)
                        withTimeoutOrNull(10_000) {
                            provider.getAllLyrics(mediaId, songTitle, songArtists, duration, album) { lyrics ->
                                val result = LyricsResult(provider.id, provider.displayName, lyrics)
                                allResult += result
                                callback(result)
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        reportException(e)
                    }
            }
            cache.put(cacheKey, allResult)
        }

        currentLyricsJob?.join()
    }

    fun cancelCurrentLyricsJob() {
        currentLyricsJob?.cancel()
        currentLyricsJob = null
    }

    /** MediaStore content IDs cannot be used by providers that require a YouTube video ID. */
    private fun isLocalSong(id: String): Boolean = id.startsWith("content://")

    private fun hasNetworkConnection(): Boolean = try {
        networkConnectivity.isCurrentlyConnected()
    } catch (_: Exception) {
        // Proceed when the connectivity probe itself fails.
        true
    }

    private fun List<LyricsProvider>.usableFor(isLocalSong: Boolean): List<LyricsProvider> =
        if (!isLocalSong) this else filterNot(LyricsProvider::requiresVideoId)

    /** One engine for the whole app, its finished lookups kept on disk between runs. */
    private val engine: LyricsEngine
        get() = sharedEngine ?: synchronized(LyricsHelper) {
            sharedEngine ?: LyricsEngine(
                store = FileLyricsCache(java.io.File(context.cacheDir, "lyrics")),
                now = ::systemNow,
            ).also { sharedEngine = it }
        }

    companion object {
        private const val MAX_CACHE_SIZE = 3

        @Volatile
        private var sharedEngine: LyricsEngine? = null

        /** Shown as the lyrics' source when they came out of the file itself. */
        const val EMBEDDED_PROVIDER = "Embedded"
    }
}

data class LyricsResult(
    val providerId: String,
    val providerName: String,
    val lyrics: String,
)

data class LyricsWithProvider(
    val lyrics: String,
    val provider: String,
)
