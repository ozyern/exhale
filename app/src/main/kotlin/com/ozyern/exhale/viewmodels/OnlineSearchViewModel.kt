/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.SearchFilter.Companion.FILTER_ALBUM
import com.music.innertube.SearchFilter.Companion.FILTER_ARTIST
import com.music.innertube.SearchFilter.Companion.FILTER_COMMUNITY_PLAYLIST
import com.music.innertube.SearchFilter.Companion.FILTER_FEATURED_PLAYLIST
import com.music.innertube.SearchFilter.Companion.FILTER_SONG
import com.music.innertube.SearchFilter.Companion.FILTER_VIDEO
import com.music.innertube.SearchFilter
import com.music.innertube.YouTube
import com.ozyern.exhale.models.ItemsPage
import com.ozyern.exhale.search.CatalogueResults
import com.ozyern.exhale.search.CatalogueSearch
import com.ozyern.exhale.search.ContentFilters
import com.ozyern.exhale.utils.AppleArt
import com.ozyern.exhale.utils.PageCaches
import com.ozyern.exhale.utils.reportException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.net.URLDecoder

/** The chips over the results. [filters] are the catalogue lists behind one, the first leading. */
enum class SearchScope(val filters: List<SearchFilter> = emptyList()) {
    ALL,
    SONGS(listOf(FILTER_SONG)),
    ALBUMS(listOf(FILTER_ALBUM)),
    ARTISTS(listOf(FILTER_ARTIST)),
    PLAYLISTS(listOf(FILTER_FEATURED_PLAYLIST, FILTER_COMMUNITY_PLAYLIST)),
    VIDEOS(listOf(FILTER_VIDEO)),
    LIBRARY,
}

class OnlineSearchViewModel(
    private val context: Context,
    private val catalogue: CatalogueSearch,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val query: String = requireNotNull(savedStateHandle.get<String>("query")) { "Missing query" }.let { encoded ->
        try {
            URLDecoder.decode(encoded, "UTF-8")
        } catch (_: IllegalArgumentException) {
            encoded
        }
    }
    val scope = MutableStateFlow(SearchScope.ALL)
    var results by mutableStateOf<CatalogueResults?>(null)
        private set
    val pages = mutableStateMapOf<SearchScope, ItemsPage>()

    /** The scopes whose last load got no answer, as opposed to no results. */
    val failed = mutableStateMapOf<SearchScope, Boolean>()
    private var more: Job? = null

    init {
        viewModelScope.launch { scope.collectLatest(::load) }
    }

    private suspend fun load(scope: SearchScope) {
        when (scope) {
            SearchScope.LIBRARY -> return
            SearchScope.ALL -> if (results != null) return
            else -> if (pages[scope] != null) return
        }
        failed.remove(scope)
        try {
            if (scope == SearchScope.ALL) {
                catalogue.search(query).collect { found ->
                    AppleArt.prefetchArtistIds(listOfNotNull(found.top) + found.artists)
                    results = found
                }
            } else {
                pages[scope] = page(scope)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reportException(e)
            failed[scope] = true
        }
    }

    private suspend fun page(scope: SearchScope): ItemsPage = coroutineScope {
        val filters = ContentFilters.read(context)
        val answers = scope.filters.map { filter ->
            async { PageCaches.searchResults.get("$query|${filter.value}") { YouTube.search(query, filter, anonymous = filter == FILTER_SONG).getOrNull() } }
        }.awaitAll()
        if (answers.all { it == null }) throw CatalogueSearch.Unavailable()
        val items = filters.apply(answers.flatMap { it?.items.orEmpty() })
        AppleArt.prefetchArtistIds(items)
        ItemsPage(
            if (scope == SearchScope.SONGS) CatalogueSearch.rank(query, items) else CatalogueSearch.fold(items),
            answers.last()?.continuation,
        )
    }

    /** Runs the current scope again, past the cache. */
    fun refresh() {
        val current = scope.value
        if (current == SearchScope.ALL) {
            results = null
            PageCaches.forgetSearch(query)
        } else {
            pages.remove(current)
            current.filters.forEach { PageCaches.searchResults.remove("$query|${it.value}") }
        }
        viewModelScope.launch { load(current) }
    }

    fun loadMore() {
        val current = scope.value
        val shown = pages[current] ?: return
        val continuation = shown.continuation ?: return
        if (more?.isActive == true) return
        more = viewModelScope.launch {
            val next = YouTube.searchContinuation(continuation).getOrNull() ?: return@launch
            val items = ContentFilters.read(context).apply(next.items)
            pages[current] = ItemsPage(CatalogueSearch.fold(shown.items + items), next.continuation)
        }
    }
}
