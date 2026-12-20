/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class CoverMeltTest {
    private fun cover(ground: Int, spot: Int) = Bitmap().apply {
        allocPixels(ImageInfo.makeN32(600, 600, ColorAlphaType.PREMUL))
        val canvas = Canvas(this)
        canvas.clear(ground)
        for (i in 0..5) canvas.drawCircle(60f + i * 100f, 90f + (i * 170f) % 400f, 70f, Paint().apply { color = spot })
        canvas.close()
    }

    private val red = 0xFFB02020.toInt()
    private val blue = 0xFF1F50C0.toInt()

    private fun strip(millis: Int): Bitmap {
        val from = cover(red, 0xFFFFD060.toInt())
        val to = cover(blue, 0xFFE0F0FF.toInt())
        val scene = ImageComposeScene(1500, 300)
        try {
            scene.setContent {
                Row {
                    for (step in 0..4) Canvas(Modifier.size(300.dp)) {
                        CoverMelt.draw(this, CoverMelt.crop(from, size.width, size.height), CoverMelt.crop(to, size.width, size.height), step / 4f, millis, 7, 20f)
                    }
                }
            }
            val image = scene.render()
            File("build/renders").mkdirs()
            File("build/renders/melt-$millis.png").writeBytes(image.encodeToData()!!.bytes)
            return Bitmap.makeFromImage(image)
        } finally {
            scene.close()
        }
    }

    private fun near(expected: Int, actual: Int) = listOf(0, 8, 16).forEach {
        assertEquals(((expected shr it) and 0xFF).toFloat(), ((actual shr it) and 0xFF).toFloat(), 3f)
    }

    @Test
    fun bothKindsStartOnOneCoverAndEndOnTheOther() {
        for (millis in listOf(450, 6_000)) {
            val strip = strip(millis)
            // The first and last of the five, at a corner the spots leave clear.
            near(red, strip.getColor(6, 292))
            near(blue, strip.getColor(1206, 292))
        }
    }
}
