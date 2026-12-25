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
import android.os.Handler
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.launch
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
    private val themes = listOf(null, "fruitcake", "doomsday")

    @Test
    fun `every theme draws the same page`() {
        for (theme in themes) for (black in listOf(false, true)) {
            save(render(theme, black, 720, 1860, UpdateUiState()), "${theme ?: "default"}${if (black) "-black" else ""}-phone")
        }
        save(render(null, false, 720, 1860, UpdateUiState(), dark = false), "light-phone")
        save(render("fruitcake", false, 640, 2300, UpdateUiState(phase = UpdatePhase.FAILED, error = UpdateFailure.NETWORK), fontScale = 1.5f), "large-type")
        save(render("fruitcake", false, 1440, 1480, UpdateUiState(), aspect = AboutBannerAspect), "fruitcake-wide")
    }

    private fun render(theme: String?, black: Boolean, width: Int, height: Int, update: UpdateUiState, dark: Boolean = true, fontScale: Float = 1f, aspect: Float = 1f): Bitmap {
        val context = ApplicationProvider.getApplicationContext<Application>()
        runBlocking { context.dataStore.edit { it[PureBlackKey] = black; it[ReduceDynamicBlurKey] = true } }
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        // Compose's own clock stays with the main thread of whichever test used it first, so this page has one to itself.
        val main = Handler(Looper.getMainLooper()).asCoroutineDispatcher()
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(main + clock)
        val running = CoroutineScope(main + clock).launch { recomposer.runRecomposeAndApplyChanges() }
        val view = ComposeView(activity).apply {
            setParentCompositionContext(recomposer)
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(2f, fontScale), LocalPlayerConnection provides null) {
                    ExhaleTheme(darkTheme = dark, pureBlack = black, signature = SignatureThemes.byId(theme)) {
                        Box(Modifier.fillMaxSize().background(IosTheme.colors.systemGroupedBackground)) {
                            LocalSignature.current?.ground?.invoke(black, Modifier.fillMaxSize(), 1f)
                            Column(Modifier.padding(16.dp)) {
                                AboutReleaseCard(updateStatusText(update), onClick = {}, onSecretUnlocked = {}, aspectRatio = aspect)
                                Spacer(Modifier.height(12.dp))
                                AboutBento(NavController(activity))
                            }
                        }
                    }
                }
            }
        }
        activity.setContentView(view, ViewGroup.LayoutParams(width, height))
        repeat(250) { frame ->
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            clock.sendFrame(frame * 16_000_000L)
            shadowOf(Looper.getMainLooper()).idle()
            view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, width, height)
        }
        val image = hardware(width, height, view::draw)
        assertTrue("the card of ${theme ?: "default"} stayed dark", lit(image, aspect))
        view.disposeComposition()
        recomposer.cancel()
        running.cancel()
        controller.pause().stop().destroy()
        return image
    }

    /** Whether the artwork shows: before it does, the card is one flat dark blue between its name and its status. */
    private fun lit(image: Bitmap, aspect: Float): Boolean {
        val wide = image.width - 64
        val middle = 32 + (wide / aspect / 2).toInt()
        return (-100..100 step 4).map { image.getPixel(image.width / 2 + it, middle) }.distinct().size > 8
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
