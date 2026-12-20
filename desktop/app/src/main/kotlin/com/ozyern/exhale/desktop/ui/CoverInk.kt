/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.ozyern.exhale.desktop.data.LocalSettings

/** The cover's colours as a progress line wears them. Read while drawing, so a change of song only redraws the line. */
class CoverInk internal constructor(private val stops: List<State<Color>>) {
    /** Laid over the whole [width] of the track, so the song uncovers the colours rather than stretching them. */
    fun brush(width: Float): Brush = Brush.horizontalGradient(stops.map { it.value }, startX = 0f, endX = width.coerceAtLeast(1f))
}

/**
 * The gradient for a song's progress line, or null where the setting is off. A cover without colours of its
 * own gives [plain], the line as it looks without one. [onDark] says what the line is drawn over.
 */
@Composable
fun rememberCoverInk(thumbnail: String?, plain: Color, onDark: Boolean = true): CoverInk? {
    if (!LocalSettings.current.gradientProgress) return null
    val colors by rememberArtworkColors(thumbnail?.resizedThumbnail(120))
    val wanted = remember(colors, plain, onDark) { lineColors(colors, onDark) ?: List(3) { plain } }
    val stops = wanted.map { animateColorAsState(it, tween(700), label = "cover_ink") }
    return remember { CoverInk(stops) }
}

/** Three stops from however many colours the cover had, each far enough from the ground to be seen. */
internal fun lineColors(cover: List<Color>, onDark: Boolean): List<Color>? {
    if (cover.isEmpty()) return null
    val edge = if (onDark) Color.White else Color.Black
    val stops = when (cover.size) {
        1 -> listOf(cover[0], lerp(cover[0], edge, 0.25f), lerp(cover[0], edge, 0.5f))
        2 -> listOf(cover[0], lerp(cover[0], cover[1], 0.5f), cover[1])
        else -> cover.take(3)
    }
    return stops.map { readable(it, onDark) }
}

/** Brightened by its own hue before any white is let in: mixing white into a dark cover's colours turned them grey. */
private fun readable(color: Color, onDark: Boolean): Color {
    val hsb = java.awt.Color.RGBtoHSB((color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt(), null)
    var saturation = hsb[1]
    var brightness = if (onDark) maxOf(hsb[2], 0.96f) else hsb[2]
    var out = Color(java.awt.Color.HSBtoRGB(hsb[0], saturation, brightness))
    repeat(40) {
        if (if (onDark) out.luminance() >= 0.27f else out.luminance() <= 0.26f) return out
        if (onDark) saturation *= 0.95f else brightness *= 0.95f
        out = Color(java.awt.Color.HSBtoRGB(hsb[0], saturation, brightness))
    }
    return out
}
