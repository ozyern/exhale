package com.ozyern.exhale.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SearchRankingTest {
    private fun song(
        title: String, artist: String, rank: Int, seconds: Int? = null, official: Boolean = true,
        kind: SearchKind = SearchKind.SONG, quality: Int = 0, top: Boolean = false,
    ) = SearchCandidate("$title/$artist/$rank", title, listOf(artist), kind, rank, seconds, official, top, quality)

    private val espresso = listOf(
        song("Espresso (Slowed + Reverb)", "Chill Edits", 0, 210, official = false, kind = SearchKind.VIDEO),
        song("Espresso (Karaoke Version)", "Sing King", 1, 175),
        song("Espresso", "Sabrina Carpenter", 2, 175),
        song("Espresso (Official Video)", "SabrinaCarpenterVEVO", 3, 201, official = false, kind = SearchKind.VIDEO),
        song("Espresso (Double Shot Version)", "Sabrina Carpenter", 4, 160),
        song("Espresso Macchiato", "Tommy Cash", 5, 170),
        song("Please Please Please", "Sabrina Carpenter", 6, 186),
    )

    private fun first(query: String, from: List<SearchCandidate<String>>) = SearchRanking.rank(query, from).first().candidate

    @Test fun exactTitleLeads() = assertEquals("Espresso/Sabrina Carpenter/2", first("Espresso", espresso).payload)

    @Test fun misspeltTitleAndArtistStillLeads() =
        assertEquals("Espresso/Sabrina Carpenter/2", first("espreso sabrina", espresso).payload)

    @Test fun titleThenArtistInEitherOrder() {
        assertEquals("Espresso/Sabrina Carpenter/2", first("espresso sabrina carpenter", espresso).payload)
        assertEquals("Espresso/Sabrina Carpenter/2", first("Sabrina Carpenter Espresso", espresso).payload)
    }

    @Test fun editsSinkUnlessAskedFor() {
        val ranked = SearchRanking.rank("espresso", espresso).map { it.candidate.title }
        assertTrue(ranked.indexOf("Espresso (Karaoke Version)") > ranked.indexOf("Espresso Macchiato"))
        assertEquals("Chill Edits", first("espresso slowed reverb", espresso).artists.single())
        assertEquals("Sing King", first("espresso karaoke", espresso).artists.single())
    }

    @Test fun theMusicVideoFoldsIntoTheSong() {
        val ranked = SearchRanking.rank("espresso", espresso)
        assertEquals(0, ranked.count { it.candidate.kind == SearchKind.VIDEO && "Official" in it.candidate.title })
    }

    @Test fun partialTitleFindsTheSong() {
        val songs = listOf(
            song("Blinded", "Someone", 0), song("Blinding Lights", "The Weeknd", 1), song("Lights", "Ellie Goulding", 2),
        )
        assertEquals("The Weeknd", first("blinding li", songs).artists.single())
    }

    @Test fun tracksThatShareOneSyllableAreLeftOut() {
        val ranked = SearchRanking.rank(
            "blinding li",
            listOf(
                song("Blinding Lights", "The Weeknd", 0), song("Hit the Lights", "Metallica", 1),
                song("I Said You Lied", "Gladys Knight", 2), song("Blinding Lights", "Loi", 3),
            ),
        )
        assertEquals(listOf("The Weeknd", "Loi"), SearchRanking.relevant(ranked).map { it.candidate.artists.single() })
    }

    @Test fun theSongTheListsAgreeOnLeads() {
        val songs = listOf(
            song("Tum Hi Ho", "Mithoon", 1, 262),
            song("Tum Hi Ho", "Arijit Singh", 2, 262).copy(otherRanks = listOf(0, 0)),
        )
        assertEquals("Arijit Singh", first("tum hi ho", songs).artists.single())
    }

    @Test fun aFirstNameFindsTheKnownArtist() {
        val results = listOf(
            SearchCandidate("artist", "Sabrina Carpenter", emptyList(), SearchKind.ARTIST, 4, official = true, plays = 158_000_000),
            song("Sabrina", "Tiao Carreiro", 1, 180).copy(plays = 2_000_000),
        )
        assertEquals("artist", first("sabrina", results).payload)
    }

    @Test fun anArtistNeedsToMatchByName() {
        val ranked = SearchRanking.rank(
            "espreso sabrina",
            listOf(
                song("Espresso", "Sabrina Carpenter", 0),
                SearchCandidate("sabrina", "Sabrina Carpenter", emptyList(), SearchKind.ARTIST, 1),
                SearchCandidate("dua", "Dua Lipa", emptyList(), SearchKind.ARTIST, 0, official = true, plays = 90_000_000),
            ),
        )
        assertEquals(listOf("Espresso/Sabrina Carpenter/0", "sabrina"), SearchRanking.relevant(ranked).map { it.candidate.payload })
    }

    @Test fun aStandInIsKnownByItsAlbum() {
        val songs = listOf(
            song("Tum Hi Ho", "Mithoon", 0, 262).copy(album = "Instrumental Film Songs", plays = 4_800),
            song("Tum Hi Ho", "Mohammed Irfan", 6, 274).copy(plays = 2_000),
        )
        assertEquals("Mohammed Irfan", first("tum hi ho", songs).artists.single())
        assertEquals("Mithoon", first("tum hi ho instrumental", songs).artists.single())
    }

    @Test fun theInstrumentalDoesNotTakeTheSongsPlace() {
        val songs = listOf(
            SearchCandidate("original", "Tum Hi Ho", listOf("Arijit Singh", "Mithoon"), SearchKind.SONG, 0, 262, plays = 1_300_000_000),
            song("Tum Hi Ho", "Mithoon", 2, 262, quality = 5).copy(plays = 4_800),
        )
        assertEquals("original", first("tum hi ho", songs).payload)
    }

    @Test fun theHitLeadsItsNamesakes() {
        val songs = listOf(
            song("Espresso", "Pennyy", 0, 440, top = true).copy(otherRanks = listOf(3), plays = 7_000),
            song("Espresso", "Kizo", 1, 130).copy(otherRanks = listOf(5), plays = 18_000_000),
            song("Espresso", "Sabrina Carpenter", 8, 175).copy(plays = 1_700_000_000),
        )
        assertEquals("Sabrina Carpenter", first("espresso", songs).artists.single())
    }

    @Test fun artistNameLeadsWithTheArtist() {
        val results = listOf(
            SearchCandidate("artist", "The Weeknd", emptyList(), SearchKind.ARTIST, 0, topCard = true),
            song("Blinding Lights", "The Weeknd", 1), song("The Weeknd", "Some Uploader", 2, official = false),
            song("Starboy", "The Weeknd", 3),
        )
        val ranked = SearchRanking.rank("the weeknd", results).map { it.candidate.payload }
        assertEquals("artist", ranked.first())
        assertTrue(ranked.indexOf("Blinding Lights/The Weeknd/1") < ranked.indexOf("Starboy/The Weeknd/3"))
    }

    @Test fun oneCopyOfASongTheBestOne() {
        val copies = listOf(
            song("Kesariya", "Arijit Singh", 0, 268),
            song("Kesariya (From \"Brahmastra\")", "Arijit Singh", 1, 270, quality = 5),
            song("Kesariya", "Arijit Singh", 2, 180),
        )
        val ranked = SearchRanking.rank("kesariya", copies)
        assertEquals(2, ranked.size)
        assertEquals(5, ranked.first().candidate.quality)
    }

    @Test fun sameTitleByAnotherArtistIsAnotherSong() {
        val two = listOf(song("Hello", "Adele", 0, 295), song("Hello", "Lionel Richie", 1, 295))
        assertEquals(2, SearchRanking.rank("hello", two).size)
    }

    @Test fun hindiKeepsItsVowels() {
        assertEquals("तुम ही हो", SearchText.normalize("तुम ही हो!"))
        assertNotEquals(SearchText.normalize("दिल"), SearchText.normalize("दल"))
    }

    @Test fun titlesLosePackagingOnly() {
        assertEquals("espresso", SearchText.coreTitle("Espresso (Official Video)"))
        assertEquals("bohemian rhapsody", SearchText.coreTitle("Bohemian Rhapsody - Remastered 2011"))
        assertEquals("sunflower", SearchText.coreTitle("Sunflower (feat. Swae Lee)"))
        assertEquals("beyonce", SearchText.coreTitle("Beyoncé"))
        assertEquals("espresso slowed", SearchText.coreTitle("Espresso (Slowed)"))
        assertEquals("with you", SearchText.coreTitle("With You"))
    }
}
