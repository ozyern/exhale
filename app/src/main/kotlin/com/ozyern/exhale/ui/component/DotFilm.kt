/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Fruitcake's launch film, all of it on one grid of dots: the mark comes on from its middle like a string of
 * lights, one fine snowflake grows out behind it, and a little snow falls around the two. A frame is a pure
 * function of time. The mark is given as its [pixels], not premultiplied, in rows [wide] long.
 */
internal class DotFilm(pixels: IntArray, private val wide: Int) {
    /** A dot of the mark or the snowflake, counted from the middle: its colour, its size, and when it comes on. */
    private class Dot(val x: Int, val y: Int, val color: Int, val size: Float, val strength: Float, val from: Float) {
        val far = hypot(x.toFloat(), y.toFloat())
    }

    /** One flake of snow, which stays in its column. */
    private class Snow(val x: Int, val start: Float, val speed: Float, val size: Float, val strength: Float)

    private val dots: List<Dot>
    private var snow = emptyList<Snow>()
    private var across = 0
    private var up = 0

    /** From one dot to the next, in pixels. */
    var pitch = 0
        private set

    init {
        val mark = mark(pixels)
        val bare = HashSet<Pair<Int, Int>>()
        for (dot in mark) for (a in -CLEAR..CLEAR) for (b in -CLEAR..CLEAR) bare += dot.x + a to dot.y + b
        val flake = Motif.Snowflake.dots.filter { (it.x to it.y) !in bare && hypot(it.x.toFloat(), it.y.toFloat()) > INSIDE }.map {
            val out = hypot(it.x.toFloat(), it.y.toFloat()) / Motif.Snowflake.reach
            Dot(it.x, it.y, DotGrid.between(0xFFF1DE, 0xFF9CAC, smooth(0.55f, 1.05f, out)), 0.30f, 0.88f - 0.25f * out, 0.34f + 0.50f * out)
        }
        dots = mark + flake
    }

    /** The mark in dots, each in the colour of the part of it that it stands for. */
    private fun mark(pixels: IntArray): List<Dot> {
        val tall = pixels.size / wide
        var left = wide; var top = tall; var right = -1; var foot = -1
        for (y in 0 until tall) for (x in 0 until wide) if (pixels[y * wide + x] ushr 24 > 12) {
            left = min(left, x); right = max(right, x); top = min(top, y); foot = max(foot, y)
        }
        val cell = (foot - top + 1f) / MARK_TALL
        val side = cell.roundToInt().coerceAtLeast(1)
        val midX = (left + right + 1) / 2f
        val midY = (top + foot + 1) / 2f
        val sum = FloatArray(4)
        return buildList {
            for (row in -MARK_TALL..MARK_TALL) for (column in -MARK_TALL..MARK_TALL) {
                val x0 = floor(midX + (column - 0.5f) * cell).toInt()
                val y0 = floor(midY + (row - 0.5f) * cell).toInt()
                sum.fill(0f)
                for (y in max(0, y0) until min(tall, y0 + side)) for (x in max(0, x0) until min(wide, x0 + side)) {
                    val pixel = pixels[y * wide + x]
                    val a = (pixel ushr 24) / 255f
                    sum[0] += a
                    for (part in 1..3) sum[part] += a * (pixel ushr (24 - 8 * part) and 0xFF) / 255f
                }
                val cover = sum[0] / (side * side)
                if (cover < INKED) continue
                // Its deep reds brought up: a dot covers about half its place, so it needs more light.
                var color = 0
                for (part in 1..3) color = color shl 8 or ((sum[part] / sum[0]).coerceAtMost(1f).pow(0.72f) * 255f).roundToInt()
                val far = hypot(column.toFloat(), row.toFloat())
                add(Dot(column, row, color, 0.30f + 0.12f * smooth(INKED, 0.9f, cover), 1f, 0.04f + 0.42f * far / MARK_TALL))
            }
        }
    }

    /** Fits the grid to a screen of [w] by [h] pixels: the whole snowflake, with room to either side of it. */
    fun fit(w: Float, h: Float) {
        val wanted = min(w / ACROSS, h / TALL).roundToInt().coerceAtLeast(3)
        val columns = kotlin.math.ceil(w / 2f / wanted).toInt()
        val rows = kotlin.math.ceil(h / 2f / wanted).toInt()
        if (wanted == pitch && columns == across && rows == up) return
        pitch = wanted
        across = columns
        up = rows
        val random = Random(24)
        snow = List((columns * 2f * rows / SNOW_ROOM).roundToInt()) {
            val near = it % 4 == 0
            Snow(
                x = random.nextInt(-columns, columns + 1), start = random.nextFloat(),
                speed = (if (near) 9f else 5.5f) * (0.85f + 0.3f * random.nextFloat()),
                size = if (near) 0.42f else 0.30f, strength = if (near) 0.70f else 0.42f,
            )
        }
    }

    /** Every dot there is [t] seconds in and [gone] of the way out: its place from the middle and its radius, in pixels. */
    inline fun each(t: Float, gone: Float, draw: (x: Float, y: Float, radius: Float, color: Int) -> Unit) {
        for (i in 0 until count) if (work(i, t, gone)) draw(atX, atY, atRadius, atColor)
    }

    val count get() = dots.size + snow.size * 2
    var atX = 0f
        private set
    var atY = 0f
        private set
    var atRadius = 0f
        private set
    var atColor = 0
        private set

    /** Works out dot [i], and whether there is anything of it to see. */
    fun work(i: Int, t: Float, gone: Float): Boolean {
        val strength: Float
        if (i < dots.size) {
            val dot = dots[i]
            val on = settle((t - dot.from) / 0.38f)
            if (on <= 0f) return false
            atX = dot.x * pitch.toFloat()
            atY = dot.y * pitch.toFloat()
            atRadius = dot.size * on * (1f - leaving(gone, dot.far)) * pitch
            strength = dot.strength
            // Each one comes on in champagne and settles into its own colour.
            atColor = DotGrid.argb(strength, DotGrid.between(0xFFE0AE, dot.color, smooth(0.05f, 0.45f, t - dot.from)))
        } else {
            // Snow goes from dot to dot down its column: one dims while the next one comes on.
            val flake = snow[(i - dots.size) / 2]
            val second = (i - dots.size) % 2
            val rows = up * 2 + 3
            val at = (flake.start * rows + t * flake.speed) % rows
            val next = smooth(0f, 1f, at - at.toInt())
            val share = if (second == 1) next else 1f - next
            val y = at.toInt() + second - up - 1
            val far = hypot(flake.x.toFloat(), y.toFloat())
            // None behind the mark and its snowflake: that part stays quiet.
            strength = flake.strength * share * smooth(QUIET, QUIET + 10f, far) * smooth(0.35f, 1.1f, t)
            atX = flake.x * pitch.toFloat()
            atY = y * pitch.toFloat()
            atRadius = flake.size * (0.7f + 0.3f * share) * (1f - leaving(gone, far)) * pitch
            atColor = DotGrid.argb(strength, 0xFFEBDD)
        }
        return atRadius > 0.2f && strength > 0.004f
    }

    /** On the way out the dots close up from the middle, a little ahead of the ground's own fade. */
    private fun leaving(gone: Float, far: Float) = if (gone <= 0f) 0f else smooth(0f, 0.6f, gone * 1.2f - 0.4f * min(1f, far / 70f))

    companion object {
        /** Everything has come on. */
        const val SETTLED = 1.25f

        /** The velvet, what it is lit to behind the mark, and what it falls to at the corners. */
        const val GROUND = 0x21050C
        const val GLOW = 0x4E0E1B
        const val EDGE = 0x160408

        /** Dots across and down the screen, at the least. */
        private const val ACROSS = 106f
        private const val TALL = 142f
        private const val MARK_TALL = 43

        /** How much of its place the mark has to cover for a dot to be there. */
        private const val INKED = 0.42f

        /** Dots left bare round the mark, and how far out the snowflake begins. */
        private const val CLEAR = 3
        private const val INSIDE = 25.5f

        /** How far from the middle the snow begins to show, and how many places there are to a flake of it. */
        private const val QUIET = 46f
        private const val SNOW_ROOM = 210f

        fun smooth(from: Float, to: Float, x: Float): Float {
            if (x <= from) return 0f
            if (x >= to) return 1f
            val u = (x - from) / (to - from)
            return u * u * (3f - 2f * u)
        }

        /** Quickly most of the way, and gently the rest. */
        private fun settle(x: Float): Float = if (x <= 0f) 0f else if (x >= 1f) 1f else 1f - (1f - x).pow(3)
    }
}
