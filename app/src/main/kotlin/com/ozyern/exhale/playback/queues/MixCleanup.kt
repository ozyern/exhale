/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.playback.queues

import java.util.Locale

/**
 * Keeps a song's mix about other songs: the song itself, its other uploads (live, sped up,
 * slowed, remix, karaoke, "lyrics" videos…) and anything already queued are left out.
 *
 * Songs are compared by a normalised title and first artist rather than by id, because the
 * same recording turns up under many ids.
 */
object MixCleanup {

    /**
     * A song as the clean-up compares it. [tailTitle] is what follows a dash, which is the song
     * itself in uploads titled "Artist - Song (Lyrics)".
     */
    data class Track(val baseTitle: String, val artist: String, val alternate: Boolean, val tailTitle: String = "") {
        val key: String get() = "$baseTitle|$artist"

        fun isTitled(title: String): Boolean = baseTitle == title || (tailTitle.isNotEmpty() && tailTitle == title)
    }

    data class Cleaned<T>(val items: List<T>, val keptIndex: Int)

    fun identify(title: String, artists: List<String>): Track {
        val lower = title.lowercase(Locale.ROOT)
        val brackets = BRACKETED.findAll(lower).joinToString(" ") { it.value }
        val parts = lower.replace(BRACKETED, " ").split(SEPARATOR, limit = 2)
        val tail = parts.getOrNull(1).orEmpty()
        val alternate = CLEAR_MARKERS.containsMatchIn(lower) ||
            VERSION_WORDS.containsMatchIn("$brackets $tail")
        val base = normalise(parts.first().replace(FEATURING, " ").replace(CLEAR_MARKERS, " "))
            .ifEmpty { normalise(lower) }
        val artist = normalise(artists.firstOrNull().orEmpty().lowercase(Locale.ROOT).replace(ARTIST_NOISE, " "))
        val tailTitle = normalise(tail.replace(FEATURING, " ").replace(CLEAR_MARKERS, " "))
        return Track(base, artist, alternate, tailTitle)
    }

    /**
     * [items] without repeats of [origin] or of anything in [seen], which collects what is kept.
     * The item at [keepIndex] (the song playing, at the head of a mix) always stays, and its new
     * position is returned; pass -1 for a later page with nothing to hold in place.
     */
    fun <T> clean(
        items: List<T>,
        keepIndex: Int,
        origin: Track?,
        track: (T) -> Track?,
        seen: MutableSet<String>,
    ): Cleaned<T> {
        origin?.let { seen += it.key }
        val kept = ArrayList<T>(items.size)
        var newIndex = -1
        items.forEachIndexed { index, item ->
            val identity = track(item)
            if (index == keepIndex) {
                newIndex = kept.size
                kept += item
                identity?.let { seen += it.key }
                return@forEachIndexed
            }
            if (identity == null) {
                kept += item
                return@forEachIndexed
            }
            val versionOfOrigin = origin != null && identity.isTitled(origin.baseTitle) &&
                (identity.alternate || identity.artist == origin.artist)
            if (versionOfOrigin || !seen.add(identity.key)) return@forEachIndexed
            kept += item
        }
        return Cleaned(kept, newIndex.coerceAtLeast(0))
    }

    private fun normalise(text: String): String =
        text.replace(NON_WORD, " ").trim().replace(SPACES, " ")

    private val BRACKETED = Regex("""[(\[{][^)\]}]*[)\]}]""")
    private val SEPARATOR = Regex("""\s[-–—|:]\s""")
    private val FEATURING = Regex("""\b(feat|ft|featuring)\b.*$""")

    /** Words that mark another cut of a song wherever they appear in its title. */
    private val CLEAR_MARKERS = Regex(
        """\b(sped up|speed up|slowed|reverb|remix|karaoke|nightcore|8d|instrumental|lyric video|lyrics|lyric)\b"""
    )

    /** Words that only mark another cut inside brackets or after a dash ("Song - Live at …"). */
    private val VERSION_WORDS = Regex("""\b(live|acoustic|cover|edit|extended|version|remaster|remastered|demo|mix)\b""")

    private val ARTIST_NOISE = Regex("""\s*-\s*topic\b|\bvevo\b|\bofficial\b""")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val SPACES = Regex("""\s+""")
}
