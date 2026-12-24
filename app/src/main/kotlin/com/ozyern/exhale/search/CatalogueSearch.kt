/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.search

import android.content.Context
import androidx.core.text.HtmlCompat
import com.music.innertube.YouTube
import com.music.innertube.SearchFilter.Companion.FILTER_SONG
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import com.music.innertube.models.filterYoutubeShorts
import com.music.innertube.pages.SearchSummaryPage
import com.music.jiosaavn.RawSongItem
import com.music.jiosaavn.SaavnService
import com.ozyern.exhale.constants.DataSaverEnabledKey
import com.ozyern.exhale.constants.EnableSaavnStreamingKey
import com.ozyern.exhale.constants.HideExplicitKey
import com.ozyern.exhale.constants.HideVideoSongsKey
import com.ozyern.exhale.constants.HideYoutubeShortsKey
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.db.entities.Song
import com.ozyern.exhale.utils.PageCaches
import com.ozyern.exhale.utils.dataStore
import com.ozyern.exhale.utils.get
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/** The "All" page of a search: the one best answer, then each kind of result in ranked order. */
data class CatalogueResults(
    val top: YTItem?,
    val library: List<Song>,
    val songs: List<SongItem>,
    val artists: List<ArtistItem>,
    val albums: List<AlbumItem>,
    val playlists: List<PlaylistItem>,
    val videos: List<SongItem>,
) {
    val isEmpty: Boolean
        get() = top == null && library.isEmpty()
}

/**
 * Asks every source at once and ranks what comes back as one list. Each source has its own time
 * limit, so a slow one is left out of the first page instead of holding it up.
 */
class CatalogueSearch(
    private val context: Context,
    private val database: MusicDatabase,
) {
    class Unavailable : Exception("No search source answered")

    /** The page, then once more if JioSaavn knew songs the first answer lacked. Those go at the end. */
    fun search(query: String): Flow<CatalogueResults> = channelFlow {
        val started = System.nanoTime()
        val filters = ContentFilters.read(context)
        val summary = async { withTimeoutOrNull(CATALOGUE_TIMEOUT_MS) { summary(query) } }
        val songs = async { withTimeoutOrNull(CATALOGUE_TIMEOUT_MS) { songs(query) } }
        val library = async { withTimeoutOrNull(LIBRARY_TIMEOUT_MS) { library(query, filters) }.orEmpty() }
        val saavn = async {
            if (context.dataStore.get(EnableSaavnStreamingKey, true)) {
                withTimeoutOrNull(SAAVN_TIMEOUT_MS) { PageCaches.saavnSongs.get(query) { SaavnService.searchSongs(query).ifEmpty { null } } }.orEmpty()
            } else {
                emptyList()
            }
        }

        val page = summary.await()
        val songList = songs.await()
        val mine = library.await()
        if (page == null && songList == null && mine.isEmpty()) throw Unavailable()

        val catalogue = candidates(page, songList.orEmpty(), filters)
        // Judged by the best song or artist: an album says nothing of how well known it is.
        val lead = SearchRanking.rank(query, catalogue).firstOrNull { it.candidate.kind.countsPlays }?.candidate
        val doubtful = (lead?.plays ?: 0) < WELL_PLAYED
        val early = withTimeoutOrNull(if (doubtful) SAAVN_DOUBT_MS else SAAVN_GRACE_MS) { saavn.await() }
        val known = (if (doubtful) catalogue + overlooked(query, early.orEmpty(), filters) else catalogue).merged().markReleased(early.orEmpty())
        val results = assemble(query, known, mine)
        log(query, results, started)
        send(results)

        val found = onlyOnSaavn(query, early ?: saavn.await(), catalogue, filters)
        if (found.isNotEmpty()) {
            Timber.tag(TAG).i("\"$query\": ${found.size} more from JioSaavn")
            send(results.copy(top = results.top ?: found.first(), songs = (results.songs + found).distinctBy { it.id }))
        }
    }

    private suspend fun summary(query: String): SearchSummaryPage? =
        PageCaches.searchSummaries.get(query) { YouTube.searchSummary(query).getOrNull() }

    private suspend fun songs(query: String): List<YTItem>? =
        PageCaches.searchResults.get(PageCaches.songsKey(query)) { YouTube.search(query, FILTER_SONG, anonymous = true).getOrNull() }?.items

    /** The library's own answer, for when no other source can be reached. */
    suspend fun inLibrary(query: String, limit: Int): List<Song> = library(query, ContentFilters.read(context), limit)

    private suspend fun library(query: String, filters: ContentFilters, limit: Int = LIBRARY_ROWS): List<Song> {
        val direct = database.searchSongs(query, LIBRARY_POOL).first()
        val pool = direct.ifEmpty { database.allSearchableSongs().first() }
        return SearchRanking.rank(query, pool.mapIndexed { i, song -> song.candidate(i) })
            .filter { it.score >= LIBRARY_MATCH }
            .map { it.candidate.payload }
            .filter { !(filters.hideVideos && it.song.isVideo) && !(filters.hideExplicit && it.song.explicit) }
            .take(limit)
    }

    private fun candidates(page: SearchSummaryPage?, songs: List<YTItem>, filters: ContentFilters): List<SearchCandidate<YTItem>> {
        val summaries = page?.let { if (filters.hideExplicit) it else ExplicitSearch.preferExplicit(it) }?.summaries.orEmpty()
        val topCard = summaries.firstOrNull()?.items?.firstOrNull()?.id
        val listed = filters.apply(summaries.flatMap { it.items })
            // The page arrives sorted into songs, videos, albums, artists: a place only counts within its kind.
            .groupBy { it::class }.values
            .flatMap { kind -> kind.mapIndexed { i, item -> item.candidate(i, topCard = item.id == topCard) } }
        val studio = filters.apply(songs).mapIndexed { i, item -> item.candidate(i) }
        return (listed + studio).merged()
    }

    /** One candidate per track, with its place in every list that had it. */
    private fun List<SearchCandidate<YTItem>>.merged(): List<SearchCandidate<YTItem>> =
        groupBy { it.payload.id }.values.map { copies ->
            copies.first().copy(
                otherRanks = copies.first().otherRanks + copies.drop(1).map { it.rank },
                topCard = copies.any { it.topCard },
                plays = copies.mapNotNull { it.plays }.maxOrNull(),
            )
        }

    /**
     * The catalogue now and then leaves the hit out of its answer and opens on a namesake nobody
     * plays. When JioSaavn names an exact match at that point, the song is asked for by its artists.
     */
    private suspend fun overlooked(
        query: String,
        saavn: List<RawSongItem>,
        filters: ContentFilters,
    ): List<SearchCandidate<YTItem>> {
        val wanted = SearchRanking.rank(query, saavn.mapIndexed { i, song -> song.candidate(i) })
            .firstOrNull()?.takeIf { it.score >= SAAVN_EXACT }?.candidate ?: return emptyList()
        val found = withTimeoutOrNull(OVERLOOKED_TIMEOUT_MS) { songs("${wanted.title} ${wanted.artists.joinToString(" ")}") }
        return filters.apply(found.orEmpty()).mapIndexed { i, item -> item.candidate(i) }
            .filter { SearchRanking.sameRecording(wanted, it) }
    }

    /** A song JioSaavn also sells is a release, not an upload, and its place there counts as well. */
    private fun List<SearchCandidate<YTItem>>.markReleased(saavn: List<RawSongItem>): List<SearchCandidate<YTItem>> {
        if (saavn.isEmpty()) return this
        val released = saavn.mapIndexed { i, song -> song.candidate(i) }
        return map { own ->
            val place = released.indexOfFirst { SearchRanking.sameRecording(own, it) }
            if (place < 0) own else own.copy(official = true, otherRanks = own.otherRanks + place)
        }
    }

    private fun assemble(query: String, candidates: List<SearchCandidate<YTItem>>, library: List<Song>): CatalogueResults {
        val ranked = SearchRanking.relevant(SearchRanking.rank(query, candidates)).map { it.candidate }.distinctBy { it.payload.id }
        val top = ranked.firstOrNull()
        // The user's own file stands for the song; the stream of it would be a second row.
        val files = library.filter { it.song.isLocal || it.song.isDownloaded }.mapIndexed { i, song -> song.candidate(i) }
        val rest = ranked.drop(1).filterNot { own -> files.any { SearchRanking.sameRecording(own, it) } }
        fun <R : YTItem> of(kind: SearchKind, limit: Int): List<R> =
            rest.asSequence().filter { it.kind == kind }.take(limit).map {
                @Suppress("UNCHECKED_CAST")
                it.payload as R
            }.toList()
        return CatalogueResults(
            top = top?.payload,
            library = library.filter { it.id != top?.payload?.id },
            songs = of(SearchKind.SONG, SONG_ROWS),
            artists = of(SearchKind.ARTIST, OTHER_ROWS),
            albums = of(SearchKind.ALBUM, OTHER_ROWS),
            playlists = of(SearchKind.PLAYLIST, OTHER_ROWS),
            videos = of(SearchKind.VIDEO, OTHER_ROWS),
        )
    }

    /**
     * Songs only JioSaavn returned, as the catalogue tracks they play through. One without such a
     * track can't be queued, liked or downloaded, so it is not offered.
     */
    private suspend fun onlyOnSaavn(
        query: String,
        saavn: List<RawSongItem>,
        catalogue: List<SearchCandidate<YTItem>>,
        filters: ContentFilters,
    ): List<SongItem> = coroutineScope {
        val missing = SearchRanking.rank(query, saavn.mapIndexed { i, song -> song.candidate(i) })
            .filter { it.score >= SAAVN_MATCH }
            .map { it.candidate }
            .filter { wanted -> catalogue.none { SearchRanking.sameRecording(wanted, it) } }
            .take(SAAVN_LOOKUPS)
        missing.map { wanted ->
            async {
                withTimeoutOrNull(SAAVN_TIMEOUT_MS) {
                    songs("${wanted.title} ${wanted.artists.firstOrNull().orEmpty()}".trim())
                        .orEmpty()
                        .let { filters.apply(it) }
                        .filterIsInstance<SongItem>()
                        .withIndex()
                        .firstOrNull { (i, song) -> SearchRanking.sameRecording(wanted, song.candidate(i)) }
                        ?.value
                }
            }
        }.awaitAll().filterNotNull().distinctBy { it.id }
    }

    private fun log(query: String, results: CatalogueResults, started: Long) {
        val ms = (System.nanoTime() - started) / 1_000_000
        val rows = results.songs.take(4).joinToString { "${it.title} - ${it.artists.firstOrNull()?.name}" }
        Timber.tag(TAG).i("\"$query\" in ${ms}ms: top=${results.top?.let { "${it.title} (${it::class.simpleName})" }}; $rows")
    }

    companion object {
        private const val TAG = "CatalogueSearch"
        private const val CATALOGUE_TIMEOUT_MS = 10_000L
        private const val LIBRARY_TIMEOUT_MS = 1_200L
        private const val SAAVN_TIMEOUT_MS = 4_000L
        private const val SAAVN_GRACE_MS = 300L

        /** The wait when the catalogue alone has no answer anyone would expect. */
        private const val SAAVN_DOUBT_MS = 2_000L
        private const val SONG_ROWS = 10
        private const val OTHER_ROWS = 5
        private const val LIBRARY_ROWS = 3
        private const val LIBRARY_POOL = 40
        private const val SAAVN_LOOKUPS = 3

        /** Scores below which a hit is a coincidence of letters rather than an answer. */
        private const val LIBRARY_MATCH = 560f
        private const val SAAVN_MATCH = 700f
        private const val SAAVN_EXACT = 1000f

        /** Fewer plays than this at the top, and the real hit may be missing. */
        private const val WELL_PLAYED = 1_000_000L
        private const val OVERLOOKED_TIMEOUT_MS = 4_000L

        /** [items] with repeats of a recording folded together, in the order given. */
        fun fold(items: List<YTItem>): List<YTItem> =
            SearchRanking.dedupe(items.mapIndexed { i, item -> RankedCandidate(item.candidate(i), 0f) })
                .map { it.candidate.payload }
                .distinctBy { it.id }

        fun rank(query: String, items: List<YTItem>): List<YTItem> =
            SearchRanking.rank(query, items.mapIndexed { i, item -> item.candidate(i) })
                .map { it.candidate.payload }
                .distinctBy { it.id }
    }
}

/** What the user has chosen not to be shown. */
class ContentFilters private constructor(
    val hideExplicit: Boolean,
    val hideVideos: Boolean,
    private val hideShorts: Boolean,
) {
    fun <T : YTItem> apply(items: List<T>): List<T> =
        items.filterExplicit(hideExplicit).filterVideoSongs(hideVideos).filterYoutubeShorts(hideShorts)

    companion object {
        suspend fun read(context: Context) = ContentFilters(
            hideExplicit = context.dataStore.get(HideExplicitKey, false),
            hideVideos = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false),
            hideShorts = context.dataStore.get(HideYoutubeShortsKey, false),
        )
    }
}

private const val CLEAN_EDIT_RANKS = 6

private val SearchKind.countsPlays: Boolean
    get() = this == SearchKind.SONG || this == SearchKind.VIDEO || this == SearchKind.ARTIST

/** Podcast episodes come typed as songs; a search result row only says so where the artist goes. */
private val SongItem.spoken: Boolean
    get() = isPodcastEpisode || artists.firstOrNull()?.let { it.id == null && it.name == "Episode" } == true

private fun YTItem.candidate(rank: Int, topCard: Boolean = false): SearchCandidate<YTItem> = when (this) {
    is SongItem -> SearchCandidate(
        payload = this,
        title = title,
        artists = artists.map { it.name },
        kind = if (isVideoSong || spoken) SearchKind.VIDEO else SearchKind.SONG,
        rank = if (ExplicitSearch.isCleanEdit(title)) rank + CLEAN_EDIT_RANKS else rank,
        durationSec = duration,
        official = !isVideoSong && !spoken,
        plays = playCount,
        album = album?.name,
        topCard = topCard,
        quality = (if (isVideoSong) 0 else 4) + (if (explicit) 2 else 0) + (if (album != null) 1 else 0),
    )
    is AlbumItem -> SearchCandidate(this, title, artists.orEmpty().map { it.name }, SearchKind.ALBUM, rank, official = true, topCard = topCard)
    is ArtistItem -> SearchCandidate(this, title, emptyList(), SearchKind.ARTIST, rank, official = true, topCard = topCard, plays = monthlyAudience)
    is PlaylistItem -> SearchCandidate(this, title, listOfNotNull(author?.name), SearchKind.PLAYLIST, rank, topCard = topCard)
}

private fun Song.candidate(rank: Int): SearchCandidate<Song> = SearchCandidate(
    payload = this,
    title = song.title,
    artists = artists.map { it.name },
    kind = if (song.isVideo) SearchKind.VIDEO else SearchKind.SONG,
    rank = rank,
    durationSec = song.duration.takeIf { it > 0 },
    official = true,
)

private fun RawSongItem.candidate(rank: Int): SearchCandidate<RawSongItem> = SearchCandidate(
    payload = this,
    title = title.unescaped(),
    artists = moreInfo.artistMap.primaryArtists.map { it.name.unescaped() },
    kind = SearchKind.SONG,
    rank = rank,
    durationSec = moreInfo.duration.toIntOrNull(),
    official = true,
)

private fun String.unescaped(): String =
    if ('&' in this) HtmlCompat.fromHtml(this, HtmlCompat.FROM_HTML_MODE_LEGACY).toString() else this
