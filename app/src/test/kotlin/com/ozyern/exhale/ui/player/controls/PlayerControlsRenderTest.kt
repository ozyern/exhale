/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player.controls

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.media.ImageReader
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerControlsRenderTest {
    private val warm = listOf(Color(0xFF9A6A1E), Color(0xFF6B4312))
    private val cool = listOf(Color(0xFF2C6E9E), Color(0xFF234A78))

    @Test
    fun `the controls take the colour of the artwork behind them`() {
        val tinted = render(warm, blended = true)
        val plain = render(warm, blended = false)
        save(tinted, "warm")
        save(plain, "warm-plain")
        save(render(cool, blended = true, repeat = Player.REPEAT_MODE_ONE), "cool")
        save(render(cool, blended = true, queue = true), "cool-queue")
        assertTrue("blended ${warmth(tinted)}, plain ${warmth(plain)}", warmth(tinted) > warmth(plain) + 10)
    }

    @Test
    fun `half faded they still take it`() {
        val faded = render(warm, blended = true, fade = 0.5f)
        save(faded, "warm-faded")
        assertTrue("faded ${warmth(faded)}", warmth(faded) > 40)
    }

    /** How much more red than blue the brightest glyphs of the bottom row have. */
    private fun warmth(image: Bitmap): Int {
        val found = ArrayList<Pair<Int, Int>>()
        for (y in image.height * 3 / 4 until image.height) for (x in 0 until image.width) {
            val p = image.getPixel(x, y)
            val r = (p shr 16) and 0xFF
            val b = p and 0xFF
            found += (r + ((p shr 8) and 0xFF) + b) to (r - b)
        }
        found.sortByDescending { it.first }
        return found.take(300).map { it.second }.average().toInt()
    }

    private fun render(
        ground: List<Color>,
        blended: Boolean,
        fade: Float = 1f,
        repeat: Int = Player.REPEAT_MODE_OFF,
        queue: Boolean = false,
    ): Bitmap {
        val width = 1080
        val height = 960
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val view = ComposeView(controller.get()).apply {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(3f), LocalPlayerChrome provides blended) {
                    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(ground))) {
                        Column(
                            Modifier
                                .graphicsLayer {
                                    alpha = fade
                                    compositingStrategy = CompositingStrategy.ModulateAlpha
                                }
                                .padding(horizontal = 30.dp),
                        ) {
                            Spacer(Modifier.height(16.dp))
                            PlayerScrubber(
                                shown = { 0.35f }, durationMs = 214_000, showTotalDuration = false, accent = null,
                                buffered = { 0.7f }, loading = false, mixing = false, transitionWindow = null,
                                onScrub = {}, onScrubFinished = {}, plainTimes = true,
                            ) {}
                            Spacer(Modifier.height(8.dp))
                            TransportRow(
                                isPlaying = false, isLoading = false, previousEnabled = true, nextEnabled = true,
                                onPrevious = {}, onPlayPause = {}, onNext = {}, wideSkips = true,
                            )
                            Spacer(Modifier.height(12.dp))
                            VolumeRow(value = { 0.5f }, onValueChange = {}, onValueChangeFinished = {}, solidSpeakers = true)
                            Spacer(Modifier.height(6.dp))
                            PlayerActionRow(
                                lyricsOpen = false, queueOpen = queue, shuffleEnabled = false, repeatMode = repeat,
                                autoplayEnabled = true, onToggleLyrics = {}, onToggleQueue = {}, onToggleShuffle = {},
                                onCycleRepeat = {}, onToggleAutoplay = {}, onOpenOutput = {}, onListenTogether = {},
                                onOpenListenTogetherMembers = {}, outputSymbol = "airpods", queueBadges = true, fineGlyphs = true,
                            )
                        }
                    }
                }
            }
        }
        controller.get().setContentView(view, ViewGroup.LayoutParams(width, height))
        repeat(8) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150))
            view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, width, height)
        }
        val image = hardware(width, height, view::draw)
        controller.pause().stop().destroy()
        return image
    }

    /** The dodge is a blend only the GPU's own canvas draws. */
    private fun hardware(width: Int, height: Int, draw: (Canvas) -> Unit): Bitmap {
        val node = RenderNode("controls").apply { setPosition(0, 0, width, height) }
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

    private fun save(image: Bitmap, name: String) {
        val folder = System.getenv("EXHALE_RENDER_DIR")?.let(::File) ?: return
        folder.mkdirs()
        File(folder, "controls-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
