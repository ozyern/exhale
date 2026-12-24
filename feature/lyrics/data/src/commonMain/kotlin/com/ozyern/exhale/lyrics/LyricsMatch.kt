/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.lyrics

import com.ozyern.exhale.lyrics.providers.decomposeCanonical
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Whether a catalogue's search hit is the recording that is playing, and how sure that is.
 *
 * Every source that hands back candidates goes through here, so none of them settles for "closest"
 * when closest is still another song. A null score is a refusal: the next source gets its turn, and
 * a miss is easier to live with than the wrong words in time.
 */
object LyricsMatch {
    /** Lyrics timed for a cut further away than this drift out of step. */
    const val TOLERANCE_SEC = 8.0

    /** One search hit as its catalogue describes it. Zero or null length means it does not say. */
    data class Candidate(val title: String, val artist: String, val durationSec: Double? = null, val album: String? = null)

    /** Told about every accepted hit: source, candidate, score. For the probes. */
    var onMatch: ((String, Candidate, Int) -> Unit)? = null

    /**
     * 0..100, or null when this cannot be the song.
     *
     * [untimed] is for sources with words only: a live take or a remix is mostly sung with the
     * original's words, and with no stamps there is nothing to drift, so length and a missing
     * version tag are forgiven there.
     */
    fun score(
        title: String,
        artist: String,
        durationSec: Double,
        candidate: Candidate,
        album: String? = null,
        untimed: Boolean = false,
    ): Int? {
        val wantedVersion = versionOf(title)
        val foundVersion = versionOf(candidate.title)
        if (untimed) {
            if ((foundVersion - wantedVersion).isNotEmpty()) return null
        } else if (wantedVersion != foundVersion) {
            return null
        }

        val length = candidate.durationSec?.takeIf { it > 0 && durationSec > 0 }
        val apart = length?.let { abs(it - durationSec) }
        if (!untimed && apart != null && apart > TOLERANCE_SEC) return null
        val sameLength = apart != null && apart <= SURE_SEC

        val name = titleLikeness(title, candidate.title)
            ?: if (sameLength) OTHER_SCRIPT else return null
        if (name < TITLE_FLOOR) return null

        val singer = artistLikeness(artist, candidate.artist)
        // Another act's song of the same name. Only a label's own upload, or a name written in
        // another script, is worth believing on title and length alone.
        val excused = singer == null || isLabel(artist)
        if (!excused && singer == 0.0) return null
        if (excused && (singer ?: 0.0) == 0.0 && !(sameLength && name >= SAME_TITLE)) return null

        val closeness = apart?.let { 1.0 - min(it, TOLERANCE_SEC) / TOLERANCE_SEC } ?: UNKNOWN_LENGTH
        val record = if (!album.isNullOrBlank() && !candidate.album.isNullOrBlank() && fold(album) == fold(candidate.album)) 1.0 else 0.0
        return (name * 45 + (singer ?: 0.5) * 30 + closeness * 20 + record * 5).toInt()
    }

    /** The surest of [items], or null when none of them is this song. Ties keep the source's own order. */
    internal fun <T> best(
        source: String,
        items: List<T>,
        title: String,
        artist: String,
        durationSec: Double,
        album: String? = null,
        untimed: Boolean = false,
        describe: (T) -> Candidate,
    ): T? = ranked(source, items, title, artist, durationSec, album, untimed, describe).firstOrNull()

    internal fun <T> ranked(
        source: String,
        items: List<T>,
        title: String,
        artist: String,
        durationSec: Double,
        album: String? = null,
        untimed: Boolean = false,
        describe: (T) -> Candidate,
    ): List<T> = items
        .mapNotNull { item -> score(title, artist, durationSec, describe(item), album, untimed)?.let { item to it } }
        .sortedByDescending { it.second }
        .also { hits -> hits.firstOrNull()?.let { (item, score) -> onMatch?.invoke(source, describe(item), score) } }
        .map { it.first }

    /** Lower case, accents and apostrophes off, everything else that is not a letter or digit a space. */
    internal fun fold(value: String): String {
        val open = value.replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").decomposeCanonical().lowercase()
        return buildString(open.length) {
            for (char in open) when {
                char in ACCENTS || char in APOSTROPHES -> Unit
                char == '&' -> append(" and ")
                // Vowel signs belong to their letter in Indic scripts; taking them off changes the word.
                char.isLetterOrDigit() || char.category.code.startsWith("M") -> append(char)
                else -> append(' ')
            }
        }.replace(SPACES, " ").trim()
    }

    /** Words that make it another recording: "(Live)", "- Acoustic", "sped up", "Tamil Version". */
    internal fun versionOf(title: String): Set<String> {
        val whole = fold(title)
        val extras = fold(BRACKETS.findAll(title).joinToString(" ") { it.value } + " " + title.substringAfter(" - ", ""))
        return buildSet {
            for ((tag, words) in ANYWHERE) if (words.containsMatchIn(whole)) add(tag)
            for ((tag, words) in IN_EXTRAS) if (words.containsMatchIn(extras)) add(tag)
            LANGUAGE.find(extras)?.let { add(it.groupValues[1]) }
        }
    }

    /** 0..1, or null when the two names are written in different scripts and cannot be compared. */
    private fun titleLikeness(wanted: String, found: String): Double? {
        val a = fold(wanted)
        val b = fold(found)
        if (a == b) return 1.0
        val coreA = coreOf(wanted)
        val coreB = coreOf(found)
        if (coreA == coreB) return 0.95
        if (differentScripts(coreA, coreB)) return null
        return max(likeness(coreA, coreB), likeness(a, b)) * 0.95
    }

    private fun coreOf(title: String): String =
        fold(title.replace(BRACKETS, " ").substringBefore(" - ").substringBefore(" | ")).ifEmpty { fold(title) }

    private fun likeness(a: String, b: String): Double {
        val wordsA = a.split(' ').toSet()
        val wordsB = b.split(' ').toSet()
        val shared = 2.0 * wordsA.count { it in wordsB } / (wordsA.size + wordsB.size)
        // Spelling: "Re Bawri" and "Ri Bawri", "Tere Bina" and "Terebina".
        val tightA = a.replace(" ", "")
        val tightB = b.replace(" ", "")
        val longest = max(tightA.length, tightB.length)
        val spelled = if (longest >= 6) 1.0 - editDistance(tightA, tightB).toDouble() / longest else 0.0
        return max(shared, if (spelled >= SPELLING_FLOOR) spelled else 0.0)
    }

    private fun artistLikeness(wanted: String, found: String): Double? {
        val a = artistsOf(wanted)
        val b = artistsOf(found)
        if (a.isEmpty() || b.isEmpty()) return null
        if (a.first() == b.first()) return 1.0
        if (a.any { it in b }) return 0.9
        val near = a.any { one -> b.any { two -> sameAct(one, two) } }
        return when {
            near -> 0.8
            differentScripts(a.joinToString(""), b.joinToString("")) -> null
            else -> 0.0
        }
    }

    /** "Beatles" for "The Beatles", "Ye" is not "Yeat". */
    private fun sameAct(a: String, b: String): Boolean {
        val short = if (a.length <= b.length) a else b
        val long = if (a.length <= b.length) b else a
        if (short.length >= 3 && " $short " in " $long ") return true
        val tightA = a.replace(" ", "")
        val tightB = b.replace(" ", "")
        val longest = max(tightA.length, tightB.length)
        return longest >= 5 && 1.0 - editDistance(tightA, tightB).toDouble() / longest >= SPELLING_FLOOR
    }

    private fun artistsOf(value: String): List<String> =
        value.replace("&amp;", "&").split(ARTISTS).map(::fold).filter { it.isNotEmpty() }.distinct()

    private fun isLabel(artist: String): Boolean = artist.isBlank() || LABEL.containsMatchIn(fold(artist))

    private fun differentScripts(a: String, b: String): Boolean {
        fun latin(text: String) = text.any { it in 'a'..'z' }
        fun other(text: String) = text.any { it.isLetter() && it.code > 0x24F }
        return (latin(a) && !other(a) && other(b) && !latin(b)) || (latin(b) && !other(b) && other(a) && !latin(a))
    }

    private fun editDistance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) {
                next[j] = min(min(next[j - 1], row[j]) + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            row = next
        }
        return row[b.length]
    }

    private const val SURE_SEC = 3.0
    private const val TITLE_FLOOR = 0.7
    private const val SAME_TITLE = 0.95
    private const val OTHER_SCRIPT = 0.95
    private const val UNKNOWN_LENGTH = 0.4
    private const val SPELLING_FLOOR = 0.84

    private val ACCENTS = '\u0300'..'\u036F'
    private const val APOSTROPHES = "'’‘`´ʼ"
    private val SPACES = Regex("""\s+""")
    private val BRACKETS = Regex("""[(\[（【][^)\]）】]*[)\]）】]""")
    private val ARTISTS = Regex(
        """\s*(?:,|;|/|、|·|•|&|\+|\s+and\s+|\s+x\s+|\s+with\s+|\s+feat\.?\s+|\s+ft\.?\s+|\s+featuring\s+)\s*""",
        RegexOption.IGNORE_CASE,
    )

    private val ANYWHERE = mapOf(
        "remix" to Regex("""\bremix(ed)?\b"""),
        "sped" to Regex("""\b(sped up|speed up|nightcore)\b"""),
        "slowed" to Regex("""\bslowed\b"""),
        "lofi" to Regex("""\b(lofi|lo fi)\b"""),
        "instrumental" to Regex("""\b(instrumental|karaoke)\b"""),
        "unplugged" to Regex("""\bunplugged\b"""),
        "mashup" to Regex("""\b(mashup|medley)\b"""),
    )
    private val IN_EXTRAS = mapOf(
        "live" to Regex("""\b(live|concert|session|sessions)\b"""),
        "acoustic" to Regex("""\bacoustic\b"""),
        "acapella" to Regex("""\b(acapella|a cappella|cappella)\b"""),
        "cover" to Regex("""\bcover\b"""),
        "demo" to Regex("""\bdemo\b"""),
        "reprise" to Regex("""\breprise\b"""),
        "remix" to Regex("""\b(flip|bootleg|vip mix|club mix|dance mix)\b"""),
    )
    private val LANGUAGE = Regex(
        """\b(hindi|tamil|telugu|kannada|malayalam|punjabi|bengali|bangla|marathi|gujarati|bhojpuri|urdu|english|spanish|french|german|italian|portuguese|korean|japanese|chinese|arabic|turkish)\b""",
    )
    private val LABEL = Regex(
        """\b(records|music company|music india|music south|t series|zee music|sony music|tips official|saregama|yrf|speed records|white hill|times music|universal music|warner music|eros now|aditya music|think music|lahari|official channel)\b""",
    )
}
