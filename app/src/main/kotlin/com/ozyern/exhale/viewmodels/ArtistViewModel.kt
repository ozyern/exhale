/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import com.music.innertube.models.filterYoutubeShorts
import com.music.innertube.pages.ArtistPage
import com.ozyern.exhale.constants.HideExplicitKey
import com.ozyern.exhale.constants.HideVideoSongsKey
import com.ozyern.exhale.constants.DataSaverEnabledKey
import com.ozyern.exhale.constants.HideYoutubeShortsKey
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.extensions.filterExplicit
import com.ozyern.exhale.extensions.filterExplicitAlbums
import com.ozyern.exhale.utils.dataStore
import com.ozyern.exhale.utils.get
import com.ozyern.exhale.utils.reportException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.ozyern.exhale.utils.PageCaches
import java.io.File
import com.ozyern.exhale.utils.ArtistWordmarkAssets
import com.ozyern.exhale.extensions.filterVideoSongs as filterVideoSongsLocal

@OptIn(ExperimentalCoroutinesApi::class)
class ArtistViewModel(
    private val context: Context,
    database: MusicDatabase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val artistId = requireNotNull(savedStateHandle.get<String>("artistId")) { "Missing artistId" }
    val thumbArg = savedStateHandle.get<String>("thumb")?.takeIf { it.isNotEmpty() }
    var artistPage by mutableStateOf<ArtistPage?>(null)
    var artistSignatureUrl by mutableStateOf<String?>(null)
        private set
    var artistBundledLogo by mutableStateOf<File?>(null)
        private set
    private var signatureLookupName: String? = null

    val libraryArtist = database.artist(artistId)
        .stateIn(viewModelScope, SharingStarted.Lazily, null)
    val librarySongs = context.dataStore.data
        .map { (it[HideExplicitKey] ?: false) to ((it[HideVideoSongsKey] ?: false) || (it[DataSaverEnabledKey] ?: false)) }
        .distinctUntilChanged()
        .flatMapLatest { (hideExplicit, hideVideoSongs) ->
            database.artistSongsPreview(artistId).map { it.filterExplicit(hideExplicit).filterVideoSongsLocal(hideVideoSongs) }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val libraryAlbums = context.dataStore.data
        .map { it[HideExplicitKey] ?: false }
        .distinctUntilChanged()
        .flatMapLatest { hideExplicit ->
            database.artistAlbumsPreview(artistId).map { it.filterExplicitAlbums(hideExplicit) }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    init {
        viewModelScope.launch {
            database.artist(artistId).first()?.artist?.name?.takeIf { it.isNotBlank() }?.let { name ->
                com.ozyern.exhale.utils.AppleArt.prefetch(context, com.ozyern.exhale.utils.AppleArtQuery.Artist(name))
            }
        }
        viewModelScope.launch {
            context.dataStore.data
                .map {
                    Triple(
                        it[HideExplicitKey] ?: false,
                        (it[HideVideoSongsKey] ?: false) || (it[DataSaverEnabledKey] ?: false),
                        it[HideYoutubeShortsKey] ?: false
                    )
                }
                .distinctUntilChanged()
                .collect {
                    fetchArtistsFromYTM()
                }
        }
    }

    fun fetchArtistsFromYTM() {
        viewModelScope.launch {
            val page = PageCaches.artistPages.get(artistId) {
                YouTube.artist(artistId).onFailure { reportException(it) }.getOrNull()
            } ?: return@launch
            com.ozyern.exhale.utils.AppleArt.prefetch(context, com.ozyern.exhale.utils.AppleArtQuery.Artist(page.artist.title))
            artistPage = page.filtered()
            artistPage = withFullTopSongs(artistPage ?: return@launch)
        }
    }

    /**
     * YouTube's artist page carries five top songs; the shelf pages four at a time, so it showed
     * barely more than one page. The section's own "see all" list is read for up to
     * [MaxTopSongs], as BitChord shows, and the five stay on screen until it arrives.
     */
    private suspend fun withFullTopSongs(page: ArtistPage): ArtistPage {
        val index = page.sections.indexOfFirst { (it.items.firstOrNull() as? com.music.innertube.models.SongItem)?.album != null }
        val section = page.sections.getOrNull(index) ?: return page
        val endpoint = section.moreEndpoint ?: return page
        if (section.items.size >= MaxTopSongs) return page
        val more = YouTube.artistItems(endpoint).getOrNull()?.items
            ?.filterIsInstance<com.music.innertube.models.SongItem>() ?: return page
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false)
        val songs = (section.items + more.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs))
            .distinctBy { it.id }
            .take(MaxTopSongs)
        if (songs.size <= section.items.size) return page
        return page.copy(sections = page.sections.toMutableList().also { it[index] = section.copy(items = songs) })
    }

    fun fetchArtistSignature(name: String) {
        val normalized = name.trim()
        if (normalized.isBlank() || signatureLookupName == normalized) return
        signatureLookupName = normalized
        val saved = ArtistWordmarkAssets.saved(context, normalized)
        artistBundledLogo = saved.appleLogo
        artistSignatureUrl = saved.signatureUrl
        if (saved.appleLogo != null && saved.signature != null) return
        viewModelScope.launch {
            val assets = ArtistWordmarkAssets.bundle(context, normalized)
            if (signatureLookupName == normalized) {
                artistBundledLogo = assets.appleLogo
                artistSignatureUrl = assets.signatureUrl
            }
        }
    }

    private suspend fun ArtistPage.filtered(): ArtistPage {
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false)
        val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
        return copy(
            sections = sections
                .map { it.copy(items = it.items.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts)) }
                .filter { it.items.isNotEmpty() },
        )
    }
}

/** As many top songs as BitChord's artist page shows: five pages of four. */
private const val MaxTopSongs = 20
