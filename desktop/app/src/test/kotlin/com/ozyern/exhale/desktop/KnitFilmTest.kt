/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import org.jetbrains.skia.Image
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs

class KnitFilmTest {
    private val mark = Image.makeFromEncoded(javaClass.getResourceAsStream("/artwork/fruitcake_mark.webp")!!.use { it.readAllBytes() })

    private fun frame(film: KnitFilm, w: Int, h: Int, t: Float, name: String? = null): IntArray {
        val picture = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val pixels = (picture.raster.dataBuffer as DataBufferInt).data
        film.draw(pixels, t)
        System.getenv("EXHALE_RENDER_DIR")?.let { if (name != null) ImageIO.write(picture, "png", File(it, "$name.png")) }
        return pixels
    }

    private fun lit(pixel: Int) = maxOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF)

    @Test
    fun itComesOutOfBlackAndFillsWithCrimson() {
        val (w, h) = 1959 to 1280
        KnitFilm(w, h, false, mark).use { film ->
            assertTrue(frame(film, w, h, 0f).all { it and 0xFFFFFF == 0 })
            for (t in listOf(0.2f, 0.35f, 0.5f, 0.7f, 0.95f, 1.1f, 1.3f)) frame(film, w, h, t, "film-${(t * 100).toInt()}")
            val formed = frame(film, w, h, KnitFilm.Settled)
            for (corner in listOf(0, w - 1, (h - 1) * w, h * w - 1)) {
                val red = formed[corner] shr 16 and 0xFF
                assertTrue("corner $red", red in 0x16..0x30)
                assertTrue(red > 2 * (formed[corner] shr 8 and 0xFF))
            }
        }
    }

    @Test
    fun onPureBlackItsEdgesAreBlack() {
        val (w, h) = 1306 to 853
        KnitFilm(w, h, true, mark).use { film ->
            val formed = frame(film, w, h, KnitFilm.Settled, "film-black")
            for (corner in listOf(0, w - 1, (h - 1) * w, h * w - 1)) assertEquals(0, formed[corner] and 0xFFFFFF)
        }
    }

    /** The lens and the star behind the mark have the window's own middle, at any size of it. */
    @Test
    fun itIsInTheMiddle() {
        for ((w, h) in listOf(1306 to 853, 1307 to 854, 1959 to 1280, 2612 to 1706)) KnitFilm(w, h, true, mark).use { film ->
            val formed = frame(film, w, h, 0.6f)
            // The star's points, outside the lens, are the same on both sides.
            var apart = 0
            for (x in 0 until w / 5) for (y in 0 until h) if (abs(lit(formed[y * w + x]) - lit(formed[y * w + w - 1 - x])) > 2) apart++
            assertTrue("$w x $h: $apart", apart == 0)
            for (x in 0 until w) for (y in 0 until h / 6) if (abs(lit(formed[y * w + x]) - lit(formed[(h - 1 - y) * w + x])) > 2) apart++
            assertTrue("$w x $h: $apart", apart == 0)
        }
    }

    /** Late in the film only the lens is drawn again, which has to come to the same as drawing everything. */
    @Test
    fun drawingOnlyTheLensLeavesNothingBehind() {
        val (w, h) = 1306 to 853
        KnitFilm(w, h, false, mark).use { film ->
            val kept = IntArray(w * h)
            var t = 0f
            while (t < KnitFilm.Duration) {
                film.draw(kept, t)
                t += 1 / 60f
            }
            assertTrue(film.changed.width < w)
            val last = t - 1 / 60f
            KnitFilm(w, h, false, mark).use { fresh -> assertTrue(frame(fresh, w, h, last).contentEquals(kept)) }
        }
    }

    @Test
    fun aFrameIsQuickEnoughToBeSeenMoving() {
        val (w, h) = 1959 to 1280
        val began = System.nanoTime()
        KnitFilm(w, h, false, mark).use { film ->
            println("film: set out in ${(System.nanoTime() - began) / 1_000_000} ms")
            val took = (0 until 90).map { i ->
                val from = System.nanoTime()
                frame(film, w, h, i / 60f)
                (System.nanoTime() - from) / 1e6
            }
            println("film: frames ${took.take(12).joinToString { "%.0f".format(it) }}; later median %.1f, worst %.1f".format(took.drop(20).sorted()[35], took.drop(20).max()))
            assertTrue(took.drop(20).sorted()[35] < 60)
        }
    }
}
