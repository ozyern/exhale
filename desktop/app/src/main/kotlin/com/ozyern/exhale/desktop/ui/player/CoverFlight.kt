/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Color4f
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.RRect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Rect as SkRect
import kotlin.math.pow

/**
 * The cover on its way from the dock to being the whole player. It lifts out of the dock as the very tile
 * that was there and grows to the window's height in one unbroken movement, rising a little ahead of its
 * drift to the middle, while its mirrored sides run out of it to either edge. The spring behind the progress
 * is all the easing there is; every part of the cover only leans on it, so nothing stops and starts again on
 * the way. It is the player's own [CoverPlate] throughout, so it ends exactly where [drawPlate] has it.
 */
internal object CoverFlight {
    /** Full size a little before the spring is done, or the last of its tail would be spent creeping to the edge. */
    private const val Grown = 0.97f

    /** From here on nothing under the flight can be seen. */
    const val GroundSolid = 0.72f

    /** How far the player itself has come in over the cover: its type and controls, while the cover is still settling. */
    fun player(p: Float): Float = ramp(p, 0.60f, 0.96f)

    private fun ramp(p: Float, from: Float, to: Float): Float {
        val t = ((p - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun ease(p: Float, power: Float): Float = 1f - (1f - (p / Grown).coerceIn(0f, 1f)).pow(power)

    /** The tile's place at [p], in a window [width] by [height]. */
    fun tile(p: Float, dock: Rect, width: Float, height: Float): Rect {
        val out = ease(p, 1.6f)
        val side = lerp(dock.width, height, out)
        val x = lerp(dock.center.x, width / 2f, out)
        val y = lerp(dock.center.y, height / 2f, ease(p, 2.1f))
        return Rect(x - side / 2f, y - side / 2f, x + side / 2f, y + side / 2f)
    }

    fun DrawScope.draw(cover: CoverPlateState, p: Float, dock: Rect) {
        val plate = cover.current ?: return
        drawRect(Color.Black.copy(alpha = ramp(p, 0f, GroundSolid)))
        val tile = tile(p, dock, size.width, size.height)
        val spread = ramp(p, 0.26f, Grown)
        val reach = maxOf(tile.left, 0f) * spread
        val corner = lerp(lerp(6.dp.toPx(), 24.dp.toPx(), ramp(p, 0f, 0.4f)), 0f, ramp(p, 0.36f, 0.92f))
        val box = RRect.makeXYWH(tile.left - reach, tile.top, tile.width + reach * 2f, tile.height, corner)
        drawIntoCanvas { target ->
            val canvas = target.nativeCanvas
            val afloat = ramp(p, 0.02f, 0.2f) * (1f - ramp(p, 0.4f, 0.8f))
            if (afloat > 0.01f) {
                Paint().use {
                    it.color4f = Color4f(0f, 0f, 0f, 0.55f * afloat)
                    // A mask blur of a rounded rect is worked out in one shader; an image blur would be several passes, every frame.
                    it.maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, 26.dp.toPx())
                    canvas.drawRRect(RRect.makeXYWH(tile.left, tile.top + 16.dp.toPx(), tile.width, tile.height, corner), it)
                }
            }
            fun lay(plate: CoverPlate, alpha: Float) = Paint().use { paint ->
                val image = plate.wide.asSkiaBitmap()
                val scale = tile.height / image.height
                val cover = image.makeShader(
                    FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR,
                    Matrix33(scale, 0f, tile.center.x - image.width * scale / 2f, 0f, scale, tile.top, 0f, 0f, 1f),
                )
                paint.isAntiAlias = true
                paint.color4f = Color4f(0f, 0f, 0f, alpha)
                paint.shader = if (reach <= 1f || spread >= 0.999f) {
                    cover
                } else {
                    // The bleed has no front edge: it is thin where it is going and solid where it has been.
                    val solid = Color4f(0f, 0f, 0f, 1f)
                    val clear = Color4f(0f, 0f, 0f, 0f)
                    val seam = reach / box.width * (1f - 0.92f * spread)
                    val full = reach / box.width * 0.9f * spread
                    val mask = Shader.makeLinearGradient(
                        box.left, 0f, box.right, 0f,
                        Gradient(
                            Gradient.Colors(
                                arrayOf(clear, solid, solid, clear),
                                floatArrayOf(0f, maxOf(seam, reach / box.width - full).coerceAtMost(0.5f), minOf(1f - seam, 1f - reach / box.width + full).coerceAtLeast(0.5f), 1f),
                                FilterTileMode.CLAMP,
                            ),
                        ),
                    )
                    Shader.makeBlend(BlendMode.DST_IN, cover, mask)
                }
                if (corner > 0.5f) canvas.drawRRect(box, paint) else canvas.drawRect(SkRect.makeLTRB(box.left, box.top, box.right, box.bottom), paint)
            }
            // The cover itself can arrive in mid-air, over whatever set off in its place.
            cover.previous?.let { lay(it, 1f) }
            lay(plate, if (cover.previous == null) 1f else cover.blend.value)
        }
    }
}
