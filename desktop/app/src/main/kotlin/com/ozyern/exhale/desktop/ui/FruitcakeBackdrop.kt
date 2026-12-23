/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalWindowInfo
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.data.LocalSettings
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color4f
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface

/** Whether the ground here is the window's own, and so answers its pointer. A small copy of it doesn't. */
val LocalGroundAnswers = staticCompositionLocalOf { false }

/**
 * The Fruitcake ground: cranberry velvet, nearly black at its edges, with knitted snowflakes set out on it in
 * fine dots. They frame the page from the top and the right, and are faintest where there is something to read.
 * On pure black the velvet is exactly #000000. Painted once for a size and then only copied, a pixel for a pixel.
 */
@Composable
fun FruitcakeBackdrop(pureBlack: Boolean, modifier: Modifier = Modifier, dim: Float = 1f, paused: Boolean = false) {
    Box(modifier) {
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                val ground = KnitGround.of(size.width, size.height, density, pureBlack, dim)
                onDrawBehind { drawIntoCanvas { it.skiaCanvas.drawImage(ground, 0f, 0f) } }
            },
        )
        if (LocalGroundAnswers.current && !paused) WarmDots(Modifier.fillMaxSize())
    }
}

/**
 * The dots near the pointer light up champagne and cool off through crimson, and here and there one catches
 * the light by itself. The falling snow keeps the time for those; without snow they keep a slower one.
 */
@Composable
private fun WarmDots(modifier: Modifier) {
    if (LocalSettings.current.reducedMotion || Graphics.lite) return
    val focused = LocalWindowInfo.current.isWindowFocused || Bench.aside != null
    val window = LocalWindowAway.current
    val snow = snowing()
    LaunchedEffect(focused, snow) {
        if (!focused || snow) return@LaunchedEffect
        while (true) {
            window.awaitBack()
            delay(SlowTickMs)
            KnitGround.shimmer(SlowTickMs / 1000f)
        }
    }
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect KnitGround.warmth.cool()
        while (true) {
            val seen = HolidaySnow.stirs
            snapshotFlow { HolidaySnow.stirs }.first { it != seen }
            window.awaitBack()
            var last = System.nanoTime()
            do {
                delay(16)
                val now = System.nanoTime()
                val warm = KnitGround.warmth.advance(((now - last) / 1e9f).coerceAtMost(0.05f), HolidaySnow.pointer)
                last = now
                KnitGround.step++
            } while (warm && !window.now)
        }
    }
    // A layer of its own: the ground under it stays as it was recorded.
    Spacer(
        modifier.graphicsLayer { }.drawBehind {
            KnitGround.step
            KnitGround.warmth.fit(size.width, size.height, density)
            drawIntoCanvas { KnitGround.warmth.draw(it.skiaCanvas) }
        },
    )
}

/**
 * A band of the ground once more, over the head of a page, or its [foot]: whole down to [whole] of its height and
 * gone by the far side, so rows fade into it on their way out. While nothing is there it is the ground over itself,
 * and can't be seen. Snow goes on over the head of a page and melts away at its foot.
 */
@Composable
fun KnitEdge(pureBlack: Boolean, modifier: Modifier = Modifier, whole: Float = 0f, foot: Boolean = false) {
    val snow = snowing()
    val window = LocalWindowInfo.current
    var at by remember { mutableStateOf(Offset.Zero) }
    Spacer(
        modifier.onGloballyPositioned { at = it.positionInRoot() }.graphicsLayer { }.drawWithCache {
            val room = window.containerSize
            val ground = KnitGround.of(room.width.toFloat(), room.height.toFloat(), density, pureBlack, 1f)
            val band = Rect.makeWH(size.width, size.height)
            val mask = Paint().apply {
                val from = size.height * whole
                shader = Shader.makeLinearGradient(0f, if (foot) size.height - from else from, 0f, if (foot) 0f else size.height, Velvet.gradient(0f to 0xFF000000.toInt(), 0.35f to 0xD9000000.toInt(), 1f to 0))
                blendMode = BlendMode.DST_IN
            }
            onDrawBehind {
                KnitGround.step
                // A pixel for a pixel, like the ground itself.
                val left = at.x.roundToInt().toFloat()
                val top = at.y.roundToInt().toFloat()
                drawIntoCanvas {
                    val canvas = it.skiaCanvas
                    canvas.saveLayer(band, null)
                    canvas.save()
                    canvas.clipRect(band)
                    canvas.translate(-left, -top)
                    canvas.drawImage(ground, 0f, 0f)
                    KnitGround.warmth.draw(canvas)
                    if (snow && !foot) HolidaySnow.field.draw(canvas)
                    canvas.restore()
                    canvas.drawRect(band, mask)
                    canvas.restore()
                }
            }
        },
    )
}

private const val SlowTickMs = 66L

internal object KnitGround {
    private const val Kept = 3

    internal val warmth = DotWarmth()

    /** Counts the steps [warmth] has taken; what draws it reads this to be drawn again. */
    internal var step by mutableIntStateOf(0)

    /** A moment passes for the dots that catch the light by themselves. */
    internal fun shimmer(dt: Float) {
        warmth.time += dt
        step++
    }

    private val painted = object : LinkedHashMap<String, Image>(Kept, 0.75f, true) {
        // Left to the collector rather than closed: a frame on its way out may still be drawing it.
        override fun removeEldestEntry(eldest: Map.Entry<String, Image>) = size > Kept
    }

    private val flakes = listOf(
        DotField.Flake(Motif.Rose, 14, 17, 0.27f),
        DotField.Flake(Motif.Crystal, 53, 9, 0.23f),
        DotField.Flake(Motif.Frost, 3, 58, 0.25f),
        DotField.Flake(Motif.Crystal, 6, 5, 0.15f, fromLeft = true, fromFoot = true),
        DotField.Flake(Motif.Star, 34, 29, 0.24f),
        DotField.Flake(Motif.Star, 79, 9, 0.18f),
        DotField.Flake(Motif.Star, 4, 9, 0.20f, fromFoot = true),
    )

    /** The flakes of the ground, [w] by [h]. A picture of the window smaller than one would be has them smaller too. */
    fun field(w: Float, h: Float, density: Float): DotField {
        val unit = density * (min(w, h) / density / 560f).coerceIn(0.36f, 1f)
        return DotField(w, h, unit, flakes, frost = true) { x, y ->
            // Fainter the further into the page, where the reading is done.
            val deep = min(min(x, 1f - x) / 0.40f, min(y, 1f - y) / 0.34f).coerceIn(0f, 1f)
            val behindButtons = (1f - x) * w < 150f * density && y * h < 42f * density
            (1f - 0.55f * deep * deep * (3f - 2f * deep)) * (if (behindButtons) 0.4f else 1f)
        }
    }

    fun of(width: Float, height: Float, density: Float, pureBlack: Boolean, dim: Float): Image {
        val w = width.toInt().coerceAtLeast(1)
        val h = height.toInt().coerceAtLeast(1)
        return synchronized(painted) {
            painted.getOrPut("$w $h $density $pureBlack $dim") {
                Surface.makeRaster(ImageInfo(w, h, ColorType.N32, ColorAlphaType.PREMUL)).use { surface ->
                    val canvas = surface.canvas
                    if (pureBlack) canvas.clear(0xFF000000.toInt()) else Velvet.paint(canvas, width, height, dim)
                    field(width, height, density).paint(canvas, if (pureBlack) 0.92f * dim else dim)
                    sheen(canvas, width, density, dim)
                    surface.makeImageSnapshot()
                }
            }
        }
    }

    /** Champagne light caught along the very top of the frost. */
    private fun sheen(canvas: Canvas, w: Float, density: Float, dim: Float) {
        val line = density.coerceAtLeast(1f)
        val light = Velvet.gradient(0f to 0, 0.35f to Velvet.argb(0.10f * dim, 0xFFD996), 0.80f to Velvet.argb(0.26f * dim, 0xFFE9C4), 1f to Velvet.argb(0.08f * dim, 0xFFD996))
        Shader.makeLinearGradient(0f, 0f, w, 0f, light).use { shader ->
            Paint().use {
                it.shader = shader
                canvas.drawRect(Rect.makeWH(w, line), it)
            }
        }
    }
}

/** How lit each dot of the ground is: from the pointer, and now and then of itself. */
internal class DotWarmth {
    private var field: DotField? = null
    private var key = ""
    private var heat = FloatArray(0)

    /** When each dot catches the light: how fast it comes round, 0 for the ones that never do, and from where. */
    private var pace = FloatArray(0)
    private var phase = FloatArray(0)
    var time = 0f
    private var unit = 1f
    private val points = Array(Shades) { FloatArray(0) }
    private val used = IntArray(Shades)
    private val ink = Paint().apply { strokeCap = PaintStrokeCap.ROUND; isAntiAlias = true }

    fun fit(w: Float, h: Float, density: Float) {
        val now = "$w $h $density"
        if (now == key) return
        key = now
        unit = density
        field = KnitGround.field(w, h, density).also { dots ->
            heat = FloatArray(dots.count)
            val each = Random(77)
            pace = FloatArray(dots.count) { if (each.nextInt(6) == 0) 0.35f + 0.45f * each.nextFloat() else 0f }
            phase = FloatArray(dots.count) { 6.283f * each.nextFloat() }
            for (i in points.indices) points[i] = FloatArray(dots.count * 2)
        }
    }

    fun cool() = heat.fill(0f)

    /** Whether any of them is still warm. */
    fun advance(dt: Float, pointer: Offset?): Boolean {
        val dots = field ?: return false
        val reach = 150f * unit
        val fade = exp(-dt * 2.6f)
        val catch = 1f - exp(-dt * 14f)
        var warm = false
        for (i in heat.indices) {
            var h = heat[i] * fade
            if (pointer != null) {
                val far = hypot(dots.x[i] - pointer.x, dots.y[i] - pointer.y)
                if (far < reach) {
                    val near = 1f - far / reach
                    h += (near * near * (3f - 2f * near) - h).coerceAtLeast(0f) * catch
                }
            }
            if (h < 0.01f) h = 0f
            // A pointer at rest keeps its dots lit without the clock going on for it.
            if (abs(h - heat[i]) > 0.002f) warm = true
            heat[i] = h
        }
        return warm
    }

    fun draw(canvas: Canvas) {
        val dots = field ?: return
        used.fill(0)
        for (i in heat.indices) {
            var lit = heat[i]
            if (pace[i] > 0f) {
                val turn = (sin(time * pace[i] + phase[i]) - 0.62f) / 0.38f
                if (turn > 0f) lit = max(lit, 0.50f * turn * turn * (3f - 2f * turn) * (dots.alpha[i] / 0.24f).coerceAtMost(1f))
            }
            if (lit <= 0.02f) continue
            val shade = (lit * Shades).toInt().coerceIn(0, Shades - 1)
            val at = used[shade]
            points[shade][at] = dots.x[i]
            points[shade][at + 1] = dots.y[i]
            used[shade] = at + 2
        }
        for (shade in 0 until Shades) {
            if (used[shade] == 0) continue
            val lit = (shade + 0.6f) / Shades
            val some = points[shade].copyOf(used[shade])
            val color = Velvet.between(0xE0364E, 0xFFD996, lit)
            if (shade >= Shades / 2) {
                // Three rounds, each smaller: a glow with no edge to it.
                ink.color = Velvet.argb(0.055f * lit, color)
                for (wide in 3..5) {
                    ink.strokeWidth = dots.radius * wide * 1.3f
                    canvas.drawPoints(some, ink)
                }
            }
            ink.strokeWidth = dots.radius * (2f + 0.5f * lit)
            ink.color = Velvet.argb(0.85f * lit, color)
            canvas.drawPoints(some, ink)
        }
    }

    private companion object {
        const val Shades = 9
    }
}

/** The velvet itself, and the light on it. */
internal object Velvet {
    private const val Edge = 0x0C0305
    private const val Heart = 0x1B060A

    /**
     * Softly lit from above its middle. Painted at a quarter of the size with sixteen bits a channel and then
     * enlarged: it holds no detail to lose, and in eight bits its slow falls would show as rings.
     */
    fun paint(canvas: Canvas, w: Float, h: Float, dim: Float) {
        val small = ImageInfo((w / 4).toInt().coerceAtLeast(1), (h / 4).toInt().coerceAtLeast(1), ColorType.RGBA_F16, ColorAlphaType.PREMUL, ColorSpace.sRGB)
        Surface.makeRaster(small).use { surface ->
            val sw = small.width.toFloat()
            val sh = small.height.toFloat()
            surface.canvas.clear(argb(1f, Edge))
            glow(surface.canvas, sw * 0.56f, -sh * 0.04f, max(sw, sh) * 0.74f, 0x2C0A12, 0.9f * dim)
            glow(surface.canvas, sw * 0.62f, sh * 0.16f, max(sw, sh) * 0.60f, Heart, 0.9f)
            surface.makeImageSnapshot().use { image ->
                Paint().use {
                    it.isDither = true
                    canvas.drawImageRect(image, Rect.makeWH(sw, sh), Rect.makeWH(w, h), SamplingMode.LINEAR, it, true)
                    it.shader = grain
                    canvas.drawRect(Rect.makeWH(w, h), it)
                }
            }
        }
    }

    fun between(from: Int, to: Int, at: Float): Int {
        fun part(shift: Int) = ((from shr shift and 0xFF) + ((to shr shift and 0xFF) - (from shr shift and 0xFF)) * at).toInt() shl shift
        return part(16) or part(8) or part(0)
    }

    fun glow(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int, strength: Float, blend: BlendMode = BlendMode.SRC_OVER) {
        // Eased, so the light has no visible rim.
        val stops = gradient(0f to argb(strength, color), 0.25f to argb(strength * 0.74f, color), 0.5f to argb(strength * 0.36f, color), 0.75f to argb(strength * 0.10f, color), 1f to argb(0f, color))
        Shader.makeRadialGradient(x, y, radius, stops).use { shader ->
            Paint().use {
                it.shader = shader
                it.blendMode = blend
                it.isDither = true
                canvas.drawCircle(x, y, radius, it)
            }
        }
    }

    fun gradient(vararg stops: Pair<Float, Int>) = Gradient(
        Gradient.Colors(Array(stops.size) { Color4f(stops[it].second) }, FloatArray(stops.size) { stops[it].first }, FilterTileMode.CLAMP),
        Gradient.Interpolation(),
    )

    fun argb(alpha: Float, rgb: Int): Int = ((alpha.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 24) or rgb

    /** Film grain a level or two deep, repeated over the window at its own pixels. */
    val grain: Shader by lazy {
        val side = 192
        val random = Random(41)
        Surface.makeRasterN32Premul(side, side).use { surface ->
            Paint().use { paint ->
                for (y in 0 until side) for (x in 0 until side) {
                    val level = random.nextInt(-3, 4)
                    paint.color = argb((if (level < 0) -level * 2 else level) / 255f, if (level < 0) 0x000000 else 0xFFF2E6)
                    surface.canvas.drawRect(Rect.makeXYWH(x.toFloat(), y.toFloat(), 1f, 1f), paint)
                }
            }
            surface.makeImageSnapshot().makeShader(FilterTileMode.REPEAT, FilterTileMode.REPEAT, SamplingMode.DEFAULT, null)
        }
    }
}
