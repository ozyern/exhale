/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.constants.PureBlackKey
import com.ozyern.exhale.constants.ReduceDynamicBlurKey
import com.ozyern.exhale.core.updater.UpdateFailure
import com.ozyern.exhale.core.updater.UpdatePhase
import com.ozyern.exhale.core.updater.UpdateUiState
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.theme.ExhaleTheme
import com.ozyern.exhale.ui.theme.LocalSignature
import com.ozyern.exhale.ui.theme.SignatureThemes
import com.ozyern.exhale.utils.dataStore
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
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AboutPageTest {
    private companion object {
        /** In the stroke down the emblem's left side on a 360 dp phone, in pixels at two to the dp. */
        const val EMBLEM_X = 276
        const val EMBLEM_Y = 244
    }

    private val themes = listOf(null, "fruitcake", "doomsday")

    @Test
    fun `the card is exactly black on pure black and never otherwise`() {
        for (theme in themes) {
            assertTrue(aboutGlass(theme, black = true, light = false, Color.Blue).card.all { it == Color.Black })
            assertTrue(aboutGlass(theme, black = false, light = false, Color.Blue).card.none { it == Color.Black })
        }
    }

    @Test
    fun `the edition line and tile glyphs stand out from their glass`() {
        for (theme in themes) for (black in listOf(false, true)) {
            val glass = aboutGlass(theme, black, light = false, Color(0xFF4C9BFF))
            val tile = glass.tile[0].compositeOver(Color.Black)
            assertTrue("$theme edition", contrast(glass.metal, glass.card[0]) > 7f)
            assertTrue("$theme glyph", contrast(glass.glyph, glass.chip.compositeOver(tile)) > 4.5f)
        }
    }

    @Test
    fun `the page draws in every theme and shape`() {
        for (theme in themes) for (black in listOf(false, true)) {
            val image = render(theme, black, 720, 1860, UpdateUiState())
            save(image, "${theme ?: "default"}${if (black) "-black" else ""}-phone")
            val emblem = image.getPixel(EMBLEM_X, EMBLEM_Y)
            assertTrue("$theme emblem is lit", maxOf(emblem shr 16 and 0xFF, emblem shr 8 and 0xFF) > 90)
            if (black) assertEquals("$theme card is black", 0, image.getPixel(60, 700) and 0xF0F0F0)
        }
        save(render("doomsday", false, 1440, 1480, UpdateUiState()), "doomsday-wide")
        save(render(null, false, 720, 1860, UpdateUiState(), dark = false), "light-phone")
        save(render("fruitcake", false, 640, 2300, UpdateUiState(phase = UpdatePhase.FAILED, error = UpdateFailure.NETWORK), fontScale = 1.5f), "large-type")
    }

    private fun contrast(a: Color, b: Color): Float {
        val (dim, bright) = listOf(a.luminance(), b.luminance()).sorted()
        return (bright + 0.05f) / (dim + 0.05f)
    }

    private fun render(theme: String?, black: Boolean, width: Int, height: Int, update: UpdateUiState, dark: Boolean = true, fontScale: Float = 1f): Bitmap {
        val context = ApplicationProvider.getApplicationContext<Application>()
        runBlocking { context.dataStore.edit { it[PureBlackKey] = black; it[ReduceDynamicBlurKey] = true } }
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val view = ComposeView(activity).apply {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(2f, fontScale), LocalPlayerConnection provides null) {
                    ExhaleTheme(darkTheme = dark, pureBlack = black, signature = SignatureThemes.byId(theme)) {
                        Box(Modifier.fillMaxSize().background(IosTheme.colors.systemGroupedBackground)) {
                            LocalSignature.current?.ground?.invoke(black, Modifier.fillMaxSize(), 1f)
                            Column(Modifier.padding(16.dp)) {
                                AboutHero(update, onOpen = {}, onCheck = {}, onSecretUnlocked = {})
                                Spacer(Modifier.height(12.dp))
                                AboutBento(NavController(activity), onCopyBuildInfo = {})
                            }
                        }
                    }
                }
            }
        }
        activity.setContentView(view, ViewGroup.LayoutParams(width, height))
        repeat(12) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, width, height)
        }
        val image = hardware(width, height, view::draw)
        controller.pause().stop().destroy()
        return image
    }

    /** The painted grounds are shaders, which only draw on the GPU's own canvas. */
    private fun hardware(width: Int, height: Int, draw: (Canvas) -> Unit): Bitmap {
        val node = RenderNode("about").apply { setPosition(0, 0, width, height) }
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
        File(folder, "about-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
