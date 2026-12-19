package com.music.innertube.mappers

import com.music.innertube.InnerTube
import com.music.innertube.SearchFilter
import com.music.innertube.YouTubeConstants
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.MusicResponsiveListItemRenderer
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SearchSuggestions
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.models.YouTubeClient.Companion.WEB_REMIX
import com.music.innertube.models.getContinuation
import com.music.innertube.models.getItems
import com.music.innertube.models.response.GetSearchSuggestionsResponse
import com.music.innertube.models.response.SearchResponse
import com.music.innertube.pages.SearchPage
import com.music.innertube.pages.SearchResult
import com.music.innertube.pages.SearchSuggestionPage
import com.music.innertube.pages.SearchSummary
import com.music.innertube.pages.SearchSummaryPage
import io.ktor.client.call.body

private val CountLabel = Regex("""([\d.,]+)\s*([KMB]?)\s+(?:plays?|views?|monthly (?:audience|listeners))\b""", RegexOption.IGNORE_CASE)

/** "1.7B plays" as a number. */
internal fun parsePlayCount(text: String): Long? {
    val (digits, unit) = CountLabel.find(text)?.destructured ?: return null
    val scale = when (unit.uppercase()) {
        "K" -> 1_000.0
        "M" -> 1_000_000.0
        "B" -> 1_000_000_000.0
        else -> 1.0
    }
    return digits.replace(",", "").toDoubleOrNull()?.times(scale)?.toLong()
}

/** A song with the play count its search row shows, an artist with the audience. */
private fun YTItem.counted(row: MusicResponsiveListItemRenderer): YTItem {
    if (this !is SongItem && this !is ArtistItem) return this
    val count = row.flexColumns.firstNotNullOfOrNull { column ->
        column.musicResponsiveListItemFlexColumnRenderer.text?.runs?.firstNotNullOfOrNull { parsePlayCount(it.text) }
    }
    return when {
        count == null -> this
        this is SongItem -> copy(playCount = count)
        this is ArtistItem -> copy(monthlyAudience = count)
        else -> this
    }
}

internal object SearchMapper {
    suspend fun searchSuggestions(innerTube: InnerTube, query: String): Result<SearchSuggestions> = runCatching {
        val response = innerTube.getSearchSuggestions(WEB_REMIX, query).body<GetSearchSuggestionsResponse>()
        SearchSuggestions(
            queries = response.contents?.getOrNull(0)?.searchSuggestionsSectionRenderer?.contents?.mapNotNull { content ->
                content.searchSuggestionRenderer?.suggestion?.runs?.joinToString(separator = "") { it.text }
            }.orEmpty(),
            recommendedItems = response.contents?.getOrNull(1)?.searchSuggestionsSectionRenderer?.contents?.mapNotNull {
                it.musicResponsiveListItemRenderer?.let { renderer ->
                    SearchSuggestionPage.fromMusicResponsiveListItemRenderer(renderer)?.counted(renderer)
                }
            }.orEmpty()
        )
    }

    suspend fun searchSummary(innerTube: InnerTube, query: String): Result<SearchSummaryPage> = runCatching {
        val response = innerTube.search(WEB_REMIX, query).body<SearchResponse>()
        val contents = response.contents?.tabbedSearchResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents.orEmpty()

        val shelfSummaries = contents.mapNotNull { content ->
            val cardShelf = content.musicCardShelfRenderer
            val musicShelf = content.musicShelfRenderer

            when {
                cardShelf != null -> {
                    val title = cardShelf.header?.musicCardShelfHeaderBasicRenderer?.title
                        ?.runs?.firstOrNull()?.text ?: YouTubeConstants.DEFAULT_TOP_RESULT
                    val card = SearchSummaryPage.fromMusicCardShelfRenderer(cardShelf)
                    // Under an artist's card YouTube leaves the artist out of each song's line
                    // ("Song • 2.4B plays"): the card is the artist. Without it the rows showed no
                    // name at all, so they take the card's.
                    val cardArtist = (card as? ArtistItem)?.let { Artist(name = it.title, id = it.id) }
                    val items = (
                        listOfNotNull(card) +
                            cardShelf.contents
                                ?.mapNotNull { it.musicResponsiveListItemRenderer }
                                ?.mapNotNull { SearchSummaryPage.fromMusicResponsiveListItemRenderer(it)?.counted(it) }
                                ?.map { item ->
                                    if (cardArtist != null && item is SongItem && item.artists.isEmpty()) {
                                        item.copy(artists = listOf(cardArtist))
                                    } else {
                                        item
                                    }
                                }
                                .orEmpty()
                        ).distinctBy { it.id }

                    if (items.isEmpty()) null else SearchSummary(title, items)
                }

                musicShelf != null -> {
                    val title = musicShelf.title?.runs?.firstOrNull()?.text
                        ?: YouTubeConstants.DEFAULT_OTHER_RESULTS
                    val items = musicShelf.contents?.getItems()
                        ?.mapNotNull { SearchSummaryPage.fromMusicResponsiveListItemRenderer(it)?.counted(it) }
                        ?.distinctBy { it.id }
                        .orEmpty()

                    if (items.isEmpty()) null else SearchSummary(title, items)
                }

                else -> null
            }
        }

        val flatItems = contents
            .mapNotNull { it.itemSectionRenderer }
            .flatMap { it.contents.orEmpty() }
            .mapNotNull { it.musicResponsiveListItemRenderer }
            .mapNotNull { SearchSummaryPage.fromMusicResponsiveListItemRenderer(it)?.counted(it) }

        val groupedSummaries = mutableListOf<SearchSummary>()

        val flatSongs = flatItems.filterIsInstance<SongItem>().filter { !it.isVideoSong }
        if (flatSongs.isNotEmpty()) {
            groupedSummaries.add(SearchSummary(title = "Songs", items = flatSongs))
        }

        val flatVideos = flatItems.filterIsInstance<SongItem>().filter { it.isVideoSong }
        if (flatVideos.isNotEmpty()) {
            groupedSummaries.add(SearchSummary(title = "Videos", items = flatVideos))
        }

        val flatAlbums = flatItems.filterIsInstance<AlbumItem>()
        if (flatAlbums.isNotEmpty()) {
            groupedSummaries.add(SearchSummary(title = "Albums", items = flatAlbums))
        }

        val flatArtists = flatItems.filterIsInstance<ArtistItem>()
        if (flatArtists.isNotEmpty()) {
            groupedSummaries.add(SearchSummary(title = "Artists", items = flatArtists))
        }

        val flatPlaylists = flatItems.filterIsInstance<PlaylistItem>()
        if (flatPlaylists.isNotEmpty()) {
            groupedSummaries.add(SearchSummary(title = "Playlists", items = flatPlaylists))
        }

        SearchSummaryPage(
            summaries = shelfSummaries + groupedSummaries
        )
    }

    suspend fun search(innerTube: InnerTube, query: String, filter: SearchFilter, anonymous: Boolean): Result<SearchResult> = runCatching {
        val response = innerTube.search(WEB_REMIX, query, filter.value, anonymous = anonymous).body<SearchResponse>()
        val musicShelfRenderer = response.contents?.tabbedSearchResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents
            ?.mapNotNull { it.musicShelfRenderer }
            ?.firstOrNull()
        SearchResult(
            items = musicShelfRenderer?.contents?.getItems()?.mapNotNull {
                SearchPage.toYTItem(it)?.counted(it)
            }.orEmpty(),
            continuation = musicShelfRenderer?.continuations?.getContinuation()
        )
    }

    suspend fun searchContinuation(innerTube: InnerTube, continuation: String): Result<SearchResult> = runCatching {
        val response = innerTube.search(WEB_REMIX, continuation = continuation).body<SearchResponse>()
        val items = response.continuationContents?.musicShelfContinuation?.contents
            ?.mapNotNull { content ->
                val renderer = content.musicResponsiveListItemRenderer
                SearchPage.toYTItem(renderer)?.let { if (renderer == null) it else it.counted(renderer) }
            } ?: emptyList()
        SearchResult(
            items = items,
            continuation = if (items.isEmpty()) null else response.continuationContents?.musicShelfContinuation?.continuations?.getContinuation()
        )
    }
}
