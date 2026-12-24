/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.car

import java.util.Locale

/** What a spoken request asks for, before anything is looked up. */
internal sealed interface VoiceRequest {
    /** "Play music": nothing in particular. */
    data object Anything : VoiceRequest

    data object Favorites : VoiceRequest

    data object Downloads : VoiceRequest

    data class Playlist(val name: String) : VoiceRequest

    data class Artist(val name: String) : VoiceRequest

    data class Album(val title: String, val artist: String?) : VoiceRequest

    data class Track(val title: String, val artist: String?) : VoiceRequest

    /** Words with no kind given; the search ranking decides what they name. */
    data class Search(val query: String) : VoiceRequest

    companion object {
        const val FOCUS_ARTIST = "vnd.android.cursor.item/artist"
        const val FOCUS_ALBUM = "vnd.android.cursor.item/album"
        const val FOCUS_PLAYLIST = "vnd.android.cursor.item/playlist"
        const val FOCUS_TRACK = "vnd.android.cursor.item/audio"

        private val APP_SUFFIX = Regex("\\s+(?:on|in|with|using|from)\\s+exhale(?:\\s+music)?[.!?]?$", RegexOption.IGNORE_CASE)
        private val PLAY_PREFIX = Regex("^(?:please\\s+)?(?:play|start|put on|listen to)\\s+", RegexOption.IGNORE_CASE)
        private val FAVORITES = Regex(
            "^(?:(?:all|some)\\s+)?(?:of\\s+)?(?:my\\s+)?(?:(?:liked|favou?rite|loved)(?:\\s+(?:songs|tracks|music))?|favou?rites|likes)$",
        )
        private val DOWNLOADS = Regex("^(?:my\\s+)?(?:downloads|(?:downloaded|offline)\\s+(?:songs|tracks|music))$")
        private val ANYTHING = Regex("^(?:some(?:thing|\\s+music|\\s+songs)?|music|anything|songs|my music)$")
        private val PLAYLIST = Regex("^(?:my\\s+)?playlist\\s+(.+)$|^(?:my\\s+|the\\s+)?(.+?)\\s+playlist$", RegexOption.IGNORE_CASE)
        private val BY_ARTIST = Regex("^(?:songs|music|tracks|something)\\s+(?:by|from)\\s+(.+)$", RegexOption.IGNORE_CASE)
        private val ALBUM = Regex("^(?:the\\s+)?album\\s+(.+?)(?:\\s+by\\s+(.+))?$", RegexOption.IGNORE_CASE)

        fun parse(
            query: String?,
            focus: String? = null,
            title: String? = null,
            artist: String? = null,
            album: String? = null,
            playlist: String? = null,
        ): VoiceRequest {
            val words = clean(query)
            // The wording decides first: "my favorites" also arrives as a playlist or a track of that name.
            val spoken = words.lowercase(Locale.ROOT)
            when {
                FAVORITES.matches(spoken) -> return Favorites
                DOWNLOADS.matches(spoken) -> return Downloads
            }
            fun String?.given() = this?.trim()?.takeIf { it.isNotEmpty() }
            when (focus) {
                FOCUS_PLAYLIST -> playlist.given()?.let { return Playlist(it) }
                FOCUS_ALBUM -> album.given()?.let { return Album(it, artist.given()) }
                FOCUS_ARTIST -> artist.given()?.let { return Artist(it) }
                FOCUS_TRACK -> title.given()?.let { return Track(it, artist.given()) }
            }
            if (spoken.isEmpty() || ANYTHING.matches(spoken)) return Anything
            BY_ARTIST.matchEntire(words)?.let { return Artist(it.groupValues[1].trim()) }
            ALBUM.matchEntire(words)?.let { return Album(it.groupValues[1].trim(), it.groupValues[2].given()) }
            PLAYLIST.matchEntire(words)?.let { match ->
                return Playlist(match.groupValues.drop(1).first { it.isNotEmpty() }.trim())
            }
            return Search(words)
        }

        /** [query] without the command around it; a song that is itself called "Play" stays. */
        fun clean(query: String?): String {
            val said = query.orEmpty().trim().replace('’', '\'')
            val named = said.replace(APP_SUFFIX, "").trim()
            return named.replace(PLAY_PREFIX, "").trim().ifEmpty { named }
        }
    }
}
