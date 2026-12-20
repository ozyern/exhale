/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asSkiaBitmap
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.memory.MemoryCache
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ImageInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureTimeMillis

class CoverFlightTest {
    private val red = 0xFFB02020.toInt()

    private fun decoded(px: Int, colour: Int) = Bitmap().apply {
        allocPixels(ImageInfo.makeN32(px, px, ColorAlphaType.PREMUL))
        erase(colour)
        setImmutable()
    }

    private fun middle(plate: CoverPlate) = plate.wide.asSkiaBitmap().let { it.getColor(it.width / 2, it.height / 2) }

    /** A song still loading: its full cover isn't here, but the row it was played from has it small. */
    @Test
    fun fliesWithWhatIsAlreadyOnScreen() = runBlocking {
        val cache = SingletonImageLoader.get(PlatformContext.INSTANCE).memoryCache!!
        cache[MemoryCache.Key("https://covers.test/abc=w60-h60-l90-rj")] = MemoryCache.Value(decoded(60, 0xFF00FF00.toInt()).asImage())
        cache[MemoryCache.Key("https://covers.test/abc=w240-h240-l90-rj")] = MemoryCache.Value(decoded(240, red).asImage())
        val url = "https://covers.test/abc=w544-h544-l90-rj"
        assertNull(CoverPlates.cached(url))

        CoverPlates.standIn("https://covers.test/none=w60-h60")
        var plate: CoverPlate? = null
        val took = measureTimeMillis { plate = CoverPlates.standIn(url) }
        println("stand-in made in $took ms")
        assertEquals(Integer.toHexString(red), Integer.toHexString(middle(plate!!)))
        assertTrue("made in $took ms", took < 150)
        assertTrue("the same one for the player it lands in", plate === CoverPlates.standIn(url))

        val state = CoverPlateState().apply { put(plate) }
        val scene = ImageComposeScene(1280, 720)
        try {
            scene.setContent { Canvas(Modifier.fillMaxSize()) { with(CoverFlight) { draw(state, 0.5f, Rect(20f, 660f, 62f, 702f)) } } }
            val shot = Bitmap.makeFromImage(scene.render())
            val tile = CoverFlight.tile(0.5f, Rect(20f, 660f, 62f, 702f), 1280f, 720f)
            assertEquals(Integer.toHexString(red), Integer.toHexString(shot.getColor(tile.center.x.toInt(), tile.center.y.toInt())))
        } finally {
            scene.close()
        }
    }

    @Test
    fun hasSomethingToFlyWithNoCoverAtAll() = runBlocking {
        assertEquals("ff1c1c20", Integer.toHexString(middle(CoverPlates.standIn("https://covers.test/unseen=w60-h60"))))
    }

    /** One movement: on the spring that drives it, the cover speeds up once and slows down once, and never goes back. */
    @Test
    fun growsInOneMovement() {
        val dock = Rect(20f, 1000f, 62f, 1042f)
        val omega = kotlin.math.sqrt(140f)
        val sides = (0..80).map { frame ->
            val t = frame / 100f
            CoverFlight.tile(1f - (1f + omega * t) * kotlin.math.exp(-omega * t), dock, 1920f, 1080f).width
        }
        val steps = sides.zipWithNext { a, b -> b - a }
        val peak = steps.indices.maxBy { steps[it] }
        steps.forEachIndexed { i, step ->
            assertTrue("back at frame $i", step >= -0.01f)
            if (i in 1..peak) assertTrue("slows on its way up at $i", step >= steps[i - 1] - 0.01f)
            if (i > peak) assertTrue("picks up again at $i", step <= steps[i - 1] + 0.01f)
        }
        assertEquals(1080f, CoverFlight.tile(1f, dock, 1920f, 1080f).width, 0.01f)
    }
}
