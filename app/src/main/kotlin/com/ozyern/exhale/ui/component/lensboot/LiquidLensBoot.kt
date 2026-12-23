/*
 * Ported from AETHER (github.com/GHOSTxASR/AETHER, GPL-3.0): its cold-start film, a logo under a
 * swelling liquid lens. The optical model there is adapted from Travis Fischer's MIT-licensed
 * recreation of the liquid-lens effect. Adapted for Exhale: its own mark and wordmark, and its
 * reduced-motion setting.
 */

package com.ozyern.exhale.ui.component.lensboot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.component.DotGrid
import com.ozyern.exhale.ui.component.Motif
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The cold-start sting (the liquid-lens recording and its export): the mark under a swelling dome
 * of oil, and nothing after it. [speed] runs the film faster; a tap skips it; reduced motion shows
 * only the formed mark.
 */
@Composable
fun LiquidLensBoot(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    knit: KnitLook? = null,
    speed: Float = if (knit == null) 1.2f else 1.05f,
    onExit: () -> Unit = {},
) {
    val finish by rememberUpdatedState(onFinished)
    val exit by rememberUpdatedState(onExit)
    val context = LocalContext.current
    // Exhale's own reading of "no animations": the system's animator scale at zero.
    val reduce = remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        // No runtime shaders: the mark simply rises out of the dark.
        val alpha = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            alpha.animateTo(1f, tween(900))
            delay(600)
            finish()
        }
        Box(modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(knit?.ground ?: android.graphics.Color.BLACK)), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(knit?.mark ?: R.drawable.splash_logo_gold),
                contentDescription = null,
                modifier = Modifier
                    .size(androidx.compose.ui.unit.Dp(120f))
                    .alpha(alpha.value),
            )
        }
        return
    }
    // The shader, the glyph atlas and the mark's bitmaps take a moment to build: off the main
    // thread, while the screen stays the system splash's black. Built in the first frame, they
    // stalled it, and the film then jumped ahead to catch up.
    var kit by remember { androidx.compose.runtime.mutableStateOf<BootKit?>(null) }
    var t by remember { mutableFloatStateOf(if (reduce) LensFilm.SETTLED else 0f) }
    LaunchedEffect(Unit) {
        val built = kotlinx.coroutines.withTimeoutOrNull(PREPARE_TIMEOUT_MS) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching { BootKit(context.applicationContext, knit) }.getOrNull()
            }
        }
        if (built == null) {
            // A slow or failing device skips the film rather than holding the app behind it.
            finish()
            return@LaunchedEffect
        }
        kit = built
        if (!reduce) {
            // Advanced per frame, at most two frames' worth at a time: a hitch while the app starts
            // underneath pauses the film for a moment instead of skipping part of it.
            var last = withFrameNanos { it }
            var exited = false
            while (t < LensFilm.DURATION) {
                val now = withFrameNanos { it }
                val step = ((now - last) / 1e9f).coerceAtMost(MAX_STEP_S) * speed
                last = now
                t = min(LensFilm.DURATION, t + step)
                if (!exited && t >= EXIT_AT) {
                    exited = true
                    exit()
                }
            }
        }
        // The mark is already falling away at the film's end: dissolve straight onto the app.
        if (reduce) delay(900)
        finish()
    }
    Canvas(
        modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black)
            .pointerInput(Unit) { detectTapGestures { finish() } },
    ) { kit?.draw(this, t) }
}

/** The film in a theme's own dots: its [mark] in colour, over a [ground] of velvet or pure black. */
class KnitLook(@androidx.annotation.DrawableRes val mark: Int, val ground: Int) {
    internal val linearGround = floatArrayOf(linear(16), linear(8), linear(0))

    private fun linear(shift: Int): Float {
        val c = (ground shr shift and 0xFF) / 255f
        return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }
}

/** Film time at which the app starts to dissolve in: as the lens begins to drain. */
private const val EXIT_AT = 1.1f

/** The most the film moves on in one frame: two frames at 60 Hz. */
private const val MAX_STEP_S = 0.034f

/** How long the film may take to get ready before the app is shown without it. */
private const val PREPARE_TIMEOUT_MS = 1_500L

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class BootKit(context: Context, private val knit: KnitLook?) {
    private val shader = RuntimeShader(LENS_SHADER)
    private val atlas = GlyphAtlas.charset(context, GlyphAtlas.TYPE_CHARSET, bold = true)
    private val atlasShader = BitmapShader(atlas.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    // Built with the kit, off the main thread; the mark does not depend on the screen's size.
    private val mark = if (knit == null) Mark.symbol(context, LensFilm.SYMBOL) else Mark.picture(context, LensFilm.SYMBOL, knit.mark)
    private val floor: LensFloor = if (knit == null) TypeFloor(atlas) else KnitFloor()

    // One brush for the whole film: a new one every frame was a new object, and a new native
    // shader wrapper behind it, a hundred and twenty times a second.
    private val brush = ShaderBrush(shader)

    // The mark's place, worked out into the same four numbers each frame rather than a new array.
    private val rect = FloatArray(4)

    fun draw(scope: androidx.compose.ui.graphics.drawscope.DrawScope, t: Float) = with(scope) {
        val shot = LensFilm.SYMBOL
        val local = t - shot.start
        val f = LensFilm.frame(shot, local)
        val look = shot.look
        val aspect = size.width / size.height
        val half = LensFilm.viewHalf(aspect)
        // The symbol falls away into the cut: its rect shrinks about its centre. In steps of
        // [RECEDE_STEP]: each new size rebuilds the type floor on the CPU, which every frame of
        // the fall was the stutter at the end of the film.
        val k = if (f.recede >= 1f) 1f else (kotlin.math.round(f.recede / RECEDE_STEP) * RECEDE_STEP).coerceAtLeast(0f)
        rect[0] = mark.rect[0] + mark.rect[2] * (1 - k) / 2
        rect[1] = mark.rect[1] + mark.rect[3] * (1 - k) / 2
        rect[2] = mark.rect[2] * k
        rect[3] = mark.rect[3] * k
        floor.build(aspect, half, mark, rect)

        shader.setFloatUniform("res", size.width, size.height)
        shader.setFloatUniform("viewHalf", half)
        shader.setFloatUniform("aspect", aspect)
        shader.setInputShader("markTex", mark.shader)
        shader.setFloatUniform("markRect", rect[0], rect[1], rect[2], rect[3])
        shader.setFloatUniform("markSize", mark.full.width.toFloat(), mark.full.height.toFloat())
        shader.setFloatUniform("ink", 0.93f, 0.947f, 1f)
        if (knit == null) shader.setFloatUniform("floorCol", 0.0012f, 0.0014f, 0.002f) else knit.linearGround.let { shader.setFloatUniform("floorCol", it[0], it[1], it[2]) }
        shader.setFloatUniform("knit", if (knit == null) 0f else 1f)
        shader.setFloatUniform("front", LensFilm.Knitted.front(local))
        shader.setFloatUniform("melt", LensFilm.Knitted.melt(local))
        shader.setFloatUniform("sheen", LensFilm.Knitted.sheen(local))
        val warmth = LensFilm.Knitted.warmth(local)
        shader.setFloatUniform("glow", 0.100f * warmth, 0.0032f * warmth, 0.0080f * warmth, 1.45f)
        if (knit == null) shader.setFloatUniform("lamp", 0.95f, 0.97f, 1f) else shader.setFloatUniform("lamp", 1f, 0.88f, 0.74f)
        shader.setFloatUniform("depth", look.depth)
        shader.setFloatUniform("ior", look.ior)
        shader.setFloatUniform("dispersion", if (knit == null) f.dispersion else look.dispersion * LensFilm.Knitted.colour(local))
        shader.setFloatUniform("knee", look.dispersionKnee)
        shader.setFloatUniform("slopeCap", look.maxSlope)
        shader.setFloatUniform("samples", 8f)
        shader.setFloatUniform("reflectAmt", f.reflect)
        shader.setFloatUniform("softbox", look.softbox)
        shader.setFloatUniform("walls", look.horizon)
        shader.setFloatUniform("ringLight", look.ringLight)
        shader.setFloatUniform("ringSpread", look.ringLightWidth)
        shader.setFloatUniform("ball", shot.dome.centerX, shot.dome.centerY, f.ballZ, shot.ballRadius)
        shader.setFloatUniform("domeCenter", shot.dome.centerX, shot.dome.centerY)
        shader.setFloatUniform("dome", f.radius, f.height, f.exponent)
        shader.setFloatUniform("domeAspect", f.aspect)
        shader.setFloatUniform("shapeP", f.crown, f.flat, f.shoulder)
        shader.setFloatUniform("edgeP", f.edge)
        shader.setFloatUniform("wave", f.ring, look.ringWidth, look.ringWavelength, f.ringReach)
        shader.setFloatUniform("wavePhase", f.wavePhase)
        shader.setFloatUniform("ripple", f.ripple, look.rippleWavelength, f.ripplePhase, look.rippleReach)
        shader.setFloatUniform("reveal", look.reveal)
        shader.setFloatUniform("revealSoft", look.revealSoft)
        shader.setFloatUniform("seed", 0f)
        shader.setFloatUniform("typed", 1f)
        shader.setInputShader("typeMap", floor.shader!!)
        shader.setFloatUniform("typeOrigin", floor.originX, floor.originY)
        shader.setFloatUniform("typeCell", floor.cellW, floor.cellH)
        shader.setFloatUniform("typeDims", floor.cols.toFloat(), floor.rows.toFloat())
        shader.setInputShader("atlas", atlasShader)
        shader.setFloatUniform("glyphPx", atlas.glyphWidth.toFloat(), atlas.glyphHeight.toFloat())
        shader.setFloatUniform("resolve", f.resolve)
        shader.setFloatUniform("dots", 0.05f * f.dots)
        if (knit == null) shader.setFloatUniform("balance", look.balance[0], look.balance[1], look.balance[2]) else shader.setFloatUniform("balance", 1f, 1f, 1f)
        shader.setFloatUniform("vignette", look.vignette)
        shader.setFloatUniform("exposure", look.exposure)
        shader.setFloatUniform("fade", f.fade)
        shader.setFloatUniform("saturation", if (knit == null) look.saturation else 1.15f)
        shader.setFloatUniform("blackLevel", if (knit == null) look.black else 0f)
        drawRect(brush)
    }
}

/** How finely the receding mark's size is followed by the type floor beneath it. */
private const val RECEDE_STEP = 0.04f

/**
 * A logo for one shot: its picture (white on transparent) at [TEXELS_PER_UNIT], a small copy for
 * reading coverage, and where it sits in the world (its visible ink fitted to the shot's slot).
 */
private class Mark(val full: Bitmap, val rect: FloatArray) {
    val shader = BitmapShader(full, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private var small: Bitmap? = null
    private var smallPixels: IntArray? = null
    private var smallFor = 0f

    /** Ink under world point (x, y), averaged over about [footprint] world units. */
    fun coverage(x: Float, y: Float, footprint: Float): Float {
        val u = (x - rect[0]) / rect[2]
        val v = (y - rect[1]) / rect[3]
        if (u < 0f || v < 0f || u > 1f || v > 1f) return 0f
        if (small == null || smallFor != footprint) prepareSmall(footprint)
        val bmp = small!!
        val px = smallPixels!!
        val fx = u * (bmp.width - 1)
        val fy = (1f - v) * (bmp.height - 1)
        val x0 = floor(fx).toInt().coerceIn(0, bmp.width - 1)
        val y0 = floor(fy).toInt().coerceIn(0, bmp.height - 1)
        val x1 = min(x0 + 1, bmp.width - 1)
        val y1 = min(y0 + 1, bmp.height - 1)
        val ax = fx - x0
        val ay = fy - y0
        fun a(xx: Int, yy: Int) = (px[yy * bmp.width + xx] ushr 24) / 255f
        val top = a(x0, y0) * (1 - ax) + a(x1, y0) * ax
        val bottom = a(x0, y1) * (1 - ax) + a(x1, y1) * ax
        return top * (1 - ay) + bottom * ay
    }

    /** The picture's own colour under world point (x, y), averaged as [coverage] is; ask that first. */
    fun colour(x: Float, y: Float): Int {
        val bmp = small!!
        val at = ((x - rect[0]) / rect[2] * (bmp.width - 1)).roundToInt().coerceIn(0, bmp.width - 1)
        val down = ((1f - (y - rect[1]) / rect[3]) * (bmp.height - 1)).roundToInt().coerceIn(0, bmp.height - 1)
        return smallPixels!![down * bmp.width + at]
    }

    private fun prepareSmall(footprint: Float) {
        // One texel per footprint, reached by halving so every source texel is averaged in.
        val targetW = max(8, (rect[2] / footprint).roundToInt())
        var b = full
        while (b.width / 2 >= targetW) b = Bitmap.createScaledBitmap(b, b.width / 2, max(1, b.height / 2), true)
        val h = max(1, (targetW.toFloat() * full.height / full.width).roundToInt())
        b = Bitmap.createScaledBitmap(b, targetW, h, true)
        small = b
        smallPixels = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        smallFor = footprint
    }

    companion object {
        const val TEXELS_PER_UNIT = 1400f

        /** Exhale's mark, in white: its own shape, whatever colour the icon pack draws it in. */
        fun symbol(context: Context, shot: LensFilm.Shot): Mark {
            val px = (TEXELS_PER_UNIT * shot.slotH).roundToInt()
            val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val source = android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.splash_logo_gold)
            if (source != null) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = android.graphics.PorterDuffColorFilter(android.graphics.Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN)
                }
                val side = min(source.width, source.height)
                val from = android.graphics.Rect((source.width - side) / 2, (source.height - side) / 2, (source.width + side) / 2, (source.height + side) / 2)
                android.graphics.Canvas(bmp).drawBitmap(source, from, android.graphics.Rect(0, 0, px, px), paint)
            }
            return fit(bmp, shot)
        }

        /** A theme's mark, in its own colours. */
        fun picture(context: Context, shot: LensFilm.Shot, res: Int): Mark =
            fit(android.graphics.BitmapFactory.decodeResource(context.resources, res), shot)

        /** Where the whole picture sits so its visible ink fills the shot's slot. */
        private fun fit(bmp: Bitmap, shot: LensFilm.Shot): Mark {
            val pixels = IntArray(bmp.width * bmp.height)
            bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            var minX = bmp.width; var minY = bmp.height; var maxX = -1; var maxY = -1
            for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
                if ((pixels[y * bmp.width + x] ushr 24) > 12) {
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                }
            }
            if (maxX < 0) { minX = 0; minY = 0; maxX = bmp.width - 1; maxY = bmp.height - 1 }
            val bx = minX.toFloat() / bmp.width
            val by = minY.toFloat() / bmp.height
            val bw = (maxX - minX + 1).toFloat() / bmp.width
            val bh = (maxY - minY + 1).toFloat() / bmp.height
            val aspect = bmp.width.toFloat() / bmp.height
            val inkAspect = bw * aspect / bh
            val inkW = min(shot.slotW, shot.slotH * inkAspect)
            val width = inkW / bw
            val height = width / aspect
            val cx = shot.slotCenterX - (bx + bw / 2 - 0.5f) * width
            val cy = shot.slotCenterY + (by + bh / 2 - 0.5f) * height
            return Mark(bmp, floatArrayOf(cx - width / 2, cy - height / 2, width, height))
        }
    }
}

/** What lies under the lens: a grid of cells over the whole view, one texel each. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private abstract class LensFloor {
    var originX = 0f; var originY = 0f; var cellW = 1f; var cellH = 1f; var cols = 1; var rows = 1
    var shader: BitmapShader? = null

    abstract fun build(aspect: Float, half: Float, mark: Mark, rect: FloatArray)
}

/**
 * The knitted floor: the mark in round dots of its own colours, a star of dimmer ones opening out
 * behind it and small flakes beyond. A texel is the dot's colour, darker for a fainter dot.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class KnitFloor : LensFloor() {
    private var builtFor = 0f

    override fun build(aspect: Float, half: Float, mark: Mark, rect: FloatArray) {
        if (builtFor == aspect && shader != null) return
        builtFor = aspect
        cellW = CELL
        cellH = CELL
        // A dot sits exactly in the middle of the mark's slot, and the pattern grows from it.
        val middleX = LensFilm.SYMBOL.dome.centerX
        val middleY = LensFilm.SYMBOL.dome.centerY
        val across = ceil((aspect * half + MARGIN) / CELL).toInt()
        val up = ceil((half + MARGIN) / CELL).toInt()
        cols = across * 2 + 1
        rows = up * 2 + 1
        originX = middleX - (across + 0.5f) * CELL
        originY = middleY - (up + 0.5f) * CELL
        val pixels = IntArray(cols * rows) { BLANK }
        fun flake(motif: Motif, x: Int, y: Int, strength: Float) {
            for (dot in motif.dots) {
                val column = across + x + dot.x
                val row = up + y + dot.y
                if (column !in 0 until cols || row !in 0 until rows || pixels[row * cols + column] != BLANK) continue
                val out = (hypot(dot.x.toFloat(), dot.y.toFloat()) / (motif.reach * 1.1f)).coerceAtMost(1f)
                pixels[row * cols + column] = DotGrid.argb(1f, DotGrid.between(0, DotGrid.tone(dot.ivory, out), strength * (1.15f - 0.35f * out)))
            }
        }
        flake(Motif.rose(26), 0, 0, 0.66f)
        for (x in listOf(-1, 1)) for (y in listOf(-1, 1)) {
            if (aspect < 1f) flake(Motif.Frost, x * 32, y * 76, 0.62f) else flake(Motif.Frost, x * 84, y * 30, 0.62f)
        }
        if (aspect < 1f) for (y in listOf(-1, 1)) flake(Motif.Crystal, 0, y * 104, 0.54f) else for (x in listOf(-1, 1)) flake(Motif.Crystal, x * 116, 0, 0.54f)

        val ink = FloatArray(cols * rows)
        for (row in 0 until rows) for (column in 0 until cols) {
            ink[row * cols + column] = mark.coverage(originX + (column + 0.5f) * CELL, originY + (row + 0.5f) * CELL, CELL)
        }
        val hull = closed(BooleanArray(ink.size) { ink[it] > INKED })
        for (row in 0 until rows) for (column in 0 until cols) {
            val at = row * cols + column
            if (ink[at] > INKED) {
                val dye = mark.colour(originX + (column + 0.5f) * CELL, originY + (row + 0.5f) * CELL)
                pixels[at] = DotGrid.argb(MARK_ALPHA, lifted(dye, ink[at]))
            } else if (hull[at]) {
                pixels[at] = BLANK
            }
        }
        val bitmap = Bitmap.createBitmap(pixels, cols, rows, Bitmap.Config.ARGB_8888)
        shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_NEAREST }
    }

    /** The mark with its gaps filled and a bare margin round it, where the star has no dots. */
    private fun closed(ink: BooleanArray): BooleanArray {
        spread(ink, GAP, true)
        spread(ink, GAP, false)
        spread(ink, 2, true)
        return ink
    }

    /** Every cell within [reach] of a [value] one, along both ways of the grid, takes that value too. */
    private fun spread(cells: BooleanArray, reach: Int, value: Boolean) {
        fun line(start: Int, step: Int, count: Int) {
            var last = -reach - 1
            for (i in 0 until count) {
                val at = start + i * step
                if (cells[at] == value) {
                    for (back in max(0, max(last + 1, i - reach)) until i) cells[start + back * step] = value
                    last = i
                } else if (last >= 0 && i - last <= reach) {
                    ahead[i] = true
                }
            }
            for (i in 0 until count) if (ahead[i]) {
                cells[start + i * step] = value
                ahead[i] = false
            }
        }
        for (row in 0 until rows) line(row * cols, 1, cols)
        for (column in 0 until cols) line(column, cols, rows)
    }

    private val ahead = BooleanArray(1024)

    /** The mark's deep reds brought up: a dot covers less than half its cell, so it needs more light. */
    private fun lifted(color: Int, share: Float): Int {
        fun part(shift: Int): Int {
            val v = (color shr shift and 0xFF) / 255f
            return (v.pow(0.62f) * (0.6f + 0.4f * share) * 255f).roundToInt().coerceIn(0, 255) shl shift
        }
        return part(16) or part(8) or part(0)
    }

    private companion object {
        /** From one dot to the next, in world units: about half the pages' own spacing. */
        const val CELL = 0.0150f
        const val MARGIN = 0.4f
        const val BLANK = 0xFF shl 24

        /** How much of a dot the mark has to cover for the dot to be its own. */
        const val INKED = 0.34f

        /** Tells the shader which dots are the mark's. */
        const val MARK_ALPHA = 0.75f

        /** Half the widest gap in the mark, in dots. */
        const val GAP = 6
    }
}

/**
 * The ASCII floor: one texel per glyph cell over the whole view (plus a margin refraction pulls
 * in). R is the glyph whose six-circle shape best matches the logo under the cell, G whether the
 * cell holds ink (otherwise a faint dot the lens can bend). Rebuilt only when the logo moves.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class TypeFloor(private val atlas: GlyphAtlas) : LensFloor() {
    private var bitmap: Bitmap? = null
    // What the floor was last built for: compared as numbers. It was a string made of them every
    // frame, built only to be thrown away whenever nothing had moved.
    private val builtFor = FloatArray(6) { Float.NaN }
    private var builtMark: Any? = null
    private var pixels = IntArray(0)
    private val dot = atlas.chars.indexOf('.').coerceAtLeast(0)

    override fun build(aspect: Float, half: Float, mark: Mark, rect: FloatArray) {
        cellH = 2f / ROWS
        cellW = cellH * atlas.glyphWidth / atlas.glyphHeight
        val hw = aspect * half + MARGIN
        val hh = half + MARGIN
        originX = floor(-hw / cellW) * cellW
        originY = floor(-hh / cellH) * cellH
        cols = ceil(2 * hw / cellW).toInt() + 2
        rows = ceil(2 * hh / cellH).toInt() + 2
        if (builtMark === mark && builtFor[0] == cols.toFloat() && builtFor[1] == rows.toFloat() &&
            builtFor[2] == rect[0] && builtFor[3] == rect[1] && builtFor[4] == rect[2] && builtFor[5] == rect[3]
        ) return
        builtMark = mark
        builtFor[0] = cols.toFloat(); builtFor[1] = rows.toFloat()
        builtFor[2] = rect[0]; builtFor[3] = rect[1]; builtFor[4] = rect[2]; builtFor[5] = rect[3]
        val empty = (0xFF shl 24) or (dot shl 16)
        // The same buffer every time the floor is rebuilt (each frame while the mark recedes).
        if (pixels.size != cols * rows) pixels = IntArray(cols * rows)
        java.util.Arrays.fill(pixels, empty)
        val pixels = pixels
        val footprint = 2f * GlyphAtlas.CIRCLE_RADIUS * cellW
        val cx0 = max(0, floor((rect[0] - originX) / cellW).toInt() - 1)
        val cx1 = min(cols - 1, ceil((rect[0] + rect[2] - originX) / cellW).toInt() + 1)
        val cy0 = max(0, floor((rect[1] - originY) / cellH).toInt() - 1)
        val cy1 = min(rows - 1, ceil((rect[1] + rect[3] - originY) / cellH).toInt() + 1)
        val v = FloatArray(6)
        for (cy in cy0..cy1) for (cx in cx0..cx1) {
            val lx = originX + cx * cellW
            val ly = originY + cy * cellH
            var top = 0f
            for (i in 0 until 6) {
                val c = GlyphAtlas.CIRCLES[i]
                v[i] = mark.coverage(lx + c[0] * cellW, ly + (1f - c[1]) * cellH, footprint)
                if (v[i] > top) top = v[i]
            }
            if (top < 0.04f) continue
            val mean = (v[0] + v[1] + v[2] + v[3] + v[4] + v[5]) / 6f
            // Global contrast: normalise by the largest, raise, scale back.
            for (i in 0 until 6) v[i] = (v[i] / top).pow(CONTRAST) * top
            var best = 0
            var bestD = Float.MAX_VALUE
            for (g in 0 until atlas.count) {
                val s = atlas.shapes[g]
                var d = 0f
                for (i in 0 until 6) { val e = s[i] - v[i]; d += e * e }
                if (d < bestD) { bestD = d; best = g }
            }
            pixels[cy * cols + cx] = (0xFF shl 24) or (best shl 16) or (0xFF shl 8) or (mean * 255).roundToInt().coerceIn(0, 255)
        }
        val bmp = bitmap?.takeIf { it.width == cols && it.height == rows } ?: Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, cols, 0, 0, cols, rows)
        if (bmp !== bitmap) {
            bitmap = bmp
            shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_NEAREST }
        }
    }

    private companion object {
        const val ROWS = 90f
        const val MARGIN = 0.8f
        const val CONTRAST = 1.6f
    }
}

/**
 * The lens film as Exhale's cold-start intro: played over the app, already composed beneath it.
 * The app dissolves in while the lens drains (from [EXIT_AT]), not after the film, so the last
 * frames of the film and the first of the app overlap with no cut. [onReveal] reports that
 * dissolve, 0..1, so the app can settle into place with it.
 */
@Composable
fun LensBootSplash(onFinished: () -> Unit, knit: KnitLook? = null, onReveal: (Float) -> Unit = {}) {
    val fade = remember { Animatable(1f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val started = remember { booleanArrayOf(false) }
    val reveal by rememberUpdatedState(onReveal)
    val done by rememberUpdatedState(onFinished)
    // Called at the exit point, at the film's end, on a tap or when the film is skipped; only the
    // first call starts the dissolve.
    val dissolve = {
        if (!started[0]) {
            started[0] = true
            scope.launch {
                fade.animateTo(0f, tween(DISSOLVE_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing)) {
                    reveal(1f - value)
                }
                done()
            }
        }
    }
    LiquidLensBoot(
        knit = knit,
        onExit = dissolve,
        onFinished = dissolve,
        // Alpha applied to the one draw, not an offscreen copy of the whole screen per frame.
        modifier = Modifier.graphicsLayer {
            alpha = fade.value
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
        },
    )
}

/** How long the app takes to dissolve in through the draining lens. */
private const val DISSOLVE_MS = 560
