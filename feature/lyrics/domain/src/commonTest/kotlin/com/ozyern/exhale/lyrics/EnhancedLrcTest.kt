package com.ozyern.exhale.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EnhancedLrcTest {
    @Test
    fun backingRowsStartAtTheirFirstWord() {
        val lines = TimedLyricsParser.parse("[00:10.00]<00:10.00>Hold <00:10.50>on\n[bg:<00:11.20>ooh <00:11.60>yeah]")
        val backing = lines.single { it.isBackground }
        assertEquals(11_200L, backing.time)
        assertEquals("ooh yeah", backing.text)
        assertEquals(2, backing.words?.size)
    }

    @Test
    fun syllablesOfOneWordStayJoined() {
        val words = TimedLyricsParser.parse("[00:01.00]<00:01.00>beau<00:01.20>ti<00:01.40>ful <00:01.80>day").single().words!!
        assertEquals(listOf(true, true, false, false), words.map { it.joinsNext })
    }

    @Test
    fun aRowWithoutSpacesJoinsNothing() {
        val words = TimedLyricsParser.parse("[00:01.00]<00:01.00>one<00:01.20>two<00:01.40>three").single().words!!
        assertTrue(words.none { it.joinsNext })
    }

    @Test
    fun singerTagsAreReadNotSung() {
        val lines = TimedLyricsParser.parse("[00:01.00]v1: Hello\n[00:02.00]F: Goodbye\n[00:03.00]<00:03.00>v2: Both <00:03.50>of us\n[00:04.00]Me: a story")
        assertEquals(listOf("Hello", "Goodbye", "Both of us", "Me: a story"), lines.map { it.text })
        assertEquals(listOf("v1", "v2", "v2", null), lines.map { it.agent })
    }
}
