/*
 * Adapted from BitChord (https://github.com/kushagrasinghx/BitChord), Copyright (c) kushagrasinghx, GPLv3
 *
 * Changes for Exhale (2026, ozyern, GPL-3.0): the request carries the song as Exhale knows it and
 * the drawable of the app icon in use, which the card draws as its mark.
 */

package com.ozyern.exhale.ui.component.share

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.ozyern.exhale.ui.lyricsflow.LyricLine

/** The song a share is of. [id] is its YouTube video id, or a content:// uri for a file on the device. */
@Immutable
data class LyricsShareSong(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
)

/**
 * One row of the passage: a picked line, or [isGap] for the lines skipped between two picked
 * stretches (drawn "(...)"). [startMs] and [endMs] are where it is sung, null when unsynced;
 * [timing] is the line as the lyrics panel draws it, which carries the word timings the card
 * sweeps by, and is null when the lines came from a style without them.
 */
@Immutable
class LyricsShareLine(
    val text: String,
    val subText: String? = null,
    val startMs: Long? = null,
    val endMs: Long? = null,
    val timing: LyricLine? = null,
    val isGap: Boolean = false,
) {
    companion object {
        val Gap = LyricsShareLine(text = "", isGap = true)
    }
}

/** What a share is made of: the song, its cover, the passage and the mark to sign it with. */
@Immutable
data class LyricsShareRequest(
    val song: LyricsShareSong,
    val artworkUrl: String?,
    val lines: List<LyricsShareLine>,
    /** The app icon in use (its 108dp adaptive preview), drawn as the card's mark. */
    @param:DrawableRes val markRes: Int,
)

/**
 * The picked [indices] as rows, in song order, with a [LyricsShareLine.Gap] wherever the pick
 * skips lines: two choruses picked a verse apart read as two quotes, not as one run-on line.
 */
fun pickedShareLines(indices: Collection<Int>, line: (Int) -> LyricsShareLine?): List<LyricsShareLine> {
    val out = mutableListOf<LyricsShareLine>()
    var previous: Int? = null
    for (index in indices.sorted()) {
        val picked = line(index)?.takeIf { it.text.isNotBlank() } ?: continue
        if (previous != null && index > previous + 1) out += LyricsShareLine.Gap
        out += picked
        previous = index
    }
    return out
}
