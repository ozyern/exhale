/** GPL-3.0. Third-party portions: see NOTICE. */
package com.ozyern.exhale.lyrics.providers

import com.ozyern.exhale.lyrics.LyricsMatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/** Line-synced community LRC scraped from Megalobiz. */
object Megalobiz {
    private const val BASE = "https://www.megalobiz.com"

    suspend fun lyrics(title: String, artist: String, durationMs: Long): List<LyricLine>? = withContext(Dispatchers.IO) {
        val search = "$BASE/searchall".toHttpUrl().newBuilder()
            .addQueryParameter("qry", "$artist $title".trim()).build()
        val results = lyricsGet(search.toString()) ?: return@withContext null
        val links = LRC_LINK.findAll(results).map { it.groupValues[1] }.distinct().toList()
        val path = LyricsMatch.best("Megalobiz", links, title, artist, durationMs / 1000.0) { nameIn(it, artist) }
            ?: return@withContext null
        val page = lyricsGet(BASE + path.replace("&amp;", "&")) ?: return@withContext null
        val raw = LRC_BODY.find(page)?.groupValues?.get(1) ?: return@withContext null
        val lrc = raw.replace(Regex("""(?i)<br\s*/?>"""), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .let(EnhancedLrc::decodeEntities)
        LrcLib.parseLrc(lrc).takeIf { lines -> lines.any { it.text.isNotBlank() } }
    }

    /** Links end in "Artist+-+Title.54321", some with the running time as "[03:21.45]". */
    internal fun nameIn(link: String, artist: String): LyricsMatch.Candidate {
        val slug = link.substringAfterLast('/').substringBeforeLast('.')
            .replace("%5B", "[").replace("%5D", "]").replace("%3A", ":").replace("%27", "'").replace("%26", "&")
            .replace('+', ' ').replace("%20", " ")
        val length = LENGTH.find(slug)?.let { it.groupValues[1].toInt() * 60.0 + it.groupValues[2].toInt() }
        val name = slug.replace(LENGTH, " ").trim()
        val parts = name.split(" - ", limit = 2)
        return if (parts.size == 2) {
            LyricsMatch.Candidate(parts[1].trim(), parts[0].trim(), length)
        } else {
            // "Artist Title" with nothing between them.
            LyricsMatch.Candidate(name.removePrefix(artist).trim(), if (name.startsWith(artist, ignoreCase = true)) artist else "", length)
        }
    }

    private val LENGTH = Regex("""\[(\d{1,2}):(\d{2})[^]]*]""")
    private val LRC_LINK = Regex("""href=[\"'](/lrc/maker/download/[^\"']+)[\"']""", RegexOption.IGNORE_CASE)
    private val LRC_BODY = Regex(
        """id=[\"']lrc_[^\"']*_details[\"'][^>]*>(.*?)</span>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
}
