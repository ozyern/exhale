package com.ozyern.exhale.car

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceRequestTest {
    @Test
    fun theCommandAroundTheWordsIsDropped() {
        assertEquals(VoiceRequest.Search("Short n' Sweet"), VoiceRequest.parse("Play Short n’ Sweet on Exhale"))
        assertEquals(VoiceRequest.Search("Linkin Park"), VoiceRequest.parse("play Linkin Park on exhale"))
        assertEquals(VoiceRequest.Search("Dancing on My Own"), VoiceRequest.parse("Dancing on My Own"))
        assertEquals(VoiceRequest.Search("Play"), VoiceRequest.parse("Play"))
    }

    @Test
    fun ownListsAreKnownByName() {
        listOf("Play my favorites on Exhale", "my favourite songs", "liked songs", "play my likes").forEach {
            assertEquals(it, VoiceRequest.Favorites, VoiceRequest.parse(it))
        }
        assertEquals(VoiceRequest.Downloads, VoiceRequest.parse("play my downloads"))
        assertEquals(VoiceRequest.Downloads, VoiceRequest.parse("offline music on Exhale"))
        assertEquals(VoiceRequest.Playlist("Road Trip"), VoiceRequest.parse("play my Road Trip playlist"))
        assertEquals(VoiceRequest.Playlist("Road Trip"), VoiceRequest.parse("play playlist Road Trip"))
    }

    @Test
    fun nothingInParticularIsAnything() {
        listOf(null, "", "  ", "play music", "play something", "some music").forEach {
            assertEquals(VoiceRequest.Anything, VoiceRequest.parse(it))
        }
    }

    @Test
    fun theKindTheAssistantNamesWins() {
        assertEquals(VoiceRequest.Artist("Linkin Park"), VoiceRequest.parse("linkin park", VoiceRequest.FOCUS_ARTIST, artist = "Linkin Park"))
        assertEquals(
            VoiceRequest.Album("Short n' Sweet", "Sabrina Carpenter"),
            VoiceRequest.parse("short n sweet", VoiceRequest.FOCUS_ALBUM, artist = "Sabrina Carpenter", album = "Short n' Sweet"),
        )
        assertEquals(VoiceRequest.Track("Numb", null), VoiceRequest.parse("numb", VoiceRequest.FOCUS_TRACK, title = "Numb", artist = " "))
        assertEquals(VoiceRequest.Favorites, VoiceRequest.parse("my favorites", VoiceRequest.FOCUS_PLAYLIST, playlist = "my favorites"))
        assertEquals(VoiceRequest.Search("numb"), VoiceRequest.parse("numb", VoiceRequest.FOCUS_TRACK))
    }

    @Test
    fun artistsAndAlbumsAreHeardInTheWording() {
        assertEquals(VoiceRequest.Artist("Linkin Park"), VoiceRequest.parse("play songs by Linkin Park"))
        assertEquals(VoiceRequest.Album("Meteora", "Linkin Park"), VoiceRequest.parse("play the album Meteora by Linkin Park"))
        assertEquals(VoiceRequest.Album("Meteora", null), VoiceRequest.parse("play album Meteora"))
    }
}
