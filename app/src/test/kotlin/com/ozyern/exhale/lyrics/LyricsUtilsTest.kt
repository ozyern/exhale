package com.ozyern.exhale.lyrics

import org.junit.Assert.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.Test

class LyricsUtilsTest {
    @Test
    fun parsesRichSyncTextAndWordTimings() {
        val result = LyricsUtils.parseLyrics(
            "[00:01.00]<00:01.00>Hello <00:02.00>world",
        )

        assertEquals(1, result.size)
        assertEquals(1_000L, result.single().time)
        assertEquals("Hello world", result.single().text)
        assertEquals(
            listOf(
                WordTimestamp("Hello", startTime = 1.0, endTime = 2.0),
                WordTimestamp("world", startTime = 2.0, endTime = 2.5),
            ),
            result.single().words,
        )
    }

    @Test
    fun attachesStandardWordTimingsToThePreviousLyricLine() {
        val result = LyricsUtils.parseLyrics(
            "[00:01.00]Hello\n<Hello:1.0:2.0>",
        )

        assertEquals(1, result.size)
        assertEquals("Hello", result.single().text)
        assertEquals(
            listOf(WordTimestamp("Hello", startTime = 1.0, endTime = 2.0)),
            result.single().words,
        )
    }

    @Test
    fun hindiConsonantsKeepTheirOwnVowel() = runBlocking {
        assertEquals("na cha vyom bhoomirn tejo na vaayu:", LyricsUtils.romanizeHindi("न च व्योम भूमिर्न तेजो न वायु:"))
        assertEquals("shivoham shivoham", LyricsUtils.romanizeHindi("शिवोऽहम् शिवोऽहम्"))
        assertEquals("raam", LyricsUtils.romanizeHindi("राम"))
        assertEquals("kamal", LyricsUtils.romanizeHindi("कमल"))
        assertEquals("main teraa hoon", LyricsUtils.romanizeHindi("मैं तेरा हूँ"))
    }

    @Test
    fun hindiClustersAndNuktaReadAsOneSound() = runBlocking {
        assertEquals("kshamaa", LyricsUtils.romanizeHindi("क्षमा"))
        assertEquals("gyaan", LyricsUtils.romanizeHindi("ज्ञान"))
        assertEquals("zindagee", LyricsUtils.romanizeHindi("ज़िंदगी"))
    }

    @Test
    fun punjabiConsonantsKeepTheirOwnVowelAndAddakDoubles() = runBlocking {
        assertEquals("sat sree akaal", LyricsUtils.romanizePunjabi("ਸਤ ਸ੍ਰੀ ਅਕਾਲ"))
        assertEquals("pakkaa", LyricsUtils.romanizePunjabi("ਪੱਕਾ"))
    }
}
