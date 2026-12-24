package com.ozyern.exhale.lyrics

import com.ozyern.exhale.lyrics.providers.JioSaavn
import com.ozyern.exhale.lyrics.providers.Megalobiz
import com.ozyern.exhale.lyrics.providers.NetEase
import com.ozyern.exhale.lyrics.providers.QqMusic
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LyricsMatchTest {
    private fun score(title: String, artist: String, sec: Int, name: String, by: String, length: Int?, untimed: Boolean = false) =
        LyricsMatch.score(title, artist, sec.toDouble(), LyricsMatch.Candidate(name, by, length?.toDouble()), untimed = untimed)

    @Test
    fun apostrophesAccentsAndPunctuationDoNotMatter() {
        assertTrue(score("Don’t Stop Me Now", "Queen", 209, "Don't Stop Me Now", "Queen", 209)!! >= 90)
        assertTrue(score("Déjà Vu", "Beyoncé", 240, "Deja Vu", "Beyonce", 241)!! >= 85)
        assertNotNull(score("Rock & Roll", "Led Zeppelin", 220, "Rock and Roll", "Led Zeppelin", 221))
        assertNotNull(score("Tere Bina", "A. R. Rahman", 309, "Terebina", "A.R. Rahman", 309))
    }

    @Test
    fun remixesAndLiveTakesOnlyMatchThemselves() {
        assertNull(score("Levitating (Remix)", "Dua Lipa", 203, "Levitating", "Dua Lipa", 203))
        assertNull(score("Levitating", "Dua Lipa", 203, "Levitating (The Blessed Madonna Remix)", "Dua Lipa", 203))
        assertNull(score("Creep", "Radiohead", 239, "Creep (Live at Glastonbury)", "Radiohead", 239))
        assertNull(score("Kesariya", "Arijit Singh", 268, "Kesariya (Tamil Version)", "Arijit Singh", 268))
        assertNotNull(score("Levitating (Remix)", "Dua Lipa", 203, "Levitating (Remix) [feat. DaBaby]", "Dua Lipa, DaBaby", 204))
        assertNotNull(score("Live Forever", "Oasis", 276, "Live Forever - Remastered", "Oasis", 276))
    }

    @Test
    fun wordsAloneMayComeFromTheOriginal() {
        assertNotNull(score("Creep (Live)", "Radiohead", 300, "Creep", "Radiohead", 239, untimed = true))
        assertNull(score("Creep", "Radiohead", 239, "Creep (Karaoke)", "Radiohead", 239, untimed = true))
    }

    @Test
    fun anotherCutIsTurnedAwayByItsLength() {
        assertNotNull(score("Blinding Lights", "The Weeknd", 200, "Blinding Lights", "Weeknd", 207))
        assertNull(score("Blinding Lights", "The Weeknd", 200, "Blinding Lights", "The Weeknd", 209))
        assertNotNull(score("Blinding Lights", "The Weeknd", 0, "Blinding Lights", "The Weeknd", 262))
    }

    @Test
    fun sameNameByAnotherActIsAnotherSong() {
        assertNull(score("Stay", "Rihanna", 240, "Stay", "The Kid LAROI", 240))
        assertNull(score("Taste", "Sabrina Carpenter", 157, "Espresso", "Sabrina Carpenter", 157))
        assertNull(score("Ye", "Burna Boy", 231, "Yeat", "Yeat", 231))
    }

    @Test
    fun hindiAndRegionalSongs() {
        assertNotNull(score("Kesariya (From \"Brahmastra\")", "Pritam, Arijit Singh", 268, "Kesariya", "Arijit Singh", 268))
        assertNotNull(score("Re Bawri", "T-Series", 233, "Re Bawri", "Sona Mohapatra", 234))
        assertNull(score("Re Bawri", "T-Series", 233, "Re Bawri", "Sona Mohapatra", 241))
        assertNotNull(score("तुम ही हो", "अरिजीत सिंह", 262, "तुम ही हो", "Arijit Singh", 262))
        assertNotNull(score("Tum Hi Ho", "Arijit Singh", 262, "तुम ही हो", "अरिजीत सिंह", 263))
        assertNull(score("Tum Hi Ho", "Arijit Singh", 262, "तुम ही हो", "अरिजीत सिंह", 268))
        assertTrue(LyricsMatch.fold("की") != LyricsMatch.fold("का"))
    }

    @Test
    fun theSurestHitWinsAndNoneIsAnAnswer() {
        val hits = listOf(
            LyricsMatch.Candidate("Kesariya (Lofi Flip)", "Arijit Singh", 268.0),
            LyricsMatch.Candidate("Kesariya", "Arijit Singh", 262.0),
            LyricsMatch.Candidate("Kesariya", "Arijit Singh", 268.0),
        )
        assertEquals(hits[2], LyricsMatch.best("test", hits, "Kesariya", "Arijit Singh", 268.0) { it })
        assertNull(LyricsMatch.best("test", hits.take(1), "Kesariya", "Arijit Singh", 268.0) { it })
    }

    @Test
    fun cleaningATitleKeepsWhatNamesTheRecording() {
        assertEquals("Song (Artist Remix)", LyricsSearch.query("Song feat. Someone (Artist Remix)", "Singer").first)
        assertEquals("Hello (Live Video)", LyricsSearch.query("Hello (Live Video)", "Adele").first)
        assertEquals("Hello", LyricsSearch.query("Hello (Official Video)", "Adele").first)
    }

    @Test
    fun netEaseAnswers() {
        val search = """{"result":{"songs":[{"id":1,"name":"Halo (Live)","artists":[{"name":"Beyoncé"}],"duration":261000,"album":{"name":"x"}},
            {"id":2,"name":"Halo","artists":[{"name":"Beyoncé"}],"duration":261600,"album":{"name":"I AM"}}]},"code":200}"""
        assertEquals(2L, NetEase.pick(search, "Halo", "Beyonce", 261_000))
        val words = NetEase.parse("""{"lrc":{"lyric":"[00:01.00]Remember those walls"},"yrc":{"lyric":"[1000,900](1000,400,0)Remember (1400,500,0)those"}}""")
        assertTrue(assertNotNull(words).first().isWordSynced)
        assertEquals("Remember those walls", NetEase.parse("""{"lrc":{"lyric":"[00:01.00]Remember those walls"}}""")!!.first().text)
    }

    @Test
    fun qqMusicAnswers() {
        val search = """{"req":{"code":0,"data":{"body":{"song":{"list":[{"mid":"a","name":"Halo","singer":[{"name":"Someone"}],"interval":261},
            {"mid":"b","name":"Halo","title":"Halo","singer":[{"name":"Beyoncé"}],"interval":262,"album":{"name":"I AM"}}]}}}}}"""
        assertEquals("b", QqMusic.pick(search, "Halo", "Beyoncé", 261_000))
        assertEquals("Don't stop", QqMusic.parse("""{"retcode":0,"lyric":"[ti:x]\n[00:02.10]Don&#39;t stop"}""")!!.first().text)
    }

    @Test
    fun jioSaavnAnswers() {
        val search = """{"results":[{"id":"n","title":"Tum Hi Ho","more_info":{"duration":"262","has_lyrics":"false","artistMap":{"primary_artists":[{"name":"Arijit Singh"}]}}},
            {"id":"y","title":"Tum Hi Ho (From &quot;Aashiqui 2&quot;)","more_info":{"duration":"261","has_lyrics":"true","artistMap":{"primary_artists":[{"name":"Mithoon"},{"name":"Arijit Singh"}]}}}]}"""
        assertEquals("y", JioSaavn.pick(search, "Tum Hi Ho", "Arijit Singh", 262_000))
        assertEquals(listOf("Hum Tere", "Tere Bina"), JioSaavn.parse("""{"lyrics":"Hum Tere<br>Tere Bina<br><br>"}""")!!.map { it.text })
    }

    @Test
    fun megalobizLinksNameTheirSong() {
        val named = Megalobiz.nameIn("/lrc/maker/download/Eminem+-+Without+Me+%5B04%3A50.31%5D.54321", "Eminem")
        assertEquals(LyricsMatch.Candidate("Without Me", "Eminem", 290.0), named)
    }
}
