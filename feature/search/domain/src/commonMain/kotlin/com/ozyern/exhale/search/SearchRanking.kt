package com.ozyern.exhale.search

import kotlin.math.abs
import kotlin.math.log10

enum class SearchKind { SONG, VIDEO, ALBUM, ARTIST, PLAYLIST }

/**
 * One result from any source, reduced to what ranking needs. [rank] is its place in the source's own
 * list and [otherRanks] its places in further lists: one source's odd first hit doesn't outweigh the
 * song all of them agree on. [plays] tells the hit from its namesakes. [quality] decides which copy of the same song
 * is kept: the higher one.
 */
data class SearchCandidate<T>(
    val payload: T,
    val title: String,
    val artists: List<String>,
    val kind: SearchKind,
    val rank: Int,
    val durationSec: Int? = null,
    val official: Boolean = false,
    val topCard: Boolean = false,
    val quality: Int = 0,
    val otherRanks: List<Int> = emptyList(),
    val plays: Long? = null,
    val album: String? = null,
)

/** [match] is how well the words fit; [score] adds how popular and trustworthy the result is. */
data class RankedCandidate<T>(val candidate: SearchCandidate<T>, val score: Float, val match: Float = score)

/** Orders results by what was typed. The same query and results always give the same order. */
object SearchRanking {
    private const val EXACT = 1000f
    private const val FULL_MATCH = 1050f
    private const val COVERAGE = 620f
    private const val TITLE_COVERAGE = 230f
    private const val TOP_CARD = 110f
    private const val OFFICIAL = 70f
    private const val RANK = 120f

    /** For every tenfold of plays past a thousand: a billion plays outweigh a better place in a list. */
    private const val PLAYS = 45f
    private const val AUDIENCE = 100f
    private const val JUNK = 420f
    private const val NOT_THE_SONG = 90f
    private const val RELEVANT_TRACK = 0.45f

    /** An artist or album may match one word only: "sabrina" in "espresso sabrina". */
    private const val RELATED = 200f

    /** Marks of an altered or stand-in recording. Each is fine only when the query asks for it. */
    private val junk = listOf(
        "slowed", "reverb", "sped up", "speed up", "spedup", "nightcore", "8d", "karaoke", "instrumental", "cover",
        "ringtone", "remix", "mashup", "lofi", "lo fi", "tribute", "bass boosted", "made famous", "in the style of",
        "acapella", "a cappella", "type beat", "reaction", "tutorial", "1 hour", "one hour", "10 hours", "8 bit",
        "music box", "parody", "live", "acoustic", "jukebox",
    )

    private val standIns = setOf("karaoke", "instrumental", "tribute", "lofi", "ringtone", "music box")

    /** Altered recordings that are still the artist's own: pushed down less than a stranger's edit. */
    private val ownVariants = setOf("live", "acoustic", "remix", "instrumental")

    fun <T> score(query: String, candidate: SearchCandidate<T>): Float = judge(query, candidate).score

    private fun <T> judge(query: String, candidate: SearchCandidate<T>): RankedCandidate<T> {
        val q = SearchText.normalize(query)
        val typed = q.split(' ').filter { it.isNotEmpty() }
        if (typed.isEmpty()) return RankedCandidate(candidate, 0f)
        val title = SearchText.coreTitle(candidate.title)
        val titleWords = title.split(' ').filter { it.isNotEmpty() }
        val artistNames = if (candidate.kind == SearchKind.ARTIST) emptyList() else candidate.artists.map(SearchText::normalize)
        val artistWords = artistNames.flatMap { it.split(' ') }.filter { it.isNotEmpty() }

        var titleHits = 0
        var coverage = 0f
        val matchedTitle = mutableSetOf<Int>()
        typed.forEach { word ->
            var best = 0f
            var at = -1
            titleWords.forEachIndexed { i, w ->
                val s = SearchText.similarity(word, w)
                if (s > best) { best = s; at = i }
            }
            val byArtist = artistWords.maxOfOrNull { SearchText.similarity(word, it) } ?: 0f
            if (at >= 0 && best >= byArtist) { matchedTitle += at; titleHits++ }
            coverage += maxOf(best, byArtist)
        }
        coverage /= typed.size
        val titleCoverage = if (titleWords.isEmpty()) 0f else matchedTitle.size.toFloat() / titleWords.size

        val typedSet = typed.toSet()
        val nameIsTyped = artistNames.any { name ->
            typedSet == (titleWords + name.split(' ')).toSet()
        }
        var score = when {
            nameIsTyped && titleHits > 0 -> FULL_MATCH
            q == title -> EXACT
            else -> COVERAGE * coverage * coverage + TITLE_COVERAGE * titleCoverage
        }
        // An artist was typed and nothing else: the songs are theirs in the order people play them.
        if (candidate.kind != SearchKind.ARTIST && q != title && artistNames.any { it == q }) {
            score = COVERAGE + TITLE_COVERAGE * 0.5f
        }

        val match = score
        score += standing(candidate.rank)
        candidate.otherRanks.forEach { score += standing(it) * 0.5f }
        // "sabrina" is the singer with the audience, not one of the songs called that.
        val fame = if (candidate.kind == SearchKind.ARTIST && coverage >= 0.99f) AUDIENCE else PLAYS
        candidate.plays?.let { score += fame * (log10(it.coerceAtLeast(1).toFloat()) - 3f).coerceAtLeast(0f) }
        if (candidate.topCard) score += TOP_CARD
        if (candidate.official) score += OFFICIAL
        if (candidate.kind == SearchKind.VIDEO || candidate.kind == SearchKind.ALBUM) score -= NOT_THE_SONG
        score -= junkPenalty(q, candidate)
        return RankedCandidate(candidate, score, match)
    }

    private fun standing(rank: Int): Float = RANK / (1f + 0.18f * rank)

    private fun <T> junkPenalty(query: String, candidate: SearchCandidate<T>): Float {
        val asked = " $query "
        val title = " ${SearchText.normalize(candidate.title)} "
        // A title that is the query is the song, whatever it is called ("Live", "Cover Me"), and
        // "Tum Hi Ho" off "Instrumental Film Songs" only says so on the sleeve.
        val album = " ${SearchText.normalize(candidate.album.orEmpty())} "
        val marks = junk.filter { " $it " !in asked && ((" $it " in title && title.trim() != query) || (it in standIns && " $it " in album)) }
        if (marks.isEmpty()) return 0f
        return if (candidate.official && marks.all { it in ownVariants }) JUNK * 0.4f else JUNK
    }

    /**
     * [ranked] without the tracks that only share a word or a syllable with the query, judged against
     * the best answer. With no good answer, as for a line of lyrics, nothing is dropped.
     */
    fun <T> relevant(ranked: List<RankedCandidate<T>>): List<RankedCandidate<T>> {
        val best = ranked.firstOrNull()?.score ?: return ranked
        return ranked.filter {
            val track = it.candidate.kind == SearchKind.SONG || it.candidate.kind == SearchKind.VIDEO
            if (track) it.score >= best * RELEVANT_TRACK else it.match >= RELATED
        }
    }

    /** Ranked, best first, each song listed once. */
    fun <T> rank(query: String, candidates: List<SearchCandidate<T>>): List<RankedCandidate<T>> =
        dedupe(
            candidates
                .map { judge(query, it) }
                .sortedWith(compareByDescending<RankedCandidate<T>> { it.score }.thenBy { it.candidate.rank }),
        )

    /**
     * Drops later copies of a recording already in the list. The first place is kept, filled by
     * whichever copy has the better [SearchCandidate.quality].
     */
    fun <T> dedupe(ranked: List<RankedCandidate<T>>): List<RankedCandidate<T>> {
        val kept = mutableListOf<RankedCandidate<T>>()
        val byTitle = mutableMapOf<String, MutableList<Int>>()
        for (item in ranked) {
            val key = SearchText.coreTitle(item.candidate.title)
            val slots = byTitle.getOrPut(key) { mutableListOf() }
            val at = slots.firstOrNull { sameRecording(kept[it].candidate, item.candidate) }
            if (at == null) {
                slots += kept.size
                kept += item
            } else if (betterCopy(item.candidate, kept[at].candidate)) {
                kept[at] = item.copy(score = kept[at].score)
            }
        }
        return kept
    }

    /**
     * Whether [copy] may stand in for [kept]: a composer credited on the song and on an instrumental
     * of it makes the two look alike, but the lead artist and the plays tell them apart.
     */
    private fun <T> betterCopy(copy: SearchCandidate<T>, kept: SearchCandidate<T>): Boolean {
        if (copy.quality <= kept.quality) return false
        if (artistKey(copy.artists.first()) != artistKey(kept.artists.first())) return false
        val plays = copy.plays ?: return true
        return plays >= (kept.plays ?: 0) / 10
    }

    fun <T, R> sameRecording(a: SearchCandidate<T>, b: SearchCandidate<R>): Boolean {
        val tracks = setOf(SearchKind.SONG, SearchKind.VIDEO)
        if (a.kind !in tracks || b.kind !in tracks) return false
        if (SearchText.coreTitle(a.title) != SearchText.coreTitle(b.title)) return false
        if (!sharesArtist(a.artists, b.artists)) return false
        val one = a.durationSec ?: return true
        val other = b.durationSec ?: return true
        // A music video carries an intro or a scene the studio track doesn't.
        val slack = if (a.kind != b.kind) VIDEO_SLACK_SEC else SONG_SLACK_SEC
        return abs(one - other) <= slack
    }

    private fun sharesArtist(a: List<String>, b: List<String>): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        val names = a.map(::artistKey)
        return b.map(::artistKey).any { other -> names.any { it == other } }
    }

    /** "Sabrina Carpenter", "SabrinaCarpenterVEVO" and "Sabrina Carpenter - Topic" are one artist. */
    private fun artistKey(name: String): String =
        SearchText.normalize(name).removeSuffix(" topic").replace(" ", "").removeSuffix("vevo").removeSuffix("official")

    private const val SONG_SLACK_SEC = 4
    private const val VIDEO_SLACK_SEC = 60
}
