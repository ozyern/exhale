/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.data

import com.ozyern.exhale.desktop.player.JioSaavn
import com.ozyern.exhale.desktop.player.LosslessLibrary
import com.ozyern.exhale.desktop.player.OpenFlacSongs
import com.ozyern.exhale.desktop.player.SaavnStreams
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.PlaylistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem
import com.ozyern.exhale.innertube.models.filterExplicit
import com.ozyern.exhale.innertube.models.filterVideo
import com.ozyern.exhale.innertube.models.isMusicVideo
import com.ozyern.exhale.innertube.pages.SearchSummaryPage
import com.ozyern.exhale.search.RankedCandidate
import com.ozyern.exhale.search.SearchCandidate
import com.ozyern.exhale.search.SearchKind
import com.ozyern.exhale.search.SearchRanking
import com.ozyern.exhale.search.SearchText
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeoutOrNull

/** A whole page of search results: the one best answer, then each kind in ranked order. */
data class CatalogueResults(
    val top: YTItem? = null,
    val library: List<SongItem> = emptyList(),
    val songs: List<SongItem> = emptyList(),
    val artists: List<YTItem> = emptyList(),
    val albums: List<YTItem> = emptyList(),
    val playlists: List<YTItem> = emptyList(),
    val videos: List<SongItem> = emptyList(),
    /** Songs that matched a line of their lyrics rather than a title. */
    val fromLyrics: List<SongItem> = emptyList(),
) {
    val isEmpty: Boolean
        get() = top == null && library.isEmpty()
}

/**
 * Asks every source at once and ranks what comes back as one list, by the Android app's own rules
 * ([SearchRanking]). Each source has its own time limit, so a slow one is left out of the first page
 * instead of holding it up.
 */
object CatalogueSearch {
    class Unavailable : Exception("Search didn't answer. Check your connection and try again.")

    private val summaries = recent<SearchSummaryPage>()
    private val songLists = recent<List<YTItem>>()
    private val saavnLists = recent<List<JioSaavn.Song>>()

    /** The page, then once more if JioSaavn knew songs the first answer lacked. Those go at the end. */
    fun search(query: String): Flow<CatalogueResults> = channelFlow {
        val started = System.nanoTime()
        val summary = async { withTimeoutOrNull(CatalogueTimeoutMs) { summaries.get(query) { YouTube.searchSummary(query).getOrNull() } } }
        val songs = async { withTimeoutOrNull(CatalogueTimeoutMs) { songs(query) } }
        val library = async { withTimeoutOrNull(LibraryTimeoutMs) { library(query) }.orEmpty() }
        val saavn = async { withTimeoutOrNull(SaavnTimeoutMs) { saavn(query) }.orEmpty() }

        val page = summary.await()
        val songList = songs.await()
        val mine = library.await()
        if (page == null && songList == null && mine.isEmpty()) throw Unavailable()

        val catalogue = candidates(query, page, songList.orEmpty())
        // Judged by the best song or artist: an album says nothing of how well known it is.
        val lead = SearchRanking.rank(query, catalogue).firstOrNull { it.candidate.kind.countsPlays }?.candidate
        val doubtful = (lead?.plays ?: 0) < WellPlayed
        val early = withTimeoutOrNull(if (doubtful) SaavnDoubtMs else SaavnGraceMs) { saavn.await() }
        val known = (if (doubtful) catalogue + overlooked(query, early.orEmpty()) else catalogue)
            .merged()
            .markReleased(query, early.orEmpty())
        val results = assemble(query, known, mine)
        println("Exhale search: answered in ${(System.nanoTime() - started) / 1_000_000} ms")
        send(results)

        val found = onlyOnSaavn(query, early ?: saavn.await(), catalogue)
        if (found.isNotEmpty()) {
            send(results.copy(top = results.top ?: found.first(), songs = (results.songs + found).distinctBy { it.id }))
        }
    }.flowOn(Dispatchers.IO)

    /** One kind of result in YouTube's own order, with repeats of a recording folded together. */
    fun fold(query: String, items: List<YTItem>): List<YTItem> =
        SearchRanking.dedupe(items.mapIndexed { i, item -> RankedCandidate(item.candidate(query, i), 0f) })
            .map { it.candidate.payload }
            .distinctBy { it.id }

    /** Favourites, what has been played, and the FLAC files in the music folders. Nothing leaves the PC. */
    suspend fun library(query: String, limit: Int = LibraryRows): List<SongItem> {
        val files = LosslessLibrary.folderTracks().filter { it.format == "flac" }.map(OpenFlacSongs::songForFile)
        val pool = allowed(files + DesktopPrefs.favorites.value + DesktopPrefs.history.value).distinctBy { it.id }
        val squeezed = squeeze(query)
        return SearchRanking.rank(query, pool.mapIndexed { i, song -> song.candidate(query, i, official = true) })
            .filter { it.match >= LibraryMatch || (squeezed.length >= 3 && squeezed in squeeze(it.candidate.title)) }
            .map { it.candidate.payload as SongItem }
            .take(limit)
    }

    private suspend fun songs(query: String): List<YTItem>? =
        songLists.get(query) { YouTube.search(query, YouTube.SearchFilter.FILTER_SONG, anonymous = true).getOrNull()?.items }

    private suspend fun saavn(query: String): List<JioSaavn.Song>? {
        if (!AppSettings.current.saavnStreaming) return null
        return saavnLists.get(query) {
            try {
                JioSaavn.searchSongs(query).ifEmpty { null }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                println("Exhale search: JioSaavn didn't answer (${e.message})")
                null
            }
        }
    }

    private fun candidates(query: String, page: SearchSummaryPage?, songs: List<YTItem>): List<SearchCandidate<YTItem>> {
        val sections = page?.summaries.orEmpty()
        val topCard = sections.firstOrNull()?.items?.firstOrNull()?.id
        val listed = allowed(sections.flatMap { it.items })
            // The page arrives sorted into songs, videos, albums, artists: a place only counts within its kind.
            .groupBy { it::class }.values
            .flatMap { kind -> kind.mapIndexed { i, item -> item.candidate(query, i, topCard = item.id == topCard) } }
        return (listed + allowed(songs).mapIndexed { i, item -> item.candidate(query, i) }).merged()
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
    private suspend fun overlooked(query: String, saavn: List<JioSaavn.Song>): List<SearchCandidate<YTItem>> {
        val wanted = SearchRanking.rank(query, saavn.mapIndexed { i, song -> song.candidate(query, i) })
            .firstOrNull()?.takeIf { it.score >= SaavnExact }?.candidate ?: return emptyList()
        val found = withTimeoutOrNull(OverlookedTimeoutMs) { songs("${wanted.title} ${wanted.artists.joinToString(" ")}") }
        return allowed(found.orEmpty()).mapIndexed { i, item -> item.candidate(query, i) }
            .filter { SearchRanking.sameRecording(wanted, it) }
    }

    /** A song JioSaavn also sells is a release, not an upload, and its place there counts as well. */
    private fun List<SearchCandidate<YTItem>>.markReleased(query: String, saavn: List<JioSaavn.Song>): List<SearchCandidate<YTItem>> {
        if (saavn.isEmpty()) return this
        val released = saavn.mapIndexed { i, song -> song.candidate(query, i) }
        return map { own ->
            val place = released.indexOfFirst { SearchRanking.sameRecording(own, it) }
            if (place < 0) own else own.copy(official = true, otherRanks = own.otherRanks + place)
        }
    }

    private fun assemble(query: String, candidates: List<SearchCandidate<YTItem>>, library: List<SongItem>): CatalogueResults {
        val ranked = SearchRanking.relevant(SearchRanking.rank(query, candidates)).map { it.candidate }.distinctBy { it.payload.id }
        val top = ranked.firstOrNull()
        // The file on this PC stands for the song; the stream of it would be a second row.
        val files = library.filter { OpenFlacSongs.isFlacId(it.id) }.mapIndexed { i, song -> song.candidate(query, i) }
        val rest = ranked.drop(1).filterNot { own -> files.any { SearchRanking.sameRecording(own, it) } }
        fun of(kind: SearchKind, limit: Int) = rest.asSequence().filter { it.kind == kind }.take(limit).map { it.payload }.toList()
        return CatalogueResults(
            top = top?.payload,
            library = library.filter { it.id != top?.payload?.id },
            songs = of(SearchKind.SONG, SongRows).filterIsInstance<SongItem>(),
            artists = of(SearchKind.ARTIST, OtherRows),
            albums = of(SearchKind.ALBUM, OtherRows),
            playlists = of(SearchKind.PLAYLIST, OtherRows),
            videos = of(SearchKind.VIDEO, OtherRows).filterIsInstance<SongItem>(),
        )
    }

    /** Songs only JioSaavn returned. Here they play from JioSaavn itself, so they need no counterpart. */
    private fun onlyOnSaavn(query: String, saavn: List<JioSaavn.Song>, catalogue: List<SearchCandidate<YTItem>>): List<SongItem> =
        SearchRanking.rank(query, saavn.mapIndexed { i, song -> song.candidate(query, i) })
            .filter { it.score >= SaavnMatch }
            .map { it.candidate }
            .filter { wanted -> catalogue.none { SearchRanking.sameRecording(wanted, it) } }
            .take(SaavnExtras)
            .map { SaavnStreams.songFor(it.payload) }
            .let(::allowed)

    private fun <T : YTItem> allowed(items: List<T>): List<T> =
        items.filterExplicit(DesktopPrefs.hideExplicit).filterVideo(DesktopPrefs.hideVideos)

    private val SearchKind.countsPlays: Boolean
        get() = this == SearchKind.SONG || this == SearchKind.VIDEO || this == SearchKind.ARTIST

    private fun squeeze(text: String): String = SearchText.normalize(text).replace(" ", "")

    /** A title in another script is compared as it is spelled in Latin when that is what was typed. */
    private fun named(query: String, title: String): String = if (Latin.isLatin(query)) Latin.of(title) else title

    private val cleanEdit = Regex("""(?i)\b(super\s+clean|clean|censored|radio\s+edit)\b""")

    /** An episode's row has the day it came out where a song has its artist. */
    private val episodeDate = Regex("""[A-Z][a-z]{2} \d{1,2}, \d{4}|\d+ \w+ ago""")

    private fun YTItem.candidate(query: String, rank: Int, topCard: Boolean = false, official: Boolean = false): SearchCandidate<YTItem> {
        val name = named(query, title)
        return when (this) {
            is SongItem -> {
                // Podcast episodes come typed as songs; a row only says so where the artist goes.
                val spoken = artists.firstOrNull()?.let { it.id == null && (it.name == "Episode" || episodeDate.matches(it.name)) } == true
                val video = isMusicVideo || spoken
                SearchCandidate(
                    payload = this,
                    title = name,
                    artists = artists.map { named(query, it.name) },
                    kind = if (video) SearchKind.VIDEO else SearchKind.SONG,
                    rank = if (cleanEdit.containsMatchIn(title)) rank + CleanEditRanks else rank,
                    durationSec = duration,
                    official = official || !video,
                    plays = playCount,
                    album = album?.name,
                    topCard = topCard,
                    quality = (if (video) 0 else 4) + (if (explicit) 2 else 0) + (if (album != null) 1 else 0),
                )
            }
            is AlbumItem -> SearchCandidate(this, name, artists.orEmpty().map { it.name }, SearchKind.ALBUM, rank, official = true, topCard = topCard)
            is ArtistItem -> SearchCandidate(this, name, emptyList(), SearchKind.ARTIST, rank, official = true, topCard = topCard, plays = monthlyAudience)
            is PlaylistItem -> SearchCandidate(this, name, listOfNotNull(author?.name), SearchKind.PLAYLIST, rank, topCard = topCard)
        }
    }

    private fun JioSaavn.Song.candidate(query: String, rank: Int) = SearchCandidate(
        payload = this,
        title = named(query, title),
        artists = artists.map { named(query, it.name) },
        kind = SearchKind.SONG,
        rank = rank,
        durationSec = durationSeconds,
        official = true,
    )

    /** The last answers, so going back over a query as it is typed asks nothing twice. */
    private fun <V : Any> recent(): MutableMap<String, V> = Collections.synchronizedMap(
        object : LinkedHashMap<String, V>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, V>) = size > 48
        },
    )

    private inline fun <V : Any> MutableMap<String, V>.get(query: String, ask: () -> V?): V? {
        val key = query.trim().lowercase()
        return this[key] ?: ask()?.also { this[key] = it }
    }

    private const val CatalogueTimeoutMs = 10_000L
    private const val LibraryTimeoutMs = 1_200L
    private const val SaavnTimeoutMs = 4_000L
    private const val SaavnGraceMs = 300L

    /** The wait when the catalogue alone has no answer anyone would expect. */
    private const val SaavnDoubtMs = 2_000L
    private const val OverlookedTimeoutMs = 4_000L
    private const val SongRows = 16
    private const val OtherRows = 8
    private const val LibraryRows = 4
    private const val SaavnExtras = 3
    private const val CleanEditRanks = 6

    /** Scores below which a hit is a coincidence of letters rather than an answer. */
    private const val LibraryMatch = 430f
    private const val SaavnMatch = 700f
    private const val SaavnExact = 1000f

    /** Fewer plays than this at the top, and the real hit may be missing. */
    private const val WellPlayed = 1_000_000L
}
