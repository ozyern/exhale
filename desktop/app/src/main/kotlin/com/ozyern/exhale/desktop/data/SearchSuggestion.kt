/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.data

import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.SearchSuggestions
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem
import com.ozyern.exhale.search.SearchText

/** Words a search may become, with whose they are where that is known: "Short n' Sweet — Sabrina Carpenter". */
data class SearchSuggestion(val text: String, val by: String? = null) {
    /** What is searched for when it is picked. */
    val query: String get() = if (by == null) text else "$text $by"

    companion object {
        private const val Most = 10
        private const val MostNamed = 4

        fun from(typed: String, found: SearchSuggestions): List<SearchSuggestion> {
            val asked = SearchText.normalize(typed)
            val named = found.recommendedItems
                .filter { asked in SearchText.normalize(it.title) || SearchText.normalize(it.title) in asked }
                .mapNotNull(::named)
                .distinctBy { SearchText.normalize(it.query) }
                .take(MostNamed)
            val taken = named.flatMap { listOf(SearchText.normalize(it.query), SearchText.normalize("${it.by.orEmpty()} ${it.text}")) }.toSet()
            val words = found.queries.filter { SearchText.normalize(it) !in taken }.map { SearchSuggestion(it) }
            return (named + words).distinctBy { SearchText.normalize(it.query) }.take(Most)
        }

        private fun named(item: YTItem): SearchSuggestion? = when (item) {
            is AlbumItem -> SearchSuggestion(item.title, item.artists?.firstOrNull()?.name)
            is SongItem -> SearchSuggestion(item.title, item.artists.firstOrNull()?.name)
            is ArtistItem -> SearchSuggestion(item.title)
            else -> null
        }
    }
}
