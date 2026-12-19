package com.ozyern.exhale.viewmodels

import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistPage
import com.music.innertube.pages.HomePage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDateTime
import java.util.Locale
import kotlin.random.Random

/** The cards of Home's "Top Picks for You" row. Each kind has its own cover and its own line above the title. */
@Serializable
enum class TopPickKind {
    /** The newest single or album from one of the listener's top artists. Opens the release. */
    LATEST_RELEASE,

    /** The account's own station: YouTube's My Supermix. */
    PERSONAL_STATION,

    /** A mood chosen for the time of day. */
    MOOD,

    /** An artist and the people their fans also play. */
    ARTIST_AND_SIMILAR,

    /** One artist on their own, their catalogue shuffled. */
    FEATURED_ARTIST,

    /** YouTube's New Release Mix. */
    NEW_RELEASE_MIX,

    /** Music the listener has not played yet: YouTube's Discover Mix. */
    DISCOVERY_STATION,
}

/**
 * The moods a card can be. [params] is the category on YouTube Music's Moods & moments page, the same
 * in every interface language; [shelfWords] steer a mood to the shelves inside a shared category.
 */
@Serializable
enum class TopPickMood(val params: String, val shelfWords: List<String> = emptyList()) {
    ENERGY("ggMPOg1uX2lRZUZiMnNrQnJW"),
    RELAX("ggMPOg1uX1JOQWZFeDByc2Jm", listOf("unwind", "peaceful", "relaxing", "laidback")),
    FEELING_BLUE(SAD, listOf("sad", "melanchol", "lonely")),
    FEEL_GOOD("ggMPOg1uXzZQbDB5eThLRTQ3"),
    FOCUS("ggMPOg1uX0NvNGNhWThMYWRh"),
    HEARTBREAK(SAD, listOf("heartbreak", "breakup", "break-up", "broken", "heartache")),
    LOVE("ggMPOg1uX0FzQ2FhZWtUY211"),
}

private const val SAD = "ggMPOg1uX0JLQ0gySWZKZVY1"

/** One card. It holds what the card shows and what a tap needs; the queue is fetched on the tap. */
@Serializable
data class TopPick(
    val kind: TopPickKind,
    val title: String = "",
    val subtitle: String = "",
    val artistName: String? = null,
    /** The cover or the artist first; an artist-and-similar card follows it with up to two others. */
    val images: List<String> = emptyList(),
    val albumId: String? = null,
    val albumPlaylistId: String? = null,
    val watch: WatchEndpoint? = null,
    val mood: TopPickMood? = null,
    /** Songs a discovery station leaves out because they have been played. */
    val exclude: List<String> = emptyList(),
    /** Words that steer a mood toward the listener's own scene, e.g. "bollywood". */
    val hints: List<String> = emptyList(),
)

/**
 * Builds the row from what YouTube Music and the listening history already know, and starts the queue
 * behind a card. A card with nothing behind it is left out.
 */
internal object TopPicks {
    private const val ARTISTS = 3

    /** Artists are drawn from this far down the chart, weighted to its top, so the row keeps moving. */
    private const val ARTIST_POOL = 10
    private const val AFFINITY_DECAY = 0.6
    private const val AFFINITY_WEIGHT = 1.5
    private const val AFFINITY_LIMIT = 200
    private const val RECENT_LIMIT = 60
    private const val ARTIST_PREFIX = "artist:"
    private const val PICK_PREFIX = "pick:"
    private const val MIXED_FOR_YOU = "FEmusic_mixed_for_you"
    private const val MOOD_CATEGORY = "FEmusic_moods_and_genres_category"

    data class SeedName(val id: String, val name: String)

    /** The listener's taste as this app knows it: its own chart and the song preferences. */
    data class LocalTaste(
        val artists: List<SeedName> = emptyList(),
        val songIds: List<String> = emptyList(),
        val hints: List<String> = emptyList(),
    )

    /** A built row with the memory that steers the next one. */
    @Serializable
    data class Stored(
        val listener: String? = null,
        val hour: String = "",
        val picks: List<TopPick> = emptyList(),
        val affinity: Map<String, Double> = emptyMap(),
        val recent: List<String> = emptyList(),
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun read(file: File): Stored? =
        runCatching { json.decodeFromString(Stored.serializer(), file.readText()) }.getOrNull()

    fun write(file: File, stored: Stored) {
        runCatching {
            val part = File(file.path + ".part")
            part.writeText(json.encodeToString(Stored.serializer(), stored))
            if (!part.renameTo(file)) {
                file.delete()
                part.renameTo(file)
            }
        }
    }

    fun hourOf(now: LocalDateTime): String = now.toString().take(13)

    suspend fun build(
        home: HomePage?,
        local: LocalTaste,
        previous: Stored?,
        listener: String?,
        now: LocalDateTime = LocalDateTime.now(),
        random: Random = Random.Default,
    ): Stored = coroutineScope {
        val historyAsync = async { history() }
        val mixesAsync = async { findMixes(home) }
        val history = historyAsync.await()
        val recent = previous?.recent.orEmpty()
        val affinity = learn(previous?.affinity.orEmpty(), history, local)
        val seen = recent.filter { it.startsWith(ARTIST_PREFIX) }.mapTo(HashSet()) { it.removePrefix(ARTIST_PREFIX) }
        val picked = selectArtists(rankArtists(history, local.artists, affinity).take(ARTIST_POOL), ARTISTS, seen, random)
        val artists = picked
            .map { seed -> async { YouTube.artist(seed.id).getOrNull()?.let { ArtistCard(it, seed) } } }
            .awaitAll().filterNotNull()
            .distinctBy { it.key }
        val mixes = mixesAsync.await()

        val lead = latestRelease(artists, recent.filterTo(HashSet()) { it.startsWith(PICK_PREFIX) })
        val rest = onePerArtist(
            listOf(
                personalStation(mixes, history, local),
                TopPick(TopPickKind.MOOD, mood = moodFor(now, random), hints = (local.hints + regionHints()).distinct()),
                artists.getOrNull(0)?.let(::andSimilar),
                artists.getOrNull(1)?.let(::featured),
                mixes[Mix.NEW_RELEASE]?.let { mix ->
                    TopPick(
                        kind = TopPickKind.NEW_RELEASE_MIX,
                        title = mix.title,
                        subtitle = mix.author?.name.orEmpty(),
                        images = listOfNotNull(mix.thumbnail),
                        watch = WatchEndpoint(playlistId = mix.id),
                    )
                },
                artists.getOrNull(2)?.let(::andSimilar),
                discoveryStation(mixes, artists, history),
            ),
            used = setOfNotNull(lead?.artistName?.let(::nameKey)),
        ).shuffled(random)
        val picks = listOfNotNull(lead) + rest
        Stored(
            listener = listener,
            hour = hourOf(now),
            picks = picks,
            affinity = affinity,
            recent = (picks.map(::signature) + picked.map { ARTIST_PREFIX + it.id } + recent).distinct().take(RECENT_LIMIT),
        )
    }

    private suspend fun history(): List<SongItem> =
        if (YouTube.cookie == null) emptyList()
        else YouTube.musicHistory().getOrNull()?.sections.orEmpty().flatMap { it.songs }

    private class ArtistCard(val page: ArtistPage, seed: SeedName) {
        val name = page.artist.title.ifBlank { seed.name }
        val key = nameKey(name)
        val face = page.artist.thumbnail
        val similar: List<String> = page.sections.flatMap { it.items }.filterIsInstance<ArtistItem>()
            .filter { nameKey(it.title).let { other -> other.isNotEmpty() && other != key } }
            .distinctBy { nameKey(it.title) }
            .mapNotNull { it.thumbnail }
            .filter { it != face }
            .distinct()
            .take(2)
    }

    private fun latestRelease(artists: List<ArtistCard>, shown: Set<String>): TopPick? {
        class Candidate(val rank: Int, val artist: ArtistCard, val album: AlbumItem, val single: Boolean)

        // Each release shelf is newest first. Within a year a single wins: a bare album on a big
        // artist's page is as often one of YouTube's own compilations as a record.
        val ordered = artists.flatMapIndexed { rank, artist ->
            artist.page.sections.mapNotNull { shelf ->
                (shelf.items.firstOrNull() as? AlbumItem)?.takeIf { it.browseId.startsWith("MPRE") }
                    ?.let { Candidate(rank, artist, it, SINGLES.containsMatchIn(shelf.title)) }
            }
        }.sortedWith(compareByDescending<Candidate> { it.album.year ?: 0 }.thenByDescending { it.single }.thenBy { it.rank })
        fun pick(candidate: Candidate) = TopPick(
            kind = TopPickKind.LATEST_RELEASE,
            title = candidate.album.title,
            subtitle = candidate.album.year?.toString().orEmpty(),
            artistName = candidate.artist.name,
            images = listOf(candidate.album.thumbnail),
            albumId = candidate.album.browseId,
            albumPlaylistId = candidate.album.playlistId,
        )
        val picks = ordered.map(::pick)
        return picks.firstOrNull { signature(it) !in shown } ?: picks.firstOrNull()
    }

    private fun personalStation(mixes: Map<Mix, PlaylistItem>, history: List<SongItem>, local: LocalTaste): TopPick? {
        val watch = mixes[Mix.SUPERMIX]?.let { WatchEndpoint(playlistId = it.id) }
            ?: (local.songIds.firstOrNull() ?: history.firstOrNull()?.id)?.let(::radioOf)
            ?: return null
        return TopPick(TopPickKind.PERSONAL_STATION, watch = watch)
    }

    private fun andSimilar(artist: ArtistCard): TopPick? = TopPick(
        kind = TopPickKind.ARTIST_AND_SIMILAR,
        title = artist.name,
        artistName = artist.name,
        images = listOf(artist.face ?: return null) + artist.similar,
        watch = artist.page.artist.radioEndpoint ?: return null,
    )

    private fun featured(artist: ArtistCard): TopPick? = TopPick(
        kind = TopPickKind.FEATURED_ARTIST,
        title = artist.name,
        subtitle = artist.page.monthlyListenerCount ?: artist.page.subscriberCountText.orEmpty(),
        artistName = artist.name,
        images = listOf(artist.face ?: return null),
        watch = artist.page.artist.shuffleEndpoint ?: artist.page.artist.radioEndpoint ?: return null,
    )

    private fun discoveryStation(mixes: Map<Mix, PlaylistItem>, artists: List<ArtistCard>, history: List<SongItem>): TopPick? {
        mixes[Mix.DISCOVER]?.let { return TopPick(TopPickKind.DISCOVERY_STATION, watch = WatchEndpoint(playlistId = it.id)) }
        val seed = artists.firstOrNull() ?: return null
        return TopPick(
            kind = TopPickKind.DISCOVERY_STATION,
            artistName = seed.name,
            watch = seed.page.artist.radioEndpoint ?: return null,
            exclude = history.take(200).map { it.id },
        )
    }

    /** One card per artist, first come first served; a card that names nobody always passes. */
    internal fun onePerArtist(cards: List<TopPick?>, used: Set<String> = emptySet()): List<TopPick> {
        val taken = used.toMutableSet()
        return cards.filterNotNull().filter { card ->
            // A discovery station is billed under no one, so its seed takes nobody's place.
            card.kind == TopPickKind.DISCOVERY_STATION || card.artistName?.let { taken.add(nameKey(it)) } ?: true
        }
    }

    internal fun rankArtists(history: List<SongItem>, local: List<SeedName>, affinity: Map<String, Double>): List<SeedName> {
        val scores = LinkedHashMap<String, Pair<String, Double>>()
        fun credit(id: String?, name: String, weight: Double) {
            if (id == null || !id.startsWith("UC") || name.isBlank() || name.equals("Various Artists", ignoreCase = true)) return
            val score = scores[id]?.second ?: 0.0
            scores[id] = name to score + weight
        }
        history.forEachIndexed { index, song ->
            val lead = song.artists.firstOrNull { it.id != null } ?: return@forEachIndexed
            credit(lead.id, lead.name, 1.0 + (1.0 - index.toDouble() / history.size) * 0.5)
        }
        local.forEachIndexed { index, artist -> credit(artist.id, artist.name, (local.size - index) * 0.5) }
        return scores.entries
            .sortedByDescending { (id, value) -> value.second + (affinity[id] ?: 0.0) * AFFINITY_WEIGHT }
            .map { SeedName(it.key, it.value.first) }
    }

    /** The long memory: yesterday's scores fade, and whoever is being played now is credited. */
    internal fun learn(previous: Map<String, Double>, history: List<SongItem>, local: LocalTaste): Map<String, Double> {
        val next = previous.mapValuesTo(LinkedHashMap()) { it.value * AFFINITY_DECAY }
        history.forEachIndexed { index, song ->
            val id = song.artists.firstNotNullOfOrNull { it.id }?.takeIf { it.startsWith("UC") } ?: return@forEachIndexed
            next[id] = (next[id] ?: 0.0) + 1.0 + (1.0 - index.toDouble() / history.size) * 0.75
        }
        local.artists.forEachIndexed { index, artist ->
            next[artist.id] = (next[artist.id] ?: 0.0) + (local.artists.size - index) * 0.5
        }
        return next.entries.filter { it.value > 0.01 }.sortedByDescending { it.value }.take(AFFINITY_LIMIT)
            .associate { it.key to it.value }
    }

    /** [count] of [ranked], names the last row did not carry first. */
    internal fun selectArtists(ranked: List<SeedName>, count: Int, recent: Set<String>, random: Random): List<SeedName> {
        val (stale, fresh) = ranked.partition { it.id in recent }
        val picked = weightedSample(fresh, count, random)
        return picked + weightedSample(stale, count - picked.size, random)
    }

    private fun <T> weightedSample(ranked: List<T>, count: Int, random: Random): List<T> {
        val pool = ranked.withIndex().toMutableList()
        return buildList {
            while (size < count && pool.isNotEmpty()) {
                var roll = random.nextDouble() * pool.sumOf { ranked.size - it.index }
                val index = pool.indexOfFirst { roll -= ranked.size - it.index; roll <= 0 }.coerceAtLeast(0)
                add(pool.removeAt(index).value)
            }
        }
    }

    private enum class Mix { SUPERMIX, DISCOVER, NEW_RELEASE }

    /** The account's mixes are all `RDTMAK…` playlists; which is which is only in the title. */
    private suspend fun findMixes(home: HomePage?): Map<Mix, PlaylistItem> {
        fun List<YTItem>.mixes() = filterIsInstance<PlaylistItem>().filter { it.id.startsWith("RDTMAK") }
        val mixes = home?.sections.orEmpty().flatMap { it.items }.mixes().ifEmpty {
            if (YouTube.cookie == null) emptyList()
            else YouTube.browse(MIXED_FOR_YOU, null).getOrNull()?.items.orEmpty().flatMap { it.items }.mixes()
        }
        val found = LinkedHashMap<Mix, PlaylistItem>()
        mixes.forEach { item ->
            val title = item.title.lowercase(Locale.ROOT)
            val kind = when {
                "supermix" in title -> Mix.SUPERMIX
                "discover" in title -> Mix.DISCOVER
                "new release" in title -> Mix.NEW_RELEASE
                else -> null
            }
            if (kind != null) found.putIfAbsent(kind, item)
        }
        if (found.isEmpty()) mixes.firstOrNull()?.let { found[Mix.SUPERMIX] = it }
        return found
    }

    /** A mood that suits the hour most of the time, any of them otherwise. */
    internal fun moodFor(now: LocalDateTime, random: Random): TopPickMood {
        val suited = when (now.hour) {
            in 5..8 -> listOf(TopPickMood.ENERGY, TopPickMood.FEEL_GOOD, TopPickMood.FOCUS)
            in 9..11 -> listOf(TopPickMood.FOCUS, TopPickMood.FEEL_GOOD, TopPickMood.ENERGY)
            in 12..16 -> listOf(TopPickMood.FEEL_GOOD, TopPickMood.FOCUS, TopPickMood.ENERGY, TopPickMood.RELAX)
            in 17..19 -> listOf(TopPickMood.ENERGY, TopPickMood.FEEL_GOOD, TopPickMood.RELAX)
            in 20..22 -> listOf(TopPickMood.LOVE, TopPickMood.RELAX, TopPickMood.HEARTBREAK, TopPickMood.FEEL_GOOD)
            else -> listOf(TopPickMood.RELAX, TopPickMood.FEELING_BLUE, TopPickMood.HEARTBREAK, TopPickMood.LOVE)
        }
        return if (random.nextFloat() < 0.7f) suited.random(random) else TopPickMood.entries.random(random)
    }

    private fun regionHints(): List<String> = when (Locale.getDefault().country) {
        "IN" -> listOf("bollywood", "indian", "hindi", "punjabi", "desi")
        "PK" -> listOf("pakistani", "urdu", "punjabi")
        "KR" -> listOf("k-pop", "korean")
        "JP" -> listOf("j-pop", "japanese")
        "BR" -> listOf("brazil", "sertanejo", "funk")
        "MX", "ES", "AR", "CO", "CL", "PE" -> listOf("latin", "latino", "reggaeton")
        else -> emptyList()
    }

    /** The songs a card starts; a release opens its page instead and has none. */
    suspend fun queue(pick: TopPick): List<SongItem> = when (pick.kind) {
        TopPickKind.MOOD -> moodQueue(pick)
        TopPickKind.PERSONAL_STATION, TopPickKind.DISCOVERY_STATION -> freshStation(pick)
        else -> pick.watch?.let { songsOf(it) }.orEmpty()
    }

    private suspend fun songsOf(endpoint: WatchEndpoint): List<SongItem> =
        YouTube.next(endpoint).getOrNull()?.items.orEmpty()

    private fun radioOf(songId: String) = WatchEndpoint(videoId = songId, playlistId = "RDAMVM$songId")

    /**
     * YouTube rebuilds its mixes about once a day, so played as they are a station opens on the same
     * songs every time. Half of the mix, drawn at random, is blended with the radios of a few songs
     * from the listener's history.
     */
    private suspend fun freshStation(pick: TopPick): List<SongItem> = coroutineScope {
        val mixAsync = async { pick.watch?.let { songsOf(it) }.orEmpty() }
        val history = history()
        val around = history.take(SEED_POOL).shuffled().take(SEED_RADIOS)
            .map { async { songsOf(radioOf(it.id)) } }.awaitAll().flatten()
        val mix = mixAsync.await()
        val discovery = pick.kind == TopPickKind.DISCOVERY_STATION
        val heard = if (discovery) history.mapTo(HashSet()) { it.id } + pick.exclude else emptySet()
        val seedArtist = pick.artistName?.takeIf { discovery }?.let(::nameKey)
        fun keep(song: SongItem) = song.id !in heard && (seedArtist == null || song.artists.none { nameKey(it.name) == seedArtist })
        val core = mix.filter(::keep).shuffled().take(STATION_FROM_MIX)
        val station = (core + around.filter(::keep).shuffled().take(STATION_SIZE - core.size)).distinctBy { it.id }.shuffled()
        if (station.size >= MIN_FILTERED_QUEUE) station else mix.shuffled()
    }

    /** A mood's own playlists shuffled together, from the shelf nearest the listener's scene. */
    private suspend fun moodQueue(pick: TopPick): List<SongItem> = coroutineScope {
        val mood = pick.mood ?: return@coroutineScope emptyList()
        val shelves = YouTube.browse(MOOD_CATEGORY, mood.params).getOrNull()?.items.orEmpty()
            .map { it.title.orEmpty().lowercase(Locale.ROOT) to it.items.filterIsInstance<PlaylistItem>() }
            .filter { it.second.isNotEmpty() }
        fun score(title: String) = 2 * mood.shelfWords.count { it in title } + pick.hints.count { it in title }
        val best = shelves.maxOfOrNull { score(it.first) } ?: return@coroutineScope emptyList()
        shelves.filter { score(it.first) == best }.random().second.take(6).shuffled().take(MOOD_PLAYLISTS)
            .map { async { songsOf(WatchEndpoint(playlistId = it.id)) } }.awaitAll().flatten()
            .distinctBy { it.id }
            .shuffled()
            .take(STATION_SIZE)
    }

    private const val SEED_POOL = 40
    private const val SEED_RADIOS = 3
    private const val STATION_FROM_MIX = 30
    private const val STATION_SIZE = 60
    private const val MOOD_PLAYLISTS = 3

    /** Below this a filtered station would be over before it got going. */
    private const val MIN_FILTERED_QUEUE = 12

    private val SINGLES = Regex("""\b(single|ep)s?\b""", RegexOption.IGNORE_CASE)

    private fun signature(pick: TopPick): String =
        PICK_PREFIX + pick.kind.name + ":" + nameKey(pick.artistName.orEmpty()) + ":" + pick.title.trim().lowercase(Locale.ROOT)

    internal fun nameKey(name: String): String = name.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
}
