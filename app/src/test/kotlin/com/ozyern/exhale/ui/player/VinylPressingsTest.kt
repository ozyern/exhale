package com.ozyern.exhale.ui.player

import com.ozyern.exhale.R
import com.ozyern.exhale.models.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VinylPressingsTest {
    private fun song(title: String, artist: String = "Sabrina Carpenter", album: String? = null) = MediaMetadata(
        id = title,
        title = title,
        artists = listOf(MediaMetadata.Artist(id = null, name = artist)),
        duration = 160,
        album = album?.let { MediaMetadata.Album(id = it, title = it) },
    )

    @Test
    fun `every song of fruitcake plays from its glitter record`() {
        for (title in listOf("A Nonsense Christmas", "buy me presents", "santa doesn\u2019t know you like i do (Lyric Video)", "cindy lou who", "is it new years yet?", "white xmas")) {
            assertEquals(title, R.drawable.fruitcake_vinyl, pressingFor(song(title)))
        }
        assertEquals(R.drawable.fruitcake_vinyl, pressingFor(song("Another Song", album = "fruitcake")))
    }

    @Test
    fun `other records stay as they were`() {
        assertEquals(R.drawable.tears_vinyl, pressingFor(song("Tears (Official Video)")))
        assertEquals(R.drawable.short_n_sweet_vinyl, pressingFor(song("Juno", album = "Short n' Sweet")))
        assertNull(pressingFor(song("white xmas", artist = "Someone Else")))
    }
}
