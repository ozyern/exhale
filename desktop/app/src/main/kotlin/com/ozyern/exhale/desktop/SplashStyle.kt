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
import com.ozyern.exhale.desktop.ui.DotField
import com.ozyern.exhale.desktop.ui.Motif
import com.ozyern.exhale.desktop.ui.SnowSprite
import com.ozyern.exhale.desktop.ui.Velvet
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color4f
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.ColorMatrix
import org.jetbrains.skia.Data
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.Image
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface
import org.jetbrains.skia.TextLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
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

/**
 * Fruitcake: the app's icon comes up on cranberry velvet and a knitted star lights from behind it, dot by dot,
 * out to a ring of smaller flakes. One sheen crosses the icon, and the name comes in underneath.
 */
private class FruitcakeSplash(private val pureBlack: Boolean) : SplashStyle() {
    private class Speck(val x: Float, val y: Float, val sprite: SnowSprite, val radius: Float, val alpha: Float, val fall: Float, val sway: Float, val phase: Float)

    private val specks = Random(12).let { r ->
        List(18) { i ->
            val near = i % 9 == 0
            val mid = i % 3 == 1
            Speck(
                x = (r.nextFloat() - 0.5f) * 1.9f, y = (r.nextFloat() - 0.6f) * 1.8f,
                sprite = if (near) SnowSprite.Near else if (!mid) SnowSprite.Far else if (r.nextFloat() < 0.4f) SnowSprite.Ember else SnowSprite.Mid,
                radius = if (near) 11f + r.nextFloat() * 6f else if (mid) 6f + r.nextFloat() * 3.5f else 2.8f + r.nextFloat() * 1.6f,
                alpha = if (near) 0.24f else if (mid) 0.90f else 0.70f,
                fall = (if (near) 26f else if (mid) 18f else 10f) * (0.8f + r.nextFloat() * 0.4f), sway = 4f + r.nextFloat() * 7f, phase = r.nextFloat() * 6.28f,
            )
        }
    }
    private val mark by lazy { picture("/exhale.png") }
    private val name by lazy { Wordmark() }

    /** Laid out around its own middle, which goes behind the icon's. */
    private var knit: DotField? = null

    private fun knit(dp: Float): DotField = knit ?: run {
        val pitch = (DotField.PitchDp * dp).roundToInt()
        val side = pitch * (2 * Ring + 1f)
        fun flake(motif: Motif, x: Int, y: Int, strength: Float) = DotField.Flake(motif, Ring + x, Ring + y, strength)
        val flakes = buildList {
            add(flake(Motif.rose(12), 0, 0, 1f))
            for (x in listOf(-1, 1)) for (y in listOf(-1, 1)) add(flake(Motif.Star, x * 21, y * 21, 0.80f))
            for (s in listOf(-1, 1)) {
                add(flake(Motif.Star, s * 28, 0, 0.72f))
                add(flake(Motif.Star, 0, s * 28, 0.72f))
            }
        }
        DotField(side, side, dp, flakes).also { knit = it }
    }

    override val fill = if (pureBlack) 0x000000 else 0x0C0305
    override val shownMs = 1_050f
    override val exitMs = 320f
    override val reach = 330f

    override fun ground(canvas: Canvas, w: Float, h: Float) = if (pureBlack) super.ground(canvas, w, h) else Velvet.paint(canvas, w, h, 1f)

    override fun draw(canvas: Canvas, cx: Float, cy: Float, dp: Float, t: Float, exit: Float, still: Boolean) {
        val open = if (still) 1f else settle(phase(t, 0f, 1_000f))
        // The icon and the name are centred as one.
        val middle = cy - 24f * dp
        Velvet.glow(canvas, cx, middle, 270f * dp * (0.40f + 0.60f * open), 0xA3142C, 0.40f * open, BlendMode.SCREEN)
        Velvet.glow(canvas, cx, middle, 130f * dp * (0.40f + 0.60f * open), Amber, 0.20f * open, BlendMode.SCREEN)
        snowflakes(canvas, cx, middle, dp, if (still) Float.MAX_VALUE else 40f + 330f * phase(t, 140f, 980f))

        if (!still) {
            val seconds = t / 1000f
            Paint().use { paint ->
                for (speck in specks) {
                    val x = speck.x * 290f + sin(seconds * 1.1f + speck.phase) * speck.sway
                    val y = speck.y * 290f + seconds * speck.fall
                    val far = hypot(x, y)
                    // Clear of the icon and the name, and gone before the edge of what is drawn.
                    val shown = open * phase(far, 72f, 104f) * (1f - phase(far, 240f, 305f))
                    if (shown <= 0f) continue
                    paint.alpha = (255f * speck.alpha * shown).roundToInt()
                    speck.sprite.stamp(canvas, cx + x * dp, cy + y * dp, speck.radius * dp, paint)
                }
            }
        }

        val arrived = if (still) 1f else settle(phase(t, 60f, 700f))
        val half = 47f * dp * (0.88f + 0.12f * arrived)
        icon(canvas, cx, middle, half, dp, if (still) 1f else phase(t, 60f, 300f), if (still) 0f else phase(t, 440f, 960f))

        val shown = if (still) 1f else phase(t, 320f, 720f)
        val rise = if (still) 0f else (1f - settle(phase(t, 320f, 960f))) * 6f * dp
        name.draw(canvas, cx, middle + 90f * dp + rise, dp, if (still) 1f else settle(phase(t, 320f, 960f)), null, 0xFAF3EC, shown)
    }

    /** The dots the light has got to, [front] dp out from the icon: champagne as it passes, their own colour after. */
    private fun snowflakes(canvas: Canvas, cx: Float, cy: Float, dp: Float, front: Float) {
        val dots = knit(dp)
        val half = dots.pitch * (Ring + 0.5f)
        Paint().use { ink ->
            for (i in 0 until dots.count) {
                val x = dots.x[i] - half
                val y = dots.y[i] - half
                val far = hypot(x, y) / dp
                val lit = phase(front - far, 0f, 26f)
                if (lit <= 0f) continue
                val wave = (1f - phase(front - far, 10f, 120f)).pow(2)
                // Room for the name, and a soft end to it all.
                val clear = maxOf(phase(abs(x) / dp, 50f, 74f), phase(abs(y / dp - 82f), 15f, 26f))
                val shown = lit * clear * (1f - phase(far, 290f, 345f)) * dots.alpha[i] * (0.24f + 0.62f * wave)
                ink.color = argb(shown, Velvet.between(dots.tone[i], Gold, wave))
                canvas.drawCircle(cx + x, cy + y, dots.radius * (1f + 0.22f * wave), ink)
            }
        }
    }

    /** The app's icon on a tile of dark ruby glass, its edge caught in champagne. */
    private fun icon(canvas: Canvas, cx: Float, cy: Float, half: Float, dp: Float, seen: Float, sheen: Float) {
        if (seen <= 0f) return
        val tile = RRect.makeLTRB(cx - half, cy - half, cx + half, cy + half, half * 0.46f)
        Paint().use {
            it.color = argb(0.55f * seen, 0x050102)
            it.maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, 11f * dp)
            canvas.drawRRect(RRect.makeLTRB(tile.left, tile.top + 9f * dp, tile.right, tile.bottom + 9f * dp, half * 0.46f), it)
        }
        canvas.saveFaded(Rect.makeLTRB(tile.left - dp, tile.top - dp, tile.right + dp, tile.bottom + dp), (seen * 255).roundToInt())
        Paint().use { paint ->
            Shader.makeLinearGradient(cx, tile.top, cx, tile.bottom, gradient(argb(1f, 0x3B0D18), argb(1f, 0x1D060C), argb(1f, 0x110408))).use {
                paint.shader = it
                paint.isDither = true
                canvas.drawRRect(tile, paint)
            }
        }
        canvas.save()
        canvas.clipRRect(tile, true)
        Velvet.glow(canvas, cx, cy + half * 0.1f, half * 1.05f, 0xC8752E, 0.34f, BlendMode.SCREEN)
        canvas.restore()
        val inner = half * 0.72f
        Paint().use {
            canvas.drawImageRect(mark, Rect.makeWH(mark.width.toFloat(), mark.height.toFloat()), Rect.makeLTRB(cx - inner, cy - inner, cx + inner, cy + inner), Smooth, it, true)
        }
        sweep(canvas, Rect.makeLTRB(tile.left, tile.top, tile.right, tile.bottom), sheen, 0.50f, 0xFFF4DC)
        Paint().use { paint ->
            Shader.makeLinearGradient(tile.left, tile.top, tile.right, tile.bottom, gradient(argb(0.95f, 0xFFE9C4), argb(0.34f, Gold), argb(0.22f, Amber), argb(0.70f, Gold))).use {
                paint.shader = it
                paint.mode = PaintMode.STROKE
                paint.strokeWidth = dp
                canvas.drawRRect(RRect.makeLTRB(tile.left + dp / 2f, tile.top + dp / 2f, tile.right - dp / 2f, tile.bottom - dp / 2f, half * 0.46f - dp / 2f), paint)
            }
        }
        canvas.restore()
    }

    private companion object {
        const val Gold = 0xFFD996
        const val Amber = 0xE5A952

        /** Dots from the middle to the edge of the pattern. */
        const val Ring = 40
    }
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
