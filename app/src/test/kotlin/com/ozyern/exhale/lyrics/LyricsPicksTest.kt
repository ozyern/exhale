package com.ozyern.exhale.lyrics

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class LyricsPicksTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun `a chosen source stays with its song across launches until a refetch`() {
        LyricsPicks(context).pin("song", "Kugou")
        val later = LyricsPicks(context)
        assertTrue(later.holds("song", "Kugou"))
        assertFalse(later.holds("song", "LrcLib"))
        assertFalse(later.holds("other", "Kugou"))
        later.release("song")
        assertFalse(LyricsPicks(context).holds("song", "Kugou"))
    }

    @Test
    fun `a lyric file next to the song is read`() {
        val song = folder.newFile("Song.mp3")
        assertNull(EmbeddedLyrics.beside(song.path))
        File(folder.root, "Song.lrc").writeText("\uFEFF[00:01.00]Words")
        assertEquals("[00:01.00]Words", EmbeddedLyrics.beside(song.path))
    }
}
