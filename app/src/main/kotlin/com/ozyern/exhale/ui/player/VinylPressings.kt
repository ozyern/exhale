/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import com.ozyern.exhale.R
import com.ozyern.exhale.models.MediaMetadata
import java.util.Locale

/**
 * The photograph of a song's actual pressing, where there is one to play instead of a drawn record.
 * Sabrina Carpenter's: from Short n' Sweet, Bed Chem's silver 7", Please Please Please's cream one,
 * Taste's pink one, Espresso's coffee-splash 12" and the album's kiss-print record for the rest of
 * it and its deluxe edition; and from Man's Best Friend, Manchild's clear 7",
 * Tears' red 7", House Tour's pink one, and the album's picture disc for every other song on it;
 * and fruitcake's clear record full of red and green glitter for all six of its songs.
 * Matched on the song, wherever it is playing from.
 */
internal fun pressingFor(song: MediaMetadata): Int? {
    val bySabrina = song.artists.any { it.name.contains("sabrina carpenter", ignoreCase = true) }
    if (!bySabrina) return null
    // The title without what streaming adds to it: "(Official Video)", "- Remastered" and so on.
    val title = song.title.lowercase(Locale.ROOT).substringBefore(" (").substringBefore(" [").substringBefore(" - ")
        .replace(Regex("[^a-z]"), "")
    return when {
        title.startsWith("bedchem") -> R.drawable.bed_chem_vinyl
        title == "pleasepleaseplease" -> R.drawable.please_please_please_vinyl
        title == "taste" -> R.drawable.taste_vinyl
        title == "espresso" -> R.drawable.espresso_vinyl
        title == "manchild" -> R.drawable.manchild_vinyl
        title == "tears" -> R.drawable.tears_vinyl
        title == "housetour" -> R.drawable.house_tour_vinyl
        title in MansBestFriend -> R.drawable.mans_best_friend_vinyl
        title in ShortNSweet -> R.drawable.short_n_sweet_vinyl
        title in FruitcakeSongs -> R.drawable.fruitcake_vinyl
        else -> {
            val album = song.album?.title?.lowercase(Locale.ROOT)?.replace(Regex("[^a-z]"), "").orEmpty()
            when {
                album.startsWith("mansbestfriend") -> R.drawable.mans_best_friend_vinyl
                // The deluxe edition too: its title only adds to this.
                album.startsWith("shortnsweet") -> R.drawable.short_n_sweet_vinyl
                album == "fruitcake" -> R.drawable.fruitcake_vinyl
                else -> null
            }
        }
    }
}

/** The rest of Short n' Sweet and its deluxe edition, as [pressingFor] writes a title. */
private val ShortNSweet = setOf(
    "goodgraces",
    "sharpesttool",
    "coincidence",
    "dumbpoetic",
    "dumbandpoetic",
    "slimpickins",
    "juno",
    "lietogirls",
    "dontsmile",
    "minutes",
    "couldntmakeitanyharder",
    "busywoman",
)

/** fruitcake's songs, as [pressingFor] writes a title. */
private val FruitcakeSongs = setOf(
    "anonsensechristmas",
    "buymepresents",
    "santadoesntknowyoulikeido",
    "cindylouwho",
    "isitnewyearsyet",
    "whitexmas",
)

/** Man's Best Friend's songs, as [pressingFor] writes a title. */
private val MansBestFriend = setOf(
    "mymanonwillpower",
    "sugartalking",
    "wealmostbrokeupagainlastnight",
    "nobodysson",
    "nevergettinglaid",
    "whendidyougethot",
    "amen",
    "goodbye",
    "dontworryillmakeyouworry",
)
