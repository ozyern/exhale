/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.data

import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Fills a throwaway profile (-PexhaleAppData=<folder>) with a listener's worth of songs, to try the app on. */
class ProfileSeed {
    @Test
    fun seed() = runBlocking {
        assumeTrue(System.getProperty("exhale.seed") == "1")
        YouTube.visitorData = YouTube.visitorData().getOrThrow()
        val names = listOf(
            "Sabrina Carpenter", "Linkin Park", "Taylor Swift", "The Weeknd", "Billie Eilish", "Coldplay", "Arijit Singh", "Dua Lipa",
            "Bruno Mars", "Olivia Rodrigo", "Imagine Dragons", "Ariana Grande", "Ed Sheeran", "Adele", "Harry Styles",
        )
        val songs = names.map { YouTube.search(it, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items.orEmpty().filterIsInstance<SongItem>() }
        val mixed = (0 until 20).flatMap { i -> songs.mapNotNull { it.getOrNull(i) } }.distinctBy { it.id }
        val people = names.take(4).mapNotNull { name ->
            YouTube.search(name, YouTube.SearchFilter.FILTER_ARTIST).getOrNull()?.items?.firstOrNull()?.let { PreferredArtist(it.id, it.title, it.thumbnail) }
        }
        DesktopPrefs.setArtists(people)
        mixed.reversed().forEach { DesktopPrefs.toggleFavorite(it) }
        mixed.take(40).reversed().forEach { DesktopPrefs.recordPlayed(it) }
        DesktopPrefs.saveQueue(mixed.take(20), 0, 30.0)
        DesktopPrefs.volume = 0
        DesktopPrefs.setupCompleted = true
        DesktopPrefs.onboardingCompleted = true
        AppSettings.update { it.copy(theme = ThemeFruitcake, graphics = "FULL", mediaKeys = false, trayIcon = false, checkUpdates = false) }
        DesktopPrefs.flush()
        println("SEED ${mixed.size} songs, ${people.size} artists")
    }
}
