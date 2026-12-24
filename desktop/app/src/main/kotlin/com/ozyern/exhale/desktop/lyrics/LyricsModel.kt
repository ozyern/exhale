/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.lyrics

import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.lyrics.LyricsSearch
import com.ozyern.exhale.lyrics.LyricsSyncLevel
import com.ozyern.exhale.lyrics.TimedLyricsParser

data class LyricWord(val text: String, val startMs: Long, val endMs: Long, val isBackground: Boolean = false)

/**
 * One line as the Windows lyrics view draws it. [words] is always filled for synced lyrics: real
 * per-word timings when the source has them ([wordSynced]), otherwise spread across the line by
 * syllables, so every synced song animates word by word.
 */
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val wordSynced: Boolean = false,
)

/** What the lyrics view shows. The lookup itself is the shared engine's ([LyricsRepository]). */
sealed interface Lyrics {
    data class Synced(val lines: List<LyricLine>, val source: String, val wordLevel: Boolean) : Lyrics
    data class Plain(val lines: List<String>, val source: String) : Lyrics
    data object NotFound : Lyrics
}

/** What to search for: the shared engine's own cleaning, for the other lookups that need it (motion covers). */
internal object SongQuery {
    fun cleanTitle(title: String): String = LyricsSearch.cleanTitle(title)

    fun creditedArtist(title: String, artists: List<String>): String? = LyricsSearch.creditedArtist(title, artists)
}

/** Turns the engine's stored lyrics into the view's lines, and finds the line being sung. */
object LyricsParser {
    /** [lyrics] in Exhale's stored format (LRC rows, `<start|end>` word stamps, `{bg}` rows), from [source]. */
    fun toLyrics(lyrics: String, source: String): Lyrics {
        if (LyricsSyncLevel.detect(lyrics) == LyricsSyncLevel.PLAIN) {
            val text = lyrics.lines().map { it.trim() }.filter { it.isNotEmpty() }
            return if (text.isEmpty()) Lyrics.NotFound else Lyrics.Plain(text, source)
        }
        val lines = ArrayList<LyricLine>()
        for (entry in TimedLyricsParser.parse(lyrics)) {
            val words = spaced(entry.words.orEmpty().filter { it.text.isNotBlank() }.map {
                LyricWord(it.text.trim(), (it.startTime * 1000).toLong(), (it.endTime * 1000).toLong(), entry.isBackground)
            }, entry.text)
            // A background row (the echo under the lead) rides with the line before it, as TTML had it.
            if (entry.isBackground && lines.isNotEmpty() && words.isNotEmpty()) {
                val lead = lines.removeAt(lines.lastIndex)
                lines += lead.copy(words = lead.words + words)
                continue
            }
            lines += LyricLine(entry.time, entry.text, words, wordSynced = words.isNotEmpty())
        }
        if (lines.none { it.text.isNotBlank() }) return Lyrics.NotFound
        val timed = withWordTimings(lines.sortedBy { it.timeMs })
        return Lyrics.Synced(timed, source, wordLevel = timed.any { it.wordSynced })
    }

    /** Index of the line being sung at [positionMs], or -1 before the first line. */
    fun currentIndex(lines: List<LyricLine>, positionMs: Long, leadMs: Long = 250): Int {
        val target = positionMs + leadMs
        var low = 0
        var high = lines.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= target) low = mid + 1 else high = mid - 1
        }
        return high
    }

    /**
     * The shared parser trims every timed word, so drawn one after another they ran together
     * ("allthewords"). Gives each word back the space that follows it in the line's own [text]; a
     * syllable split mid-word ("beau|ti|ful") has none there and stays joined.
     */
    private fun spaced(words: List<LyricWord>, text: String): List<LyricWord> {
        if (words.size < 2) return words
        var cursor = 0
        return words.mapIndexed { i, word ->
            if (i == words.lastIndex) return@mapIndexed word
            val found = text.indexOf(word.text, cursor)
            val after = if (found >= 0) found + word.text.length else -1
            val spaceAfter = when {
                found >= 0 -> {
                    cursor = after
                    after < text.length && text[after].isWhitespace()
                }
                // Not in the text as given: space it unless both sides are CJK, which never are.
                else -> !(word.text.last().let(::isCjk) && words[i + 1].text.first().let(::isCjk))
            }
            if (spaceAfter) word.copy(text = word.text + " ") else word
        }
    }

    private fun isCjk(c: Char): Boolean =
        c.code in 0x3040..0x30FF || c.code in 0x4E00..0x9FFF || c.code in 0x3400..0x4DBF || c.code in 0xAC00..0xD7AF

    /** Closes open-ended word timings, and spreads line-only lyrics across their words by length. */
    private fun withWordTimings(lines: List<LyricLine>): List<LyricLine> = lines.mapIndexed { index, line ->
        val nextTime = lines.getOrNull(index + 1)?.timeMs ?: (line.timeMs + 5_000)
        if (line.words.isNotEmpty()) {
            val fixed = line.words.mapIndexed { i, word ->
                if (word.endMs > word.startMs) word
                else word.copy(endMs = line.words.getOrNull(i + 1)?.startMs?.takeIf { it > word.startMs } ?: minOf(nextTime, word.startMs + 1_200))
            }
            return@mapIndexed line.copy(words = fixed)
        }
        if (line.text.isBlank()) return@mapIndexed line

        val cjk = line.text.any(::isCjk)
        val tokens: List<String> = if (cjk) {
            buildList {
                val latin = StringBuilder()
                line.text.forEach { c ->
                    when {
                        isCjk(c) -> {
                            if (latin.isNotEmpty()) add(latin.toString()).also { latin.clear() }
                            add(c.toString())
                        }
                        c.isWhitespace() -> {
                            if (latin.isNotEmpty()) add(latin.toString()).also { latin.clear() }
                            if (isNotEmpty()) this[lastIndex] = last() + c
                        }
                        else -> latin.append(c)
                    }
                }
                if (latin.isNotEmpty()) add(latin.toString())
            }
        } else {
            line.text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        }
        if (tokens.isEmpty()) return@mapIndexed line

        // Weighted by syllables first and length second: "through" and "a" aren't sung 7:1, nor 1:1.
        val weights = tokens.map { token ->
            val trimmed = token.trim()
            if (trimmed.length == 1 && isCjk(trimmed[0])) 1.0
            else 0.75 * syllables(trimmed) + 0.25 * trimmed.count { it.isLetterOrDigit() } / 3.0
        }
        // A breath where the line is punctuated, measured in syllables like the words are.
        val breaths = tokens.mapIndexed { i, token ->
            if (i == tokens.lastIndex) 0.0
            else when (token.trim().trimEnd('"', '\'', '”', '’', ')').lastOrNull()) {
                ',', ';', ':', '、', '，' -> 0.5
                '.', '!', '?', '…', '—', '。', '！', '？' -> 0.9
                else -> 0.0
            }
        }
        val totalWeight = (weights.sum() + breaths.sum()).coerceAtLeast(1.0)
        // How long the line is actually sung: about 280 ms a syllable, never into the next line. The
        // old spread filled the whole gap, so before an instrumental break the last word crawled for
        // seconds and every word ran late.
        val sung = (totalWeight * 280 + 200).toLong().coerceIn(600, 7_000)
        val lineDuration = minOf(sung, (nextTime - line.timeMs - 150).coerceAtLeast(400)).coerceIn(400, 10_000)

        var offset = 0.0
        val words = tokens.mapIndexed { i, token ->
            val duration = lineDuration * weights[i] / totalWeight
            val start = line.timeMs + offset.toLong()
            offset += duration
            val text = if (!cjk && i < tokens.lastIndex) "$token " else token
            LyricWord(text, start, line.timeMs + offset.toLong()).also { offset += lineDuration * breaths[i] / totalWeight }
        }
        line.copy(words = words)
    }

    private const val Vowels = "aeiouyàáâãäåæèéêëìíîïòóôõöøùúûüýÿœ"

    /** Vowel groups in a word, less a silent final e — a close-enough syllable count for timing. */
    private fun syllables(word: String): Int {
        val letters = word.lowercase().filter { it.isLetter() }
        if (letters.isEmpty()) return 1
        var groups = 0
        var inVowel = false
        letters.forEach { c ->
            val vowel = c in Vowels
            if (vowel && !inVowel) groups++
            inVowel = vowel
        }
        if (groups > 1 && letters.endsWith("e") && !letters.endsWith("le")) groups--
        // Scripts without Latin vowels (Devanagari, Cyrillic…): roughly a syllable per three letters.
        if (groups == 0) groups = (letters.length + 2) / 3
        return groups.coerceIn(1, 8)
    }
}

/**
 * Per-song lyric timing nudges from the player ([ and ] keys, or the Sync chip), added on top of
 * Settings → Lyrics → Sync offset and kept for the next time the song plays.
 */
object LyricsSync {
    private const val Key = "lyric_offsets"
    private const val Kept = 500

    private val offsets = androidx.compose.runtime.mutableStateMapOf<String, Long>().apply {
        DesktopPrefs.raw(Key).orEmpty().split('\n').forEach { row ->
            row.substringAfterLast('=', "").toLongOrNull()?.let { put(row.substringBeforeLast('='), it) }
        }
    }

    fun offsetFor(songId: String): Long = offsets[songId] ?: 0L

    fun nudge(songId: String, deltaMs: Long) {
        val next = (offsetFor(songId) + deltaMs).coerceIn(-5_000, 5_000)
        if (next == 0L) offsets.remove(songId) else offsets[songId] = next
        save()
    }

    fun reset(songId: String) {
        offsets.remove(songId)
        save()
    }

    private fun save() = DesktopPrefs.putAll(mapOf(Key to offsets.entries.toList().takeLast(Kept).joinToString("\n") { "${it.key}=${it.value}" }))
}
