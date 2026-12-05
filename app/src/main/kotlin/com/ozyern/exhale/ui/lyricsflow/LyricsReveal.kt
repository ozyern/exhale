/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.lyricsflow

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * The Now Playing page change, as the lyrics list sees it: each visible line's reveal (0 hidden,
 * 1 shown) for its place from the top of the list. Read only while drawing, so a page change
 * moves the lines without recomposing the list.
 */
class LyricsReveal(val line: (slot: Int) -> Float)

/** Provided by the Now Playing screen around its lyrics; null everywhere else. */
val LocalLyricsReveal = staticCompositionLocalOf<LyricsReveal?> { null }

/** A lyric row's part of the reveal: faded and lowered by up to [LINE_REVEAL_RISE] while it comes in. */
fun Modifier.lyricsLineReveal(reveal: LyricsReveal?, slot: () -> Int): Modifier =
    if (reveal == null) this else graphicsLayer {
        val shown = reveal.line(slot())
        alpha = shown
        translationY = (1f - shown) * LINE_REVEAL_RISE.toPx()
    }

private val LINE_REVEAL_RISE = 24.dp
