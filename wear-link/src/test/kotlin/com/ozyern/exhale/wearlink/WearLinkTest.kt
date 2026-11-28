package com.ozyern.exhale.wearlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearLinkTest {
    @Test
    fun `commands survive the round trip`() {
        listOf(Command.TogglePlay, Command.Next, Command.Previous, Command.Refresh, Command.SeekTo(83_250)).forEach {
            assertEquals(it, Command.decode(it.encode()))
        }
    }

    @Test
    fun `unknown or malformed commands are ignored`() {
        assertNull(Command.decode("shuffle".toByteArray()))
        assertNull(Command.decode("seek:soon".toByteArray()))
        assertNull(Command.decode("seek:-5".toByteArray()))
        assertNull(Command.decode(ByteArray(0)))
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
}
