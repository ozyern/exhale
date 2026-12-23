/*
 * Ported from AETHER (github.com/GHOSTxASR/AETHER, GPL-3.0): its cold-start film, a logo under a
 * swelling liquid lens. The optical model there is adapted from Travis Fischer's MIT-licensed
 * recreation of the liquid-lens effect. This is Exhale's phone film in Fruitcake's dots, drawn
 * without a graphics chip.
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Fruitcake's launch film for a window of [w] by [h] pixels: the mark in lit dots under a swelling lens, a star
 * and small flakes opening out behind it, and the dots melting into the finished mark. A frame is a pure function
 * of film time. The middle of the lens is the middle of the window, and a dot is a whole number of pixels from the next.
 */
internal class KnitFilm(private val w: Int, private val h: Int, pureBlack: Boolean, picture: Image) : AutoCloseable {
    private val pitch = (h / 2f * Cell / ViewHalf).roundToInt().coerceAtLeast(3)

    /** Pixels in one world unit; the window is about two of them tall, y up. */
    private val unit = pitch / Cell
    private val base = FloatArray(3) { if (pureBlack) 0f else linear(Ground shr (16 - 8 * it) and 0xFF) }

    // The floor: one entry a dot, the same distance apart both ways, the middle one under the middle of the lens.
    private val across = ceil((w / 2f / unit + Margin) / Cell).toInt()
    private val up = ceil((h / 2f / unit + Margin) / Cell).toInt()
    private val columns = across * 2 + 1
    private val rows = up * 2 + 1
    private val dye = FloatArray(columns * rows * 3)
    private val strong = FloatArray(columns * rows)
    private val own = BooleanArray(columns * rows)
    private val far = FloatArray(columns * rows)
    private val stray = FloatArray(columns * rows)

    // What each dot is at the moment being drawn.
    private val ink = FloatArray(columns * rows * 3)
    private val passed = FloatArray(columns * rows)
    private val reach = FloatArray(columns * rows)
    private val melted = FloatArray(columns * rows)

    // The finished mark at the window's own pixels: linear light, times its coverage, which comes last.
    private val markLeft: Float
    private val markTop: Float
    private val markWide: Float
    private val markSide: Int
    private val mark: FloatArray

    // The lens, a quarter of it: it is the same on all four sides. One extra row and column inside the middle.
    private val quarter = (LensReach * unit).toInt() + 3
    private val height = FloatArray(quarter * quarter)
    private val rim = FloatArray(quarter * quarter)
    private val rhos = FloatArray(Sums) { Float.MAX_VALUE }
    private val edges = FloatArray(Sums)
    private val alongX = FloatArray(quarter)
    private val bend = FloatArray(Bends * Waves)
    private val farthest = (hypot(w / 2f, h / 2f) / unit).pow(2) + 0.01f
    private val lamp = FloatArray(Shades) { shade ->
        val d = sqrt(shade * farthest / Shades) / GlowReach
        exp(-3.2f * d * d) * (1f - smooth(0.7f, 1f, d))
    }
    private val velvet = FloatArray(Shades * 3)
    private val velvetShown = FloatArray(Shades * 3)
    private val crew = Crew()

    private var radius = 0f
    private var fade = 0f
    private var limit = 0f
    private var sheen = 0f
    private var box = 0
    private var settled = false
    private var drawnIn: IntArray? = null

    /** When the light is past every dot there is room for. */
    private val groundOut: Float

    init {
        val full = pixels(picture, picture.width, picture.height)
        val side = picture.width
        var left = side; var top = side; var right = -1; var foot = -1
        for (y in 0 until picture.height) for (x in 0 until side) if (full[y * side + x] ushr 24 > 12) {
            left = min(left, x); right = max(right, x); top = min(top, y); foot = max(foot, y)
        }
        val inkWide = (right - left + 1f) / side
        val inkTall = (foot - top + 1f) / side
        markWide = min(SlotWide, SlotTall * inkWide / inkTall) / inkWide
        markLeft = SlotX - Middle - (left.toFloat() / side + inkWide / 2f) * markWide
        markTop = SlotY + (top.toFloat() / side + inkTall / 2f) * markWide
        markSide = (markWide * unit).roundToInt()
        mark = pixels(picture, markSide, markSide).let { shown ->
            FloatArray(markSide * markSide * 4).also { out ->
                for (i in shown.indices) {
                    val a = (shown[i] ushr 24) / 255f
                    out[i * 4 + 3] = a
                    if (a > 0f) for (part in 0..2) out[i * 4 + part] = ((shown[i] shr (16 - 8 * part) and 0xFF) / 255f / a).coerceAtMost(1f).pow(2.2f) * 1.06f * a
                }
            }
        }
        knit(full, side, picture.height)
        for (row in 0 until rows) for (column in 0 until columns) {
            val at = row * columns + column
            far[at] = hypot((column - across) * Cell, (row - up) * Cell)
            stray[at] = noise(column + 9f, row + 9f)
        }
        val last = far.indices.maxOf { if (strong[it] > 0f) far[it] else 0f } + 0.35f
        groundOut = generateSequence(0.85f) { it + 0.01f }.first { it >= LightOut || Film.front.at(it) >= last }
    }

    /** Sets out the mark's dots and the flakes behind them. */
    private fun knit(full: IntArray, wide: Int, tall: Int) {
        val colour = IntArray(columns * rows)
        fun flake(motif: Motif, x: Int, y: Int, strength: Float) {
            for (dot in motif.dots) {
                val column = across + x + dot.x
                val row = up + y + dot.y
                if (column !in 0 until columns || row !in 0 until rows || colour[row * columns + column] != 0) continue
                val out = (hypot(dot.x.toFloat(), dot.y.toFloat()) / (motif.reach * 1.1f)).coerceAtMost(1f)
                colour[row * columns + column] = Velvet.between(0, tone(dot.ivory, out), strength * (1.15f - 0.35f * out))
            }
        }
        flake(Motif.rose(26), 0, 0, 0.66f)
        for (x in listOf(-1, 1)) for (y in listOf(-1, 1)) flake(Motif.Frost, x * 84, y * 30, 0.62f)
        // The outermost pair only where there is room for the whole of them.
        if (w / 2 > (116 + Motif.Crystal.reach) * pitch) for (x in listOf(-1, 1)) flake(Motif.Crystal, x * 116, 0, 0.54f)

        // How much of each dot's place the mark covers, and in what colour.
        val share = FloatArray(columns * rows * 4)
        val counted = IntArray(columns * rows)
        for (y in 0 until tall) {
            val row = floor((markTop - (y + 0.5f) / wide * markWide) / Cell + 0.5f).toInt() + up
            for (x in 0 until wide) {
                val at = row * columns + floor((markLeft + (x + 0.5f) / wide * markWide) / Cell + 0.5f).toInt() + across
                val pixel = full[y * wide + x]
                counted[at]++
                if (pixel != 0) for (part in 0..3) share[at * 4 + part] += (pixel shr (24 - 8 * part) and 0xFF) / 255f
            }
        }
        val covered = FloatArray(counted.size) { if (counted[it] == 0) 0f else share[it * 4] / counted[it] }
        val bare = closed(BooleanArray(covered.size) { covered[it] > Inked })
        for (at in colour.indices) {
            if (covered[at] > Inked) {
                own[at] = true
                // Its deep reds brought up: a dot covers less than half its place, so it needs more light.
                for (part in 0..2) {
                    val lifted = (share[at * 4 + 1 + part] / share[at * 4]).coerceAtMost(1f).pow(0.62f) * (0.6f + 0.4f * covered[at])
                    strong[at] = max(strong[at], lifted)
                    dye[at * 3 + part] = lifted.pow(2.2f)
                }
            } else if (!bare[at]) {
                for (part in 0..2) {
                    val c = (colour[at] shr (16 - 8 * part) and 0xFF) / 255f
                    strong[at] = max(strong[at], c)
                    dye[at * 3 + part] = c.pow(2.2f)
                }
            }
        }
    }

    /** The mark with its gaps filled and a bare margin round it, where the star has no dots. */
    private fun closed(cells: BooleanArray): BooleanArray {
        spread(cells, Gap, true)
        spread(cells, Gap, false)
        spread(cells, 2, true)
        return cells
    }

    /** Every place within [reach] of a [value] one, along both ways of the grid, takes that value too. */
    private fun spread(cells: BooleanArray, reach: Int, value: Boolean) {
        fun line(start: Int, step: Int, count: Int) {
            val found = BooleanArray(count) { cells[start + it * step] == value }
            var last = -reach - 1
            for (i in 0 until count) {
                if (found[i]) last = i
                if (i - last <= reach) cells[start + i * step] = value
            }
            last = count + reach
            for (i in count - 1 downTo 0) {
                if (found[i]) last = i
                if (last - i <= reach) cells[start + i * step] = value
            }
        }
        for (row in 0 until rows) line(row * columns, 1, columns)
        for (column in 0 until columns) line(column, columns, rows)
    }

    /** What the last frame changed. */
    val changed = java.awt.Rectangle(w, h)

    /** Draws the film at time [t] into [out], the window's pixels. The light in it may be further on, at [light]. */
    fun draw(out: IntArray, t: Float, light: Float = t) {
        radius = Film.radius.at(t)
        fade = Film.fade.at(t)
        sheen = Film.sheen.at(light)
        val ring = Film.ring.at(t)
        val ringAt = Film.ringReach.at(t)
        limit = 1f + (ringAt + 3f * RingWide + 0.05f) / radius
        val before = box
        box = min(quarter - 2, ceil(radius * limit * unit).toInt() + 1)
        // Once the light has run past the last dot only the lens still moves.
        val lensOnly = settled && light >= groundOut && drawnIn === out
        drawnIn = out
        settled = light >= groundOut && fade >= 1f
        if (lensOnly) {
            val side = max(before, box)
            val left = max(0, w / 2 - side)
            val top = max(0, h / 2 - side)
            changed.setBounds(left, top, min(w, w - w / 2 + side) - left, min(h, h - h / 2 + side) - top)
        } else {
            changed.setBounds(0, 0, w, h)
        }
        ground(Film.warmth.at(light))
        dots(Film.front.at(light), Film.melt.at(light))
        val tall = max(0f, Film.height.at(t)) * 0.9f
        val exponent = 2f + 1.3f * Film.morph.at(t)
        val formed = Film.settle.at(t)
        outline(exponent)
        crew.each(box + 2) { swell(it, tall, exponent, 0.4597f - 0.3593f * formed, 0.7245f - 0.3237f * formed, ring, ringAt) }
        bends(100f * Film.colour.at(t))
        crew.each(changed.height) { row(out, changed.y + it, changed.x, changed.x + changed.width) }
    }

    /** The velvet's glow, and what it looks like where nothing lies on it. */
    private fun ground(warmth: Float) {
        for (shade in 0 until Shades) {
            val glow = lamp[shade] * warmth
            val dimmed = 1f - 0.25f * shade * farthest / Shades * unit * unit / (h.toFloat() * h)
            val r = base[0] + 0.100f * glow
            val g = base[1] + 0.0032f * glow
            val b = base[2] + 0.0080f * glow
            velvet[shade * 3] = r
            velvet[shade * 3 + 1] = g
            velvet[shade * 3 + 2] = b
            val much = dimmed * fade * Through
            val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b) * much
            velvetShown[shade * 3] = shown(lum + (r * much - lum) * Saturation)
            velvetShown[shade * 3 + 1] = shown(lum + (g * much - lum) * Saturation)
            velvetShown[shade * 3 + 2] = shown(lum + (b * much - lum) * Saturation)
        }
    }

    /** The light running out over the dots, [front] from the middle, and what has melted behind it. */
    private fun dots(front: Float, melt: Float) {
        for (at in far.indices) {
            val much = smooth(0f, 0.10f, melt - far[at] - 0.12f * stray[at])
            melted[at] = much
            if (strong[at] == 0f) continue
            val behind = front - far[at]
            passed[at] = smooth(0f, 0.06f, behind)
            val wave = passed[at] * (1f - smooth(0.03f, 0.34f, behind))
            val swell = if (own[at]) much else 0f
            reach[at] = 0.21f + 0.24f * strong[at] + 0.07f * wave + 0.30f * swell
            val caught = strong[at] * wave * 0.85f
            ink[at * 3] = (dye[at * 3] + 0.92f * caught) * (1f - swell)
            ink[at * 3 + 1] = (dye[at * 3 + 1] + 0.62f * caught) * (1f - swell)
            ink[at * 3 + 2] = (dye[at * 3 + 2] + 0.30f * caught) * (1f - swell)
        }
    }

    /** How far out the lens's own outline is, 1 at its rim, for every sum of powers there is, and how it falls off there. */
    private fun outline(exponent: Float) {
        val shape = 1f / exponent
        for (step in 0 until Sums) {
            val rho = (step.toFloat() / SumSteps).pow(shape)
            rhos[step] = rho
            edges[step] = if (rho < 0.6f) 1f else if (rho >= 1f) 0f else (1f - rho.pow(45f)).pow(0.2f)
            if (rho > limit + 0.1f) {
                rhos.fill(Float.MAX_VALUE, step)
                break
            }
        }
        for (i in 0 until box + 2) {
            alongX[i] = (abs(i - 1 + (1 - w % 2) * 0.5f) / unit / radius).pow(exponent)
        }
    }

    /** One row of the lens's height. */
    private fun swell(row: Int, tall: Float, exponent: Float, crown: Float, shoulder: Float, ring: Float, ringAt: Float) {
        val dy = abs(row - 1 + (1 - h % 2) * 0.5f) / unit
        val sy = dy / radius
        val py = sy.pow(exponent)
        for (column in 0 until box + 2) {
            val dx = abs(column - 1 + (1 - w % 2) * 0.5f) / unit
            val sx = dx / radius
            val at = row * quarter + column
            val sum = min(Sums - 1, ((alongX[column] + py) * SumSteps + 0.5f).toInt())
            val rho = rhos[sum]
            rim[at] = rho
            if (rho > limit) {
                height[at] = 0f
                continue
            }
            var z = 0f
            if (ring > 0f && rho > 0.7f) {
                val beyond = (sqrt(dx * dx + dy * dy) * (1f - 1f / rho) - ringAt) / RingWide
                if (beyond * beyond < 40f) z = ring * exp(-beyond * beyond)
            }
            if (rho < 1f && tall > 0f) {
                val d = sx * sx + sy * sy
                z += tall * exp(-crown * d - shoulder * d * d) * edges[sum]
            }
            height[at] = z
        }
    }

    /** How far light of each colour is carried along a slope, for every slope there is. */
    private fun bends(dispersion: Float) {
        for (step in 0 until Bends) {
            val slope = step * SteepestSlope / (Bends - 1)
            val squared = slope * slope
            val up = 1f / sqrt(1f + squared)
            val spread = 0.0044f * dispersion * squared / (squared + 0.81f)
            for (wave in 0 until Waves) {
                val eta = 1f / (Glass + spread * Spectrum.pull[wave])
                val c = (eta * up - sqrt(1f - eta * eta * (1f - up * up))) * up
                bend[step * Waves + wave] = -c / (eta - c)
            }
        }
    }

    private fun row(out: IntArray, y: Int, left: Int, right: Int) {
        val fromMiddle = y + 0.5f - h / 2f
        val inLens = abs(fromMiddle) < box
        val from = if (inLens) (w / 2 - box).coerceAtLeast(left) else right
        val to = if (inLens) (w - w / 2 + box).coerceAtMost(right) else right
        flat(out, y, left, from)
        if (inLens) {
            glass(out, y, from, to)
            flat(out, y, to, right)
        }
    }

    /** Where the lens doesn't reach. */
    private fun flat(out: IntArray, y: Int, from: Int, to: Int) {
        val oy = (h / 2f - y - 0.5f) / unit
        val downCells = oy / Cell + 0.5f + up
        val row = floor(downCells).toInt()
        val fy = downCells - row - 0.5f
        for (x in from until to) {
            val ox = (x + 0.5f - w / 2f) / unit
            val away = ox * ox + oy * oy
            val shade = (away / farthest * Shades).toInt()
            val grain = Grain[(y and 63) * 64 + (x and 63)]
            val alongCells = ox / Cell + 0.5f + across
            val column = alongCells.toInt()
            val at = row * columns + column
            if (strong[at] > 0f) {
                val fx = alongCells - column - 0.5f
                val spot = sqrt(fx * fx + fy * fy)
                val disc = disc(spot - reach[at])
                if (disc > 0f) {
                    val lit = disc * lit(at, ox, oy)
                    if (lit > 0f) {
                        out[y * w + x] = graded(
                            (velvet[shade * 3] + ink[at * 3] * lit) * Through,
                            (velvet[shade * 3 + 1] + ink[at * 3 + 1] * lit) * Through,
                            (velvet[shade * 3 + 2] + ink[at * 3 + 2] * lit) * Through,
                            away, grain,
                        )
                        continue
                    }
                }
            }
            out[y * w + x] = packed(velvetShown[shade * 3], velvetShown[shade * 3 + 1], velvetShown[shade * 3 + 2], grain)
        }
    }

    /** Dots show once the light has got to them, and inside the lens from the start. */
    private fun lit(at: Int, x: Float, y: Float): Float {
        val seen = passed[at]
        return if (seen >= 1f) 1f else max(seen, 1f - smooth(0.94f, 1f, sqrt(x * x + y * y) / radius))
    }

    /** Through the lens: every pixel sees the floor from somewhere else, and each colour from its own place. */
    private fun glass(out: IntArray, y: Int, from: Int, to: Int) {
        val oy = (h / 2f - y - 0.5f) / unit
        val j = (abs(y + 0.5f - h / 2f) + (h % 2) * 0.5f + 0.01f).toInt() + 1
        val signY = if (oy < 0f) -1f else 1f
        val slopes = unit / 2f
        for (x in from until to) {
            val ox = (x + 0.5f - w / 2f) / unit
            val i = (abs(x + 0.5f - w / 2f) + (w % 2) * 0.5f + 0.01f).toInt() + 1
            val cell = j * quarter + i
            if (rim[cell] > limit) {
                flat(out, y, x, x + 1)
                continue
            }
            val signX = if (ox < 0f) -1f else 1f
            var gx = (height[cell + 1] - height[cell - 1]) * slopes * signX
            var gy = (height[cell + quarter] - height[cell - quarter]) * slopes * signY
            var steep = sqrt(gx * gx + gy * gy)
            if (steep > SteepestSlope) {
                gx *= SteepestSlope / steep
                gy *= SteepestSlope / steep
                steep = SteepestSlope
            }
            val bin = (steep * ((Bends - 1) / SteepestSlope) + 0.5f).toInt() * Waves
            val carry = height[cell] + 1f
            val grain = Grain[(y and 63) * 64 + (x and 63)]
            val apart = abs(bend[bin + Waves - 1] - bend[bin]) * carry * steep * unit
            // All of the spectrum along the rim, where a few of its colours each would speckle.
            val samples = if (apart < 0.8f) 1 else if (apart < 3f) 4 else if (steep < 0.9f) 8 else Waves
            val stride = Waves / samples
            val first = if (samples == 1) Waves / 2 else (grain * stride).toInt()
            val middle = carry * bend[bin + Waves / 2]
            val mx = ox + gx * middle
            val my = oy + gy * middle
            val shade = ((mx * mx + my * my) / farthest * Shades).toInt().coerceAtMost(Shades - 1) * 3
            var r = 0f; var g = 0f; var b = 0f
            var nr = 0f; var ng = 0f; var nb = 0f
            for (sample in 0 until samples) {
                val wave = first + sample * stride
                val away = carry * bend[bin + wave]
                val qx = ox + gx * away
                val qy = oy + gy * away
                var sr = velvet[shade]
                var sg = velvet[shade + 1]
                var sb = velvet[shade + 2]
                val alongCells = qx / Cell + 0.5f + across
                val downCells = qy / Cell + 0.5f + up
                val column = alongCells.toInt()
                val row = downCells.toInt()
                val at = row * columns + column
                if (strong[at] > 0f) {
                    val fx = alongCells - column - 0.5f
                    val fy = downCells - row - 0.5f
                    val disc = disc(sqrt(fx * fx + fy * fy) - reach[at])
                    if (disc > 0f) {
                        val lit = disc * lit(at, qx, qy)
                        sr += ink[at * 3] * lit
                        sg += ink[at * 3 + 1] * lit
                        sb += ink[at * 3 + 2] * lit
                    }
                }
                if (melted[at] > 0f) {
                    val u = (qx - markLeft) / markWide
                    val v = (markTop - qy) / markWide
                    val px = u * markSide - 0.5f
                    val py = v * markSide - 0.5f
                    if (px >= 0f && py >= 0f && px < markSide - 1 && py < markSide - 1) {
                        val ix = px.toInt()
                        val iy = py.toInt()
                        val ax = px - ix
                        val ay = py - iy
                        val a = (1f - ax) * (1f - ay)
                        val c = ax * (1f - ay)
                        val d = (1f - ax) * ay
                        val e = ax * ay
                        val p = (iy * markSide + ix) * 4
                        val q = p + markSide * 4
                        val cover = mark[p + 3] * a + mark[p + 7] * c + mark[q + 3] * d + mark[q + 7] * e
                        if (cover > 0f) {
                            val much = melted[at]
                            val line = (u - (1f - v) * 0.45f - sheen) / 0.07f
                            val gleam = if (line * line < 12f) 0.26f * exp(-line * line) * cover else 0f
                            val under = 1f - cover * much
                            sr = sr * under + (mark[p] * a + mark[p + 4] * c + mark[q] * d + mark[q + 4] * e + gleam) * much
                            sg = sg * under + (mark[p + 1] * a + mark[p + 5] * c + mark[q + 1] * d + mark[q + 5] * e + gleam * 0.86f) * much
                            sb = sb * under + (mark[p + 2] * a + mark[p + 6] * c + mark[q + 2] * d + mark[q + 6] * e + gleam * 0.66f) * much
                        }
                    }
                }
                if (samples == 1) {
                    r = sr; g = sg; b = sb
                    nr = 1f; ng = 1f; nb = 1f
                } else {
                    val wr = Spectrum.red[wave]
                    val wg = Spectrum.green[wave]
                    val wb = Spectrum.blue[wave]
                    r += sr * wr; g += sg * wg; b += sb * wb
                    nr += wr; ng += wg; nb += wb
                }
            }
            r /= nr; g /= ng; b /= nb
            val lowest = min(r, min(g, b))
            if (lowest < 0f) {
                val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
                val pull = if (lum > 0f) lum / (lum - lowest) else 0f
                val from0 = if (lum > 0f) lum else 0f
                r = from0 + (r - lum) * pull
                g = from0 + (g - lum) * pull
                b = from0 + (b - lum) * pull
            }
            val upright = 1f / sqrt(1f + steep * steep)
            val glance = 1f - upright
            val mirror = Bounce + (1f - Bounce) * glance * glance * glance * glance * glance
            val studio = if (steep < 0.36f) 0f else studio(-gx * upright, -gy * upright, upright) * mirror
            val seen = graded(r * (1f - mirror) + studio, g * (1f - mirror) + studio * 0.88f, b * (1f - mirror) + studio * 0.74f, ox * ox + oy * oy, grain)
            // The lens's own edge, softened over a pixel.
            val inside = (1f - rim[cell]) * radius * unit
            if (inside > -1.5f && inside < 1f) {
                flat(out, y, x, x + 1)
                out[y * w + x] = Velvet.between(out[y * w + x], seen, max(0f, inside))
            } else {
                out[y * w + x] = seen
            }
        }
    }

    /** The lamps a slope facing ([nx], [ny], [nz]) mirrors: a tall one to the left, a fainter one right, light walls. */
    private fun studio(nx: Float, ny: Float, nz: Float): Float {
        val rz = 2f * nz * nz - 1f
        if (rz <= 0f) return 0f
        val sx = 2f * nz * nx / max(rz, 0.05f)
        val sy = 2f * nz * ny / max(rz, 0.05f)
        val key = 1f - smooth(0f, 0.3f, hypot(max(abs(sx + 1.5f) - 0.25f, 0f), max(abs(sy - 0.1f) - 0.55f, 0f)))
        val fill = 1f - smooth(0f, 0.4f, hypot(max(abs(sx - 1.8f) - 0.2f, 0f), max(abs(sy + 0.2f) - 0.7f, 0f)))
        return 4f * (key + 0.25f * fill) + 6f * smooth(1.2f, 4f, hypot(sx, sy))
    }

    private fun graded(red: Float, green: Float, blue: Float, away: Float, grain: Float): Int {
        val much = fade * (1f - 0.25f * away * unit * unit / (h.toFloat() * h))
        val lum = (0.2126f * red + 0.7152f * green + 0.0722f * blue) * much
        return packed(shown(lum + (red * much - lum) * Saturation), shown(lum + (green * much - lum) * Saturation), shown(lum + (blue * much - lum) * Saturation), grain)
    }

    /** Linear light as the level a display takes, 0 to 255, with a shoulder instead of a hard white. */
    private fun shown(light: Float): Float {
        if (light <= 0f) return 0f
        val c = if (light > 0.8f) 0.8f + (light - 0.8f) / (1f + (light - 0.8f) * 5f) else light
        return Levels[(c * (Levels.size - 1) + 0.5f).toInt()]
    }

    private fun packed(r: Float, g: Float, b: Float, grain: Float): Int =
        (min(255, (r + grain).toInt()) shl 16) or (min(255, (g + grain).toInt()) shl 8) or min(255, (b + grain).toInt())

    override fun close() = crew.close()

    /** A few threads that share out the rows of a frame and are gone with the film. */
    private class Crew : AutoCloseable {
        private val size = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 6)
        private val hands = Executors.newFixedThreadPool(size) { 
            // Behind the app itself, which is being built meanwhile.
            Thread(it, "exhale-launch-film").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY + 1
            }
        }

        fun each(count: Int, work: (Int) -> Unit) {
            val next = AtomicInteger()
            val left = CountDownLatch(size)
            repeat(size) {
                hands.execute {
                    try {
                        while (true) {
                            val from = next.getAndAdd(Share)
                            if (from >= count) break
                            for (i in from until min(count, from + Share)) work(i)
                        }
                    } finally {
                        left.countDown()
                    }
                }
            }
            left.await()
        }

        override fun close() = hands.shutdownNow().let { }
    }

    /** The eye's answer to each wavelength, and how much more or less than yellow light the glass turns it. */
    private object Spectrum {
        val pull = FloatArray(Waves) { val l = length(it); 1f / (l * l) - 1f / (0.5893f * 0.5893f) }
        val red = FloatArray(Waves)
        val green = FloatArray(Waves)
        val blue = FloatArray(Waves)

        init {
            for (i in 0 until Waves) {
                val l = length(i) * 1000f
                val x = 1.056f * bell(l, 599.8f, 37.9f, 31.0f) + 0.362f * bell(l, 442.0f, 16.0f, 26.7f) - 0.065f * bell(l, 501.1f, 20.4f, 26.2f)
                val y = 0.821f * bell(l, 568.8f, 46.9f, 40.5f) + 0.286f * bell(l, 530.9f, 16.3f, 31.1f)
                val z = 1.217f * bell(l, 437.0f, 11.8f, 36.0f) + 0.681f * bell(l, 459.0f, 26.0f, 13.8f)
                red[i] = 3.2406f * x - 1.5372f * y - 0.4986f * z
                green[i] = -0.9689f * x + 1.8758f * y + 0.0415f * z
                blue[i] = 0.0557f * x - 0.2040f * y + 1.0570f * z
            }
        }

        private fun length(wave: Int) = 0.38f + 0.34f * (wave + 0.5f) / Waves
        private fun bell(x: Float, middle: Float, below: Float, above: Float): Float {
            val t = (x - middle) / if (x < middle) below else above
            return exp(-0.5f * t * t)
        }
    }

    companion object {
        /** A frame where the mark has fully formed, shown alone when motion is reduced. */
        const val Settled = 1.0f

        /** When the app starts to come through, as the lens begins to drain, and when there is nothing left to see. */
        const val ExitAt = 1.1f
        const val Duration = 1.465f

        /** The film is black up to here. */
        const val FirstLight = 0.04f

        /** When the light has run off the edges and the sheen has crossed the mark. */
        const val LightOut = 1.24f

        /** Film seconds to a real one. */
        const val Speed = 1.05f

        private const val Ground = 0x21050C

        /** Half the window's height in world units: a little more room round the lens than it needs. */
        private const val ViewHalf = 1.12f
        private const val Cell = 0.0150f
        private const val Margin = 0.5f

        /** How much of its place the mark has to cover for a dot to be the mark's own. */
        private const val Inked = 0.34f

        /** Half the widest gap in the mark, in dots. */
        private const val Gap = 6
        private const val Middle = -0.01f
        private const val SlotX = -0.0143f
        private const val SlotY = -0.0038f
        private const val SlotWide = 0.56f
        private const val SlotTall = 0.624f

        /** The furthest the lens and the ring that runs off it ever get. */
        private const val LensReach = 0.92f
        private const val RingWide = 0.02f
        private const val GlowReach = 1.45f
        private const val Glass = 1.47f
        private const val SteepestSlope = 1.4f
        private const val Saturation = 1.15f

        /** What glass throws back of light that falls straight on it, and what it lets through. */
        private const val Bounce = 0.0362f
        private const val Through = 1f - Bounce
        private const val Bends = 768

        /** Entries for the outline, and how many of them there are to one. */
        private const val Sums = 65_536
        private const val SumSteps = 8_192f
        private const val Waves = 32
        private const val Shades = 4096
        private const val Share = 12

        private val Levels = FloatArray(16_384) {
            val c = it / 16_383f
            255f * if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f
        }

        /** Less than one level of noise, which keeps the velvet's slow falls from showing as steps. */
        private val Grain = kotlin.random.Random(41).let { random -> FloatArray(64 * 64) { random.nextFloat() * 0.98f + 0.01f } }

        private fun linear(level: Int): Float {
            val c = level / 255f
            return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
        }

        private fun smooth(from: Float, to: Float, x: Float): Float {
            if (x <= from) return 0f
            if (x >= to) return 1f
            val u = (x - from) / (to - from)
            return u * u * (3f - 2f * u)
        }

        /** A dot's own soft edge, [past] it by so much. */
        private fun disc(past: Float): Float {
            if (past >= 0.07f) return 0f
            if (past <= -0.07f) return 1f
            val u = past * (1f / 0.14f) + 0.5f
            return 1f - u * u * (3f - 2f * u)
        }

        private fun noise(x: Float, y: Float): Float {
            fun fract(v: Float) = v - floor(v)
            val a = fract(x * 0.1031f)
            val b = fract(y * 0.1031f)
            val d = a * (b + 33.33f) + b * (a + 33.33f) + a * (a + 33.33f)
            return fract((a + b + 2f * d) * (a + d))
        }

        /** Ivory and champagne in the middle of a flake, blush along its arms, pink at their tips. */
        private fun tone(ivory: Boolean, out: Float): Int {
            val core = if (ivory) 0xFFF1DE else 0xFFE0AE
            return when {
                out < 0.36f -> core
                out < 0.62f -> Velvet.between(core, 0xFF93A6, (out - 0.36f) / 0.26f)
                else -> Velvet.between(0xFF93A6, 0xE85A74, (out - 0.62f) / 0.38f)
            }
        }

        private fun pixels(picture: Image, w: Int, h: Int): IntArray = Bitmap().use { bitmap ->
            bitmap.allocPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.PREMUL))
            check(picture.scalePixels(bitmap.peekPixels()!!, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), false))
            IntArray(w * h).also { com.sun.jna.Pointer(bitmap.peekPixels()!!.addr).read(0L, it, 0, it.size) }
        }
    }

    /** The phone's own curves. */
    private object Film {
        val radius = Curve(0.05f, 0.1f, 0.12f, 0.29f, 0.21f, 0.415f, 0.42f, 0.478f, 0.75f, 0.526f, 1.17f, 0.54f)
        val height = Curve(0.05f, 0f, 0.12f, 0.1f, 0.21f, 0.1507f, 0.45f, 0.1796f, 0.75f, 0.2432f, 1f, 0.245f, 1.15f, 0.22f, 1.3f, 0.022f)
        val morph = Curve(0.28f, 0f, 0.45f, 1f, 1.05f, 1f, 1.4f, 0f)
        val settle = Curve(0.21f, 0f, 0.6f, 0.7379f, 1f, 1f)
        val fade = Curve(0.04f, 0f, 0.25f, 1f)
        val ring = Curve(0.1f, 0f, 0.2f, 0.012f, 0.3f, 0.008f, 0.42f, 0f, 0.5f, 0f, 0.62f, 0.012f, 0.85f, 0.008f, 1f, 0f)
        val ringReach = Curve(0.1f, 0.05f, 0.42f, 0.05f, 0.55f, 0.03f, 0.63f, 0.07f, 0.8f, 0.16f, 1f, 0.26f)
        val front = Curve(0.10f, 0f, 0.30f, 0.55f, 0.60f, 1.05f, 1.20f, 2.70f)
        val melt = Curve(0.34f, 0f, 0.50f, 0.16f, 0.78f, 0.62f, 0.90f, 0.80f)
        val warmth = Curve(0.05f, 0f, 0.35f, 0.55f, 0.80f, 1f)
        val sheen = Curve(0.80f, -0.70f, 1.22f, 1.35f)
        val colour = Curve(0.10f, 0.13f, 0.21f, 0.42f, 0.50f, 0.42f, 0.85f, 0.15f)
    }

    /** A smooth line through time and value pairs that never overshoots them, held flat outside. */
    private class Curve(vararg keys: Float) {
        private val t = FloatArray(keys.size / 2) { keys[it * 2] }
        private val v = FloatArray(keys.size / 2) { keys[it * 2 + 1] }
        private val m = FloatArray(t.size)

        init {
            val secant = FloatArray(t.size - 1) { (v[it + 1] - v[it]) / (t[it + 1] - t[it]) }
            for (i in 1 until t.size - 1) m[i] = (secant[i - 1] + secant[i]) / 2f
            for ((i, s) in secant.withIndex()) {
                if (s == 0f) {
                    m[i] = 0f
                    m[i + 1] = 0f
                    continue
                }
                val a = max(0f, m[i] / s)
                val b = max(0f, m[i + 1] / s)
                if (a == 0f) m[i] = 0f
                if (b == 0f) m[i + 1] = 0f
                val length = hypot(a, b)
                if (length > 3f) {
                    m[i] = 3f * a * s / length
                    m[i + 1] = 3f * b * s / length
                }
            }
        }

        fun at(x: Float): Float {
            if (x <= t[0]) return v[0]
            if (x >= t.last()) return v.last()
            var i = 0
            while (x > t[i + 1]) i++
            val dt = t[i + 1] - t[i]
            val u = (x - t[i]) / dt
            val u2 = u * u
            val u3 = u2 * u
            return (2 * u3 - 3 * u2 + 1) * v[i] + (u3 - 2 * u2 + u) * dt * m[i] + (-2 * u3 + 3 * u2) * v[i + 1] + (u3 - u2) * dt * m[i + 1]
        }
    }
}
