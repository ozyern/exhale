/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.util.lerp

/**
 * How the Now Playing page change maps its one progress value (0 the player, 1 lyrics or the
 * queue) onto each moving part. Everything here is a pure function of that value, so a reversed
 * or interrupted change retraces exactly the frames it came through.
 */
internal object PageMorph {
    /** Lands in about 420 ms without passing its mark, and keeps its speed when a tap turns it round. */
    private const val STIFFNESS = 260f

    /** The change's spring, slowed by the debug factor (Settings > Debug > Slow animations). */
    fun <T> motion(): androidx.compose.animation.core.SpringSpec<T> =
        androidx.compose.animation.core.spring(1f, STIFFNESS / (MotionDebug.slowFactor * MotionDebug.slowFactor))

    /** By here the hero's dissolving foot has gone and the artwork is a clean card. */
    const val MASK_END = 0.4f

    /** By here the title has left its resting place and sits clear under the moving artwork. */
    const val TITLE_CLEAR_END = 0.25f

    /** From here the title slides out under the artwork towards its right edge... */
    const val TITLE_SLIDE_START = 0.15f

    /** ...and from here rises beside it, riding that right edge into the header. */
    const val TITLE_RISE_START = 0.6f

    /** The lyrics come in over the second half of an opening... */
    const val LYRICS_IN_START = 0.45f

    /** ...and leave over the first part of a closing (1 down to here) while the art grows back. */
    const val LYRICS_OUT_END = 0.55f

    /** Each visible lyric line starts this much later than the one above it (about 30 ms). */
    const val LINE_STAGGER = 0.045f

    /** Lines past this many share the last line's start, so long pages are not left waiting. */
    const val STAGGERED_LINES = 6

    /** The scrim over the background, fully open: enough for the lyrics, not a grey wash. */
    const val SCRIM_MAX = 0.24f

    /** Title size in the header over its size on the player (17 / 20 sp). */
    const val HEADER_TITLE_SCALE = 17f / 20f

    /**
     * Artwork travel. The progress value is already sprung, so
     * the artwork follows it as is: it travels for the whole change. Easing it a second time and
     * landing it early (it used to land at p = 0.8 on a further ease-out) packed nearly all of
     * the shrink into the first ~200 ms.
     */
    fun art(p: Float): Float = p.coerceIn(0f, 1f)

    /** How far a back swipe brings the page towards the player before it is let go. */
    const val BACK_PREVIEW = 0.78f

    fun backPreview(from: Float, swipe: Float): Float {
        val left = 1f - swipe.coerceIn(0f, 1f)
        return lerp(from, minOf(from, BACK_PREVIEW), 1f - left * left)
    }

    /** How much of the hero's dissolving foot is left: all of it at rest, none past [MASK_END]. */
    fun mask(p: Float): Float = 1f - (p / MASK_END).coerceIn(0f, 1f)

    /** The title's rise into the header, beside the artwork. */
    fun titleRise(p: Float): Float = smoothstep((p - TITLE_RISE_START) / (1f - TITLE_RISE_START))

    /** Chrome that belongs to the player page (its buttons, the Best Part pill): gone by [MASK_END]. */
    fun playerChrome(p: Float): Float = 1f - smoothstep(p / MASK_END)

    /** The turntable's own page change: it steps back in place to this size, and forward out of it. */
    const val STAGE_SCALE = 0.94f

    /** The record and its ground on the turntable: gone before anything shows in the header. */
    fun stageShown(p: Float): Float = 1f - smoothstep(p / 0.45f)

    /** The arm waits for the record to be nearly home. */
    fun armShown(p: Float): Float = 1f - smoothstep(p / 0.16f)

    /** The small record in the page header. */
    fun headerRecordShown(p: Float): Float = smoothstep((p - 0.55f) / 0.45f)

    /** Chrome that belongs to the page header (its menu button): in once the art has nearly landed. */
    fun pageChrome(p: Float): Float = smoothstep((p - 0.6f) / 0.4f)

    /**
     * A lyric line's reveal, 0 hidden to 1 shown. [slot] is its place among the visible lines
     * from the top. Opening, lines come in from [LYRICS_IN_START], lower lines a little later.
     * Closing is the opening run back: every line leaves together over 1 down to
     * [LYRICS_OUT_END], while the artwork is already growing back. (Staggered on the way out,
     * the lower lines were gone within the first few frames of a close.)
     */
    fun lyricLine(p: Float, opening: Boolean, slot: Int): Float {
        if (!opening) return smoothstep((p - LYRICS_OUT_END) / (1f - LYRICS_OUT_END))
        val start = LYRICS_IN_START + LINE_STAGGER * slot.coerceIn(0, STAGGERED_LINES)
        return smoothstep((p - start) / (1f - start))
    }

    /** The lyrics or queue panel as a whole: what shows when there are no lines to stagger. */
    fun panel(p: Float, opening: Boolean): Float = lyricLine(p, opening, 0)

    /** The artwork's rect: [from] (the player's cover) into [to] (the header thumbnail). */
    fun artRect(p: Float, from: Rect, to: Rect): Rect {
        val t = art(p)
        return Rect(
            lerp(from.left, to.left, t),
            lerp(from.top, to.top, t),
            lerp(from.right, to.right, t),
            lerp(from.bottom, to.bottom, t),
        )
    }

    /**
     * The title block's top-left at [p], for the one title that travels (there is no second copy
     * in the header). It never crosses the moving artwork [art]:
     *  - by [TITLE_CLEAR_END] it has left its resting place for [gap] under the artwork's foot;
     *  - from [TITLE_SLIDE_START] to [TITLE_RISE_START] it slides, still under the art, out to
     *    [sideGap] past the art's right edge;
     *  - from [TITLE_RISE_START] it rises to [headerTop] riding that right edge, so it is always
     *    beside the art, and lands at the art's right + [sideGap]: [headerLeft] when the art is
     *    the thumbnail.
     */
    fun titleTopLeft(
        p: Float,
        restLeft: Float,
        restTop: Float,
        art: Rect,
        headerTop: Float,
        gap: Float,
        sideGap: Float,
    ): Pair<Float, Float> {
        val below = lerp(restTop, art.bottom + gap, smoothstep(p / TITLE_CLEAR_END))
        val slide = smoothstep((p - TITLE_SLIDE_START) / (TITLE_RISE_START - TITLE_SLIDE_START))
        val x = lerp(restLeft, art.right + sideGap, slide)
        val y = lerp(below, headerTop, titleRise(p))
        return x to y
    }

    private fun smoothstep(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/**
 * Debug-only slow motion for checking transitions frame by frame without a screen recorder:
 * the page change and the dock lens run [slowFactor] times slower. Set from Settings > Debug.
 */
internal object MotionDebug {
    @Volatile
    var slowFactor: Float = 1f
}

/**
 * Where the page change's two ends are laid out, in the pane's pixels: the player's cover, the
 * header thumbnail, the title block at rest and the header's free width. Written as layout
 * settles and read only while drawing, so the change itself never relayouts or recomposes.
 */
internal class PageMorphAnchors {
    /** The pane itself; positions are measured against it, not the screen, so a sheet drag moves nothing. */
    var pane: androidx.compose.ui.layout.LayoutCoordinates? = null
    var cover by androidx.compose.runtime.mutableStateOf(Rect.Zero)
    var thumb by androidx.compose.runtime.mutableStateOf(Rect.Zero)
    var creditsLeft by androidx.compose.runtime.mutableFloatStateOf(0f)
    var creditsTop by androidx.compose.runtime.mutableFloatStateOf(0f)
    /** Where the header's menu button starts: the title stops short of it. */
    var headerEnd by androidx.compose.runtime.mutableFloatStateOf(Float.NaN)
    var slotTop by androidx.compose.runtime.mutableFloatStateOf(-1f)

    /** [coordinates]' bounds in the pane, or null before the pane has been placed. */
    fun boundsOf(coordinates: androidx.compose.ui.layout.LayoutCoordinates): Rect? {
        val pane = pane?.takeIf { it.isAttached } ?: return null
        if (!coordinates.isAttached) return null
        val topLeft = pane.localPositionOf(coordinates, androidx.compose.ui.geometry.Offset.Zero)
        return Rect(topLeft, androidx.compose.ui.geometry.Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))
    }
}

/** [this] scaled by [scale] about its own centre. */
internal fun Rect.scaledAbout(scale: Float): Rect {
    if (scale == 1f) return this
    val halfW = width * scale / 2f
    val halfH = height * scale / 2f
    return Rect(center.x - halfW, center.y - halfH, center.x + halfW, center.y + halfH)
}

/** A clip of exactly [rect] with [radius] corners, wherever the layer's own bounds are. */
internal class WindowShape(private val rect: Rect, private val radius: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline = androidx.compose.ui.graphics.Outline.Rounded(
        androidx.compose.ui.geometry.RoundRect(rect, androidx.compose.ui.geometry.CornerRadius(radius.coerceAtLeast(0f))),
    )
}
