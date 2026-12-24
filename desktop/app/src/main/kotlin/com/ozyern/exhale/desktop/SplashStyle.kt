/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import androidx.compose.ui.graphics.toArgb
import com.ozyern.exhale.desktop.data.AccentPalettes
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.ThemeDoomsday
import com.ozyern.exhale.desktop.data.ThemeFruitcake
import com.ozyern.exhale.desktop.ui.AppleColors
import com.ozyern.exhale.desktop.ui.Velvet
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color4f
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.ColorMatrix
import org.jetbrains.skia.Data
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface
import org.jetbrains.skia.TextLine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** A theme's own launch. Times are milliseconds since it began. */
internal abstract class SplashStyle {
    /** The one colour the window has before there is anything to draw with. */
    abstract val fill: Int

    /** How long it takes to have been seen once. */
    abstract val shownMs: Float
    abstract val exitMs: Float

    /** How far from the middle anything that moves is drawn, in dp. */
    abstract val reach: Float

    /** What lies still behind it, over the whole window. */
    open fun ground(canvas: Canvas, w: Float, h: Float) {
        canvas.drawPaint(solid(1f, fill))
    }

    /** A style that is a film of its own, [w] by [h] pixels, instead of a ground and a middle. */
    open fun film(w: Int, h: Int): KnitFilm? = null

    /** [exit] is how far it has gone away, 0 to 1. */
    abstract fun draw(canvas: Canvas, cx: Float, cy: Float, dp: Float, t: Float, exit: Float, still: Boolean)

    companion object {
        /** The saved theme's, read once: before the first pixel, and the same to the last. */
        val current: SplashStyle by lazy {
            val settings = AppSettings.current
            when (settings.theme) {
                ThemeDoomsday -> DoomsdaySplash
                ThemeFruitcake -> FruitcakeSplash(settings.pureBlack)
                else -> {
                    val accent = AccentPalettes.byId(settings.accent)
                    AccentSplash((if (accent.id == "default") AppleColors.Accent else accent.primary).toArgb() and 0xFFFFFF)
                }
            }
        }
    }
}

private fun picture(path: String): Image = Image.makeFromEncoded(SplashStyle::class.java.getResourceAsStream(path)!!.use { it.readAllBytes() })
private fun gradient(vararg colors: Int) = Gradient(Gradient.Colors(Array(colors.size) { Color4f(colors[it]) }, null, FilterTileMode.CLAMP), Gradient.Interpolation())
private fun argb(alpha: Float, rgb: Int) = ((alpha.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or rgb
private fun solid(alpha: Float, rgb: Int) = Paint().apply { color = argb(alpha, rgb) }
private fun phase(t: Float, start: Float, end: Float) = ((t - start) / (end - start)).coerceIn(0f, 1f)
private fun inOutCubic(x: Float) = if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
private fun outBack(x: Float): Float = 1f + 2.70158f * (x - 1f).pow(3) + 1.70158f * (x - 1f).pow(2)

/** cubic-bezier(0.22, 1, 0.36, 1): away at once, and a long time settling. */
private fun settle(x: Float): Float {
    if (x <= 0f) return 0f
    if (x >= 1f) return 1f
    var u = x
    repeat(6) {
        val v = 1f - u
        val slope = 3f * v * v * 0.22f + 6f * v * u * 0.14f + 3f * u * u * 0.64f
        u = (u - (3f * v * v * u * 0.22f + 3f * v * u * u * 0.36f + u * u * u - x) / slope.coerceAtLeast(1e-3f)).coerceIn(0f, 1f)
    }
    return 1f - (1f - u).pow(3)
}

/** Light across what is already in the layer, corner to corner. */
private fun sweep(canvas: Canvas, bounds: Rect, at: Float, strength: Float, color: Int) {
    if (at <= 0f || at >= 1f) return
    val band = bounds.width * 0.30f
    val x = bounds.left - band * 1.6f + (bounds.width + band * 3.2f) * inOutCubic(at)
    Shader.makeLinearGradient(x - band, bounds.top, x + band, bounds.top + band * 1.1f, gradient(argb(0f, color), argb(strength, color), argb(0f, color))).use { shader ->
        Paint().use {
            it.shader = shader
            it.blendMode = BlendMode.SRC_ATOP
            canvas.drawRect(bounds, it)
        }
    }
}

private fun Canvas.saveFaded(bounds: Rect, alpha: Int) {
    Paint().use {
        it.alpha = alpha
        saveLayer(bounds, it)
    }
}

private val Smooth = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)

/** The app's name with its letters drawing together, [settled] from 0 to 1. */
private class Wordmark {
    private val font = Data.makeFromBytes(SplashStyle::class.java.getResourceAsStream("/font/inter_semibold.ttf")!!.use { it.readAllBytes() })
        .let { FontMgr.default.makeFromData(it) }
    private var lines = emptyList<TextLine>()
    private var size = 0f

    fun draw(canvas: Canvas, cx: Float, baseline: Float, dp: Float, settled: Float, shader: Shader?, color: Int, alpha: Float) {
        if (alpha <= 0f) return
        if (size != dp) {
            size = dp
            val face = Font(font, 25f * dp).apply { isSubpixel = true }
            lines = "Exhale".map { TextLine.make(it.toString(), face) }
        }
        val space = (5.4f - 4.4f * settled) * dp
        var x = cx - (lines.sumOf { it.width.toDouble() }.toFloat() + space * (lines.size - 1)) / 2f
        Paint().use { paint ->
            paint.color = argb(1f, color)
            paint.shader = shader
            paint.alpha = (alpha * 255).roundToInt()
            for (line in lines) {
                canvas.drawTextLine(line, x, baseline, paint)
                x += line.width + space
            }
        }
    }
}

/** Fruitcake: a film in dots over the whole window, out of the plain colour of its ground. */
private class FruitcakeSplash(private val pureBlack: Boolean) : SplashStyle() {
    override val fill = if (pureBlack) 0x000000 else KnitFilm.Ground
    override val shownMs = 0f
    override val exitMs = 480f
    override val reach = 0f

    override fun film(w: Int, h: Int) = picture("/artwork/fruitcake_mark.webp").use { KnitFilm(w, h, pureBlack, it) }

    override fun draw(canvas: Canvas, cx: Float, cy: Float, dp: Float, t: Float, exit: Float, still: Boolean) = Unit
}

/** Every other look: the mark in glass of the accent in use, a breath of its light, and the name. */
private class AccentSplash(private val accent: Int) : SplashStyle() {
    private val mark by lazy { picture("/artwork/splash_exhale.png") }
    private val name by lazy { Wordmark() }

    /** The mark is cast in gold: its light becomes the accent's, and its highlights stay white. */
    private val tint by lazy {
        fun row(channel: Int): FloatArray {
            val c = channel / 255f
            return floatArrayOf(0.34f * c, 0.80f * c, 0.95f - 0.35f * c, 0f, 0f)
        }
        val alpha = floatArrayOf(0f, 0f, 0f, 1f, 0f)
        ColorFilter.makeMatrix(ColorMatrix(row(accent shr 16 and 0xFF) + row(accent shr 8 and 0xFF) + row(accent and 0xFF) + alpha))
    }

    override val fill = 0x000000
    override val shownMs = 900f
    override val exitMs = 300f
    override val reach = 240f

    override fun draw(canvas: Canvas, cx: Float, cy: Float, dp: Float, t: Float, exit: Float, still: Boolean) {
        val arrived = if (still) 1f else settle(phase(t, 40f, 620f))
        val seen = if (still) 1f else phase(t, 40f, 280f)
        val middle = cy - 18f * dp
        val glow = 170f * dp * (0.5f + 0.5f * arrived)
        Shader.makeRadialGradient(cx, middle, glow, gradient(argb(0.20f * seen, accent), argb(0.06f * seen, accent), argb(0f, accent))).use { shader ->
            Paint().use {
                it.shader = shader
                it.isDither = true
                canvas.drawCircle(cx, middle, glow, it)
            }
        }
        // The mark has room around it in its picture.
        val half = 128f * dp * (0.88f + 0.12f * arrived)
        val bounds = Rect.makeLTRB(cx - half, middle - half, cx + half, middle + half)
        canvas.saveFaded(bounds, (seen * 255).roundToInt())
        Paint().use {
            it.colorFilter = tint
            canvas.drawImageRect(mark, Rect.makeWH(mark.width.toFloat(), mark.height.toFloat()), bounds, Smooth, it, true)
        }
        if (!still) sweep(canvas, Rect.makeLTRB(cx - half * 0.45f, middle - half * 0.45f, cx + half * 0.45f, middle + half * 0.45f), phase(t, 400f, 860f), 0.55f, 0xFFFFFF)
        canvas.restore()
        name.draw(canvas, cx, middle + 100f * dp, dp, if (still) 1f else settle(phase(t, 280f, 860f)), null, 0xF5F5F7, if (still) 1f else phase(t, 280f, 580f))
    }
}

/**
 * The launch animation, the phone's: motes drift in and gather, the mark springs up where they meet, a
 * shine crosses it, and it shrinks away as the app shows through. While the app is still loading the mark
 * stays, glowing slowly, with a shine every so often.
 */
private object DoomsdaySplash : SplashStyle() {
    private class Mote(val angle: Float, val distance: Float, val size: Float, val delay: Float, val swirl: Float)

    private val motes = Random(7).let { random ->
        List(42) {
            Mote(
                angle = random.nextFloat() * 2f * PI.toFloat(),
                distance = 1.6f + random.nextFloat() * 2.4f,
                size = 1.2f + random.nextFloat() * 2.2f,
                delay = random.nextFloat() * 160f,
                swirl = (random.nextFloat() - 0.5f) * 1.4f,
            )
        }
    }
    private val mark: Image by lazy { emblem() }

    /** The hall's own emblem, lifted off the dark tile it is painted on. */
    private fun emblem(): Image = picture("/artwork/welcome_icon_doomsday.webp").use { tile ->
        val side = tile.width
        Surface.makeRasterN32Premul(side, side).use { surface ->
            surface.canvas.drawImage(tile, 0f, 0f)
            val stops = Velvet.gradient(0f to argb(1f, 0), 0.60f to argb(1f, 0), 1f to argb(0f, 0))
            Shader.makeRadialGradient(side / 2f, side / 2f, side * 0.48f, stops).use { shader ->
                Paint().use {
                    it.shader = shader
                    it.blendMode = BlendMode.DST_IN
                    surface.canvas.drawPaint(it)
                }
            }
            surface.makeImageSnapshot()
        }
    }

    private const val Green = 0x3FBF4A
    private const val GreenLight = 0xC8F56A
    private const val LogoStart = 300f
    private const val LogoEnd = 750f
    private const val ShineStart = 700f
    private const val ShineMs = 350f
    private const val ShineEveryMs = 1_700f

    override val fill = 0x000000
    override val shownMs = 1_050f
    override val exitMs = 450f
    override val reach = 240f

    private const val Radius = 56f

    /** How much of its picture the mark fills. */
    private const val MarkFill = 0.56f

    override fun draw(canvas: Canvas, cx: Float, cy: Float, dp: Float, t: Float, exit: Float, still: Boolean) {
        val r0 = Radius * dp
        if (!still) {
            Paint().use { paint ->
                for (m in motes) {
                    val p = phase(t, m.delay, 550f)
                    if (p <= 0f || p >= 1f) continue
                    val e = inOutCubic(p)
                    val d = r0 * m.distance * (1f - e)
                    val a = m.angle + m.swirl * (1f - e)
                    val alpha = sin(PI.toFloat() * p).coerceIn(0f, 1f) * 0.9f
                    val x = cx + cos(a) * d
                    val y = cy + sin(a) * d
                    paint.color = argb(alpha * 0.35f, Green)
                    canvas.drawCircle(x, y, m.size * dp * 2.6f, paint)
                    paint.color = argb(alpha, GreenLight)
                    canvas.drawCircle(x, y, m.size * dp, paint)
                }
            }
        }

        val shrink = if (still) 0f else exit * exit * exit
        val scale = (if (still) 1f else outBack(phase(t, LogoStart, LogoEnd))) * (1f - shrink)
        if (scale <= 0.001f) return
        val shine = if (still || t < ShineStart) 0f else ((t - ShineStart) % ShineEveryMs / ShineMs).takeIf { it < 1f } ?: 0f
        val breath = if (still || t < shownMs) 0f else 0.06f * (1f - cos((t - shownMs) / 1_700f * 2f * PI.toFloat()))

        val glow = (0.22f + breath + 0.18f * sin(PI.toFloat() * shine)) * (1f - shrink)
        val glowRadius = r0 * 2.2f * scale.coerceAtLeast(0.3f)
        Shader.makeRadialGradient(cx, cy, glowRadius, gradient(argb(glow, Green), argb(0f, Green))).use { shader ->
            Paint().use { paint ->
                paint.shader = shader
                canvas.drawCircle(cx, cy, glowRadius, paint)
            }
        }

        val half = r0 / MarkFill * scale
        val bounds = Rect.makeLTRB(cx - half, cy - half, cx + half, cy + half)
        // The mark, then a gloss and the shine on its own pixels only.
        canvas.saveLayer(bounds, null)
        Paint().use { paint ->
            paint.alpha = ((if (still) 1f else phase(t, LogoStart, LogoStart + 160f)) * (if (still) 1f - exit else 1f) * 255).roundToInt()
            canvas.drawImageRect(mark, Rect.makeWH(mark.width.toFloat(), mark.height.toFloat()), bounds, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), paint, true)
        }
        if (shine > 0f) {
            val band = half * 0.7f
            val x = bounds.left - band + (half * 2f + band * 2f) * inOutCubic(shine)
            Shader.makeLinearGradient(
                x - band, bounds.top, x + band, bounds.top + band * 0.6f,
                gradient(0x00FFFFFF, argb(0.75f, 0xFFFFFF), 0x00FFFFFF),
            ).use { shader ->
                Paint().use { paint ->
                    paint.shader = shader
                    paint.blendMode = BlendMode.SRC_ATOP
                    canvas.drawRect(bounds, paint)
                }
            }
        }
        canvas.restore()
    }
}
