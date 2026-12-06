/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.lyrics

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class LyricsEngineTest {
    private val song = LyricsRequest("vid", "Midnight Avenue", "The Example Band", 200)

    private fun lines(word: Boolean, words: String = "midnight avenue lights the city up tonight"): String =
        (0 until 8).joinToString("\n") { i ->
            val t = "00:${(10 + i * 20).toString().padStart(2, '0')}.000"
            val mid = "00:${(11 + i * 20).toString().padStart(2, '0')}.000"
            val end = "00:${(12 + i * 20).toString().padStart(2, '0')}.000"
            val (first, rest) = words.substringBefore(' ') to words.substringAfter(' ')
            if (word) "[$t]<$t|$mid>$first <$mid|$end>$rest" else "[$t]$words"
        }

    private class Fake(override val id: String, val delayMs: Long, val answer: String?, val inFlight: AtomicInteger? = null, val peak: AtomicInteger? = null) : LyricsProvider {
        override suspend fun getLyrics(id: String, title: String, artist: String, duration: Int, album: String?): Result<String> {
            val now = inFlight?.incrementAndGet() ?: 0
            peak?.updateAndGet { maxOf(it, now) }
            try {
                delay(delayMs)
            } finally {
                inFlight?.decrementAndGet()
            }
            return answer?.let { Result.success(it) } ?: Result.failure(NoSuchElementException())
        }
    }

    private class MemoryStore : LyricsCacheStore {
        val map = HashMap<String, CachedLyrics>()
        override fun read(key: String) = map[key]
        override fun write(key: String, value: CachedLyrics) { map[key] = value }
        override fun clear() = map.clear()
    }

    private var clock = 1_000_000L
    private fun engine(store: LyricsCacheStore? = null, timeout: Long = 300, grace: Long = 200, notFound: Long = 300, total: Long = 800) =
        LyricsEngine(store, { clock }, perSourceTimeoutMs = timeout, graceMs = grace, notFoundMs = notFound, maxTotalMs = total)

    @BeforeTest
    fun healthy() = runBlocking { SourceHealth.reset() }

    @Test
    fun theFirstAnswerIsReportedBeforeTheLookupEnds() = runBlocking {
        val start = TimeSource.Monotonic.markNow()
        var firstAt = -1L
        val pick = engine().lookup(song, listOf(Fake("Line", 20, lines(false)), Fake("Word", 150, lines(true)))) {
            if (it.pick != null && firstAt < 0) firstAt = start.elapsedNow().inWholeMilliseconds
        }
        assertTrue(firstAt in 0..120, "first lyrics at $firstAt ms")
        assertEquals("Word", pick?.provider)
        assertEquals(LyricsSyncLevel.WORD, pick?.sync)
    }

    @Test
    fun anUnbleepedWordTimedAnswerEndsTheLookup() = runBlocking {
        val start = TimeSource.Monotonic.markNow()
        val pick = engine(timeout = 2_000, total = 3_000).lookup(song, listOf(Fake("Word", 30, lines(true)), Fake("Slow", 1_500, lines(false))))
        assertEquals("Word", pick?.provider)
        assertTrue(start.elapsedNow().inWholeMilliseconds < 500)
    }

    @Test
    fun aLineTimedAnswerWaitsOnlyTheGrace() = runBlocking {
        val start = TimeSource.Monotonic.markNow()
        val pick = engine(timeout = 2_000, grace = 200, total = 3_000)
            .lookup(song, listOf(Fake("Line", 30, lines(false)), Fake("Slow", 1_500, lines(true))))
        val took = start.elapsedNow().inWholeMilliseconds
        assertEquals("Line", pick?.provider)
        assertTrue(took in 200..700, "took $took ms")
    }

    @Test
    fun nothingFoundIsSaidAtTheNotFoundDeadline() = runBlocking {
        val start = TimeSource.Monotonic.markNow()
        var verdictAt = -1L
        val pick = engine(timeout = 600, notFound = 300, total = 800).lookup(song, listOf(Fake("A", 50, null), Fake("B", 700, null))) {
            if (it.settled && it.pick == null && !it.done && verdictAt < 0) verdictAt = start.elapsedNow().inWholeMilliseconds
        }
        assertNull(pick)
        assertTrue(verdictAt in 280..450, "verdict at $verdictAt ms")
    }

    @Test
    fun noMoreThanSixSourcesAreAskedAtOnce() = runBlocking {
        val inFlight = AtomicInteger()
        val peak = AtomicInteger()
        val sources = (1..12).map { Fake("S$it", 60, null, inFlight, peak) }
        engine(timeout = 500, notFound = 400, total = 1_000).lookup(song, sources)
        assertTrue(peak.get() in 1..6, "peak ${peak.get()}")
    }

    @Test
    fun repeatPlaysAndNoLyricsComeFromTheCache() = runBlocking {
        val store = MemoryStore()
        val calls = AtomicInteger()
        val counting = object : LyricsProvider {
            override val id = "Counting"
            override suspend fun getLyrics(id: String, title: String, artist: String, duration: Int, album: String?): Result<String> {
                calls.incrementAndGet()
                return Result.failure(NoSuchElementException())
            }
        }
        assertNull(engine(store).lookup(song, listOf(counting)))
        // A new engine (the app restarted) on the same store: no source is asked again.
        assertNull(engine(store).lookup(song, listOf(counting)))
        assertEquals(1, calls.get())
        // A week later it is asked again.
        clock += 8L * 24 * 60 * 60 * 1000
        engine(store).lookup(song, listOf(counting))
        assertEquals(2, calls.get())
    }
}
