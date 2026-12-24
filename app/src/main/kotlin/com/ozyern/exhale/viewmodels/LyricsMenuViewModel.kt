/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.viewmodels

import com.ozyern.exhale.lyrics.LyricsPicks
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.db.entities.LyricsEntity
import com.ozyern.exhale.db.entities.Song
import com.ozyern.exhale.lyrics.LyricsHelper
import com.ozyern.exhale.lyrics.LyricsResult
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.utils.NetworkConnectivityObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LyricsMenuViewModel(
    private val lyricsHelper: LyricsHelper,
    val database: MusicDatabase,
    private val networkConnectivity: NetworkConnectivityObserver,
    private val picks: LyricsPicks,
) : ViewModel() {
    private var job: Job? = null
    val results = MutableStateFlow(emptyList<LyricsResult>())
    val isLoading = MutableStateFlow(false)

    private val _isNetworkAvailable = MutableStateFlow(false)
    val isNetworkAvailable: StateFlow<Boolean> = _isNetworkAvailable.asStateFlow()

    private val _currentSong = mutableStateOf<Song?>(null)
    val currentSong: State<Song?> = _currentSong

    init {
        viewModelScope.launch {
            networkConnectivity.networkStatus.collect { isConnected ->
                _isNetworkAvailable.value = isConnected
            }
        }

        _isNetworkAvailable.value = try {
            networkConnectivity.isCurrentlyConnected()
        } catch (e: Exception) {
            true // Assume connected as fallback
        }
    }

    fun setCurrentSong(song: Song) {
        _currentSong.value = song
    }

    fun search(
        mediaId: String,
        title: String,
        artist: String,
        duration: Int,
        album: String? = null,
    ) {
        isLoading.value = true
        results.value = emptyList()
        job?.cancel()
        job =
            viewModelScope.launch(Dispatchers.IO) {
                lyricsHelper.getAllLyrics(mediaId, title, artist, duration, album) { result ->
                    results.update {
                        it + result
                    }
                }
                isLoading.value = false
            }
    }

    fun cancelSearch() {
        job?.cancel()
        job = null
    }

    /** Stores lyrics the listener chose or wrote, and keeps the automatic lookup off them. */
    fun choose(songId: String, lyrics: String, provider: String) {
        picks.pin(songId, provider)
        database.query { upsert(LyricsEntity(songId, lyrics, provider)) }
    }

    fun refetchLyrics(
        mediaMetadata: MediaMetadata,
        lyricsEntity: LyricsEntity?,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            // Refetch means ask again, not the cache; each better answer replaces the last as it arrives.
            picks.release(mediaMetadata.id)
            database.query { lyricsEntity?.let(::delete) }
            fun store(found: com.ozyern.exhale.lyrics.LyricsWithProvider) = database.query {
                upsert(LyricsEntity(mediaMetadata.id, found.lyrics, found.provider))
            }
            val lyricsWithProvider = lyricsHelper.getLyrics(
                mediaMetadata,
                onUpgrade = { store(it) },
                onNotFound = { store(com.ozyern.exhale.lyrics.LyricsWithProvider(LyricsEntity.LYRICS_NOT_FOUND, "Unknown")) },
                useCache = false,
            )
            store(lyricsWithProvider)
        }
    }
}
