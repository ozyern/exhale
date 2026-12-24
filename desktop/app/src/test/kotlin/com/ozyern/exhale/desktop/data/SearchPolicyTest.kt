/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.data

import com.ozyern.exhale.innertube.models.Album
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.Artist
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem
import com.ozyern.exhale.innertube.pages.AlbumPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPolicyTest {
    private val singer = Artist("Known Singer", "UCsinger")
    private val record = AlbumItem(browseId = "MPREb_1", playlistId = "OL1", title = "Slow n' Easy", artists = listOf(singer), thumbnail = "")

    private fun song(id: String, title: String, by: Artist, plays: Long?, album: AlbumItem? = null) =
        SongItem(id = id, title = title, artists = listOf(by), album = album?.let { Album(it.title, it.browseId) }, thumbnail = "", playCount = plays)

    private val hit = song("hit", "The Hit", singer, 900_000_000, record)
    private val deepCut = song("cut", "Deep Cut", singer, null, record)
    private val upload = song("upload", "Slow n Easy", Artist("Somebody", "UCx"), 12)

    private fun page(query: String, card: YTItem?, cardItems: List<YTItem>, listed: List<YTItem>, album: AlbumPage? = null) =
        SearchPolicy.arrange(SearchEvidence(query, card, cardItems, listed, listed, album), emptyList())

    @Test
    fun theCataloguesAlbumLeadsWithItsOwnSongs() {
        val stranger = ArtistItem(id = "UCn", title = "Nyx", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)
        val star = ArtistItem(id = "UCsinger", title = "Known Singer", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)
        val found = page("slow n easy", record, listOf(hit), listOf(upload, stranger, star, hit), AlbumPage(record, listOf(deepCut, hit), emptyList()))
        assertEquals(record, found.top)
        assertEquals(listOf("hit", "cut"), found.songs.map { it.id })
        assertEquals(listOf("Known Singer"), found.artists.map { it.title })
    }

    @Test
    fun aHitBeatsAnUnknownSongOfTheSameName() {
        val famous = song("famous", "Slow n Easy", singer, 80_000_000)
        assertEquals(famous, SearchPolicy.top("slow n easy", upload, listOf(famous, upload)))
        assertEquals("asked for by name", upload, SearchPolicy.top("slow n easy somebody", upload, listOf(famous, upload)))
    }

    @Test
    fun anUnknownSongIsStillFoundWhenItIsAllThereIs() {
        val found = page("slow n easy", upload, emptyList(), listOf(upload, song("other", "Slow n Easy", Artist("Another", "UCy"), 9)))
        assertEquals("upload", found.top?.id)
        assertEquals(listOf("other"), found.songs.map { it.id })
    }

    @Test
    fun withNoCardTheKnownAlbumOfThatNameLeads() {
        assertEquals(record, SearchPolicy.top("slow n easy", null, listOf(upload, record, hit)))
    }

    @Test
    fun fillerNeedsAskingFor() {
        assertTrue(SearchPolicy.isFiller("midnight", "40 Minutes of Calm Piano"))
        assertTrue(SearchPolicy.isFiller("the hit", "The Hit (Slowed + Reverb)"))
        assertFalse(SearchPolicy.isFiller("the hit slowed reverb", "The Hit (Slowed + Reverb)"))
        assertFalse(SearchPolicy.isFiller("minutes to midnight", "Minutes to Midnight"))
    }

    @Test
    fun answersExpireAndTheOldestGoesFirst() {
        var now = 0L
        val answers = RecentAnswers<String>(size = 2, lifeMs = 100) { now }
        answers["a"] = "1"
        answers["b"] = "2"
        assertEquals("1", answers["a"])
        answers["c"] = "3"
        assertNull(answers["b"])
        now = 101
        assertNull(answers["a"])
    }
}
