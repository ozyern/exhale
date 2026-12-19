/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozyern.exhale.constants.HideVideoSongsKey
import com.ozyern.exhale.constants.DataSaverEnabledKey
import com.ozyern.exhale.constants.LocalOnlyModeKey
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.db.entities.Album
import com.ozyern.exhale.db.entities.Artist
import com.ozyern.exhale.db.entities.LocalItem
import com.ozyern.exhale.db.entities.Playlist
import com.ozyern.exhale.db.entities.Song
import com.ozyern.exhale.utils.dataStore
import com.ozyern.exhale.utils.SearchSpellings
import com.ozyern.exhale.utils.foldForSearch
import com.ozyern.exhale.utils.fuzzyScore
import com.ozyern.exhale.utils.LocalAudioScanner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The database's own matches at once, then the titles it can't match itself: other accents, or Latin
 * letters for a title in Japanese, Korean or Chinese. The typo-tolerant ranking runs when neither finds any.
 */
@OptIn(ExperimentalCoroutinesApi::class)
private fun <T : LocalItem> exactOrFuzzy(
    query: String,
    exact: Flow<List<T>>,
    all: Flow<List<T>>,
    limit: Int = Int.MAX_VALUE,
): Flow<List<T>> = exact.flatMapLatest { exactResults ->
    if (exactResults.size >= limit) return@flatMapLatest flowOf(exactResults)
    val typed = foldForSearch(query)
    val widened = all.map { items ->
        val known = exactResults.mapTo(HashSet()) { it.id }
        val alike = if (typed.isEmpty()) emptyList() else items.filter { item ->
            item.id !in known && SearchSpellings.of(item.title).any { typed in it }
        }
        (exactResults + alike).take(limit).ifEmpty {
            items.mapNotNull { item -> fuzzyScore(query, item.title)?.let { item to it } }
                .sortedByDescending { it.second }
                .take(limit)
                .map { it.first }
        }
    }.flowOn(Dispatchers.Default)
    if (exactResults.isEmpty()) widened else widened.onStart { emit(exactResults) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LocalSearchViewModel(
    private val context: Context,
    private val database: MusicDatabase,
) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(LocalFilter.ALL)
    private var scanJob: Job? = null

    fun scanLocalFiles() {
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            runCatching { LocalAudioScanner.scanAndInsert(context, database) }
        }
    }

    val result =
        combine(
            query,
            filter,
            context.dataStore.data.map {
                ((it[HideVideoSongsKey] ?: false) || (it[DataSaverEnabledKey] ?: false)) to (it[LocalOnlyModeKey] == true)
            }.distinctUntilChanged()
        ) { query, filter, preferences ->
            Triple(query, filter, preferences)
        }.flatMapLatest { (query, filter, preferences) ->
            val (hideVideoSongs, localOnly) = preferences
            if (query.isEmpty()) {
                flowOf(LocalSearchResult("", filter, emptyMap()))
            } else {
                when (filter) {
                    LocalFilter.ALL ->
                        combine(
                            exactOrFuzzy(query, database.searchSongs(query, PREVIEW_SIZE, localOnly), database.allSearchableSongs(localOnly), PREVIEW_SIZE),
                            exactOrFuzzy(query, database.searchAlbums(query, PREVIEW_SIZE, localOnly), database.allSearchableAlbums(localOnly), PREVIEW_SIZE),
                            exactOrFuzzy(query, database.searchArtists(query, PREVIEW_SIZE, localOnly), database.allSearchableArtists(localOnly), PREVIEW_SIZE),
                            exactOrFuzzy(query, database.searchPlaylists(query, PREVIEW_SIZE, localOnly), database.allSearchablePlaylists(localOnly), PREVIEW_SIZE),
                        ) { songs, albums, artists, playlists ->
                            val filteredSongs = if (hideVideoSongs) songs.filter { !it.song.isVideo } else songs
                            filteredSongs + albums + artists + playlists
                        }

                    LocalFilter.SONG -> exactOrFuzzy(query, database.searchSongs(query, localOnly = localOnly), database.allSearchableSongs(localOnly)).map { songs ->
                        if (hideVideoSongs) songs.filter { !it.song.isVideo } else songs
                    }
                    LocalFilter.ALBUM -> exactOrFuzzy(query, database.searchAlbums(query, localOnly = localOnly), database.allSearchableAlbums(localOnly))
                    LocalFilter.ARTIST -> exactOrFuzzy(query, database.searchArtists(query, localOnly = localOnly), database.allSearchableArtists(localOnly))
                    LocalFilter.PLAYLIST -> exactOrFuzzy(query, database.searchPlaylists(query, localOnly = localOnly), database.allSearchablePlaylists(localOnly))
                }.map { list ->
                    LocalSearchResult(
                        query = query,
                        filter = filter,
                        map =
                        list.groupBy {
                            when (it) {
                                is Song -> LocalFilter.SONG
                                is Album -> LocalFilter.ALBUM
                                is Artist -> LocalFilter.ARTIST
                                is Playlist -> LocalFilter.PLAYLIST
                            }
                        },
                    )
                }
            }
        }.stateIn(
            viewModelScope,
            SharingStarted.Lazily,
            LocalSearchResult("", filter.value, emptyMap())
        )

    companion object {
        const val PREVIEW_SIZE = 3
    }
}

enum class LocalFilter {
    ALL,
    SONG,
    ALBUM,
    ARTIST,
    PLAYLIST,
}

data class LocalSearchResult(
    val query: String,
    val filter: LocalFilter,
    val map: Map<LocalFilter, List<LocalItem>>,
)
