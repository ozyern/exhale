/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player.controls

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val VIEW = 1020f

/** How much of the ink the stems keep, so the buds stand in front of them. */
private const val STEM_ALPHA = 0.26f

/** Two earbuds facing each other, the right one hanging lower, on faint stems. */
internal val EarbudsGlyph: ImageVector by lazy {
    val white = SolidColor(Color.White)
    ImageVector.Builder("Earbuds", 27.dp, 27.dp, VIEW, VIEW).apply {
        for (side in listOf(Side(mirrored = false, drop = 0f), Side(mirrored = true, drop = 227f))) {
            path(fill = white, fillAlpha = STEM_ALPHA) { stem(side) }
            path(fill = white, pathFillType = PathFillType.EvenOdd) { bud(side) }
        }
    }.build()
}

private class Side(val mirrored: Boolean, val drop: Float) {
    fun x(at: Float): Float = if (mirrored) VIEW - at else at
    fun y(at: Float): Float = at + drop
}

private fun PathBuilder.bud(side: Side) = with(side) {
    moveTo(x(374f), y(67f))
    curveTo(x(329f), y(23f), x(274f), y(0f), x(214f), y(0f))
    curveTo(x(114f), y(0f), x(34f), y(78f), x(34f), y(178f))
    curveTo(x(34f), y(270f), x(89f), y(360f), x(176f), y(402f))
    curveTo(x(147f), y(265f), x(214f), y(85f), x(374f), y(67f))
    close()
    oval(this, 371f, 292f, 148f, 178f, 25f)
    oval(this, 410f, 320f, 48f, 88f, 28f)
}

private fun PathBuilder.stem(side: Side) = with(side) {
    moveTo(x(124f), y(442f))
    quadTo(x(214f), y(485f), x(319f), y(508f))
    lineTo(x(319f), y(695f))
    arcTo(97.5f, 97.5f, 0f, false, !mirrored, x(124f), y(695f))
    close()
}

/** An upright oval leaning [lean] degrees towards the other bud. */
private fun PathBuilder.oval(side: Side, cx: Float, cy: Float, rx: Float, ry: Float, lean: Float) = with(side) {
    val turn = lean * PI.toFloat() / 180f
    val dx = sin(turn) * ry
    val dy = cos(turn) * ry
    val angle = if (mirrored) -lean else lean
    moveTo(x(cx + dx), y(cy - dy))
    arcTo(rx, ry, angle, false, true, x(cx - dx), y(cy + dy))
    arcTo(rx, ry, angle, false, true, x(cx + dx), y(cy - dy))
    close()
}
