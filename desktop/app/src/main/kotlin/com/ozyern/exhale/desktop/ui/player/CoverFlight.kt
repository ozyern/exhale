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
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.RRect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Rect as SkRect

/**
 * The cover on its way from the dock to being the whole player. It lifts out of the dock as the very tile
 * that was there, comes to rest for a breath as a card in the middle, then grows to the window's height
 * while its mirrored sides run out of it to either edge. It is the player's own [CoverPlate] all the way,
 * so at the end of the flight it lies exactly where [drawPlate] has it.
 */
internal object CoverFlight {
    private const val Landed = 0.56f
    private const val Grown = 0.86f

    /** How far the player itself has come in over the cover: its type and controls, once there is something to sit on. */
    fun player(p: Float): Float = ramp(p, 0.80f, 0.985f)

    private fun ramp(p: Float, from: Float, to: Float): Float {
        val t = ((p - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** The tile's place at [p], in a window [width] by [height]. */
    fun tile(p: Float, dock: Rect, width: Float, height: Float): Rect {
        val card = height * 0.56f
        val out = ramp(p, 0f, Landed)
        val grow = ramp(p, Landed - 0.10f, Grown)
        val side = lerp(lerp(dock.width, card, out), height, grow)
        // It climbs ahead of its drift to the middle, so it is lifted out of the dock rather than slid along it.
        val climb = 1f - (1f - out) * (1f - out)
        val x = lerp(dock.center.x, width / 2f, out)
        val y = lerp(lerp(dock.center.y, height * 0.47f, climb), height / 2f, grow)
        return Rect(x - side / 2f, y - side / 2f, x + side / 2f, y + side / 2f)
    }

    fun DrawScope.draw(plate: CoverPlate, p: Float, dock: Rect) {
        drawRect(Color.Black.copy(alpha = 0.94f * ramp(p, 0.04f, 0.62f) + 0.06f * ramp(p, 0.6f, Grown)))
        val tile = tile(p, dock, size.width, size.height)
        val spread = ramp(p, Landed + 0.02f, 0.97f)
        val reach = maxOf(tile.left, 0f) * spread
        val corner = lerp(lerp(6.dp.toPx(), 22.dp.toPx(), ramp(p, 0f, Landed)), 0f, ramp(p, Landed, Grown))
        val box = RRect.makeXYWH(tile.left - reach, tile.top, tile.width + reach * 2f, tile.height, corner)
        val image = plate.wide.asSkiaBitmap()
        val scale = tile.height / image.height
        val cover = image.makeShader(
            FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR,
            Matrix33(scale, 0f, tile.center.x - image.width * scale / 2f, 0f, scale, tile.top, 0f, 0f, 1f),
        )
        drawIntoCanvas { target ->
            val canvas = target.nativeCanvas
            val afloat = ramp(p, 0.02f, 0.3f) * (1f - ramp(p, Landed, Grown))
            if (afloat > 0.01f) {
                Paint().use {
                    it.color4f = Color4f(0f, 0f, 0f, 0.55f * afloat)
                    it.imageFilter = ImageFilter.makeBlur(26.dp.toPx(), 26.dp.toPx(), FilterTileMode.DECAL)
                    canvas.drawRRect(RRect.makeXYWH(tile.left, tile.top + 16.dp.toPx(), tile.width, tile.height, corner), it)
                }
            }
            Paint().use { paint ->
                paint.isAntiAlias = true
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
        }
    }
}
