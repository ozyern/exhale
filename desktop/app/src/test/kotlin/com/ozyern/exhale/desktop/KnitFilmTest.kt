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
import kotlin.math.hypot

class KnitFilmTest {
    private val mark = Image.makeFromEncoded(javaClass.getResourceAsStream("/artwork/fruitcake_mark.webp")!!.use { it.readAllBytes() })

    private fun frame(film: KnitFilm, w: Int, h: Int, t: Float, name: String? = null, gone: Float = 0f): IntArray {
        val picture = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val pixels = (picture.raster.dataBuffer as DataBufferInt).data
        film.draw(pixels, t, gone)
        System.getenv("EXHALE_RENDER_DIR")?.let { if (name != null) ImageIO.write(picture, "png", File(it, "$name.png")) }
        return pixels
    }

    private fun lit(pixel: Int) = maxOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF)

    @Test
    fun itStartsAsThePlainColourOfTheWindow() {
        val (w, h) = 1959 to 1280
        val film = KnitFilm(w, h, false, mark)
        assertTrue(frame(film, w, h, 0f).all { it and 0xFFFFFF == KnitFilm.Ground })
        for (t in listOf(0.15f, 0.3f, 0.5f, 0.75f, 2.5f)) frame(film, w, h, t, "film-${(t * 100).toInt()}")
        frame(film, w, h, 2.5f, "film-gone", 0.35f)
        for (corner in listOf(0, w - 1, (h - 1) * w, h * w - 1)) {
            val color = frame(film, w, h, KnitFilm.Settled)[corner]
            val red = color shr 16 and 0xFF
            assertTrue("corner $red", red in 0x14..0x20)
            assertTrue(red > 2 * (color shr 8 and 0xFF))
        }
    }

    @Test
    fun onPureBlackOnlyTheDotsAreLit() {
        val (w, h) = 1306 to 853
        val film = KnitFilm(w, h, true, mark)
        assertTrue(frame(film, w, h, 0f).all { it and 0xFFFFFF == 0 })
        val formed = frame(film, w, h, KnitFilm.Settled, "film-black")
        val black = formed.count { it and 0xFFFFFF == 0 } / formed.size.toFloat()
        assertTrue("$black", black > 0.85f)
    }

    /** The snowflake behind the mark has the window's own middle, at any size of it. */
    @Test
    fun itIsInTheMiddle() {
        for ((w, h) in listOf(1306 to 853, 1307 to 854, 1959 to 1280, 2612 to 1706)) {
            val formed = frame(KnitFilm(w, h, true, mark), w, h, KnitFilm.Settled)
            val pitch = h / 142f
            var lit = 0
            for (y in 0 until h) for (x in 0 until w) {
                val far = hypot(x + 0.5f - w / 2f, y + 0.5f - h / 2f) / pitch
                if (far !in 27f..45f) continue
                val here = lit(formed[y * w + x])
                if (here > 0) lit++
                val across = abs(here - lit(formed[y * w + w - 1 - x]))
                val down = abs(here - lit(formed[(h - 1 - y) * w + x]))
                assertTrue("$w x $h at $x, $y", across <= 2 && down <= 2)
            }
            assertTrue(lit > 100)
        }
    }

    @Test
    fun nothingIsLeftOfItAtTheEnd() {
        val (w, h) = 1306 to 853
        val film = KnitFilm(w, h, true, mark)
        assertTrue(frame(film, w, h, 3f, gone = 1f).all { it and 0xFFFFFF == 0 })
    }

    @Test
    fun aFrameIsQuickEnoughToBeSeenMoving() {
        val (w, h) = 1959 to 1280
        val began = System.nanoTime()
        val film = KnitFilm(w, h, false, mark)
        println("film: set out in ${(System.nanoTime() - began) / 1_000_000} ms")
        val pixels = IntArray(w * h)
        val took = (0 until 120).map { i ->
            val from = System.nanoTime()
            film.draw(pixels, i / 60f)
            (System.nanoTime() - from) / 1e6
        }
        println("film: frames ${took.take(12).joinToString { "%.0f".format(it) }}; coming on %.1f, after %.1f".format(took.subList(12, 40).sorted()[14], took.drop(60).sorted()[30]))
        assertTrue(took.drop(60).sorted()[30] < 16)
    }
}
