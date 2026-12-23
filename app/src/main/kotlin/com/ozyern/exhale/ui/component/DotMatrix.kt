/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** A knitted snowflake on a grid of dots, the same in all eight directions from its middle. */
internal class Motif private constructor(eighth: Map<Pair<Int, Int>, Boolean>) {
    /** Where a dot is, counted from the middle, and whether it is an ivory one; the rest are rose. */
    class Dot(val x: Int, val y: Int, val ivory: Boolean)

    val dots: List<Dot> = buildMap {
        for ((at, ivory) in eighth) for ((a, b) in listOf(at, at.second to at.first)) {
            for (x in setOf(a, -a)) for (y in setOf(b, -b)) put(x to y, ivory)
        }
    }.map { (at, ivory) -> Dot(at.first, at.second, ivory) }

    /** From the middle to the tip of an arm. */
    val reach: Int = dots.maxOf { max(abs(it.x), abs(it.y)) }

    companion object {
        /** Eight petals [petal] dots long around an open cross, a diamond in every notch: the star on a winter jumper. */
        fun rose(petal: Int) = Motif(
            buildMap {
                put(0 to 0, true)
                for (b in 1..petal) for (d in 1..petal) put(b + d to b, b == 1 || b == petal || d == 1 || d == petal)
                for (a in -2..2) for (b in 0..2) if (abs(a) + b <= 2) put(petal + 5 + a to b, abs(a) + b == 2)
                val corner = petal + 3
                for ((x, y) in listOf(0 to 0, 1 to 1, 1 to 0, 2 to 1)) put(corner + x to corner + y, false)
            },
        )

        /** Long bare arms that branch at their tips. */
        val Crystal = Motif(
            buildMap {
                for (a in 0..15) put(a to 0, true)
                for ((from, length) in listOf(12 to 2, 9 to 4, 4 to 3)) for (k in 1..length) put(from + k to k, k < length || length < 3)
                for (d in 2..8) put(d to d, d % 2 == 0)
                for (k in 1..2) put(6 + k to 6, false)
            },
        )

        /** A diamond riding on each arm. */
        val Frost = Motif(
            buildMap {
                for (a in 0..13) put(a to 0, true)
                for (a in -3..3) for (b in 1..3) if (abs(a) + b <= 3) put(9 + a to b, abs(a) + b == 3)
                for (d in 1..9) put(d to d, true)
                for (from in listOf(5, 8)) for (k in 1..3) put(from + k to from, k == 3)
                for (at in listOf(5 to 1, 5 to 2, 4 to 1)) put(at, false)
            },
        )

        /** One large flake in single lines: eight arms, the longer four with three pairs of twigs. */
        val Snowflake = Motif(
            buildMap {
                for (a in 0..46) put(a to 0, true)
                for ((from, length) in listOf(28 to 6, 34 to 6, 40 to 4)) for (k in 1..length) put(from + k to k, true)
                for (d in 0..31) put(d to d, true)
                for ((from, length) in listOf(22 to 6, 26 to 5)) for (k in 1..length) put(from + k to from, true)
            },
        )

        val Star = Motif(mapOf((0 to 0) to true, (1 to 0) to true, (2 to 0) to false, (3 to 0) to true, (4 to 0) to false, (1 to 1) to false, (2 to 2) to true))
        val Rose = rose(7)
    }
}

/**
 * Snowflakes set out on one grid of round dots, [w] by [h] pixels. The grid is a whole number of pixels wide and
 * counted from the right edge, so every dot falls on the pixels the same way and none is softer than the next.
 */
internal class DotGrid(
    val w: Float,
    val h: Float,
    unit: Float,
    frost: Boolean = false,
    veil: (x: Float, y: Float) -> Float = { _, _ -> 1f },
    flakes: (columns: Int, rows: Int) -> List<Flake>,
) {
    /** A [motif] with its middle this many dots in from the right and down from the top, or from the left and up from the foot. */
    class Flake(val motif: Motif, val across: Int, val down: Int, val strength: Float, val fromLeft: Boolean = false, val fromFoot: Boolean = false)

    val pitch = (PITCH_DP * unit).roundToInt().coerceAtLeast(3)
    val radius = pitch * RADIUS
    val columns = (w / pitch).toInt() + 1
    val rows = (h / pitch).toInt() + 1

    /** Each dot's colour and strength, row by row from the top right; 0 where there is none. */
    val cells = IntArray(columns * rows)

    init {
        fun put(column: Int, row: Int, strength: Float, color: Int) {
            if (column !in 0 until columns || row !in 0 until rows) return
            val at = row * columns + column
            val shown = strength * veil(centreX(column) / w, centreY(row) / h)
            if (shown < 0.012f || cells[at] != 0) return
            cells[at] = argb(shown, color)
        }
        for (flake in flakes(columns - 1, rows - 1)) for (dot in flake.motif.dots) {
            val column = if (flake.fromLeft) columns - 1 - flake.across - dot.x else flake.across - dot.x
            val row = if (flake.fromFoot) rows - 1 - flake.down + dot.y else flake.down + dot.y
            val out = (hypot(dot.x.toFloat(), dot.y.toFloat()) / (flake.motif.reach * 1.1f)).coerceAtMost(1f)
            put(column, row, flake.strength * weight(out), tone(dot.ivory, out))
        }
        if (frost) {
            // Frost along the top hangs in shallow waves, brightest a little right of the middle.
            for (column in 0 until columns) {
                val along = (w - column * pitch) / w - 0.58f
                val light = 0.22f + 0.78f * exp(-along * along / 0.10f)
                val deep = 7.5f + 1.5f * cos(column * PI.toFloat() / 9f)
                for (row in 0..8) {
                    val thin = (1f - (row + 0.5f) / deep).coerceAtLeast(0f)
                    put(column, row, 0.42f * light * thin * thin, if ((column + row) % 2 == 0) IVORY else BLUSH)
                }
            }
        }
    }

    fun centreX(column: Int) = kotlin.math.floor(w - (column + 0.5f) * pitch) + 0.5f
    fun centreY(row: Int) = kotlin.math.floor((row + 0.5f) * pitch) + 0.5f

    inline fun each(draw: (x: Float, y: Float, color: Int) -> Unit) {
        for (row in 0 until rows) for (column in 0 until columns) {
            val color = cells[row * columns + column]
            if (color != 0) draw(centreX(column), centreY(row), color)
        }
    }

    companion object {
        /** From one dot to the next. */
        const val PITCH_DP = 8.2f
        const val RADIUS = 0.225f
        private const val CHAMPAGNE = 0xFFE0AE
        private const val IVORY = 0xFFF1DE
        private const val BLUSH = 0xFF93A6
        private const val PINK = 0xE85A74

        fun argb(alpha: Float, rgb: Int): Int = ((alpha.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 24) or rgb

        fun between(from: Int, to: Int, at: Float): Int {
            fun part(shift: Int) = ((from shr shift and 0xFF) + ((to shr shift and 0xFF) - (from shr shift and 0xFF)) * at).toInt() shl shift
            return part(16) or part(8) or part(0)
        }

        /** Ivory and champagne in the middle of a flake, blush along its arms, pink at their tips: [out] is how far along. */
        fun tone(ivory: Boolean, out: Float): Int {
            val core = if (ivory) IVORY else CHAMPAGNE
            return when {
                out < CORE -> core
                out < ARM -> between(core, BLUSH, (out - CORE) / (ARM - CORE))
                else -> between(BLUSH, PINK, (out - ARM) / (1f - ARM))
            }
        }

        /** How solid a dot that far along is. */
        fun weight(out: Float): Float = when {
            out < CORE -> 0.84f - 0.22f * out / CORE
            out < ARM -> 0.62f - 0.18f * (out - CORE) / (ARM - CORE)
            else -> 0.44f - 0.16f * (out - ARM) / (1f - ARM)
        }

        private const val CORE = 0.36f
        private const val ARM = 0.62f
    }
}
