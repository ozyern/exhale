/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import com.ozyern.exhale.models.MediaMetadata.Artist
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistChoiceTest {
    @Test
    fun onlyArtistsWithAPageAreOfferedAndEachOnce() {
        val credits = listOf(Artist("UC1", "First"), Artist(null, "No page"), Artist("", "Blank"), Artist("UC2", "Second"), Artist("UC1", "First"))
        assertEquals(listOf("First", "Second"), credits.withPages().map { it.name })
    }
}
