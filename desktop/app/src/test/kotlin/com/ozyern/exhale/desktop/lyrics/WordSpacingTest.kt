/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

/** Word-synced lines keep the spaces between their words, and syllables of one word stay joined. */
class WordSpacingTest {
    private fun wordsOf(lyrics: String): List<String> =
        (LyricsParser.toLyrics(lyrics, "test") as Lyrics.Synced).lines.first().words.map { it.text }

    @Test
    fun wordsKeepTheirSpaces() {
        val words = wordsOf("[00:01.00]<00:01.00>all <00:01.40>the <00:01.80>words\n[00:04.00]<00:04.00>next")
        assertEquals(listOf("all ", "the ", "words"), words)
        assertEquals("all the words", words.joinToString(""))
    }

    @Test
    fun syllablesStayOneWord() {
        val words = wordsOf("[00:01.00]<00:01.00>beau<00:01.30>ti<00:01.60>ful <00:02.00>day\n[00:04.00]<00:04.00>next")
        assertEquals("beautiful day", words.joinToString(""))
    }
}
