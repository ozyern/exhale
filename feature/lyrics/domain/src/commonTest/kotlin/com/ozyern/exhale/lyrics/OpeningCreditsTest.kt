package com.ozyern.exhale.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals

class OpeningCreditsTest {
    private fun texts(lyrics: String) = TimedLyricsParser.parse(lyrics).map { it.text }.filter { it.isNotBlank() }

    @Test
    fun dropsTheTitleAndCreditsAtTheTop() {
        assertEquals(
            listOf("First sung line"),
            texts("[00:00.00]Starboy - The Weeknd\n[00:01.00]Lyrics by: Abel Tesfaye\n[00:02.00]Composed by Daft Punk\n[00:03.00]作曲 : Someone\n[00:12.00]First sung line"),
        )
    }

    @Test
    fun dropsWordTimedCredits() {
        assertEquals(
            listOf("Hold me"),
            texts("[00:00.00]<00:00.00>Lyrics <00:00.30>by: <00:00.60>Someone\n[00:10.00]<00:10.00>Hold <00:10.50>me"),
        )
    }

    @Test
    fun dropsSongDetailsFromPlainLyrics() {
        val lines = listOf("Song: Gehra Hua", "Singers: Arijit Singh, Armaan Khan", "Music & Lyrics: Someone", "Label: T-Series", "", "Gehra hua")
        assertEquals(4, OpeningCredits.count(lines))
        assertEquals(1, OpeningCredits.count(listOf("Lyrics provided by Musixmatch", "Hello")))
    }

    @Test
    fun keepsSungLinesThatLookAlike() {
        val song = listOf("Tere bina - jee na lage", "Music makes me feel", "Written in the stars", "Lyrics by: me", "Sing: la la")
        assertEquals(0, OpeningCredits.count(song))
    }

    @Test
    fun keepsAFileThatIsOnlyCredits() {
        assertEquals(listOf("Music: Someone"), texts("[00:01.00]Music: Someone"))
    }
}
