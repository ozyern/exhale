/** GPL-3.0. Third-party portions: see NOTICE. */
package com.ozyern.exhale.lyrics.providers

import com.ozyern.exhale.lyrics.LyricsMatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

/**
 * Lyrics from LRCLIB — a free, key-less, community lyrics database.
 *
 * Two calls: an exact `get` keyed on artist + title + duration, and a fuzzy
 * `search` when that misses (YouTube Music titles carry "(From ...)" and
 * "| Official Video" noise that the exact endpoint won't match). Results are
 * line-synced `[mm:ss.xx]` LRC — LRCLIB has no word-level timing, so
 * highlighting is per line.
 */
object LrcLib {

    private const val BASE = "https://lrclib.net/api"
    private const val AGENT = "Exhale (https://github.com/ozyern/exhale)"

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Synced lyrics for a track, or null when nothing usable is published. With an [album] the
     * exact lookup names it first (LRCLIB keeps a single and its album cut apart), then asks
     * without it, as Exhale for Windows did.
     */
    suspend fun lyrics(title: String, artist: String, durationMs: Long, album: String? = null): List<LyricLine>? =
        withContext(Dispatchers.IO) {
            val cleanTitle = title.clean()
            val cleanArtist = artist.clean()
            val seconds = (durationMs / 1000).toInt()

            val exact = album?.takeIf { it.isNotBlank() }
                ?.let { runCatching { exactMatch(cleanTitle, cleanArtist, seconds, it.clean()) }.getOrNull() }
                ?: runCatching { exactMatch(cleanTitle, cleanArtist, seconds) }.getOrNull()
            val synced = exact ?: runCatching { bestSearchHit(cleanTitle, cleanArtist, seconds, album) }
                .getOrNull()
            synced?.let { text -> EnhancedLrc.parse(text).ifEmpty { parseLrc(text) } }?.takeIf { it.isNotEmpty() }
        }

    private suspend fun exactMatch(title: String, artist: String, seconds: Int, album: String? = null): String? {
        val url = "$BASE/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .addQueryParameter("album_name", album)
            .addQueryParameter("duration", seconds.toString())
            .build()
        val body = get(url.toString()) ?: return null
        return (json.parseToJsonElement(body) as? JsonObject)
            ?.get("syncedLyrics")?.jsonPrimitive?.contentOrNull
    }

    /** Fuzzy fallback: of the timed hits, the one [LyricsMatch] is surest of. */
    private suspend fun bestSearchHit(title: String, artist: String, seconds: Int, album: String?): String? {
        val url = "$BASE/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .build()
        val body = get(url.toString()) ?: return null
        val hits = json.parseToJsonElement(body) as? JsonArray ?: return null
        fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.contentOrNull
        val timed = hits.mapNotNull { it as? JsonObject }.filter { it.text("syncedLyrics")?.isNotBlank() == true }
        return LyricsMatch.best("LRCLIB", timed, title, artist, seconds.toDouble(), album) {
            LyricsMatch.Candidate(
                it.text("trackName").orEmpty(), it.text("artistName").orEmpty(),
                it["duration"]?.jsonPrimitive?.doubleOrNull, it.text("albumName"),
            )
        }?.text("syncedLyrics")
    }

    private suspend fun get(url: String): String? = providerGet(url, mapOf("User-Agent" to AGENT))

    /**
     * `[mm:ss.xx] words`. Metadata tags carry no timestamp and fall out on
     * their own. A stamp with no words marks an instrumental break; those are
     * kept, but only where the silence is long enough to be worth showing —
     * otherwise the line would blink out between two sung phrases. A stamp
     * with nothing after it closes the final line, so it always survives.
     */
    fun parseLrc(lrc: String): List<LyricLine> = LrcParser.parse(lrc)

    private fun String.clean(): String = this
        .replace(NOISE, " ")
        .substringBefore(" | ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { this }

    private val NOISE = Regex(
        """\((?:from|feat\.?|official|lyrical|video|audio)[^)]*\)|\[(?:official|lyrical|video|audio|explicit|4k|hd)[^]]*]|""" +
            """\b(?:official (?:video|audio|music video)|lyrical|full song|4k video)\b""",
        RegexOption.IGNORE_CASE,
    )
}
