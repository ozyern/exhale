/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.lyricsflow.immersive

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.media.ImageReader
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.lyricsflow.LyricLine
import com.ozyern.exhale.ui.lyricsflow.LyricWord
import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImmersiveStageTest {
    private val words = listOf("my", "heart", "burns", "tonight", "forever", "unbelievable")
    private val line = LyricLine(
        timeMs = 1_000,
        text = words.joinToString(" "),
        words = words.mapIndexed { i, word -> LyricWord(1_000L + i * 500, 1_450L + i * 500, word) },
    )

    @Test
    fun wordsComeForwardAsTheyAreSung() {
        val tunnel = WordTunnel.of(listOf(line)) { null }
        assertEquals(words, tunnel.words.map { it.text })
        assertEquals(-1, tunnel.indexAt(0))
        for (i in words.indices) {
            assertEquals(i, tunnel.indexAt(1_000L + i * 500))
            assertEquals(i.toFloat(), tunnel.cameraAt(1_400L + i * 500), 0.12f)
        }
        var last = -2f
        for (ms in 0L..5_000L step 8) tunnel.cameraAt(ms).let {
            assertTrue("never backwards at $ms", it >= last - 0.001f)
            last = it
        }
    }

    @Test
    fun aBarsFirstBeatLandsHardest() {
        val beat = SongBeat(listOf(0.5, 2.5), 0.5, 0.5)
        assertEquals(0f, beat.kickAt(0.2), 0f)
        assertEquals(1f, beat.kickAt(2.5), 0.01f)
        assertEquals(0.72f, beat.kickAt(3.0), 0.01f)
        assertTrue(beat.kickAt(2.9) < 0.1f)
    }

    @Test
    fun drawsUprightAndOnItsSide() {
        for ((name, width, height) in listOf(Triple("upright", 1080, 2340), Triple("side", 2340, 1080))) {
            for ((moment, ms) in listOf("still" to 1_940L, "flying" to 2_010L, "icon" to 1_440L, "wide" to 3_950L)) {
                val image = render(width, height, ms, shaders = true)
                assertTrue("$name $moment has type on it", brightest(image) > 235)
                save(image, "$name-$moment")
            }
        }
        save(render(1080, 2340, 2_010, shaders = false), "upright-flying-old")
    }

    @Test
    fun linesKeepTheirWords() {
        val lines = SungLine.of(song)
        assertEquals(4, lines.size)
        assertEquals(6, lines[1].words)
        assertEquals("closer", lines[1].word(4))
        assertEquals(1, SungLine.indexAt(lines, 5_100L))
        assertEquals(2, lines[1].wordAt(5_700L))
        assertTrue(lines[1].sung(2, 5_840L) in 0.4f..0.8f)
        assertEquals("a line with no timed words is one word", "Hello there", SungLine.of(listOf(LyricLine(500, "Hello there")))[0].word(0))
        assertEquals(StageStyle.Tunnel, StageStyle.of("something newer"))
    }

    @Test
    fun everyStyleDrawsUprightAndOnItsSide() {
        for ((name, width, height) in listOf(Triple("upright", 1080, 2340), Triple("side", 2340, 1080))) {
            for (style in StageStyle.entries - StageStyle.Tunnel) {
                val image = styled(style, width, height)
                val tones = HashSet<Int>()
                for (y in 0 until height step 9) for (x in 0 until width step 9) tones += image.getPixel(x, y)
                assertTrue("$name ${style.id} has something on it", tones.size > 12)
                save(image, "$name-${style.id.lowercase()}")
            }
        }
    }

    private val song = listOf("Under the quiet light we wait", "Every word a little closer now", "Hold the night until it breaks", "And let it carry us away").mapIndexed { row, text ->
        val words = text.split(' ').mapIndexed { i, word -> LyricWord(2_000L + row * 3_000L + i * 340L, 2_320L + row * 3_000L + i * 340L, word) }
        LyricLine(words[0].startMs, text, words)
    }

    /** Line two, its fifth word half sung. */
    private fun styled(style: StageStyle, width: Int, height: Int): Bitmap {
        val pulse = StagePulse().apply { seconds = 12f; level = 0.6f; energy = 0.7f; flight = 3f }
        val scene = StyleScene(
            lines = SungLine.of(song), now = { 6_520L }, pulse = pulse, air = Atmosphere(0.7f, 0.6f, 0.6f),
            colors = StageCover.of(picture()).colors, title = "Night Setup", artist = "The Example",
            unit = minOf(width, height) / 620f, corner = 120f, still = false, lite = false, pureBlack = false,
        )
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val view = ComposeView(activity).apply { setContent { CompositionLocalProvider(LocalDensity provides Density(3f)) { StyledStage(style, scene) } } }
        activity.setContentView(view, ViewGroup.LayoutParams(width, height))
        shadowOf(Looper.getMainLooper()).idle()
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }

    private fun render(width: Int, height: Int, ms: Long, shaders: Boolean): Bitmap {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val face = ResourcesCompat.getFont(context, R.font.sfprodisplaybold)!!
        val shape = StageShape(width.toFloat(), height.toFloat())
        val tunnel = WordTunnel.of(listOf(line))
        val press = WordPress(tunnel, face, shape, 14 * 3f, icons = true)
        val cover = StageCoverState().also { runBlocking(BroadcastFrameClock { }) { it.put(StageCover.of(picture())) } }
        return hardware(width, height) { canvas -> CanvasDrawScope().draw(Density(3f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas), Size(width.toFloat(), height.toFloat())) {
            cover.draw(this, 0f, 0.8f)
            drawRect(Color.Black.copy(alpha = (0.04f + 0.80f * cover.luma).coerceAtMost(0.56f)))
            val unit = minOf(width, height) / 3f / 620f * 3f
            val state = RimState(3f, 0.7f, 0.8f, 1f, Color.White, wisps = true)
            if (shaders) RimLight.orNull()!!.draw(this, state, unit) else plainRim(state, unit)
            repeat(40) { Speck(it).draw(this, 1.3f, 0.6f) }
            stageWords(tunnel, press, shape, if (shaders) WordSmear.orNull(18)!! else null, ms, moving = true, calm = false)
        } }
    }

    /** Shaders only draw on the GPU's own canvas, so the picture is taken from that. */
    private fun hardware(width: Int, height: Int, draw: (Canvas) -> Unit): Bitmap {
        val node = RenderNode("stage").apply { setPosition(0, 0, width, height) }
        draw(node.beginRecording())
        node.endRecording()
        ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1).use { reader ->
            val renderer = HardwareRenderer().apply {
                setSurface(reader.surface)
                setContentRoot(node)
                start()
            }
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            val plane = reader.acquireNextImage().planes[0]
            val wide = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, height, Bitmap.Config.ARGB_8888)
            wide.copyPixelsFromBuffer(plane.buffer)
            renderer.destroy()
            return Bitmap.createBitmap(wide, 0, 0, width, height)
        }
    }

    private fun picture() = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it)
        canvas.drawColor(0xFF7A2A48.toInt())
        for (i in 0..7) canvas.drawCircle(40f + i * 75f, 80f + i * 190f % 470f, 80f, Paint().apply { color = if (i % 2 == 0) 0xFFE8A04C.toInt() else 0xFF2A5B8C.toInt() })
    }

    private fun brightest(image: Bitmap): Int {
        var most = 0
        for (y in image.height / 4 until image.height * 3 / 4 step 5) for (x in image.width / 5 until image.width * 4 / 5 step 5) most = maxOf(most, image.getPixel(x, y) shr 8 and 0xFF)
        return most
    }

    private fun save(image: Bitmap, name: String) {
        val folder = System.getenv("EXHALE_RENDER_DIR")?.let(::File) ?: return
        folder.mkdirs()
        File(folder, "stage-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
