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
    /** Duration of the whole change, on FastOutSlowIn. */
    const val DURATION_MS = 420

    /** Where the artwork lands in the header; the title then rises beside it. */
    const val ART_END = 0.8f

    /** By here the hero's dissolving foot has gone and the artwork is a clean card. */
    const val MASK_END = 0.4f

    /** The lyrics come in over the second half of an opening... */
    const val LYRICS_IN_START = 0.45f

    /** ...and leave over the first part of a closing, gone before the art is halfway back. */
    const val LYRICS_OUT_END = 0.55f

    /** Each visible lyric line starts this much later than the one above it (about 30 ms). */
    const val LINE_STAGGER = 0.045f

    /** Lines past this many share the last line's start, so long pages are not left waiting. */
    const val STAGGERED_LINES = 6

    /** The scrim over the background, fully open: enough for the lyrics, not a grey wash. */
    const val SCRIM_MAX = 0.24f

    /** Title size in the header over its size on the player (17 / 20 sp). */
    const val HEADER_TITLE_SCALE = 17f / 20f

    /** Artwork travel, landing at [ART_END] with no speed left so it settles rather than stops. */
    fun art(p: Float): Float {
        val t = (p / ART_END).coerceIn(0f, 1f)
        return 1f - (1f - t) * (1f - t)
    }

    /** How much of the hero's dissolving foot is left: all of it at rest, none past [MASK_END]. */
    fun mask(p: Float): Float = 1f - (p / MASK_END).coerceIn(0f, 1f)

    /** The title's rise from under the landed artwork to beside it. */
    fun titleRise(p: Float): Float = smoothstep((p - ART_END) / (1f - ART_END))

    /** Chrome that belongs to the player page (its buttons, the Best Part pill): gone by [MASK_END]. */
    fun playerChrome(p: Float): Float = 1f - smoothstep(p / MASK_END)

    /** Chrome that belongs to the page header (its menu button): in once the art has nearly landed. */
    fun pageChrome(p: Float): Float = smoothstep((p - 0.6f) / 0.4f)

    /**
     * A lyric line's reveal, 0 hidden to 1 shown. [slot] is its place among the visible lines
     * from the top. Opening runs from [LYRICS_IN_START], closing is gone by [LYRICS_OUT_END];
     * lower lines start later and so leave first.
     */
    fun lyricLine(p: Float, opening: Boolean, slot: Int): Float {
        val start = (if (opening) LYRICS_IN_START else LYRICS_OUT_END) +
            LINE_STAGGER * slot.coerceIn(0, STAGGERED_LINES)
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
     * The title block's top-left at [p]. It rides under the moving artwork ([belowStart] under
     * its foot at rest, easing to [gap] clear of it as the foot fades) while the artwork travels,
     * and rises beside the thumbnail only once that has landed, so the two never cross.
     */
    fun titleTopLeft(
        p: Float,
        restLeft: Float,
        restTop: Float,
        art: Rect,
        restArtBottom: Float,
        headerLeft: Float,
        headerTop: Float,
        gap: Float,
    ): Pair<Float, Float> {
        val belowStart = restTop - restArtBottom
        val below = art.bottom + lerp(belowStart, gap, 1f - mask(p))
        val x = lerp(restLeft, headerLeft, art(p))
        val y = lerp(below, headerTop, titleRise(p))
        return x to y
    }

    private fun smoothstep(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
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
