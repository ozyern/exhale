/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history and NOTICE for contributors
 */

package com.ozyern.exhale.ui.lyricsflow


/** Keep every unfinished vocal visible, including overlaps spanning more than two rows. */
internal fun activeLyricRows(lines: List<LyricLine>, positionMs: Long): List<Int> {
    val latest = lines.indexOfLast { it.timeMs <= positionMs }
    if (latest < 0) return emptyList()
    return (0..latest).filter { index ->
        val line = lines[index]
        index == latest || (!line.isGap &&
            (line.hasKnownEnd || line.background?.hasKnownEnd == true) &&
            line.timeMs <= positionMs && positionMs < line.endMs)
    }
}

/** The last line whose stamp has passed at [positionMs], or -1 before the first. Allocates nothing. */
internal fun latestLyricRow(lines: List<LyricLine>, positionMs: Long): Int {
    var index = lines.size - 1
    while (index >= 0) {
        if (lines[index].timeMs <= positionMs) return index
        index--
    }
    return -1
}

/**
 * Whether [positionMs] sits in a stretch nobody sings after line [index]: a solo, a long
 * bridge, or the outro after the last line, where the file has no blank line of its own to
 * say so.
 *
 * A provider's word timings say exactly where the singing stops. A line that only has a start
 * time carries an estimated end, which a slow line can outlast by seconds, so there only a
 * slot far longer than any one sung line counts, and the strip waits well past the estimate.
 */
internal fun inLyricBreak(lines: List<LyricLine>, index: Int, positionMs: Long): Boolean {
    val line = lines.getOrNull(index) ?: return false
    if (line.isGap || !line.hasKnownEnd) return false
    val nextStart = lines.getOrNull(index + 1)?.timeMs ?: Long.MAX_VALUE
    return if (line.wordsEstimated && line.sungUntilMs == null) {
        nextStart - line.timeMs >= ESTIMATED_BREAK_SLOT_MS &&
            positionMs >= line.endMs + ESTIMATED_BREAK_HOLD_MS
    } else {
        nextStart - line.endMs >= TIMED_BREAK_MIN_MS &&
            positionMs >= line.endMs + TIMED_BREAK_HOLD_MS
    }
}

/** Silence after a word-timed line long enough to be called a break, and the beat waited first. */
private const val TIMED_BREAK_MIN_MS = 5_000L
private const val TIMED_BREAK_HOLD_MS = 1_500L

/** The same for a line timed only by its start, where the end is a guess. */
private const val ESTIMATED_BREAK_SLOT_MS = 16_000L
private const val ESTIMATED_BREAK_HOLD_MS = 4_000L
