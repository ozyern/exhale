/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import com.ozyern.exhale.desktop.ui.Motif
import com.ozyern.exhale.desktop.ui.Velvet
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Fruitcake's launch film for a window of [w] by [h] pixels, all of it on one grid of dots: the mark comes on
 * from its middle like a string of lights, one fine snowflake grows out behind it, and a little snow falls
 * around the two. A frame is a pure function of time. The middle dot is the middle of the window.
 */
internal class KnitFilm(private val w: Int, private val h: Int, private val pureBlack: Boolean, picture: Image) {
    private val pitch = (h / Tall).roundToInt().coerceAtLeast(3)
    private val across = ceil(w / 2f / pitch).toInt()
    private val up = ceil(h / 2f / pitch).toInt()

    /** A dot of the mark or the snowflake, counted from the middle: its colour, its size, and when it comes on. */
    private class Dot(val x: Int, val y: Int, val color: Int, val size: Float, val strength: Float, val from: Float) {
        val far = hypot(x.toFloat(), y.toFloat())
    }

    /** One flake of snow, which stays in its column. */
    private class Snow(val x: Int, val start: Float, val speed: Float, val size: Float, val strength: Float)

    private val dots: List<Dot>
    private val snow: List<Snow>
    private val ground = IntArray(w * h)
    private var warmed = -1f

    /** For every pixel how far out it is, and which way its colour is rounded. */
    private val shades = ShortArray(if (pureBlack) 0 else w * h)

    init {
        ground.fill(if (pureBlack) 0 else Ground)
        val farthest = w * w / 4f + h * h / 4f + 1f
        if (!pureBlack) for (y in 0 until h) {
            val dy = y + 0.5f - h / 2f
            for (x in 0 until w) {
                val dx = x + 0.5f - w / 2f
                shades[y * w + x] = (((dx * dx + dy * dy) / farthest * (Shades - 1)).toInt() * Grains + Grain[(y and 63) * 64 + (x and 63)]).toShort()
            }
        }
        val mark = mark(picture)
        val taken = mark.mapTo(HashSet()) { it.x to it.y }
        // The snowflake keeps clear of the mark, and doesn't show through the gaps in it.
        val bare = HashSet<Pair<Int, Int>>()
        for ((x, y) in taken) for (a in -Clear..Clear) for (b in -Clear..Clear) bare += x + a to y + b
        val flake = Motif.Snowflake.dots.filter { (it.x to it.y) !in bare && hypot(it.x.toFloat(), it.y.toFloat()) > Inside }.map {
            val out = hypot(it.x.toFloat(), it.y.toFloat()) / Motif.Snowflake.reach
            Dot(it.x, it.y, Velvet.between(0xFFF1DE, 0xFF9CAC, smooth(0.55f, 1.05f, out)), 0.30f, 0.88f - 0.25f * out, 0.34f + 0.50f * out)
        }
        dots = mark + flake
        val random = Random(24)
        snow = List((across * 2 * SnowShare).roundToInt()) {
            val near = it % 4 == 0
            Snow(
                x = random.nextInt(-across, across + 1), start = random.nextFloat(),
                speed = (if (near) 9f else 5.5f) * (0.85f + 0.3f * random.nextFloat()),
                size = if (near) 0.42f else 0.30f, strength = if (near) 0.70f else 0.42f,
            )
        }
    }

    /** The mark in dots, each in the colour of the part of it that it stands for. */
    private fun mark(picture: Image): List<Dot> {
        val wide = picture.width
        val full = pixels(picture)
        var left = wide; var top = picture.height; var right = -1; var foot = -1
        for (y in 0 until picture.height) for (x in 0 until wide) if (full[y * wide + x] ushr 24 > 12) {
            left = min(left, x); right = max(right, x); top = min(top, y); foot = max(foot, y)
        }
        val cell = (foot - top + 1f) / MarkTall
        val midX = (left + right + 1) / 2f
        val midY = (top + foot + 1) / 2f
        val reach = MarkTall
        return buildList {
            for (row in -reach..reach) for (column in -reach..reach) {
                val x0 = floor(midX + (column - 0.5f) * cell).toInt()
                val y0 = floor(midY + (row - 0.5f) * cell).toInt()
                val sum = FloatArray(4)
                var seen = 0
                for (y in y0 until y0 + cell.roundToInt()) for (x in x0 until x0 + cell.roundToInt()) {
                    seen++
                    if (x !in 0 until wide || y !in 0 until picture.height) continue
                    val pixel = full[y * wide + x]
                    for (part in 0..3) sum[part] += (pixel ushr (24 - 8 * part) and 0xFF) / 255f
                }
                val cover = sum[0] / seen
                if (cover < Inked) continue
                // Its deep reds brought up: a dot covers about half its place, so it needs more light.
                var color = 0
                for (part in 1..3) color = color shl 8 or ((sum[part] / sum[0]).coerceAtMost(1f).pow(0.72f) * 255f).roundToInt()
                val far = hypot(column.toFloat(), row.toFloat())
                add(Dot(column, row, color, 0.30f + 0.12f * smooth(Inked, 0.9f, cover), 1f, 0.04f + 0.42f * far / MarkTall))
            }
        }
    }

    /** Draws the film [t] seconds in, and [gone] of its way out, into [out], the window's pixels. */
    fun draw(out: IntArray, t: Float, gone: Float = 0f) {
        val warmth = smooth(0f, 0.7f, t)
        if (warmth != warmed) warm(warmth)
        System.arraycopy(ground, 0, out, 0, out.size)
        for (dot in dots) {
            val on = settle((t - dot.from) / 0.38f)
            if (on <= 0f) continue
            // Each one comes on in champagne and settles into its own colour.
            val color = Velvet.between(0xFFE0AE, dot.color, smooth(0.05f, 0.45f, t - dot.from))
            stamp(out, dot.x, dot.y, dot.size * on * (1f - leaving(gone, dot.far)), color, dot.strength)
        }
        val falling = smooth(0.35f, 1.1f, t)
        if (falling > 0f) for (flake in snow) fall(out, flake, t, falling, gone)
    }

    /** Snow goes from dot to dot down its column: one dims while the next one comes on. */
    private fun fall(out: IntArray, flake: Snow, t: Float, falling: Float, gone: Float) {
        val rows = up * 2 + 3
        val at = (flake.start * rows + t * flake.speed) % rows
        val step = at.toInt()
        val next = smooth(0f, 1f, at - step)
        for ((row, share) in arrayOf(step to 1f - next, step + 1 to next)) {
            val y = row - up - 1
            val far = hypot(flake.x.toFloat(), y.toFloat())
            // None behind the mark and its snowflake: that part stays quiet.
            val room = smooth(Quiet, Quiet + 10f, far)
            if (room <= 0f) continue
            stamp(out, flake.x, y, flake.size * (0.7f + 0.3f * share) * (1f - leaving(gone, far)), 0xFFEBDD, flake.strength * share * room * falling)
        }
    }

    /** On the way out the dots close up from the middle, a little ahead of the window's own fade. */
    private fun leaving(gone: Float, far: Float) = if (gone <= 0f) 0f else smooth(0f, 0.6f, gone * 1.2f - 0.4f * min(1f, far / 70f))

    private fun stamp(out: IntArray, x: Int, y: Int, size: Float, color: Int, strength: Float) {
        val radius = size * pitch
        if (radius < 0.2f || strength <= 0f) return
        val cx = w / 2f + x * pitch
        val cy = h / 2f + y * pitch
        for (py in max(0, floor(cy - radius - 1f).toInt())..min(h - 1, ceil(cy + radius + 1f).toInt())) {
            for (px in max(0, floor(cx - radius - 1f).toInt())..min(w - 1, ceil(cx + radius + 1f).toInt())) {
                val inside = (radius + 0.5f - hypot(px + 0.5f - cx, py + 0.5f - cy)).coerceIn(0f, 1f)
                if (inside > 0f) out[py * w + px] = Velvet.between(out[py * w + px], color, inside * strength)
            }
        }
    }

    /** The ground: one even colour at first, then lit a little from behind the mark. */
    private fun warm(warmth: Float) {
        warmed = warmth
        if (pureBlack || warmth == 0f) return
        val lit = IntArray(Shades * Grains)
        for (shade in 0 until Shades) {
            val d = sqrt(shade / (Shades - 1f))
            val inner = d < 0.55f
            val part = if (inner) smooth(0f, 0.55f, d) else smooth(0.55f, 1f, d)
            for (grain in 0 until Grains) for (shift in intArrayOf(16, 8, 0)) {
                fun level(color: Int) = (color shr shift and 0xFF).toFloat()
                val from = level(if (inner) Glow else Ground)
                val full = from + (level(if (inner) Ground else Edge) - from) * part
                // In fractions of a level, which the grain rounds either way.
                val now = level(Ground) + (full - level(Ground)) * warmth + (grain + 0.5f) / Grains
                lit[shade * Grains + grain] = lit[shade * Grains + grain] or (now.toInt() shl shift)
            }
        }
        for (at in ground.indices) ground[at] = lit[shades[at].toInt()]
    }

    companion object {
        /** A time when everything has come on, shown alone when motion is reduced. */
        const val Settled = 1.4f

        /** The ground before anything is lit, which is also what the window opens in. */
        const val Ground = 0x21050C
        private const val Glow = 0x4E0E1B
        private const val Edge = 0x160408

        /** Dots from the top of the window to its foot. */
        private const val Tall = 142f
        private const val MarkTall = 43

        /** How much of its place the mark has to cover for a dot to be there. */
        private const val Inked = 0.42f

        /** Dots left bare round the mark, and how far out the snowflake begins. */
        private const val Clear = 3
        private const val Inside = 25.5f

        /** How far from the middle the snow begins to show. */
        private const val Quiet = 46f
        private const val SnowShare = 0.34f
        private const val Shades = 2048
        private const val Grains = 16

        /** Less than one level of noise, which keeps the ground's slow falls from showing as steps. */
        private val Grain = Random(41).let { random -> IntArray(64 * 64) { random.nextInt(Grains) } }

        private fun smooth(from: Float, to: Float, x: Float): Float {
            if (x <= from) return 0f
            if (x >= to) return 1f
            val u = (x - from) / (to - from)
            return u * u * (3f - 2f * u)
        }

        /** Quickly most of the way, and gently the rest. */
        private fun settle(x: Float): Float = if (x <= 0f) 0f else if (x >= 1f) 1f else 1f - (1f - x).pow(3)

        private fun pixels(picture: Image): IntArray = Bitmap().use { bitmap ->
            bitmap.allocPixels(ImageInfo(picture.width, picture.height, ColorType.BGRA_8888, ColorAlphaType.PREMUL))
            check(picture.scalePixels(bitmap.peekPixels()!!, FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE), false))
            IntArray(picture.width * picture.height).also { com.sun.jna.Pointer(bitmap.peekPixels()!!.addr).read(0L, it, 0, it.size) }
        }
    }
}
