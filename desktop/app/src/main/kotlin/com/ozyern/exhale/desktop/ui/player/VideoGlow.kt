/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ozyern.exhale.desktop.ui.LocalWindowAway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.awt.Rectangle
import java.awt.Robot
import java.awt.image.BufferedImage
import kotlin.math.abs

/** How far, in pixels, the light reaches in under the picture, whose own edge the encoder leaves dark. */
private const val Tuck = 3

/**
 * The light of the picture on the black beside it. Only the picture's two edges nearest the black are ever
 * read, a few pixels deep and ten times a second, and averaged to a dozen patches a side; what is drawn is
 * a picture eight pixels across, stretched.
 */
@Composable
internal fun VideoGlow(playing: Boolean, modifier: Modifier) {
    val light = remember { PictureEdges() }
    var frame by remember { mutableIntStateOf(0) }
    val window = LocalWindowAway.current
    LaunchedEffect(playing) {
        while (true) {
            window.awaitBack()
            withContext(Dispatchers.IO) { light.read() }
            repeat(3) {
                light.ease()
                frame++
                delay(33)
            }
            if (!playing && light.settled) break
        }
    }
    Canvas(modifier) {
        frame
        val picture = VideoSlot.rect.value ?: return@Canvas
        val stage = VideoSlot.stage.value ?: return@Canvas
        val left = picture.left - stage.left
        val top = picture.top - stage.top
        val (first, second) = light.images ?: return@Canvas
        if (left > 2) {
            val size = IntSize(left + Tuck, picture.height)
            drawImage(first, dstOffset = IntOffset(0, top), dstSize = size, filterQuality = FilterQuality.High)
            drawImage(second, dstOffset = IntOffset(left + picture.width - Tuck, top), dstSize = size, filterQuality = FilterQuality.High)
        } else if (top > 2) {
            val size = IntSize(picture.width, top + Tuck)
            drawImage(first, dstOffset = IntOffset(left, 0), dstSize = size, filterQuality = FilterQuality.High)
            drawImage(second, dstOffset = IntOffset(left, top + picture.height - Tuck), dstSize = size, filterQuality = FilterQuality.High)
        }
    }
}

/** Where the picture sits on the screen, for whoever reads its edges. */
internal object VideoPlace {
    @Volatile var onScreen: Rectangle? = null
}

private class PictureEdges {
    private val robot = runCatching { Robot() }.getOrNull()
    private val target = FloatArray(Patches * 6)
    private val now = FloatArray(Patches * 6)
    private var upright = true
    var images: Pair<ImageBitmap, ImageBitmap>? = null
        private set
    val settled: Boolean get() = now.indices.all { abs(now[it] - target[it]) < 0.01f }

    fun read() {
        val place = VideoPlace.onScreen ?: return
        val picture = VideoSlot.rect.value ?: return
        val stage = VideoSlot.stage.value ?: return
        if (place.width < 40 || place.height < 40) return
        upright = picture.left - stage.left > 2
        // Nothing beside the picture to light.
        if (!upright && picture.top - stage.top <= 2) return
        for (side in 0..1) {
            val strip = if (upright) {
                Rectangle(if (side == 0) place.x + 2 else place.x + place.width - 2 - Depth, place.y, Depth, place.height)
            } else {
                Rectangle(place.x, if (side == 0) place.y + 2 else place.y + place.height - 2 - Depth, place.width, Depth)
            }
            val shot = runCatching { robot?.createScreenCapture(strip) }.getOrNull() ?: return
            val long = if (upright) shot.height else shot.width
            for (patch in 0 until Patches) {
                var r = 0
                var g = 0
                var b = 0
                var n = 0
                for (i in patch * long / Patches until (patch + 1) * long / Patches step 5) for (j in 0 until Depth step 2) {
                    val c = if (upright) shot.getRGB(j, i) else shot.getRGB(i, j)
                    r += c shr 16 and 0xFF
                    g += c shr 8 and 0xFF
                    b += c and 0xFF
                    n++
                }
                if (n == 0) continue
                val at = (side * Patches + patch) * 3
                target[at] = r / (255f * n)
                target[at + 1] = g / (255f * n)
                target[at + 2] = b / (255f * n)
            }
        }
    }

    fun ease() {
        for (i in now.indices) now[i] += (target[i] - now[i]) * 0.22f
        images = paint(0) to paint(1)
    }

    /** One side's patches, dying away from the picture. */
    private fun paint(side: Int): ImageBitmap {
        val image = BufferedImage(if (upright) Reach else Patches, if (upright) Patches else Reach, BufferedImage.TYPE_INT_RGB)
        for (patch in 0 until Patches) for (step in 0 until Reach) {
            val near = if (side == 0) (step + 0.5f) / Reach else 1f - (step + 0.5f) / Reach
            val strength = 0.62f * near * near
            val at = (side * Patches + patch) * 3
            fun part(i: Int) = (now[at + i] * strength * 255f).toInt().coerceIn(0, 255)
            val colour = part(0) shl 16 or (part(1) shl 8) or part(2)
            if (upright) image.setRGB(step, patch, colour) else image.setRGB(patch, step, colour)
        }
        return image.toComposeImageBitmap()
    }

    private companion object {
        const val Patches = 12
        const val Reach = 8
        const val Depth = 6
    }
}
