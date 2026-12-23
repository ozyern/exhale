/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.lyricsflow.immersive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.ozyern.exhale.ui.utils.resize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** A cover as the stage uses it: itself, and the light that is left of it with mirrors to either side. */
internal class StageCover(val sharp: Bitmap, val soft: Bitmap, val luma: Float, val colors: List<Color>) {
    val shader = BitmapShader(sharp, Shader.TileMode.MIRROR, Shader.TileMode.CLAMP)

    companion object {
        private const val Small = 90

        suspend fun load(context: Context, url: String): StageCover? = withContext(Dispatchers.Default) {
            runCatching {
                val request = ImageRequest.Builder(context).data(url.resize(1080, 1080)).allowHardware(false).build()
                context.imageLoader.execute(request).image?.toBitmap()?.let(::of)
            }.getOrNull()
        }

        fun of(cover: Bitmap): StageCover {
            // Short of the very edge: some covers end in a darker line, which a mirror would double.
            val crop = (minOf(cover.width, cover.height) * 0.988f).toInt().coerceAtLeast(1)
            val src = Rect((cover.width - crop) / 2, (cover.height - crop) / 2, (cover.width + crop) / 2, (cover.height + crop) / 2)
            val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
            val side = crop.coerceAtMost(1080)
            val sharp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            Canvas(sharp).drawBitmap(cover, src, Rect(0, 0, side, side), smooth)
            // Down by halves, so a fine pattern can't alias into the light.
            var step = sharp
            while (step.width > Small * 2) step = Bitmap.createScaledBitmap(step, step.width / 2, step.height / 2, true)
            val soft = Bitmap.createBitmap(Small * 3, Small, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(soft)
            for (tile in 0..2) {
                canvas.save()
                canvas.translate((if (tile == 1) tile else tile + 1) * Small.toFloat(), 0f)
                if (tile != 1) canvas.scale(-1f, 1f)
                canvas.drawBitmap(step, null, RectF(0f, 0f, Small.toFloat(), Small.toFloat()), smooth)
                canvas.restore()
            }
            val pixels = IntArray(soft.width * soft.height)
            soft.getPixels(pixels, 0, soft.width, 0, 0, soft.width, soft.height)
            repeat(3) { blur(pixels, soft.width, soft.height, radius = 5) }
            soft.setPixels(pixels, 0, soft.width, 0, 0, soft.width, soft.height)
            // How bright the cover is: white type over a pale one needs more held back behind it.
            var light = 0f
            for (y in 0 until Small) for (x in Small until Small * 2) {
                val c = pixels[y * soft.width + x]
                light += ((c shr 16 and 0xFF) * 0.299f + (c shr 8 and 0xFF) * 0.587f + (c and 0xFF) * 0.114f) / 255f
            }
            return StageCover(sharp, soft, light / (Small * Small), boldColors(step))
        }

        /** Up to three of the cover's strongest colours: its pixels gathered by hue, the vivid ones counting for most. */
        private fun boldColors(cover: Bitmap): List<Color> {
            val side = 24
            val pixels = IntArray(side * side)
            Bitmap.createScaledBitmap(cover, side, side, true).getPixels(pixels, 0, side, 0, 0, side, side)
            val hues = Array(12) { FloatArray(4) }
            val hsv = FloatArray(3)
            for (c in pixels) {
                android.graphics.Color.colorToHSV(c, hsv)
                if (hsv[1] < 0.18f || hsv[2] < 0.18f) continue
                val weight = hsv[1] * hsv[2]
                val hue = hues[(hsv[0] / 30f).toInt().coerceIn(0, 11)]
                hue[0] += weight
                hue[1] += (c shr 16 and 0xFF) * weight
                hue[2] += (c shr 8 and 0xFF) * weight
                hue[3] += (c and 0xFF) * weight
            }
            return hues.filter { it[0] > 0f }.sortedByDescending { it[0] }.take(3).map { Color(it[1] / it[0] / 255f, it[2] / it[0] / 255f, it[3] / it[0] / 255f) }
        }

        /** One box blur each way; three of them make a soft, round one. */
        private fun blur(pixels: IntArray, width: Int, height: Int, radius: Int) {
            val line = IntArray(maxOf(width, height))
            fun pass(count: Int, length: Int, at: (Int, Int) -> Int) {
                val n = radius * 2 + 1
                for (row in 0 until count) {
                    for (i in 0 until length) line[i] = pixels[at(row, i)]
                    var r = 0
                    var g = 0
                    var b = 0
                    for (i in -radius..radius) {
                        val c = line[i.coerceIn(0, length - 1)]
                        r += c shr 16 and 0xFF; g += c shr 8 and 0xFF; b += c and 0xFF
                    }
                    for (i in 0 until length) {
                        pixels[at(row, i)] = (0xFF shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
                        val gone = line[(i - radius).coerceAtLeast(0)]
                        val next = line[(i + radius + 1).coerceAtMost(length - 1)]
                        r += (next shr 16 and 0xFF) - (gone shr 16 and 0xFF)
                        g += (next shr 8 and 0xFF) - (gone shr 8 and 0xFF)
                        b += (next and 0xFF) - (gone and 0xFF)
                    }
                }
            }
            pass(height, width) { row, i -> row * width + i }
            pass(width, height) { column, i -> i * width + column }
        }
    }
}

/** The cover on show and the one it is taking over from. */
@Stable
internal class StageCoverState {
    var current by mutableStateOf<StageCover?>(null)
        private set
    private var previous by mutableStateOf<StageCover?>(null)
    private val blend = Animatable(1f)

    val luma: Float
        get() {
            val now = current?.luma ?: return 0f
            val before = previous?.luma ?: now
            return before + (now - before) * blend.value
        }

    /** [cover] at once, with nothing before it. */
    suspend fun put(cover: StageCover) {
        previous = null
        current = cover
        blend.snapTo(1f)
    }

    suspend fun show(cover: StageCover) {
        previous = current ?: return put(cover)
        blend.snapTo(0f)
        current = cover
        blend.animateTo(1f, tween(900))
        previous = null
    }

    /** The soft ground over the whole stage, then the cover itself coming into [focus] at the top of it. */
    fun draw(scope: DrawScope, shift: Float, focus: Float) {
        previous?.let { scope.ground(it, shift, 1f) }
        current?.let { scope.ground(it, shift, blend.value) }
        current?.let { scope.melting(it, shift, blend.value * (0.25f + 0.75f * focus), rise = scope.size.height * (0.10f - 0.16f * focus), until = 0.28f + 0.52f * focus) }
    }
}

@Composable
internal fun rememberStageCover(url: String?): StageCoverState {
    val context = LocalContext.current
    val state = remember { StageCoverState() }
    LaunchedEffect(url) {
        url?.let { StageCover.load(context, it) }?.let { state.show(it) }
    }
    return state
}

private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
private val melt = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

private fun DrawScope.ground(cover: StageCover, shift: Float, alpha: Float) {
    // A wide stage sees the mirrors; however wide it is, they reach its edges.
    val h = maxOf(size.height * 1.2f, size.width / 2.4f)
    val w = h * 3f
    val left = (size.width - w) / 2f + shift
    val top = (size.height - h) / 2f
    smooth.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
    drawIntoCanvas { it.nativeCanvas.drawBitmap(cover.soft, null, RectF(left, top, left + w, top + h), smooth) }
}

private fun DrawScope.melting(cover: StageCover, shift: Float, alpha: Float, rise: Float, until: Float) {
    val scale = size.height * 1.16f / cover.sharp.height
    val side = cover.sharp.width * scale
    val left = (size.width - side) / 2f + shift
    val top = (size.height - side) / 2f + rise
    val end = size.height * until
    cover.shader.setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate(left, top) })
    val opaque = 0xFF000000.toInt()
    val down = LinearGradient(0f, 0f, 0f, end, intArrayOf(opaque, opaque, 0), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    var picture: Shader = ComposeShader(cover.shader, down, PorterDuff.Mode.DST_IN)
    // On its side, the cover gives way to its own light before it reaches its edges.
    if (size.width > side * 0.9f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val across = LinearGradient(left, 0f, left + side, 0f, intArrayOf(0, opaque, opaque, 0), floatArrayOf(0.02f, 0.26f, 0.74f, 0.98f), Shader.TileMode.CLAMP)
        picture = ComposeShader(picture, across, PorterDuff.Mode.DST_IN)
    }
    melt.shader = picture
    melt.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
    drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, end, melt) }
}
