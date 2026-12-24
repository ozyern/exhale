/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.desktop.lyrics.LyricLine
import com.ozyern.exhale.desktop.lyrics.LyricWord
import kotlin.math.min

/** What is sung in one voice of a line, and how many of its letters have been by any moment. */
internal class SungText(val text: String, private val starts: IntArray, private val ends: IntArray, private val from: LongArray, private val until: LongArray) {
    val startMs: Long get() = from.firstOrNull() ?: 0L
    val endMs: Long get() = until.lastOrNull() ?: 0L

    fun revealed(positionMs: Long): Float {
        var i = from.binarySearch(positionMs)
        if (i < 0) i = -i - 2
        if (i < 0) return 0f
        val sung = if (until[i] <= from[i]) 1f else ((positionMs - from[i]).toFloat() / (until[i] - from[i])).coerceIn(0f, 1f)
        return starts[i] + (ends[i] - starts[i]) * sung
    }

    companion object {
        /** The voice's words end to end, each letter of [LyricWord.text] in its place. */
        fun of(words: List<LyricWord>): SungText? {
            if (words.isEmpty()) return null
            val text = StringBuilder()
            val starts = IntArray(words.size)
            val ends = IntArray(words.size)
            words.forEachIndexed { i, word ->
                starts[i] = text.length
                ends[i] = text.length + word.text.trimEnd().length
                text.append(word.text)
            }
            return SungText(text.toString().trimEnd(), starts, ends, LongArray(words.size) { words[it].startMs }, LongArray(words.size) { words[it].endMs })
        }
    }
}

/** A line of lyrics as the sleeve notes set it: the lead, and whoever sings behind them. */
internal class NoteLine(val timeMs: Long, val lead: SungText, val echo: SungText?, val wordTimed: Boolean) {
    val endMs: Long get() = maxOf(lead.endMs, echo?.endMs ?: 0L)

    companion object {
        fun of(lines: List<LyricLine>): List<NoteLine> = lines.filter { it.text.isNotBlank() }.map { line ->
            val (behind, front) = line.words.partition { it.isBackground }
            val lead = SungText.of(front) ?: SungText.of(behind)
            NoteLine(
                line.timeMs,
                lead ?: SungText(line.text, intArrayOf(0), intArrayOf(line.text.length), longArrayOf(line.timeMs), longArrayOf(line.timeMs)),
                if (front.isEmpty()) null else SungText.of(behind),
                line.wordSynced && lead != null,
            )
        }

        fun plain(lines: List<String>): List<NoteLine> = lines.map { NoteLine(0L, SungText(it, IntArray(0), IntArray(0), LongArray(0), LongArray(0)), null, false) }

        /** The line being sung, or -1 before the first. */
        fun indexAt(lines: List<NoteLine>, positionMs: Long): Int {
            var low = 0
            var high = lines.lastIndex
            while (low <= high) {
                val mid = (low + high) ushr 1
                if (lines[mid].timeMs <= positionMs + LINE_LEAD_MS) low = mid + 1 else high = mid - 1
            }
            return high
        }

        private const val LINE_LEAD_MS = 250L
    }
}

/**
 * Where a line too long for its row stands, in pixels scrolled from its first letter. Worked out
 * from the song's time alone, so pausing holds it and playing on carries it from the same place.
 */
internal object LyricPan {
    /** The first words are held still this long, to be read. */
    fun readInMs(spanMs: Long): Long =
        (spanMs * READ_IN).toLong().coerceIn(READ_IN_MIN_MS, READ_IN_MAX_MS).coerceAtMost(spanMs / 3)

    /**
     * With the words timed: the word being sung is kept a little left of the middle. [head] gives
     * the sung edge's distance from the line's start at a time.
     */
    fun following(positionMs: Long, startMs: Long, spanMs: Long, viewport: Float, max: Float, head: (Long) -> Float): Float {
        if (max <= 0f) return 0f
        val elapsed = positionMs - startMs
        if (elapsed <= 0L) return 0f
        var sum = 0f
        for (i in 0 until SAMPLES) sum += head(positionMs - LOOK_BACK_MS + i * SAMPLE_MS)
        val follow = (sum / SAMPLES - viewport * READING_PLACE).coerceIn(0f, max)
        val arrive = ease((elapsed - readInMs(spanMs)).toFloat() / ARRIVE_MS)
        return inView(follow * arrive, head(positionMs), viewport, max)
    }

    /** With only the line timed: one slow glide across, at rest at both ends. */
    fun gliding(positionMs: Long, startMs: Long, spanMs: Long, viewport: Float, max: Float, head: (Long) -> Float): Float {
        if (max <= 0f || spanMs <= 0L) return 0f
        val elapsed = (positionMs - startMs).toFloat()
        val from = maxOf(spanMs * GLIDE_FROM, readInMs(spanMs).toFloat())
        val to = maxOf(spanMs * GLIDE_TO, from + 1f)
        return inView(max * ease((elapsed - from) / (to - from)), head(positionMs), viewport, max)
    }

    /** How strongly the first letters fade: not at all until the line has moved. */
    fun startFade(offset: Float, width: Float): Float = if (width <= 0f) 0f else (offset / width).coerceIn(0f, 1f)

    /** How strongly the last letters fade: gone once the end of the line is in view. */
    fun endFade(offset: Float, max: Float, width: Float): Float =
        if (width <= 0f) 0f else ((max - offset) / width).coerceIn(0f, 1f)

    private fun inView(offset: Float, head: Float, viewport: Float, max: Float) =
        maxOf(offset, head - viewport * FURTHEST).coerceIn(0f, max)

    private fun ease(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * it * (it * (it * 6f - 15f) + 10f) }

    private const val READ_IN = 0.18f
    private const val READ_IN_MIN_MS = 500L
    private const val READ_IN_MAX_MS = 1_200L
    private const val READING_PLACE = 0.40f
    private const val FURTHEST = 0.82f
    private const val ARRIVE_MS = 520f
    private const val GLIDE_FROM = 0.20f
    private const val GLIDE_TO = 0.82f
    private const val SAMPLES = 9
    private const val SAMPLE_MS = 90L
    private const val LOOK_BACK_MS = 270L
}

/** How long [line] is on: up to the next one, but not through a long break after it. */
internal fun panSpanMs(line: NoteLine, nextMs: Long?): Long {
    val sung = line.endMs - line.timeMs
    val slot = nextMs?.minus(line.timeMs)?.takeIf { it > 0L }
    return when {
        sung > 0L && slot != null -> minOf(slot, (sung / SUNG_SHARE).toLong())
        sung > 0L -> (sung / SUNG_SHARE).toLong()
        else -> slot ?: LONE_LINE_MS
    }.coerceAtLeast(1L)
}

private const val SUNG_SHARE = 0.9
private const val LONE_LINE_MS = 4_000L

/**
 * One row holding a line of any length. A line that fits stands still at the start; a longer one
 * moves under fading edges as it is sung. Only drawing changes from frame to frame.
 */
@Composable
internal fun PannedLyric(
    line: NoteLine,
    nextMs: Long?,
    now: () -> Long,
    rtl: Boolean,
    /** Room above and below for light that spreads past the letters. */
    room: Dp,
    modifier: Modifier = Modifier,
    content: @Composable (onLayout: (TextLayoutResult) -> Unit) -> Unit,
) {
    val pan = remember(line, nextMs, rtl) { PanState(line, nextMs, rtl) }
    Box(
        modifier
            .layout { measurable, constraints ->
                val spread = room.roundToPx()
                val row = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity))
                // Asked to fill its place, a short line still starts where lines start.
                val width = maxOf(row.width, constraints.minWidth)
                layout(width, (row.height - 2 * spread).coerceAtLeast(0)) { row.place(if (rtl) width - row.width else 0, -spread) }
            }
            .graphicsLayer {
                compositingStrategy = if (pan.max > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                clip = pan.max > 0
            }
            .drawWithContent {
                drawContent()
                val max = pan.max.toFloat()
                if (max <= 0f) return@drawWithContent
                val offset = pan.offset(now())
                val start = START_FADE.toPx()
                val end = END_FADE.toPx()
                fadeEdge(start, LyricPan.startFade(offset, start), left = !rtl)
                fadeEdge(end, LyricPan.endFade(offset, max, end), left = rtl)
            }
            .layout { measurable, constraints ->
                val text = measurable.measure(Constraints())
                val width = min(text.width, constraints.maxWidth)
                pan.measured(text.width, width)
                layout(width, text.height) {
                    text.placeWithLayer(if (rtl) width - text.width else 0, 0) {
                        val offset = pan.offset(now())
                        translationX = if (rtl) offset else -offset
                    }
                }
            }
            .padding(vertical = room),
    ) { content { pan.text = it } }
}

private fun DrawScope.fadeEdge(width: Float, strength: Float, left: Boolean) {
    if (strength <= 0f) return
    val edge = Color.Black.copy(alpha = 1f - strength)
    val from = if (left) 0f else size.width - width
    drawRect(
        Brush.horizontalGradient(
            listOf(if (left) edge else Color.Black, if (left) Color.Black else edge),
            startX = from,
            endX = from + width,
        ),
        topLeft = Offset(from, 0f),
        size = Size(width, size.height),
        blendMode = BlendMode.DstIn,
    )
}

private class PanState(private val line: NoteLine, nextMs: Long?, private val rtl: Boolean) {
    var text by mutableStateOf<TextLayoutResult?>(null)
    var max by mutableIntStateOf(0)
        private set
    private var viewport by mutableIntStateOf(0)
    private val span = panSpanMs(line, nextMs)

    /** Each letter's distance from the line's start, measured once for a layout. */
    private var edges = FloatArray(0)
    private var edgesOf: TextLayoutResult? = null

    fun measured(content: Int, row: Int) {
        max = (content - row).coerceAtLeast(0)
        viewport = row
    }

    fun offset(positionMs: Long): Float {
        val end = max.toFloat()
        if (end <= 0f) return 0f
        text?.takeIf { it !== edgesOf }?.let { layout ->
            edges = FloatArray(layout.layoutInput.text.length + 1) {
                val x = layout.getHorizontalPosition(it, usePrimaryDirection = true)
                if (rtl) layout.size.width - x else x
            }
            edgesOf = layout
        }
        return if (line.wordTimed) LyricPan.following(positionMs, line.timeMs, span, viewport.toFloat(), end, ::head)
        else LyricPan.gliding(positionMs, line.timeMs, span, viewport.toFloat(), end, ::head)
    }

    private fun head(positionMs: Long): Float {
        if (edges.isEmpty() || positionMs <= line.timeMs) return 0f
        val chars = line.lead.revealed(positionMs).coerceIn(0f, (edges.size - 1).toFloat())
        val at = chars.toInt()
        val next = min(at + 1, edges.size - 1)
        return edges[at] + (edges[next] - edges[at]) * (chars - at)
    }
}

private val START_FADE = 22.dp
private val END_FADE = 28.dp
