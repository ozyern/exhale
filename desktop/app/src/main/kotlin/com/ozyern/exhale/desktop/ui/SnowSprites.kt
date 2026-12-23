/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import com.ozyern.exhale.desktop.ui.Velvet.argb
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface

/**
 * The flakes, each painted once: a bright core melting into its own glow. Drawing one after that is
 * copying a small picture, so a sky full of them costs next to nothing.
 */
internal enum class SnowSprite(side: Int, color: Int, vararg stops: Pair<Float, Float>) {
    Far(32, Ivory, 0f to 1f, 0.34f to 0.95f, 0.46f to 0.20f, 0.72f to 0.05f, 1f to 0f),
    Mid(64, Ivory, 0f to 1f, 0.19f to 0.96f, 0.26f to 0.30f, 0.54f to 0.10f, 1f to 0f),
    Ember(64, Candle, 0f to 1f, 0.19f to 0.94f, 0.26f to 0.32f, 0.54f to 0.12f, 1f to 0f),
    Near(96, Ivory, 0f to 0.62f, 0.34f to 0.56f, 0.58f to 0.34f, 0.80f to 0.09f, 1f to 0f);

    private val picture: Image by lazy {
        val half = side / 2f
        val gradient = Velvet.gradient(*stops.map { (at, alpha) -> at to argb(alpha, color) }.toTypedArray())
        Surface.makeRasterN32Premul(side, side).use { surface ->
            Shader.makeRadialGradient(half, half, half, gradient).use { shader ->
                Paint().use {
                    it.shader = shader
                    it.isDither = true
                    surface.canvas.drawCircle(half, half, half, it)
                }
            }
            surface.makeImageSnapshot()
        }
    }

    /** [radius] is out to where the glow ends; [paint] lends its alpha. */
    fun stamp(canvas: Canvas, x: Float, y: Float, radius: Float, paint: Paint) {
        val image = picture
        canvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), Rect.makeLTRB(x - radius, y - radius, x + radius, y + radius), SamplingMode.LINEAR, paint, true)
    }
}

private const val Ivory = 0xFFFAF4
private const val Candle = 0xFFE2B0
