/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation.NavController
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.ui.component.LocalMenuState
import com.ozyern.exhale.ui.component.MenuPlace
import com.ozyern.exhale.ui.component.MoreMenuRow

/** The artists of a song who have a page of their own, each once. */
internal fun List<MediaMetadata.Artist>.withPages(): List<MediaMetadata.Artist> =
    filter { !it.id.isNullOrBlank() }.distinctBy { it.id }

/**
 * Opens the artist of a tapped song. With several, a menu at the finger asks which; [onOpen] runs once one is
 * chosen, so the player only steps down when there is somewhere to go.
 */
@Composable
internal fun rememberArtistOpener(navController: NavController, onOpen: () -> Unit): (List<MediaMetadata.Artist>) -> Unit {
    val menu = LocalMenuState.current
    return remember(menu, navController, onOpen) {
        { artists ->
            fun open(artist: MediaMetadata.Artist) {
                onOpen()
                navController.navigate("artist/${artist.id}") { launchSingleTop = true }
            }
            val pages = artists.withPages()
            when (pages.size) {
                0 -> Unit
                1 -> open(pages[0])
                else -> menu.showQuick {
                    pages.forEach { artist ->
                        MoreMenuRow(
                            label = artist.name,
                            place = MenuPlace.Artist,
                            onClick = {
                                menu.dismiss()
                                open(artist)
                            },
                        )
                    }
                }
            }
        }
    }
}
