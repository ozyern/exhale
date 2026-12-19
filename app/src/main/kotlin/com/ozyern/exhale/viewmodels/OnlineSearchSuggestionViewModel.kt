/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.YTItem
import com.music.innertube.utils.YouTubeUrlParser
import com.ozyern.exhale.search.CatalogueSearch
import com.ozyern.exhale.search.ContentFilters
import com.ozyern.exhale.search.ExplicitSearch
import com.ozyern.exhale.search.SearchHistoryEntry
import com.ozyern.exhale.search.SearchHistoryRepository
import com.ozyern.exhale.search.mergeSearchSuggestions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class OnlineSearchSuggestionViewModel(
    val context: Context,
    private val searchHistoryRepository: SearchHistoryRepository,
) : ViewModel() {
    val query = MutableStateFlow("")
    private val _viewState = MutableStateFlow(SearchSuggestionViewState())
    val viewState = _viewState.asStateFlow()

    init {
        viewModelScope.launch {
            query.flatMapLatest(::stateFor).collect { _viewState.value = it }
        }
    }

    private fun stateFor(query: String): Flow<SearchSuggestionViewState> =
        if (query.isBlank()) {
            searchHistoryRepository.observeHistory().map { history -> SearchSuggestionViewState(history = history) }
        } else {
            combine(searchHistoryRepository.observeHistory(query), answers(query)) { history, answer ->
                val candidates = mergeSearchSuggestions(history, answer.queries)
                SearchSuggestionViewState(
                    history = candidates.history,
                    suggestions = candidates.providerQueries,
                    items = answer.items,
                    isFromLink = answer.isFromLink,
                )
            }
        }

    /**
     * What is already on screen and still fits, at once; then the catalogue's answer, asked for only
     * when typing pauses. The next keystroke cancels this whole flow, request included.
     */
    private fun answers(query: String): Flow<Answer> = flow {
        val shown = viewState.value
        emit(Answer(shown.suggestions.filter { it.startsWith(query, ignoreCase = true) }, if (shown.isFromLink) emptyList() else shown.items))

        val link = YouTubeUrlParser.parse(query)
        if (link != null) {
            emit(Answer(emptyList(), listOfNotNull(fetchParsedUrlItem(link)), isFromLink = true))
            return@flow
        }
        delay(TYPING_PAUSE_MS)
        val answer = YouTube.searchSuggestions(query).getOrNull() ?: return@flow
        val filters = ContentFilters.read(context)
        emit(
            Answer(
                // YouTube stars out words in its suggestions ("a$$ like that"); tapping one then
                // searched the censored text and found only clean edits.
                queries = if (filters.hideExplicit) answer.queries
                else answer.queries.map { ExplicitSearch.uncensor(it, query) }.distinct(),
                items = CatalogueSearch.rank(query, filters.apply(answer.recommendedItems)),
            ),
        )
    }

    private class Answer(val queries: List<String>, val items: List<YTItem>, val isFromLink: Boolean = false)

    private suspend fun fetchParsedUrlItem(parsedUrl: YouTubeUrlParser.ParsedUrl): YTItem? {
        return try {
            when (parsedUrl) {
                is YouTubeUrlParser.ParsedUrl.Video -> {
                    YouTube.queue(listOf(parsedUrl.id)).getOrNull()?.firstOrNull()
                }

                is YouTubeUrlParser.ParsedUrl.Artist -> {
                    YouTube.artist(parsedUrl.id).getOrNull()?.artist
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun deleteHistory(entry: SearchHistoryEntry) {
        viewModelScope.launch { searchHistoryRepository.delete(entry.id) }
    }

    fun clearHistory() {
        viewModelScope.launch { searchHistoryRepository.clear() }
    }
}

private const val TYPING_PAUSE_MS = 240L

data class SearchSuggestionViewState(
    val history: List<SearchHistoryEntry> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val items: List<YTItem> = emptyList(),
    val isFromLink: Boolean = false,
)
