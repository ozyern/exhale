/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.lyricsflow

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min

/**
 * Where a line too long for its row stands, in pixels scrolled from its first letter. Worked out
 * from the song's time alone, so pausing holds it and playing on carries it from the same place.
 */
internal object LyricPan {
    /** The first words are held still this long, to be read. */
    fun readInMs(spanMs: Long): Long =
        (spanMs * READ_IN).toLong().coerceIn(READ_IN_MIN_MS, READ_IN_MAX_MS).coerceAtMost(spanMs / 3)

    /**
     * With the words timed: the word being sung is kept a little left of the middle. The whole way
     * across is worked out once, as one curve. A singer's words start and stop, and following them as
     * they come made the line speed up and slow down with each one. [head] gives the sung edge's
     * distance from the line's start at a time.
     */
    class Path(
        private val startMs: Long,
        spanMs: Long,
        private val viewport: Float,
        private val max: Float,
        private val head: (Long) -> Float,
    ) {
        private val offsets: FloatArray

        init {
            // Quicker lines have less time to settle in, so they are smoothed over less of it.
            val window = (spanMs * WINDOW_SHARE).toLong().coerceIn(WINDOW_MIN_MS, WINDOW_MAX_MS)
            val taps = (window / STEP_MS).toInt()
            val behind = (taps * BEHIND_SHARE).toInt()
            val ahead = taps - behind
            val leaveAt = startMs + readInMs(spanMs) + ahead * STEP_MS
            val count = (spanMs / STEP_MS).toInt() + behind + 2
            val wanted = FloatArray(count + taps + 1) {
                val at = startMs + (it - behind) * STEP_MS
                if (max <= 0f || at <= leaveAt) 0f else (head(at) - viewport * READING_PLACE).coerceIn(0f, max)
            }
            val weights = FloatArray(taps + 1) { 1f - cos(2f * PI.toFloat() * (it + 0.5f) / (taps + 1)) }
            val total = weights.sum()
            offsets = FloatArray(count) { at ->
                var sum = 0f
                for (tap in weights.indices) sum += wanted[at + tap] * weights[tap]
                (sum / total).coerceIn(0f, max.coerceAtLeast(0f))
            }
        }

        fun offsetAt(positionMs: Long): Float {
            if (max <= 0f) return 0f
            val at = ((positionMs - startMs).toFloat() / STEP_MS).coerceIn(0f, (offsets.size - 1).toFloat())
            val from = at.toInt()
            val to = min(from + 1, offsets.size - 1)
            return inView(offsets[from] + (offsets[to] - offsets[from]) * (at - from), head(positionMs), viewport, max)
        }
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
    /** Only a word far quicker than the rest gets this near the edge. */
    private const val FURTHEST = 0.95f
    private const val GLIDE_FROM = 0.20f
    private const val GLIDE_TO = 0.82f
    private const val STEP_MS = 20L
    private const val WINDOW_SHARE = 0.26f
    private const val WINDOW_MIN_MS = 300L
    private const val WINDOW_MAX_MS = 1_300L
    /** Looks further ahead than back, so the line has arrived before its last word ends. */
    private const val BEHIND_SHARE = 0.3f
}

/** How long [line] is on: up to the next one, but not through a long break after it. */
internal fun panSpanMs(line: LyricLine, nextMs: Long?): Long {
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
 *
 * [content] is given the callback its text layout goes to.
 */
@Composable
internal fun PannedLyric(
    line: LyricLine?,
    nextMs: Long?,
    clock: LongState,
    rtl: Boolean,
    alpha: Float,
    /** Room above and below for light that spreads past the letters. */
    room: Dp,
    modifier: Modifier = Modifier,
    content: @Composable (onLayout: (TextLayoutResult) -> Unit) -> Unit,
) {
    val pan = remember(line) { PanState(line, nextMs, rtl) }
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
                this.alpha = alpha
                compositingStrategy = if (pan.max > 0) CompositingStrategy.Offscreen else CompositingStrategy.ModulateAlpha
                clip = pan.max > 0
            }
            .drawWithContent {
                drawContent()
                val max = pan.max.toFloat()
                if (max <= 0f) return@drawWithContent
                val offset = pan.offset(clock.longValue)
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
                        val offset = pan.offset(clock.longValue)
                        translationX = if (rtl) offset else -offset
                    }
                }
            }
            .padding(vertical = room),
    ) { content { pan.text = it } }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.fadeEdge(width: Float, strength: Float, left: Boolean) {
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

private class PanState(private val line: LyricLine?, nextMs: Long?, private val rtl: Boolean) {
    var text by mutableStateOf<TextLayoutResult?>(null)
    var max by mutableIntStateOf(0)
        private set
    private var viewport by mutableIntStateOf(0)
    private val span = line?.let { panSpanMs(it, nextMs) } ?: 1L

    /** Each letter's distance from the line's start, measured once for a layout. */
    private var edges = FloatArray(0)
    private var edgesOf: TextLayoutResult? = null
    private var path: LyricPan.Path? = null
    private var pathFor = 0 to 0

    fun measured(content: Int, row: Int) {
        max = (content - row).coerceAtLeast(0)
        viewport = row
    }

    fun offset(positionMs: Long): Float {
        val line = line ?: return 0f
        val end = max.toFloat()
        if (end <= 0f) return 0f
        text?.takeIf { it !== edgesOf }?.let { layout ->
            edges = FloatArray(layout.layoutInput.text.length + 1) {
                val x = layout.getHorizontalPosition(it, usePrimaryDirection = true)
                if (rtl) layout.size.width - x else x
            }
            edgesOf = layout
            path = null
        }
        val wordByWord = line.isWordSynced && !line.wordsEstimated
        if (wordByWord) {
            val size = max to viewport
            val way = path?.takeIf { pathFor == size }
                ?: LyricPan.Path(line.timeMs, span, viewport.toFloat(), end, ::head).also { path = it; pathFor = size }
            return way.offsetAt(positionMs)
        }
        return LyricPan.gliding(positionMs, line.timeMs, span, viewport.toFloat(), end, if (line.isWordSynced) ::head else NoHead)
    }

    private fun head(positionMs: Long): Float {
        val line = line ?: return 0f
        if (edges.isEmpty() || positionMs <= line.timeMs) return 0f
        val chars = line.revealedChars(positionMs).coerceIn(0f, (edges.size - 1).toFloat())
        val at = chars.toInt()
        val next = min(at + 1, edges.size - 1)
        return edges[at] + (edges[next] - edges[at]) * (chars - at)
    }
}

private val NoHead: (Long) -> Float = { 0f }
private val START_FADE = 22.dp
private val END_FADE = 28.dp
