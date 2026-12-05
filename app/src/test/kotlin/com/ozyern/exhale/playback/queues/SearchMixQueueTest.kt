package com.ozyern.exhale.playback.queues

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SearchMixQueueTest {

    @Test
    fun searchPlaysTheSongsMixByDefault() {
        val queue = searchResultQueue(earrings, searchResults, title = "Searched songs")

        assertTrue(queue is YouTubeQueue)
        assertEquals(PlaybackSource.SEARCH, queue.source)
        assertEquals(earrings.id, queue.preloadItem?.id)
    }

    @Test
    fun aLoneResultStillPlaysTheMix() {
        val queue = searchResultQueue(earrings, listOf(earrings), mode = SearchQueueMode.SEARCH_RESULTS)

        assertTrue(queue is YouTubeQueue)
    }

    @Test
    fun searchResultsModeQueuesTheResultsWithoutTheSongsOtherVersions() = runBlocking {
        val queue = searchResultQueue(earrings, searchResults, title = "Searched songs", mode = SearchQueueMode.SEARCH_RESULTS)

        assertTrue(queue is ListQueue)
        assertEquals(PlaybackSource.SEARCH, queue.source)
        val status = queue.getInitialStatus()
        assertEquals(
            listOf("golden", "earrings", "hoop", "sweet-boy"),
            status.items.map { it.mediaId },
        )
        assertEquals(1, status.mediaItemIndex)
    }

    @Test
    fun theMixFallsBackToTheResultsOnlyWhenItCannotBeFetched() = runBlocking {
        val mix = Queue.Status("Earrings Mix", emptyList(), 0)
        val results = Queue.Status("Searched songs", emptyList(), 0)

        assertSame(mix, mixOrFallback(results) { mix })
        assertSame(results, mixOrFallback(results) { error("offline") })
    }

    @Test(expected = IllegalStateException::class)
    fun withNoFallbackAFailedMixStillFails(): Unit = runBlocking {
        mixOrFallback(null) { error("offline") }
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsNeverSwallowedByTheFallback(): Unit = runBlocking {
        mixOrFallback(Queue.Status(null, emptyList(), 0)) { throw CancellationException("left the screen") }
    }

    @Test
    fun identifyTellsOtherCutsFromOtherSongs() {
        val original = MixCleanup.identify("Earrings", listOf("Malcolm Todd"))
        val spedUp = MixCleanup.identify("Earrings (Sped Up)", listOf("Nightcore Uploads"))
        val live = MixCleanup.identify("Earrings - Live at the Roxy", listOf("Malcolm Todd"))
        val lyrics = MixCleanup.identify("Malcolm Todd - Earrings Lyrics", listOf("Lyric Vibes"))
        val featuring = MixCleanup.identify("Earrings (feat. Someone)", listOf("Malcolm Todd - Topic"))
        val golden = MixCleanup.identify("Golden Earrings", listOf("Someone Else"))

        assertEquals("earrings", spedUp.baseTitle)
        assertTrue(spedUp.alternate)
        assertEquals("earrings", live.baseTitle)
        assertTrue(live.alternate)
        assertTrue(lyrics.alternate)
        assertEquals(original.key, featuring.key)
        assertFalse(featuring.alternate)
        assertEquals("golden earrings", golden.baseTitle)
        assertFalse(golden.alternate)
    }

    @Test
    fun cleanKeepsThePlayingSongAndDropsItsVersionsAndRepeats() {
        val items = listOf(
            Row("Golden Earrings", "Someone Else"),
            Row("Earrings", "Malcolm Todd"),
            Row("Earrings (Sped Up)", "Nightcore Uploads"),
            Row("Malcolm Todd - Earrings (Lyrics)", "Lyric Vibes"),
            Row("Earrings", "Malcolm Todd"),
            Row("Sweet Boy", "Malcolm Todd"),
            Row("Sweet Boy (Official Audio)", "Malcolm Todd"),
            Row("Babydoll", "Dominic Fike"),
        )
        val origin = MixCleanup.identify("Earrings", listOf("Malcolm Todd"))
        val seen = HashSet<String>()

        val first = MixCleanup.clean(items, keepIndex = 1, origin = origin, track = Row::track, seen = seen)

        assertEquals(
            listOf("Golden Earrings", "Earrings", "Sweet Boy", "Babydoll"),
            first.items.map { it.title },
        )
        assertEquals(1, first.keptIndex)

        // A later page of the same mix repeats nothing already queued.
        val next = MixCleanup.clean(
            listOf(Row("Babydoll", "Dominic Fike"), Row("Loser", "Malcolm Todd"), Row("Earrings - Live", "Malcolm Todd")),
            keepIndex = -1,
            origin = origin,
            track = Row::track,
            seen = seen,
        )
        assertEquals(listOf("Loser"), next.items.map { it.title })
    }

    private data class Row(val title: String, val artist: String) {
        fun track() = MixCleanup.identify(title, listOf(artist))
    }

    private fun song(id: String, title: String, artist: String) =
        SongItem(id = id, title = title, artists = listOf(Artist(artist, null)), thumbnail = "")

    private val earrings = song("earrings", "Earrings", "Malcolm Todd")
    private val searchResults = listOf(
        song("golden", "Golden Earrings", "Someone Else"),
        earrings,
        song("earrings-sped", "Earrings (Sped Up)", "Nightcore Uploads"),
        song("hoop", "Hoop Earrings", "Another Artist"),
        song("earrings-dup", "Earrings", "Malcolm Todd"),
        song("sweet-boy", "Sweet Boy", "Malcolm Todd"),
    )
}
