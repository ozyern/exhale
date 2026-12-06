/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

/** One song, as the lyrics sources are asked about it. [durationSec] is the best length known (0: unknown). */
data class LyricsRequest(
    val id: String,
    val title: String,
    val artist: String,
    val durationSec: Int,
    val album: String? = null,
)

/** What the engine settled on: the source, its lyrics in Exhale's stored format, and their timing. */
data class LyricsPick(val provider: String, val lyrics: String, val sync: LyricsSyncLevel)

/**
 * A lookup's progress, as each caller sees it: the best lyrics so far ([pick], null while none),
 * whether the "no lyrics" verdict may be shown yet ([settled]: true once either something is in
 * hand or the not-found deadline has passed with nothing), and whether the lookup is over.
 */
data class LyricsProgress(val pick: LyricsPick?, val settled: Boolean, val done: Boolean, val fromCache: Boolean = false)

/** Where finished lookups are kept between runs (disk on Android and Windows). */
interface LyricsCacheStore {
    fun read(key: String): CachedLyrics?
    fun write(key: String, value: CachedLyrics)
    fun clear()
}

/** A finished lookup: [pick] null means no source had lyrics. [savedAtMs] is wall-clock time. */
data class CachedLyrics(val pick: LyricsPick?, val savedAtMs: Long)

/**
 * The one lyrics engine, used by the Android app and Exhale for Windows alike.
 *
 * - Sources are asked in the listener's priority order, at most [maxConcurrent] at a time (a
 *   phone on mobile data opening seventeen connections at once is slower, not faster), each
 *   given [perSourceTimeoutMs].
 * - Every answer goes through [LyricsUpgradePolicy] (sources agreeing with each other, saying the
 *   song's name, not bleeped, better timing, then priority); each time the best changes, callers
 *   hear about it at once, so the first good lyrics show while slower sources are still out.
 * - It stops as soon as an unbleeped word-timed answer is in, or [graceMs] after the first synced
 *   one (time for a word-timed source to beat a line-timed one). With nothing found by
 *   [notFoundMs] callers may say "no lyrics"; a late answer still swaps in until [maxTotalMs].
 * - Results are cached in memory and in [store], "no lyrics" included: line-timed, plain and
 *   not-found for [staleAfterMs], word-timed (nothing can beat them) for [wordStaleAfterMs].
 * - A prefetch and the playback start asking for the same song share one lookup.
 * - A source that keeps coming back empty for songs other sources do have is skipped for the
 *   rest of the session ([SourceHealth]).
 */
class LyricsEngine(
    private val store: LyricsCacheStore? = null,
    private val now: () -> Long,
    val perSourceTimeoutMs: Long = 3_000,
    val graceMs: Long = 2_000,
    val notFoundMs: Long = 3_000,
    val maxTotalMs: Long = 8_000,
    val maxConcurrent: Int = 6,
    val staleAfterMs: Long = 7L * 24 * 60 * 60 * 1000,
    val wordStaleAfterMs: Long = 30L * 24 * 60 * 60 * 1000,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val memory = LinkedHashMap<String, CachedLyrics>(64, 0.75f, true)
    private val running = HashMap<String, Running>()

    private class Running(val progress: MutableStateFlow<LyricsProgress>, val job: Job)

    /** Optional per-step timing, for the probes and debug logs: source, milliseconds, outcome. */
    var trace: ((String) -> Unit)? = null

    /**
     * The cache key: the recording (id and the length it was asked with — half the sources match on
     * length, so a lookup made before the length was known is a different question) and which
     * sources were asked, in which order (so changing them is never answered from an old lookup).
     */
    fun cacheKey(request: LyricsRequest, providers: List<LyricsProvider>): String {
        val policy = providers.joinToString(",") { it.id }.hashCode().toUInt().toString(16)
        val duration = if (request.durationSec > 0) "@${request.durationSec}" else ""
        return "${request.id}$duration#$policy"
    }

    /** A fresh cached result for this song, without asking anyone. */
    suspend fun cached(request: LyricsRequest, providers: List<LyricsProvider>): CachedLyrics? =
        fresh(cacheKey(request, providers))

    private suspend fun fresh(key: String): CachedLyrics? {
        val hit = lock.withLock { memory[key] } ?: store?.let { runCatching { it.read(key) }.getOrNull() }?.also {
            lock.withLock { remember(key, it) }
        } ?: return null
        val age = now() - hit.savedAtMs
        val limit = if (hit.pick?.sync == LyricsSyncLevel.WORD) wordStaleAfterMs else staleAfterMs
        return hit.takeIf { age in 0..limit }
    }

    private fun remember(key: String, value: CachedLyrics) {
        memory[key] = value
        while (memory.size > 64) memory.remove(memory.keys.first())
    }

    /** Forgets every cached result (a source was switched on or off, or the listener asked). */
    suspend fun clearCache() {
        lock.withLock { memory.clear() }
        store?.let { runCatching { it.clear() } }
    }

    /**
     * Looks the song up, reporting progress to [onProgress] as it goes (always ending with a
     * `done` report), and returns the final pick, or null for no lyrics.
     *
     * [providers] are the enabled sources in priority order. [fetch] asks one source (by default
     * the provider itself; the Android app routes it through its per-source status tracker).
     * [initial] is lyrics already shown for this song, judged alongside the answers.
     * [useCache] false forces a fresh lookup (the listener asked to refetch).
     */
    suspend fun lookup(
        request: LyricsRequest,
        providers: List<LyricsProvider>,
        fetch: suspend (LyricsProvider, timeoutMs: Long) -> Result<String> = { provider, _ ->
            provider.getLyrics(request.id, request.title, request.artist, request.durationSec, request.album)
        },
        initial: Pair<String, String>? = null,
        useCache: Boolean = true,
        onProgress: suspend (LyricsProgress) -> Unit = {},
    ): LyricsPick? {
        val key = cacheKey(request, providers)
        if (useCache) {
            fresh(key)?.let { hit ->
                trace?.invoke("cache hit ${hit.pick?.provider ?: "no lyrics"}")
                onProgress(LyricsProgress(hit.pick, settled = true, done = true, fromCache = true))
                return hit.pick
            }
        }
        val running = lock.withLock {
            this.running[key]?.takeIf { useCache && it.job.isActive } ?: start(key, request, providers, fetch, initial).also {
                this.running[key] = it
            }
        }
        var last: LyricsProgress? = null
        val final = running.progress.first { progress ->
            if (progress != last) {
                last = progress
                onProgress(progress)
            }
            progress.done
        }
        return final.pick
    }

    private fun start(
        key: String,
        request: LyricsRequest,
        providers: List<LyricsProvider>,
        fetch: suspend (LyricsProvider, Long) -> Result<String>,
        initial: Pair<String, String>?,
    ): Running {
        val progress = MutableStateFlow(LyricsProgress(null, settled = false, done = false))
        val job = scope.launch {
            val pick = try {
                race(request, providers, fetch, initial, progress)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            val result = CachedLyrics(pick, now())
            lock.withLock {
                remember(key, result)
                running.remove(key)
            }
            store?.let { runCatching { it.write(key, result) } }
            progress.value = LyricsProgress(pick, settled = true, done = true)
        }
        return Running(progress, job)
    }

    private suspend fun race(
        request: LyricsRequest,
        all: List<LyricsProvider>,
        fetch: suspend (LyricsProvider, Long) -> Result<String>,
        initial: Pair<String, String>?,
        progress: MutableStateFlow<LyricsProgress>,
    ): LyricsPick? {
        val providers = all.filterNot { SourceHealth.skipped(it.id) }
        // LRCLIB is the fast, reliable line-timed fallback: always among the first asked.
        val order = providers.indices.toMutableList()
        val fallback = providers.indexOfFirst { it.id == "LrcLib" }
        if (fallback > 2) { order.remove(fallback); order.add(2, fallback) }

        val policy = LyricsUpgradePolicy(LyricsSearch.query(request.title, request.artist).first)
        initial?.let { (provider, lyrics) ->
            providers.indexOfFirst { it.id == provider }.takeIf { it >= 0 }?.let { policy.consider(provider, it, lyrics) }
        }
        fun pick() = policy.best?.let { LyricsPick(it.provider, it.lyrics, it.sync) }
        fun bleeped(lyrics: String) = masked.containsMatchIn(lyrics)

        val started = TimeSource.Monotonic.markNow()
        fun elapsed() = started.elapsedNow().inWholeMilliseconds
        val answers = Channel<Triple<Int, Result<String>?, Long>>(Channel.UNLIMITED)
        val jobs = mutableListOf<Deferred<Unit>>()
        val answered = HashMap<Int, Boolean>()
        var inFlight = 0
        var firstSyncedAt = -1L

        fun launchNext() {
            while (inFlight < maxConcurrent && order.isNotEmpty()) {
                val index = order.removeAt(0)
                inFlight++
                jobs += scope.async {
                    val asked = elapsed()
                    val result = try {
                        withTimeoutOrNull(perSourceTimeoutMs) { fetch(providers[index], perSourceTimeoutMs) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Result.failure(error)
                    }
                    answers.send(Triple(index, result, elapsed() - asked))
                }
            }
        }

        try {
            progress.value = LyricsProgress(pick(), settled = pick() != null, done = false)
            launchNext()
            while (inFlight > 0) {
                val t = elapsed()
                val best = policy.best
                // The deadline: grace after the first synced answer; otherwise the not-found verdict
                // (after which only a late answer can still arrive, until the hard cap).
                val deadline = when {
                    firstSyncedAt >= 0 -> firstSyncedAt + graceMs
                    !progress.value.settled -> notFoundMs
                    else -> maxTotalMs
                }.coerceAtMost(maxTotalMs)
                if (t >= deadline) {
                    if (!progress.value.settled && best == null && deadline == notFoundMs) {
                        // Nothing yet: callers may say "no lyrics" now; keep listening until the cap.
                        progress.value = LyricsProgress(null, settled = true, done = false)
                        trace?.invoke("not-found verdict at ${t}ms")
                        continue
                    }
                    break
                }
                val answer = withTimeoutOrNull(deadline - t) { answers.receive() } ?: continue
                val (index, result, took) = answer
                inFlight--
                val provider = providers[index]
                val lyrics = result?.getOrNull()?.takeIf { it.isNotBlank() && it != NOT_FOUND }
                answered[index] = lyrics != null
                trace?.invoke(
                    "${provider.id} ${took}ms (${elapsed()}ms) " + when {
                        result == null -> "timeout"
                        lyrics != null -> LyricsSyncLevel.detect(lyrics).name.lowercase()
                        else -> "empty"
                    },
                )
                if (lyrics != null) {
                    val upgraded = policy.consider(provider.id, index, lyrics)
                    if (upgraded != null) {
                        if (upgraded.sync != LyricsSyncLevel.PLAIN && firstSyncedAt < 0) firstSyncedAt = elapsed()
                        progress.value = LyricsProgress(pick(), settled = true, done = false)
                    }
                    val now = policy.best
                    // Word by word, in time and spelled out: nothing later can beat it.
                    if (now != null && now.sync == LyricsSyncLevel.WORD && !bleeped(now.lyrics)) break
                }
                launchNext()
            }
        } finally {
            jobs.forEach { it.cancel() }
            answers.close()
        }
        val final = pick()
        // Sources that came back empty for a song someone else had are counted against them.
        if (final != null) answered.forEach { (index, found) -> SourceHealth.record(providers[index].id, found) }
        trace?.invoke("done ${elapsed()}ms: ${final?.provider ?: "no lyrics"} ${final?.sync?.name?.lowercase().orEmpty()}")
        return final
    }

    companion object {
        /** The stored marker for "no lyrics" (LyricsEntity.LYRICS_NOT_FOUND on Android). */
        const val NOT_FOUND = "LYRICS_NOT_FOUND"

        private val masked = Regex("""\p{L}\*{2,}|\*{2,}\p{L}|\p{L}\*+\p{L}|(?<!\S)\*{3,}(?!\S)""")
    }
}

/**
 * Sources that keep coming back empty for songs other sources do have lyrics for — a source that
 * needs a key nobody set, or one that has gone down — are skipped for the rest of the session
 * after [Limit] such misses in a row. One answer resets the count.
 */
object SourceHealth {
    private const val Limit = 4
    private val misses = HashMap<String, Int>()
    private val guard = Mutex()

    suspend fun record(id: String, found: Boolean) = guard.withLock {
        if (found) misses.remove(id) else misses[id] = (misses[id] ?: 0) + 1
    }

    suspend fun skipped(id: String): Boolean = guard.withLock { (misses[id] ?: 0) >= Limit }

    suspend fun reset() = guard.withLock { misses.clear() }
}
