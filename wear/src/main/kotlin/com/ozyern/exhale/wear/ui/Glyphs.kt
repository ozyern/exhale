/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The glyphs the watch draws, as plain paths: filled and rounded like the phone's player icons. */
enum class Glyph { Play, Pause, Next, Previous, Close, Lyrics, Watch, Phone, Computer, Volume }

@Composable
fun GlyphIcon(glyph: Glyph, size: Dp, tint: Color = Color.White, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        when (glyph) {
            Glyph.Play -> drawPlay(tint)
            Glyph.Pause -> drawPause(tint)
            Glyph.Next -> drawSkip(tint, forward = true)
            Glyph.Previous -> drawSkip(tint, forward = false)
            Glyph.Close -> drawClose(tint)
            Glyph.Lyrics -> drawLyrics(tint)
            Glyph.Watch -> drawWatch(tint)
            Glyph.Phone -> drawPhone(tint)
            Glyph.Computer -> drawComputer(tint)
            Glyph.Volume -> drawVolume(tint)
        }
    }
}

private fun DrawScope.roundedTriangle(left: Float, top: Float, right: Float, bottom: Float, pointing: Float): Path {
    val midY = (top + bottom) / 2f
    return Path().apply {
        if (pointing > 0) {
            moveTo(left, top); lineTo(right, midY); lineTo(left, bottom)
        } else {
            moveTo(right, top); lineTo(left, midY); lineTo(right, bottom)
        }
        close()
    }
}

private fun DrawScope.fillRounded(path: Path, tint: Color) {
    val join = size.minDimension * 0.08f
    drawPath(path, tint)
    drawPath(path, tint, style = Stroke(width = join, join = StrokeJoin.Round))
}

private fun DrawScope.drawPlay(tint: Color) {
    val w = size.width
    val h = size.height
    fillRounded(roundedTriangle(w * 0.26f, h * 0.16f, w * 0.86f, h * 0.84f, pointing = 1f), tint)
}

private fun DrawScope.drawPause(tint: Color) {
    val w = size.width
    val h = size.height
    val bar = Size(w * 0.22f, h * 0.68f)
    val radius = CornerRadius(w * 0.05f)
    drawRoundRect(tint, topLeft = Offset(w * 0.2f, h * 0.16f), size = bar, cornerRadius = radius)
    drawRoundRect(tint, topLeft = Offset(w * 0.58f, h * 0.16f), size = bar, cornerRadius = radius)
}

private fun DrawScope.drawSkip(tint: Color, forward: Boolean) {
    val w = size.width
    val h = size.height
    val dir = if (forward) 1f else -1f
    val first = if (forward) 0.06f else 0.50f
    val second = if (forward) 0.50f else 0.06f
    fillRounded(roundedTriangle(w * first, h * 0.24f, w * (first + 0.44f), h * 0.76f, dir), tint)
    fillRounded(roundedTriangle(w * second, h * 0.24f, w * (second + 0.44f), h * 0.76f, dir), tint)
}

private fun DrawScope.drawClose(tint: Color) {
    val stroke = size.minDimension * 0.13f
    val a = size.minDimension * 0.24f
    val b = size.minDimension - a
    drawLine(tint, Offset(a, a), Offset(b, b), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(tint, Offset(b, a), Offset(a, b), strokeWidth = stroke, cap = StrokeCap.Round)
}

private fun DrawScope.drawLyrics(tint: Color) {
    val w = size.width
    val h = size.height
    val stroke = w * 0.09f
    // A speech bubble with a tail at the lower left and two quote marks inside.
    val bubble = Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                left = w * 0.12f, top = h * 0.14f, right = w * 0.88f, bottom = h * 0.72f,
                cornerRadius = CornerRadius(w * 0.16f),
            ),
        )
        moveTo(w * 0.26f, h * 0.70f)
        lineTo(w * 0.22f, h * 0.88f)
        lineTo(w * 0.42f, h * 0.72f)
    }
    drawPath(bubble, tint, style = Stroke(width = stroke, join = StrokeJoin.Round, cap = StrokeCap.Round))
    val dot = w * 0.075f
    drawCircle(tint, dot, Offset(w * 0.39f, h * 0.43f))
    drawCircle(tint, dot, Offset(w * 0.61f, h * 0.43f))
}

private fun DrawScope.drawWatch(tint: Color) {
    val w = size.width
    val h = size.height
    val stroke = w * 0.09f
    // The case, with a band above and below it.
    drawRoundRect(tint, topLeft = Offset(w * 0.36f, h * 0.06f), size = Size(w * 0.28f, h * 0.2f), cornerRadius = CornerRadius(w * 0.04f))
    drawRoundRect(tint, topLeft = Offset(w * 0.36f, h * 0.74f), size = Size(w * 0.28f, h * 0.2f), cornerRadius = CornerRadius(w * 0.04f))
    drawRoundRect(
        tint,
        topLeft = Offset(w * 0.24f, h * 0.22f),
        size = Size(w * 0.52f, h * 0.56f),
        cornerRadius = CornerRadius(w * 0.16f),
        style = Stroke(width = stroke),
    )
}

private fun DrawScope.drawPhone(tint: Color) {
    val w = size.width
    val h = size.height
    drawRoundRect(
        tint,
        topLeft = Offset(w * 0.28f, h * 0.08f),
        size = Size(w * 0.44f, h * 0.84f),
        cornerRadius = CornerRadius(w * 0.1f),
        style = Stroke(width = w * 0.09f),
    )
    drawLine(tint, Offset(w * 0.43f, h * 0.8f), Offset(w * 0.57f, h * 0.8f), strokeWidth = w * 0.07f, cap = StrokeCap.Round)
}

private fun DrawScope.drawComputer(tint: Color) {
    val w = size.width
    val h = size.height
    drawRoundRect(
        tint,
        topLeft = Offset(w * 0.1f, h * 0.16f),
        size = Size(w * 0.8f, h * 0.52f),
        cornerRadius = CornerRadius(w * 0.07f),
        style = Stroke(width = w * 0.09f),
    )
    drawLine(tint, Offset(w * 0.5f, h * 0.7f), Offset(w * 0.5f, h * 0.82f), strokeWidth = w * 0.09f)
    drawLine(tint, Offset(w * 0.3f, h * 0.85f), Offset(w * 0.7f, h * 0.85f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
}

private fun DrawScope.drawVolume(tint: Color) {
    val w = size.width
    val h = size.height
    val cone = Path().apply {
        moveTo(w * 0.1f, h * 0.38f)
        lineTo(w * 0.28f, h * 0.38f)
        lineTo(w * 0.5f, h * 0.18f)
        lineTo(w * 0.5f, h * 0.82f)
        lineTo(w * 0.28f, h * 0.62f)
        lineTo(w * 0.1f, h * 0.62f)
        close()
    }
    fillRounded(cone, tint)
    val stroke = Stroke(width = w * 0.08f, cap = StrokeCap.Round)
    drawArc(tint, -45f, 90f, false, topLeft = Offset(w * 0.4f, h * 0.3f), size = Size(w * 0.3f, h * 0.4f), style = stroke)
    drawArc(tint, -50f, 100f, false, topLeft = Offset(w * 0.4f, h * 0.14f), size = Size(w * 0.52f, h * 0.72f), style = stroke)
}
