/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.data

import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.PlaylistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem
import com.ozyern.exhale.innertube.models.isMusicVideo
import com.ozyern.exhale.innertube.pages.AlbumPage
import com.ozyern.exhale.innertube.pages.ArtistPage
import com.ozyern.exhale.search.SearchText

/** Everything known about one search by the time its page is laid out. */
internal class SearchEvidence(
    val query: String,
    /** The catalogue's own first answer, when it was sure of one, and the songs it listed under it. */
    val card: YTItem?,
    val cardItems: List<YTItem>,
    /** Every result in the catalogue's order. */
    val listed: List<YTItem>,
    /** The same results in Exhale's order, a recording once. */
    val ranked: List<YTItem>,
    val album: AlbumPage? = null,
    val artist: ArtistPage? = null,
)

/**
 * What goes where on a page of results. The catalogue knows which album or artist a few words mean far
 * better than their spelling does, so its answer leads and the page is built around it: the record's own
 * songs, who made it, what else they made. Recordings nobody plays that share the name come last or not at all.
 */
internal object SearchPolicy {
    /** Plays below which a recording is unknown, next to one that is not. */
    private const val Unknown = 10_000L

    /** Played this much less than the best answer, a namesake is no answer to the same words. */
    private const val Dwarfed = 1_000L

    /** How many times more played another song has to be to take the place of the card. */
    private const val Outplayed = 20L
    private const val Songs = 20
    private const val Others = 12
    private const val Namesakes = 3

    /** Recordings made to fill a list rather than to be looked for; each is fine when it is asked for. */
    private val filler = Regex(
        "slowed|reverb|sped up|speed up|nightcore|\\b8d\\b|karaoke|tribute|ringtone|lullab|music box|made famous|in the style of|" +
            "type beat|bass boosted|calm piano|sleep music|white noise|\\b\\d+ (?:minutes?|mins?|hours?) of\\b|\\b(?:one|ten|\\d+) hours?\\b",
    )

    fun isFiller(query: String, title: String): Boolean {
        val asked = SearchText.normalize(query)
        val name = SearchText.normalize(title)
        return name != asked && filler.findAll(name).any { it.value !in asked }
    }

    fun top(query: String, card: YTItem?, ranked: List<YTItem>): YTItem? {
        val best = ranked.firstOrNull()
        val lead = when {
            card == null -> null
            isFiller(query, card.title) -> null
            card is SongItem && card.isMusicVideo -> ranked.songs().firstOrNull { sameSong(it, card) } ?: card
            else -> card
        }
        if (lead == null) return famousNamesake(query, ranked) ?: best
        // A song hardly anyone plays, when one of the very same name is a hit.
        if (lead is SongItem && best is SongItem && best.id != lead.id && titled(query, best) &&
            plays(best) >= Unknown && plays(best) > plays(lead) * Outplayed && !names(query, lead)
        ) {
            return best
        }
        return lead
    }

    /** With no card: the album or artist of exactly this name, if they are better known than the best song is. */
    private fun famousNamesake(query: String, ranked: List<YTItem>): YTItem? {
        val asked = SearchText.normalize(query)
        val song = ranked.firstOrNull() as? SongItem
        return ranked.filter { it !is SongItem && it !is PlaylistItem && SearchText.coreTitle(it.title) == asked }
            .maxByOrNull { authority(it, ranked) }
            ?.takeIf { authority(it, ranked) > (song?.let(::plays) ?: 0) }
    }

    private fun authority(item: YTItem, ranked: List<YTItem>): Long = when (item) {
        is ArtistItem -> maxOf(item.monthlyAudience ?: 0, ranked.songs().filter { it.by(item.title) }.maxOfOrNull(::plays) ?: 0)
        is AlbumItem -> ranked.songs().filter { song -> item.artists.orEmpty().any { song.by(it.name) } }.maxOfOrNull(::plays) ?: 0
        is SongItem -> plays(item)
        else -> 0
    }

    /** Whose page would fill the shelves around [top]. */
    fun artistOf(top: YTItem?): Pair<String, String>? = when (top) {
        is ArtistItem -> top.id to top.title
        is AlbumItem -> top.artists?.firstOrNull { it.id != null }?.let { it.id!! to it.name }
        is SongItem -> top.artists.firstOrNull { it.id != null }?.let { it.id!! to it.name }
        else -> null
    }

    fun arrange(evidence: SearchEvidence, library: List<SongItem>): CatalogueResults = with(evidence) {
        val top = top(query, card, ranked) ?: return CatalogueResults(library = library)
        val by = artistOf(top)?.second ?: (top as? SongItem)?.artists?.firstOrNull()?.name
        val songs = songs(evidence, top, by)
        val known = knownNames(evidence, by, songs)
        return CatalogueResults(
            top = if (top is AlbumItem) top.copy(year = top.year ?: album?.album?.year) else top,
            library = library.filter { it.id != top.id },
            songs = songs,
            artists = artists(evidence, top, songs, known),
            albums = albums(evidence, top, by, known),
            playlists = listed.filterIsInstance<PlaylistItem>().filterNot { isFiller(query, it.title) || it.id == top.id }.distinctBy { it.id }.take(Others),
            videos = videos(evidence, top, by),
        )
    }

    private fun songs(evidence: SearchEvidence, top: YTItem, by: String?): List<SongItem> = with(evidence) {
        val pool = (cardItems + ranked + listed).songs().distinctBy { it.id }
        val card = cardItems.songs()
        val floor = floor(top, pool)
        val rest = ranked.songs().filterNot { isFiller(query, it.title) }
        val theirs = artist?.sections.orEmpty().firstOrNull { it.items.firstOrNull() is SongItem }?.items.orEmpty().songs()
        val ordered = when (top) {
            is AlbumItem -> {
                val onAlbum = card + pool.filter { it.album?.id == top.browseId }
                val tracks = album?.songs.orEmpty().map { track -> track.informedBy(pool) }
                // The title track, the ones the catalogue picks out, then the record in its own order.
                val own = (onAlbum + tracks).sortedByDescending { titled(query, it) && it.by(by) }
                own + rest.filter { it.by(by) && titled(query, it) } + namesakes(evidence, rest, by, rivalFloor(top, pool))
            }
            is ArtistItem -> card + theirs + rest.filter { it.by(top.title) } + rest.filter { !it.by(top.title) && plays(it) >= rivalFloor(top, pool) }.take(Namesakes)
            else -> {
                val answers = rest.filter { names(query, it) || it.playCount == null || plays(it) >= floor }
                answers + theirs
            }
        }
        ordered.distinctRecordings().filter { it.id != top.id && !((top as? SongItem)?.let { t -> sameSong(it, t) } ?: false) }.take(Songs)
    }

    /** Other songs of the name that people do play. */
    private fun namesakes(evidence: SearchEvidence, rest: List<SongItem>, by: String?, floor: Long): List<SongItem> =
        rest.filter { !it.by(by) && (names(evidence.query, it) || (titled(evidence.query, it) && plays(it) >= floor)) }.take(Namesakes)

    /** What a song has to be played to stand beside a record of the same name: a fair share of what the record is. */
    private fun rivalFloor(top: YTItem, pool: List<SongItem>): Long = maxOf(floor(top, pool), authority(top, pool) / Outplayed)

    private fun artists(evidence: SearchEvidence, top: YTItem, songs: List<SongItem>, known: Set<String>): List<YTItem> = with(evidence) {
        val listed = listed.filterIsInstance<ArtistItem>()
        val lead = artistOf(top)?.let { (id, _) -> listed.firstOrNull { it.id == id } ?: artist?.artist?.takeIf { it.id == id } }
        val heard = songs.take(6).flatMap { it.artists }.map { key(it.name) }.toSet()
        val meant = listed.filter { (key(it.title) in heard || nameTyped(query, it.title)) && (key(it.title) in known || (it.monthlyAudience ?: 0) >= Unknown) }
        val related = artist?.sections.orEmpty().flatMap { it.items }.filterIsInstance<ArtistItem>()
        val all = (listOfNotNull(lead) + meant + related).distinctBy { it.id }.filter { it.id != top.id }
        // Nothing to go by: whatever the catalogue listed.
        all.ifEmpty { listed.filter { it.id != top.id } }.take(Others)
    }

    private fun albums(evidence: SearchEvidence, top: YTItem, by: String?, known: Set<String>): List<YTItem> = with(evidence) {
        val offered = (listOfNotNull(card as? AlbumItem) + listed.filterIsInstance<AlbumItem>()).filterNot { isFiller(query, it.title) }
        val (own, others) = offered.partition { album -> by != null && album.artists.orEmpty().any { key(it.name) == key(by) } }
        val theirs = artist?.sections.orEmpty().flatMap { it.items }.filterIsInstance<AlbumItem>()
            .map { if (it.artists.isNullOrEmpty() && artist != null) it.copy(artists = listOf(com.ozyern.exhale.innertube.models.Artist(artist.artist.title, artist.artist.id))) else it }
        // The album's page also lists records by others; only its own artist's belong here.
        val versions = album?.otherVersions.orEmpty().filter { version -> by != null && version.artists.orEmpty().any { key(it.name) == key(by) } }
        fun edition(album: AlbumItem) = key(album.title) to key(album.artists?.firstOrNull()?.name.orEmpty())
        val heard = others.filter { album -> album.artists.orEmpty().any { key(it.name) in known } || names(query, album) }
        (own + versions + heard.take(Namesakes) + theirs).ifEmpty { others }
            .distinctBy { it.browseId }
            .filter { it.id != top.id && (top !is AlbumItem || edition(it) != edition(top)) }
            .distinctBy(::edition)
            .take(Others)
    }

    private fun videos(evidence: SearchEvidence, top: YTItem, by: String?): List<SongItem> = with(evidence) {
        val floor = floor(top, ranked.songs())
        val found = listed.filterIsInstance<SongItem>().filter { it.isMusicVideo && !isFiller(query, it.title) && it.id != top.id }
        val good = found.filter { it.by(by) || it.playCount == null || plays(it) >= floor }
        val theirs = artist?.sections.orEmpty().drop(1).flatMap { it.items }.filterIsInstance<SongItem>().filterNot { isFiller(query, it.title) }
        val (own, others) = good.partition { it.by(by) }
        // Around a record, its artist's own videos before a stranger's that shares a word with it.
        (if (top is SongItem) own + others + theirs else own + theirs + others).distinctBy { it.id }.take(Others)
    }

    /** Artists somebody here listens to: a name alone, with no plays behind it, isn't enough to be shown beside them. */
    private fun knownNames(evidence: SearchEvidence, by: String?, songs: List<SongItem>): Set<String> {
        val floor = maxOf(Unknown, 1)
        val played = (evidence.listed.filterIsInstance<SongItem>() + songs).filter { plays(it) >= floor }.flatMap { it.artists }.map { key(it.name) }
        return (played + listOfNotNull(by?.let(::key))).toSet()
    }

    private fun floor(top: YTItem, pool: List<SongItem>): Long = minOf(Unknown, maxOf(authority(top, pool), pool.maxOfOrNull(::plays) ?: 0) / Dwarfed)

    /** A track off an album page, with the plays and badges the search already had for it. */
    private fun SongItem.informedBy(pool: List<SongItem>): SongItem =
        pool.firstOrNull { it.id == id }?.let { copy(playCount = playCount ?: it.playCount, explicit = explicit || it.explicit, duration = duration ?: it.duration) } ?: this

    private fun List<SongItem>.distinctRecordings(): List<SongItem> {
        val kept = ArrayList<SongItem>()
        for (song in distinctBy { it.id }) if (kept.none { sameSong(it, song) }) kept += song
        return kept
    }

    private fun List<YTItem>.songs(): List<SongItem> = filterIsInstance<SongItem>().filterNot { it.isMusicVideo }

    private fun plays(song: SongItem): Long = song.playCount ?: 0

    private fun titled(query: String, song: SongItem): Boolean {
        val asked = SearchText.normalize(query)
        val title = SearchText.coreTitle(song.title)
        return title.isNotEmpty() && (title == asked || title.replace(" ", "") == asked.replace(" ", ""))
    }

    /** Whether the query says who made it as well as what it's called. */
    private fun names(query: String, item: YTItem): Boolean {
        val artists = when (item) {
            is SongItem -> item.artists
            is AlbumItem -> item.artists.orEmpty()
            else -> return false
        }
        val typed = SearchText.tokens(query).toSet()
        val title = SearchText.tokens(item.title).toSet()
        return artists.any { artist -> SearchText.tokens(artist.name).let { it.isNotEmpty() && it.any { word -> word !in title } && it.all { word -> word in typed } } }
    }

    /** One letter of a query starts half the names there are, so only whole words of it count. */
    private fun nameTyped(query: String, name: String): Boolean {
        val typed = SearchText.tokens(query)
        val words = SearchText.tokens(name)
        val telling = words.filter { it.length >= 3 }.ifEmpty { words }
        return telling.isNotEmpty() && telling.all { word -> typed.any { it == word || (it.length >= 4 && SearchText.similarity(it, word) >= 0.65f) } }
    }

    private fun sameSong(a: SongItem, b: SongItem): Boolean =
        SearchText.coreTitle(a.title) == SearchText.coreTitle(b.title) && a.artists.any { one -> b.by(one.name) }

    private fun SongItem.by(name: String?): Boolean = name != null && artists.any { key(it.name) == key(name) }

    private fun key(name: String): String = SearchText.normalize(name).removeSuffix(" topic").replace(" ", "")
}
