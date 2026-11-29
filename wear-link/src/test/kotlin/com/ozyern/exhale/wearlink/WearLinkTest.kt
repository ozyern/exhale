package com.ozyern.exhale.wearlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WearLinkTest {
    @Test
    fun `commands survive the round trip`() {
        listOf(
            Command.TogglePlay, Command.Next, Command.Previous, Command.Refresh, Command.SeekTo(83_250),
            Command.PlayOnWatch, Command.PlayOnPhone, Command.Volume(2), Command.Volume(-1),
        ).forEach {
            assertEquals(it, Command.decode(it.encode()))
        }
    }

    @Test
    fun `unknown or malformed commands are ignored`() {
        assertNull(Command.decode("shuffle".toByteArray()))
        assertNull(Command.decode("seek:soon".toByteArray()))
        assertNull(Command.decode("seek:-5".toByteArray()))
        assertNull(Command.decode(ByteArray(0)))
        assertNull(Command.decode("volume:0".toByteArray()))
        assertNull(Command.decode("volume:loud".toByteArray()))
    }

    @Test
    fun `lrc lines are timed and ordered`() {
        val lines = Lyrics.parse(
            """
            [ar:Someone]
            [00:12.50]Second line
            [00:01.2]First line
            [01:02.345]Third line
            """.trimIndent(),
        )
        assertEquals(
            listOf(LyricLine(1_200, "First line"), LyricLine(12_500, "Second line"), LyricLine(62_345, "Third line")),
            lines,
        )
    }

    @Test
    fun `a line with several stamps repeats and word timing is dropped`() {
        val lines = Lyrics.parse("[00:05.00][00:30.00]Chorus <00:05.40>again\n[00:10.00]   \n")
        assertEquals(listOf(LyricLine(5_000, "Chorus again"), LyricLine(30_000, "Chorus again")), lines)
    }

    @Test
    fun `unsynced or empty lyrics give no lines`() {
        assertEquals(emptyList<LyricLine>(), Lyrics.parse("Just words\nwith no times"))
        assertEquals(emptyList<LyricLine>(), Lyrics.parse(null))
        assertEquals(emptyList<LyricLine>(), Lyrics.parse(""))
    }

    @Test
    fun `current line follows the position`() {
        val lines = listOf(LyricLine(1_000, "a"), LyricLine(5_000, "b"), LyricLine(9_000, "c"))
        assertEquals(-1, Lyrics.currentIndex(lines, 500))
        assertEquals(0, Lyrics.currentIndex(lines, 1_000))
        assertEquals(1, Lyrics.currentIndex(lines, 8_999))
        assertEquals(2, Lyrics.currentIndex(lines, 60_000))
        assertEquals(-1, Lyrics.currentIndex(emptyList(), 60_000))
    }

    @Test
    fun `word timing with an end time is not shown as words`() {
        val lines = Lyrics.parse(
            "[00:45.090]<00:45.090|00:46.340>Oh-no-no-no <00:46.875|00:47.129>I've <00:47.129|00:47.433>been " +
                "<00:47.433|00:47.733>there",
        )
        assertEquals(listOf(LyricLine(45_090, "Oh-no-no-no I've been there")), lines)
    }

    @Test
    fun `syllable timing inside a word keeps the word whole`() {
        val lines = Lyrics.parse("[00:01.00]<00:01.00>Hel<00:01.20>lo <00:01.50>world")
        assertEquals(listOf(LyricLine(1_000, "Hello world")), lines)
    }

    @Test
    fun `voice markup is dropped`() {
        // Stored escaped: the break between the lines is a literal backslash-n.
        val lines = Lyrics.parse("[00:02.00]{agent:v1}Lead line\\n[00:03.00]{bg}<00:03.00|00:03.40>(echo)")
        assertEquals(listOf(LyricLine(2_000, "Lead line"), LyricLine(3_000, "(echo)")), lines)
    }

    @Test
    fun `a line of only timing marks gives no line`() {
        assertEquals(emptyList<LyricLine>(), Lyrics.parse("[00:04.00]<00:04.00|00:04.50>  "))
    }

    @Test
    fun `the other device shows only while the phone is quiet`() {
        // The PC playing, the phone paused on a song of its own: the PC.
        assertTrue(PlaybackSource.showOtherDevice(phoneHasSong = true, phonePlaying = false, otherHasSong = true, otherPlaying = true))
        // The phone playing wins.
        assertFalse(PlaybackSource.showOtherDevice(phoneHasSong = true, phonePlaying = true, otherHasSong = true, otherPlaying = true))
        // Both paused: the phone's own song.
        assertFalse(PlaybackSource.showOtherDevice(phoneHasSong = true, phonePlaying = false, otherHasSong = true, otherPlaying = false))
        // Nothing on the phone: the PC's song, even paused.
        assertTrue(PlaybackSource.showOtherDevice(phoneHasSong = false, phonePlaying = false, otherHasSong = true, otherPlaying = false))
        // Nothing anywhere.
        assertFalse(PlaybackSource.showOtherDevice(phoneHasSong = false, phonePlaying = false, otherHasSong = false, otherPlaying = false))
    }
}
