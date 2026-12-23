/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.ui.Bench
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Surface
import java.awt.Component
import java.awt.Container
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Window
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import javax.swing.JWindow
import kotlin.concurrent.thread
import kotlin.math.roundToInt

private const val WindowWidth = 1320
private const val WindowHeight = 860

/** The frame Windows keeps around a window for resizing it, which nothing is drawn in: left, right and below. */
private const val HiddenFrame = 7

/** The longest it stays up once the app has been drawn, counted from its start. */
private const val LongestShownMs = 1_200f

/**
 * Ties the splash to the app's own [window], and sends it off once there is something behind it to show.
 * Nothing of it is drawn in the app: [LaunchWindow] is all there is.
 */
@Composable
fun LaunchSplash(window: Window) {
    remember(window) { LaunchWindow.cover(window) }
    LaunchedEffect(Unit) {
        withTimeoutOrNull(15_000) {
            EarlyStart.drawn.first { it }
            // The page it opens on has its own way of waiting: past this the splash is only in front of it.
            withTimeoutOrNull((LongestShownMs - LaunchWindow.elapsed()).toLong().coerceAtLeast(1)) { EarlyStart.ready.first { it } }
        }
        if (!AppSettings.current.reducedMotion) delay((SplashStyle.current.shownMs - LaunchWindow.elapsed()).toLong().coerceAtLeast(0))
        LaunchWindow.leave()
    }
}

/**
 * The splash, in a window of its own from the first moment there can be anything on screen to the last of its
 * way out. It has its own thread to draw on, so it runs on smoothly while the app behind it is being built.
 */
object LaunchWindow {
    /** Where the app's window opens, in the middle of the main display. */
    val bounds: Rectangle by lazy {
        Bench.aside?.let { return@lazy Rectangle(it.x, it.y, WindowWidth, WindowHeight) }
        val room = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        Rectangle(
            room.x + ((room.width - WindowWidth) / 2).coerceAtLeast(0),
            room.y + ((room.height - WindowHeight) / 2).coerceAtLeast(0),
            WindowWidth,
            WindowHeight,
        )
    }

    private val start by lazy { System.nanoTime() }

    // Read and written without a lock: closing a window waits for the app's own thread, which must never be
    // found waiting for this one.
    @Volatile private var window: JWindow? = null
    @Volatile private var main: Window? = null
    @Volatile private var over = false
    @Volatile private var leaving = false

    /** Milliseconds since it came up. */
    fun elapsed(): Float {
        val began = start
        return (System.nanoTime() - began) / 1e6f
    }

    fun show() {
        thread(name = "exhale-launch-window", isDaemon = true) {
            runCatching {
                val shell = JWindow()
                shell.background = java.awt.Color(SplashStyle.current.fill)
                // Never takes the keyboard: the real window is a moment behind it.
                shell.focusableWindowState = false
                // Painted from here only: the thread that answers Windows is busy building the app.
                shell.ignoreRepaint = true
                shell.bounds = inside(bounds)
                shell.addNotify()
                Native.getComponentPointer(shell).let {
                    round(it)
                    fadeable(it)
                }
                window = shell
                main?.let { own(shell, it) }
                if (over) return@runCatching shell.dispose()
                shell.isVisible = true
                fill(shell)
                StartupTrace.mark("launch window shown")
                // The splash needs Skia, which is on its way; until then the window is the plain colour of its ground.
                EarlyStart.skia.await()
                Painter(shell).run()
            }.onFailure { println("Exhale: the splash gave up — $it") }
            close()
        }
    }

    /** The app's [main] window is on its way up: this stays in front of it, and of nothing else. */
    fun cover(main: Window) {
        if (over) return
        this.main = main
        window?.let { own(it, main) }
        // Before it is first shown, not after: Windows would have it in front until the app has time to answer.
        main.addHierarchyListener { window?.let { own(it, main) } }
        // Dragged or resized meanwhile: it goes along.
        main.addComponentListener(object : ComponentAdapter() {
            override fun componentShown(e: ComponentEvent) = follow()
            override fun componentMoved(e: ComponentEvent) = follow()
            override fun componentResized(e: ComponentEvent) = follow()
            private fun follow() {
                if (over) main.removeComponentListener(this) else window?.let { shell ->
                    own(shell, main)
                    inside(main.bounds).let { if (shell.bounds != it) shell.bounds = it }
                }
            }
        })
    }

    /** Lets it go: it grows and fades over the app, and is then gone altogether. */
    suspend fun leave() {
        leaving = true
        // It closes itself. Were its thread ever stuck, the app would still come out from under it.
        withTimeoutOrNull(2_000) { while (!over) delay(16) }
        close()
    }

    fun close() {
        over = true
        main = null
        window?.dispose()
        window = null
    }

    private fun inside(it: Rectangle) = Rectangle(it.x + HiddenFrame, it.y, it.width - 2 * HiddenFrame, it.height - HiddenFrame)

    private fun fill(shell: JWindow) {
        val g = shell.graphics ?: return
        g.color = java.awt.Color(SplashStyle.current.fill)
        g.fillRect(0, 0, shell.width, shell.height)
        g.dispose()
    }

    /** Draws the splash into [shell], frame by frame, until it has left. */
    private class Painter(private val shell: JWindow) {
        private val style = SplashStyle.current
        private val still = AppSettings.current.reducedMotion
        private val scale = shell.graphicsConfiguration.defaultTransform.scaleX.toFloat()
        private val dp = scale * AppSettings.current.uiScale
        private val handle = Native.getComponentPointer(shell)

        fun run() {
            while (!over) {
                val width = (shell.width * scale).roundToInt()
                val height = (shell.height * scale).roundToInt()
                val film = style.film(width, height) ?: return paint()
                film.use { if (play(it, width, height)) return }
            }
        }

        private var played = 0f
        private var light = 0f
        private var faded = 0f

        /** Plays a [film] over the whole window until it has left, or until the window has another size. */
        private fun play(film: KnitFilm, width: Int, height: Int): Boolean {
            val picture = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            val pixels = (picture.raster.dataBuffer as DataBufferInt).data
            var last = System.nanoTime()
            var frames = 0
            if (still) film.draw(pixels, KnitFilm.Settled)
            while (!over) {
                if ((shell.width * scale).roundToInt() != width || (shell.height * scale).roundToInt() != height) return false
                val began = System.nanoTime()
                val step = ((began - last) / 1e6f).coerceAtMost(34f)
                last = began
                if (!still) {
                    // Held just before the lens drains for as long as the app needs. The light in it goes on until
                    // it has crossed, and then there is nothing to draw again.
                    val resting = !leaving && if (frames == 0) light < KnitFilm.FirstLight else light >= KnitFilm.LightOut
                    light += step / 1000f * KnitFilm.Speed
                    played = (played + step / 1000f * KnitFilm.Speed).coerceAtMost(if (leaving) KnitFilm.Duration else KnitFilm.ExitAt)
                    if (resting) {
                        Thread.sleep(8)
                        continue
                    }
                    film.draw(pixels, played, light)
                }
                if (leaving && (still || played >= KnitFilm.ExitAt)) faded += step / if (still) 160f else style.exitMs
                if (faded >= 1f) {
                    StartupTrace.mark("splash gone after $frames frames")
                    return true
                }
                frames++
                show(picture, film.changed)
                StartupTrace.mark("splash moving")
                if (faded > 0f) fade(1f - eased(faded))
                Thread.sleep((14 - (System.nanoTime() - began) / 1_000_000).coerceAtLeast(2))
            }
            return true
        }

        private fun fade(shown: Float) {
            User32.lib.SetLayeredWindowAttributes(handle, 0, (shown * 255).roundToInt().toByte(), ByAlpha)
        }

        private fun paint() {
            var exit = 0f
            var last = System.nanoTime()
            while (!over) {
                val width = (shell.width * scale).roundToInt()
                val height = (shell.height * scale).roundToInt()
                // The ground holds still: it is laid down once, and only the middle is drawn again.
                val ground = Canvas(width, height).apply { surface.canvas.let { style.ground(it, width.toFloat(), height.toFloat()) } }
                show(ground.picture(), 0, 0)
                val side = (style.reach * 2 * dp).roundToInt().coerceAtMost(minOf(width, height))
                val left = (width - side) / 2
                val top = (height - side) / 2
                val middle = Canvas(side, side)
                Image.makeFromBitmap(ground.bitmap).use { still ->
                    ground.close()
                    while (!over && (shell.width * scale).roundToInt() == width && (shell.height * scale).roundToInt() == height) {
                        val began = System.nanoTime()
                        // At most two frames' worth at a time: a frame that comes late slows it down, and skips nothing.
                        if (leaving) exit += ((began - last) / 1e6f).coerceAtMost(34f) / (if (this.still) 160f else style.exitMs)
                        last = began
                        if (exit >= 1f) return
                        val gone = exit * exit * (3f - 2f * exit)
                        val canvas = middle.surface.canvas
                        canvas.drawImage(still, -left.toFloat(), -top.toFloat())
                        canvas.save()
                        if (!this.still) {
                            canvas.translate(side / 2f, side / 2f)
                            canvas.scale(1f + 0.03f * gone, 1f + 0.03f * gone)
                            canvas.translate(-side / 2f, -side / 2f)
                        }
                        // The window's own middle, to the half pixel.
                        style.draw(canvas, width / 2f - left, height / 2f - top, dp, elapsed(), exit, this.still)
                        canvas.restore()
                        show(middle.picture(), left, top)
                        if (exit > 0f) fade(1f - gone)
                        Thread.sleep((14 - (System.nanoTime() - began) / 1_000_000).coerceAtLeast(2))
                    }
                }
                middle.close()
            }
        }

        /** Puts only the part of a whole window's [picture] on it that has [changed]. */
        private fun show(picture: BufferedImage, changed: Rectangle) {
            show(picture.getSubimage(changed.x, changed.y, changed.width, changed.height), changed.x, changed.y)
        }

        private fun show(picture: BufferedImage, x: Int, y: Int) {
            if (over) return
            (shell.graphics as? Graphics2D)?.let { g ->
                // In the screen's own pixels: the picture was made for them.
                g.scale(1.0 / scale, 1.0 / scale)
                g.drawImage(picture, x, y, null)
                g.dispose()
            }
            java.awt.Toolkit.getDefaultToolkit().sync()
        }
    }

    /** cubic-bezier(0.4, 0, 0.2, 1): quickly away and gently in. */
    private fun eased(x: Float): Float {
        var u = x
        repeat(6) {
            val v = 1f - u
            val slope = 3f * v * v * 0.4f - 6f * v * u * 0.2f + 3f * u * u * 0.8f
            u = (u - (3f * v * v * u * 0.4f + 3f * v * u * u * 0.2f + u * u * u - x) / slope.coerceAtLeast(1e-3f)).coerceIn(0f, 1f)
        }
        return u * u * (3f - 2f * u)
    }

    /** Something Skia draws in and Java can put on a window. */
    private class Canvas(private val width: Int, height: Int) : AutoCloseable {
        val bitmap = Bitmap().apply { allocPixels(ImageInfo.makeN32(this@Canvas.width, height, ColorAlphaType.PREMUL)) }
        val surface = Surface.makeRasterDirect(bitmap.peekPixels()!!)
        private val picture = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        private val pixels = (picture.raster.dataBuffer as DataBufferInt).data

        fun picture(): BufferedImage {
            Pointer(bitmap.peekPixels()!!.addr).read(0L, pixels, 0, pixels.size)
            return picture
        }

        override fun close() {
            surface.close()
            bitmap.close()
        }
    }

    private fun own(shell: JWindow, main: Window) {
        if (!main.isDisplayable || !shell.isDisplayable) return
        runCatching {
            val handle = Native.getComponentPointer(shell)
            User32.lib.SetWindowLongPtrW(handle, OwnerIndex, Native.getComponentPointer(main))
            User32.lib.SetWindowPos(handle, Pointer.NULL, 0, 0, 0, 0, NoSizeMoveActivate)
        }
    }

    /** A window that can fade as a whole. Clicks go through it to the app. */
    private fun fadeable(shell: Pointer) {
        runCatching {
            val style = Pointer.nativeValue(User32.lib.GetWindowLongPtrW(shell, ExtendedStyle))
            User32.lib.SetWindowLongPtrW(shell, ExtendedStyle, Pointer(style or Layered or ClickThrough))
            User32.lib.SetLayeredWindowAttributes(shell, 0, 0xFF.toByte(), ByAlpha)
        }
    }

    /** The rounded corners Windows 11 gives the app's window, which a bare one has to ask for. */
    private fun round(shell: Pointer) {
        runCatching { Dwm.lib.DwmSetWindowAttribute(shell, CornerPreference, IntByReference(2), 4) }
    }

    private const val CornerPreference = 33
    private const val OwnerIndex = -8
    private const val ExtendedStyle = -20
    private const val Layered = 0x80000L
    private const val ClickThrough = 0x20L
    private const val ByAlpha = 2
    private const val NoSizeMoveActivate = 0x13

    @Suppress("FunctionName")
    private interface User32 : Library {
        fun GetWindowLongPtrW(window: Pointer, index: Int): Pointer?
        fun SetWindowLongPtrW(window: Pointer, index: Int, value: Pointer): Pointer?
        fun SetWindowPos(window: Pointer, after: Pointer?, x: Int, y: Int, width: Int, height: Int, flags: Int): Boolean
        fun SetLayeredWindowAttributes(window: Pointer, key: Int, alpha: Byte, flags: Int): Boolean

        companion object {
            val lib: User32 by lazy { Native.load("user32", User32::class.java) }
        }
    }

    @Suppress("FunctionName")
    private interface Dwm : Library {
        fun DwmSetWindowAttribute(window: Pointer, attribute: Int, value: IntByReference, size: Int): Int

        companion object {
            val lib: Dwm by lazy { Native.load("dwmapi", Dwm::class.java) }
        }
    }
}

/**
 * What Windows fills a window with where nothing has been drawn yet: all of the new part, for a moment, on
 * every maximise. Java's own answer is a light grey, on every layer of the window that isn't told otherwise.
 */
fun Window.groundColor(color: java.awt.Color) {
    fun paint(component: Component) {
        if (component.background != color) component.background = color
        if (component is Container) component.components.forEach(::paint)
    }
    paint(this)
}
