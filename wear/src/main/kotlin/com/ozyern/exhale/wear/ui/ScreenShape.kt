/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/**
 * Where controls can go on this screen. A round face is narrower the further a row is from its
 * middle, so a row's buttons are spread along the circle's chord at that height; a square face
 * keeps the full width with a margin.
 */
class ScreenShape(private val width: Dp, private val height: Dp, val isRound: Boolean) {

    /**
     * How far from the centre line a button of [buttonSize] can sit, its centre at [rowCentreY]
     * from the top, still a [gap] inside the edge.
     */
    fun sideOffset(rowCentreY: Dp, buttonSize: Dp, gap: Dp = 4.dp): Dp {
        val half = width / 2
        if (!isRound) return half - buttonSize / 2 - gap - 6.dp
        val radius = minOf(width, height) / 2
        val centreY = height / 2
        // The button's outer corner is nearest the edge: test the row at the button's far edge.
        val dy = (centreY - rowCentreY).let { if (it.value < 0) -it else it } + buttonSize / 2 * 0.7f
        val chordHalf = sqrt((radius.value * radius.value - dy.value * dy.value).coerceAtLeast(0f)).dp
        return (chordHalf - buttonSize / 2 - gap).coerceAtLeast(buttonSize / 2)
    }

    /** Side padding that keeps text clear of a round face's curve around its middle third. */
    val textInset: Dp get() = if (isRound) width * 0.12f else 10.dp
}
