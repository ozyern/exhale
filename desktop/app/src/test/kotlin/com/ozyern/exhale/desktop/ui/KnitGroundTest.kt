/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.ui.geometry.Offset
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.floor

class KnitGroundTest {
    private fun pixels(image: Image) = Bitmap.makeFromImage(image)

    private fun save(name: String, image: Image) {
        val folder = System.getenv("EXHALE_RENDER_DIR") ?: return
        image.encodeToData(EncodedImageFormat.PNG)?.let { File(folder, "$name.png").writeBytes(it.bytes) }
    }

    @Test
    fun pureBlackIsBlackBetweenTheDots() {
        val image = KnitGround.of(1980f, 1290f, 1.5f, true, 1f)
        save("knit-black", image)
        val bits = pixels(image)
        val field = KnitGround.field(1980f, 1290f, 1.5f)
        var black = 0
        for (y in 0 until 1290) for (x in 0 until 1980) if (bits.getColor(x, y) == 0xFF000000.toInt()) black++
        assertTrue("only $black black pixels with ${field.count} dots", black > 1980 * 1290 * 0.97)
    }

    /** At every scale and shape of window a dot is the same few pixels, never a smear between them. */
    @Test
    fun everyDotFallsOnThePixelsTheSameWay() {
        for ((w, h, density) in listOf(Triple(1920f, 1080f, 1f), Triple(2560f, 1440f, 1.25f), Triple(2560f, 1600f, 1.5f), Triple(1981f, 1287f, 1.5f))) {
            val field = KnitGround.field(w, h, density)
            assertTrue(field.count > 600)
            assertTrue("radius ${field.radius}", field.radius in 1.4f..2.5f)
            for (i in 0 until field.count) {
                assertEquals(0.5f, field.x[i] - floor(field.x[i]), 0f)
                assertEquals(0.5f, field.y[i] - floor(field.y[i]), 0f)
            }
            save("knit-${w.toInt()}x${h.toInt()}", KnitGround.of(w, h, density, false, 1f))
        }
        // What desktop/installer/fruitcake_room.jpg is made from: the setup window, at twice its size.
        save("knit-setup", KnitGround.of(1760f, 1200f, 2f, false, 1f))
    }

    @Test
    fun dotsWarmUnderThePointerAndCoolWithoutIt() {
        val warmth = DotWarmth()
        warmth.fit(1980f, 1290f, 1.5f)
        val at = Offset(1760f, 210f)
        repeat(20) { warmth.advance(0.016f, at) }
        val image = Surface.makeRasterN32Premul(1980, 1290).use {
            it.canvas.drawImage(KnitGround.of(1980f, 1290f, 1.5f, false, 1f), 0f, 0f)
            warmth.draw(it.canvas)
            it.makeImageSnapshot()
        }
        save("knit-warm", image)
        // At rest over them the clock may stop, and once the pointer has left it does too.
        assertFalse((0 until 400).map { warmth.advance(0.016f, at) }.last())
        assertFalse((0 until 400).map { warmth.advance(0.016f, null) }.last())
    }
}
