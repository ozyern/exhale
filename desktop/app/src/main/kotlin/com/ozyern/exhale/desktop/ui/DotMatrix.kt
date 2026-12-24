/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import com.ozyern.exhale.desktop.ui.Velvet.argb
import com.ozyern.exhale.desktop.ui.Velvet.between
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Paint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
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
 * Snowflakes set out on one grid of round dots, worked out once for a size. The grid is a whole number of
 * the screen's pixels wide, so every dot falls on them the same way and none is softer than the next.
 */
internal class DotField(w: Float, h: Float, unit: Float, flakes: List<Flake>, frost: Boolean = false, veil: (x: Float, y: Float) -> Float = { _, _ -> 1f }) {
    /** A [motif] with its middle this many dots in from the right and down from the top, or from the left and up from the foot. */
    class Flake(val motif: Motif, val across: Int, val down: Int, val strength: Float, val fromLeft: Boolean = false, val fromFoot: Boolean = false)

    val pitch = (PitchDp * unit).roundToInt().coerceAtLeast(3)
    val radius = (pitch * 0.19f).coerceIn(0.7f, 2.5f)

    var count = 0
        private set
    var x = FloatArray(1024)
        private set
    var y = FloatArray(1024)
        private set
    var alpha = FloatArray(1024)
        private set
    /** Each dot's own colour. */
    var tone = IntArray(1024)
        private set

    init {
        val columns = (w / pitch).toInt()
        val rows = (h / pitch).toInt()
        val taken = HashSet<Long>()
        fun put(column: Int, row: Int, strength: Float, color: Int) {
            val atX = w - (column + 0.5f) * pitch
            val atY = (row + 0.5f) * pitch
            if (atX < -pitch || atX > w + pitch || atY < -pitch || atY > h + pitch) return
            val shown = strength * veil(atX / w, atY / h)
            if (shown < 0.012f || !taken.add(column.toLong() shl 32 or (row.toLong() and 0xFFFFFFFFL))) return
            if (count == x.size) grow()
            // On the pixels themselves, whatever the window's width.
            x[count] = floor(atX) + 0.5f
            y[count] = floor(atY) + 0.5f
            alpha[count] = shown
            tone[count] = color
            count++
        }
        for (flake in flakes) for (dot in flake.motif.dots) {
            val column = if (flake.fromLeft) columns - flake.across - dot.x else flake.across - dot.x
            val row = if (flake.fromFoot) rows - flake.down + dot.y else flake.down + dot.y
            val out = (hypot(dot.x.toFloat(), dot.y.toFloat()) / (flake.motif.reach * 1.1f)).coerceAtMost(1f)
            put(column, row, flake.strength * (1.22f - 0.30f * out), tone(dot.ivory, out))
        }
        if (frost) {
            // Frost along the top: it hangs in shallow waves and has thinned to nothing before it ends, and is
            // brightest a little right of the middle, where the light comes from.
            for (column in -1..columns + 1) {
                val along = (w - column * pitch) / w - 0.58f
                val light = 0.22f + 0.78f * exp(-along * along / 0.10f)
                val deep = 7.5f + 1.5f * cos(column * PI.toFloat() / 9f)
                for (row in 0..8) {
                    val thin = (1f - (row + 0.5f) / deep).coerceAtLeast(0f)
                    put(column, row, 0.15f * light * thin * thin, if ((column + row) % 2 == 0) Ivory else Rose)
                }
            }
        }
    }

    private fun grow() {
        x = x.copyOf(count * 2)
        y = y.copyOf(count * 2)
        alpha = alpha.copyOf(count * 2)
        tone = tone.copyOf(count * 2)
    }

    fun paint(canvas: Canvas, strength: Float = 1f) {
        Paint().use { ink ->
            for (i in 0 until count) {
                ink.color = argb(alpha[i] * strength, tone[i])
                canvas.drawCircle(x[i], y[i], radius, ink)
            }
        }
    }

    companion object {
        /** From one dot to the next. */
        const val PitchDp = 8.2f
        private const val Gold = 0xF5D59A
        private const val Ivory = 0xFFEBDD
        private const val Rose = 0xE8566F

        /** Champagne in the middle of a flake, dusty rose by the tips of its arms: [out] is how far along them. */
        private fun tone(ivory: Boolean, out: Float): Int = when {
            ivory && out < 0.42f -> between(Gold, Ivory, out / 0.42f)
            ivory -> between(Ivory, 0xDFA9A4, (out - 0.42f) / 0.58f)
            out < 0.48f -> between(0xE5A26C, Rose, out / 0.48f)
            else -> between(Rose, 0xB84A60, (out - 0.48f) / 0.52f)
        }
    }
}
