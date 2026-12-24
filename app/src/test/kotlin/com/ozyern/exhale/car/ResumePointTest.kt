package com.ozyern.exhale.car

import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.models.PersistQueue
import com.ozyern.exhale.models.PersistedPlaybackSnapshot
import com.ozyern.exhale.playback.PlaybackStateStore
import com.ozyern.exhale.playback.paginate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ResumePointTest {
    private val songs = List(3) { MediaMetadata(id = "song$it", title = "Song $it", artists = emptyList(), duration = 200) }

    private fun snapshot(index: Int, position: Long, items: List<MediaMetadata> = songs) =
        PersistedPlaybackSnapshot(PersistQueue("Drive", items, index, position), null, null)

    @Test
    fun theQueueComesBackFromDiskWhereItStopped() {
        val store = PlaybackStateStore(Files.createTempDirectory("resume").resolve("state").toFile())
        store.write(snapshot(1, 61_000))
        assertEquals(ResumePoint("Drive", songs, 1, 61_000), store.read()?.resumePoint())
    }

    @Test
    fun aPlaceThatNoLongerExistsFallsBack() {
        assertEquals(ResumePoint("Drive", songs, 2, 0), snapshot(9, 61_000).resumePoint())
        assertEquals(0L, snapshot(0, -5).resumePoint()?.positionMs)
        assertEquals(0L, snapshot(0, 199_900).resumePoint()?.positionMs)
    }

    @Test
    fun nothingSavedIsNothingToResume() {
        assertNull(snapshot(0, 0, emptyList()).resumePoint())
        assertNull(PersistedPlaybackSnapshot(null, null, null).resumePoint())
    }

    @Test
    fun pagesStayInsideTheList() {
        val list = (0 until 5).toList()
        assertEquals(listOf(4), list.paginate(2, 2))
        assertEquals(emptyList<Int>(), list.paginate(3, 2))
        assertEquals(list, list.paginate(0, Int.MAX_VALUE))
        assertEquals(emptyList<Int>(), list.paginate(-1, 2))
    }
}
