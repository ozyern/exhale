/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.lyricsflow.immersive

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import com.ozyern.exhale.ui.component.backdrop.compileShader
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Where the queue of words runs to, how far it comes down the stage, and how wide a word may stand. */
internal class StageShape(width: Float, height: Float) {
    private val upright = height > width
    val vanishY = height * if (upright) 0.17f else 0.165f
    val path = height * if (upright) 0.325f else 0.375f
    val widest = width * if (upright) 0.84f else 0.70f
    val swing = width * if (upright) 0.045f else 0.056f
    val type = if (upright) minOf(height * 0.17f, width * 0.27f) else height * 0.20f
    val clock = if (upright) minOf(height * 0.12f, width * 0.25f) else height * 0.15f
    val clockY = height * if (upright) 0.155f else 0.165f
}

/**
 * A word set once, as a picture: [image] is the type with its icon, [halo] the light around it at a quarter
 * of the size. Type this large is too slow to lay down as outlines two dozen times for every frame it moves.
 */
internal class WordPrint(val image: Bitmap, val halo: Bitmap, val width: Float, val height: Float, val bleed: Float) {
    val shader: BitmapShader? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        BitmapShader(image, Shader.TileMode.DECAL, Shader.TileMode.DECAL).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
    } else {
        null
    }
}

/** Sets words as pictures, ahead of time and off the main thread where it can. */
internal class WordPress(private val tunnel: WordTunnel, private val typeface: Typeface, private val shape: StageShape, private val glow: Float, private val icons: Boolean) {
    private val prints = ConcurrentHashMap<Int, WordPrint>()

    fun of(index: Int): WordPrint = prints.getOrPut(index) { set(tunnel.words[index]) }

    /** The words around [front], so that none is being set at the moment it is wanted. */
    fun prepare(front: Int) {
        prints.keys.removeAll { it < front - 3 || it > front + 10 }
        for (j in (front - 1).coerceAtLeast(0)..(front + 7).coerceAtMost(tunnel.words.lastIndex)) of(j)
    }

    private fun set(word: StageWord): WordPrint {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = android.graphics.Color.WHITE
            typeface = this@WordPress.typeface
            textSize = shape.type
            letterSpacing = -0.035f
            // The bold, filled out to the weight the stage is set in.
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = shape.type * 0.016f
            strokeJoin = Paint.Join.ROUND
        }
        val metrics = paint.fontMetrics
        val height = metrics.descent - metrics.ascent
        val picture = word.icon.takeIf { icons }
        val cap = shape.type * 0.72f
        val gap = shape.type * 0.28f
        val inset = shape.type * 0.06f
        val text = paint.measureText(word.text)
        val width = text + inset * 2f + if (picture != null) gap + cap else 0f
        // Set at the size it is seen at, when it is too long to be seen whole.
        val fit = minOf(1f, shape.widest / width)
        val bleed = height * 0.4f

        fun draw(canvas: Canvas) {
            canvas.drawText(word.text, inset, -metrics.ascent, paint)
            if (picture != null) {
                canvas.save()
                canvas.translate(inset + text + gap, -metrics.ascent - shape.type * 0.355f - cap / 2f)
                canvas.scale(cap / 24f, cap / 24f)
                canvas.drawPath(picture, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
                canvas.restore()
            }
        }
        fun bitmap(w: Float, h: Float) = Bitmap.createBitmap(ceil(w).toInt().coerceAtLeast(1), ceil(h).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)

        val image = bitmap(width * fit, height * fit)
        Canvas(image).run { scale(fit, fit); draw(this) }

        val quarter = fit * 0.25f
        val light = bitmap((width + bleed * 2f) * quarter, (height + bleed * 2f) * quarter)
        Canvas(light).run { scale(quarter, quarter); translate(bleed, bleed); draw(this) }
        // Blurred heavily enough that nothing of the letters' own edge is left to show beside the sharp ones.
        val offset = IntArray(2)
        val soft = light.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter((glow * quarter * 1.7f).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL) }, offset)
        val halo = Bitmap.createBitmap(light.width, light.height, Bitmap.Config.ARGB_8888)
        Canvas(halo).drawBitmap(soft, offset[0].toFloat(), offset[1].toFloat(), Paint().apply { color = android.graphics.Color.WHITE })
        light.recycle()
        soft.recycle()
        image.prepareToDraw()
        halo.prepareToDraw()
        return WordPrint(image, halo, width, height, bleed)
    }
}

/** How fast a word shrinks with each place back: the next at 0.55 of the size, the one after at 0.38. */
private const val Recede = 0.82f

/** How long, in milliseconds, the shutter stays open: how far a moving word smears. */
private const val Shutter = 58L

private fun nearAt(depth: Float) = 1f / (1f + Recede * depth).coerceAtLeast(0.13f)

/** Full at the front, dimmer with each place back, and gone soon after it has passed. */
internal fun wordAlpha(depth: Float): Float = when {
    depth >= 4f -> 0f
    depth >= 3f -> 0.16f * (4f - depth)
    depth >= 2f -> 0.16f + 0.24f * (3f - depth)
    depth >= 1f -> 0.40f + 0.34f * (2f - depth)
    depth >= 0f -> 0.74f + 0.26f * (1f - depth)
    depth >= -0.35f -> 1f
    else -> (1f - (-0.35f - depth) / 0.60f).coerceIn(0f, 1f)
}

/** Every word in sight at [ms], farthest first. [calm] stands each where the last one stood, with no flight. */
internal fun DrawScope.stageWords(tunnel: WordTunnel, press: WordPress, shape: StageShape, smears: WordSmear?, ms: Long, moving: Boolean, calm: Boolean) {
    val front = tunnel.indexAt(ms)
    if (calm) {
        if (front < 0) return
        val turn = ((ms - tunnel.words[front].startMs + WordTunnel.Lead) / 220f).coerceIn(0f, 1f)
        for (j in (front - 1).coerceAtLeast(0)..front) {
            val alpha = if (j == front) turn * tunnel.holdAt(j, ms) else 1f - turn
            if (alpha > 0.01f) word(tunnel.words[j], press.of(j), shape, 0f, alpha, glow = alpha)
        }
        return
    }
    val camera = tunnel.cameraAt(ms)
    val before = if (moving) tunnel.cameraAt(ms - Shutter) else camera
    val moved = abs(camera - before) >= 0.012f
    for (j in (camera + 4f).toInt().coerceAtMost(tunnel.words.lastIndex) downTo (camera - 1f).toInt().coerceAtLeast(0)) {
        val word = tunnel.words[j]
        val depth = j - camera
        val presence = wordAlpha(depth) * if (j == front) tunnel.holdAt(j, ms) else 1f
        if (presence <= 0.01f) continue
        val print = press.of(j)
        when {
            !moved -> word(word, print, shape, depth, presence, glow = if (j == front) presence else 0f)
            smears != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> smears.draw(this, word, print, shape, j - before, depth, presence)
            // Without shaders the same light is laid down a few whole words at a time.
            else -> for (i in 0 until Copies) {
                val t = (i + 0.5f) / Copies
                word(word, print, shape, (j - before) * (1f - t) + depth * t, presence / (Copies - i) * 1.25f, glow = 0f)
            }
        }
    }
}

private const val Copies = 7

private val ink = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

/** One word, [depth] places from the camera: the same perspective moves it down, outward and closer at once. */
private fun DrawScope.word(word: StageWord, print: WordPrint, shape: StageShape, depth: Float, alpha: Float, glow: Float) {
    val near = nearAt(depth)
    val fit = minOf(1f, shape.widest / print.width)
    val scale = near * fit
    // Long words take the middle; short ones swing out to their side.
    val swing = word.side * shape.swing * (1f - 0.8f * print.width * fit / shape.widest) * maxOf(near, 0.75f)
    val x = size.width / 2f + swing
    val y = shape.vanishY + shape.path * near
    if (y - print.height * 0.6f * scale > size.height) return
    drawIntoCanvas {
        val canvas = it.nativeCanvas
        canvas.save()
        canvas.translate(x, y)
        if (word.slanted) canvas.skew(-0.16f, 0f)
        canvas.scale(scale, scale)
        canvas.translate(-print.width / 2f, -print.height / 2f)
        if (glow > 0.01f) {
            ink.alpha = (0.5f * glow * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawBitmap(print.halo, null, RectF(-print.bleed, -print.bleed, print.width + print.bleed, print.height + print.bleed), ink)
        }
        ink.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        canvas.drawBitmap(print.image, null, RectF(0f, 0f, print.width, print.height), ink)
        canvas.restore()
    }
}

/**
 * A word while the camera moves: everything it passed through while the shutter was open, gathered along the
 * lines that run out of the vanishing point. One pass over the ground it covers, so a word flying past the
 * camera costs about what one standing still does.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class WordSmear private constructor(private val shader: RuntimeShader) {
    private val paint = Paint().apply { shader = this@WordSmear.shader }

    companion object {
        fun orNull(taps: Int): WordSmear? = compileShader(SmearSource.replace("TAPS", taps.toString()))?.let(::WordSmear)
    }

    fun draw(scope: DrawScope, word: StageWord, print: WordPrint, shape: StageShape, before: Float, now: Float, alpha: Float) = with(scope) {
        val from = nearAt(before)
        val to = nearAt(now)
        val fit = minOf(1f, shape.widest / print.width)
        val swing = word.side * shape.swing * (1f - 0.8f * print.width * fit / shape.widest)
        val slant = if (word.slanted) 0.16f else 0f
        var left = size.width
        var top = size.height
        var right = 0f
        var bottom = 0f
        for (near in floatArrayOf(from, to)) {
            val x = size.width / 2f + swing * maxOf(near, 0.75f)
            val y = shape.vanishY + shape.path * near
            val h = print.height * fit * near / 2f
            val w = print.width * fit * near / 2f + h * slant
            left = minOf(left, x - w)
            right = maxOf(right, x + w)
            top = minOf(top, y - h)
            bottom = maxOf(bottom, y + h)
        }
        left = left.coerceAtLeast(0f)
        top = top.coerceAtLeast(0f)
        right = right.coerceAtMost(size.width)
        bottom = bottom.coerceAtMost(size.height)
        if (right <= left || bottom <= top) return@with
        shader.setInputShader("word", print.shader ?: return@with)
        shader.setFloatUniform("vanish", size.width / 2f, shape.vanishY)
        shader.setFloatUniform("path", swing, shape.path)
        shader.setFloatUniform("near", from, to)
        shader.setFloatUniform("span", print.width / 2f, print.height / 2f)
        shader.setFloatUniform("texel", print.image.width / print.width, fit)
        shader.setFloatUniform("slant", slant)
        shader.setFloatUniform("strength", alpha)
        drawIntoCanvas { it.nativeCanvas.drawRect(left, top, right, bottom, paint) }
    }
}

private const val SmearSource = """
uniform shader word;
uniform float2 vanish;
uniform float2 path;
uniform float2 near;
uniform float2 span;
uniform float2 texel;
uniform float slant;
uniform float strength;

half4 main(float2 p) {
    // A different start for every pixel: what would be separate copies of the word becomes grain too fine to see.
    float start = fract(52.9829189 * fract(dot(p, float2(0.06711056, 0.00583715))));
    half4 sum = half4(0.0);
    for (int i = 0; i < TAPS; i++) {
        float t = (float(i) + start) / float(TAPS);
        float n = mix(near.x, near.y, t);
        float2 v = p - vanish - float2(path.x * max(n, 0.75), path.y * n);
        v.x += slant * v.y;
        float2 u = v / (n * texel.y) + span;
        sum += word.eval(u * texel.x);
    }
    return sum * half(strength / float(TAPS));
}
"""

/** Dust in the headlights: each speck leaves the vanishing point and stretches into a line as it nears. */
internal class Speck(seed: Int) {
    private val random = Random(seed * 6151 + 17)
    private val turn = random.nextFloat() * 6.2832f
    private val start = random.nextFloat()
    private val pace = 0.5f + random.nextFloat() * 0.9f
    private val weight = 0.5f + random.nextFloat() * 0.9f

    fun draw(scope: DrawScope, flight: Float, energy: Float) = with(scope) {
        val life = (start + flight * pace) % 1f
        val out = life.pow(2.1f) * hypot(size.width, size.height) * 0.62f
        if (out < size.minDimension * 0.10f) return@with
        val way = Offset(cos(turn), sin(turn))
        val from = Offset(size.width / 2f, size.height * 0.30f) + way * out
        if (from.x < 0f || from.x > size.width || from.y < 0f || from.y > size.height) return@with
        val to = from + way * (out * (0.012f + 0.085f * energy))
        val alpha = (life * 2.2f).coerceAtMost(1f) * (1f - life).pow(0.6f) * 0.62f
        drawLine(
            Brush.linearGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = alpha)), start = from, end = to),
            from, to, strokeWidth = weight * 1.3f * density * (0.5f + life), cap = StrokeCap.Round,
        )
    }
}

/** What the light around the rim answers to: how far it has run, the last word's impact and the song's beat. */
internal class RimState(val seconds: Float, val energy: Float, val level: Float, val beams: Float, val tint: Color, val wisps: Boolean)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class RimLight private constructor(private val shader: RuntimeShader) {
    private val brush = ShaderBrush(shader)

    companion object {
        fun orNull(): RimLight? = compileShader(EdgeLight)?.let(::RimLight)
    }

    /** [unit] is the sheet's own pixel, which every width in the light is counted in. */
    fun draw(scope: DrawScope, state: RimState, unit: Float) = with(scope) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("time", state.seconds)
        shader.setFloatUniform("energy", state.energy)
        shader.setFloatUniform("level", state.level)
        shader.setFloatUniform("beams", state.beams)
        shader.setFloatUniform("unit", unit)
        shader.setFloatUniform("wisps", if (state.wisps) 1f else 0f)
        shader.setFloatUniform("tint", state.tint.red, state.tint.green, state.tint.blue)
        drawRect(brush)
    }
}

/** The rim before phones could run shaders: four soft edges that swell with the song. */
internal fun DrawScope.plainRim(state: RimState, unit: Float) {
    if (state.beams <= 0.004f) return
    val tint = state.tint
    val reach = unit * (70f + 60f * state.level)
    for (edge in 0..3) {
        val power = (0.14f + 0.34f * state.level) * (0.55f + 0.45f * sin(state.seconds * 0.5f + edge * 1.57f)) * state.beams
        val lit = listOf(tint.copy(alpha = power), tint.copy(alpha = power * 0.3f), tint.copy(alpha = 0f))
        when (edge) {
            0 -> drawRect(Brush.verticalGradient(lit, 0f, reach), size = Size(size.width, reach))
            1 -> drawRect(Brush.horizontalGradient(lit.reversed(), size.width - reach, size.width), Offset(size.width - reach, 0f), Size(reach, size.height))
            2 -> drawRect(Brush.verticalGradient(lit.reversed(), size.height - reach, size.height), Offset(0f, size.height - reach), Size(size.width, reach))
            else -> drawRect(Brush.horizontalGradient(lit, 0f, reach), size = Size(reach, size.height))
        }
    }
}

/**
 * Light around the rim of the screen: two bands of white, opposite each other and always on the move, each
 * a little over a third of the way round. A band is solid at the very edge, thickest in its middle and
 * drawn out to nothing at its ends, and its glow falls well into the picture. `level` is the song, which
 * the bands and their glow swell with; `energy` is the last word's impact, which the wisps answer to.
 */
private const val EdgeLight = """
uniform float2 size;
uniform float time;
uniform float energy;
uniform float level;
uniform float beams;
uniform float unit;
uniform float wisps;
uniform float3 tint;

// Light thrown through moving water: a few bright threads that wander, part and fade.
float strand(float2 q, float at, float bend, float seed) {
    float y = at + bend * sin(q.x * 3.1 + time * 0.23 + seed) + 0.11 * sin(q.x * 7.3 - time * 0.31 + seed * 2.0) + 0.035 * sin(q.x * 17.0 + time * 0.47);
    float d = q.y - y;
    float alive = smoothstep(0.15, 0.95, 0.5 + 0.5 * sin(q.x * 5.2 + seed * 3.0 - time * 0.29));
    return (0.55 * exp(-abs(d) / (d > 0.0 ? 0.055 : 0.012)) + 1.25 * exp(-abs(d) / 0.0065)) * alive;
}

// How far round the rim, 0 to 1, the point lies that p is seen against from the middle.
float around(float2 q) {
    float m = max(max(abs(q.x), abs(q.y)), 0.0001);
    float2 e = q / m * size * 0.5;
    float w = size.x;
    float h = size.y;
    float s;
    if (abs(q.y) >= abs(q.x)) {
        s = q.y < 0.0 ? e.x + w * 0.5 : w + h + (w * 0.5 - e.x);
    } else {
        s = q.x > 0.0 ? w + e.y + h * 0.5 : 2.0 * w + h + (h * 0.5 - e.y);
    }
    return s / (2.0 * (w + h));
}

float band(float s, float head, float span) {
    float d = fract(s - head) / span;
    if (d >= 1.0) return 0.0;
    return smoothstep(0.0, 0.42, d) * (1.0 - smoothstep(0.58, 1.0, d));
}

half4 main(float2 p) {
    float2 c = size * 0.5;
    float2 q = (p - c) / c;
    float d = min(min(p.x, size.x - p.x), min(p.y, size.y - p.y));
    float light = 0.0;
    if (beams > 0.0) {
        float s = around(q);
        float turn = time * 0.062 + 0.02 * sin(time * 0.37);
        float b = max(band(s, turn, 0.40), band(s, turn + 0.5, 0.37));
        float swell = 0.80 + 0.20 * sin(s * 40.0 - time * 2.3) * sin(s * 17.0 + time * 1.3);
        float power = b * (0.72 + 0.28 * level);
        float thick = unit * (0.8 + (6.0 + 7.0 * level) * b * b * swell);
        float core = (1.0 - smoothstep(thick * 0.55, thick + unit, d)) * min(1.0, b * 2.4);
        float glow = exp(-d / (unit * (7.0 + 11.0 * level))) * 0.70
                   + exp(-d / (unit * (34.0 + 40.0 * level))) * 0.40
                   + exp(-d / (unit * (130.0 + 90.0 * level))) * 0.17;
        light = clamp(core + glow * power, 0.0, 1.0) * beams;
    }

    float smoke = 0.0;
    if (wisps > 0.5) {
        float left = (strand(q, 0.12, 0.30, 0.7) + 0.7 * strand(q, 0.52, 0.16, 2.9)) * smoothstep(0.35, 0.8, -q.x);
        float right = (strand(q, 0.30, 0.26, 4.1) + 0.7 * strand(q, -0.22, 0.18, 1.8)) * smoothstep(0.35, 0.8, q.x);
        smoke = (left + right) * (0.10 + 0.14 * energy) * (1.0 - smoothstep(0.6, 1.0, abs(q.y)));
    }
    half3 cool = half3(0.95, 0.98, 1.0) * half3(mix(tint, float3(1.0), smoothstep(0.75, 1.0, light)));
    float v = clamp(light + smoke, 0.0, 1.0);
    return half4(cool * v, v);
}
"""
