/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.shell

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import com.ozyern.exhale.desktop.data.Pin
import com.ozyern.exhale.desktop.data.SidebarPrefs
import org.junit.Assert.assertEquals
import org.junit.Test

/** Presses the minimised sidebar from top to bottom and notes what answers. */
class SidebarRailTest {
    private val pins = listOf(
        Pin(Pin.Kind.Album, "album", "An album", "Someone", null),
        Pin(Pin.Kind.Song, "song", "A song", "Someone", null),
    )

    @OptIn(ExperimentalComposeUiApi::class)
    private fun pressed(prefs: SidebarPrefs, height: Int = 1_000): List<String> {
        val answered = ArrayList<String>()
        val scene = ImageComposeScene(SidebarRailWidth.value.toInt(), height) {
            SidebarRail(
                selected = SidebarItem.Home,
                selectedPage = null,
                prefs = prefs,
                pins = pins,
                playlists = emptyList(),
                account = null,
                onSelect = { answered += it.name },
                onPin = { answered += it.id },
                onPlaylist = {},
                onSignIn = {},
                paneMenu = {},
                pinMenu = { _, _ -> },
                playlistMenu = { _, _ -> },
                modifier = Modifier.width(SidebarRailWidth).fillMaxHeight(),
            )
        }
        try {
            var time = 0L
            fun frame() = scene.render(time.also { time += 16_000_000L }).close()
            repeat(3) { frame() }
            for (y in 12 until height - 60 step 6) {
                val at = Offset(28f, y.toFloat())
                scene.sendPointerEvent(PointerEventType.Move, at)
                scene.sendPointerEvent(PointerEventType.Press, at)
                scene.sendPointerEvent(PointerEventType.Release, at)
                frame()
            }
        } finally {
            scene.close()
        }
        // Several presses land on each tile: once is enough.
        return answered.filterIndexed { index, name -> index == 0 || answered[index - 1] != name }
    }

    @Test
    fun everyPlaceAndPinAnswersInTheSidebarsOrder() {
        assertEquals(
            listOf(
                "Search", "Home", "New", "Radio", "album", "song", "RecentlyAdded", "Artists", "Albums", "Songs",
                "MusicVideos", "Downloads", "Flac", "AllPlaylists", "Favorites",
            ),
            pressed(SidebarPrefs(minimized = true)),
        )
    }

    @Test
    fun rowsSwitchedOffOrFoldedStayAway() {
        assertEquals(
            listOf("Search", "Home", "Radio", "AllPlaylists"),
            pressed(SidebarPrefs(minimized = true, off = setOf("New", "Flac", "Favorites"), folded = setOf("Library"))),
        )
    }
}
