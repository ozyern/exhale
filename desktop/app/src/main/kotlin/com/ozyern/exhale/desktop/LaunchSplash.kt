/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.ozyern.exhale.desktop.data.AppSettings
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas as SkiaCanvas
import org.jetbrains.skia.Color4f
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface
import java.awt.Component
import java.awt.Container
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Window
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.swing.JWindow
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val WindowWidth = 1320
private const val WindowHeight = 860

/** The frame Windows keeps around a window for resizing it, which nothing is drawn in: left, right and below. */
private const val HiddenFrame = 7

/** The longest the splash stays for the page under it, once the app is there: one that can't load has that to say. */
private const val LongestWaitMs = 2_500L

/**
 * The launch animation, the phone's: motes drift in and gather, the mark springs up where they meet, a
 * shine crosses it, and it shrinks away as the app shows through. While the app is still loading the mark
 * stays, glowing slowly, with a shine every so often.
 */
private object SplashArt {
    private class Mote(val angle: Float, val distance: Float, val size: Float, val delay: Float, val swirl: Float)

    private val motes = Random(7).let { random ->
        List(42) {
            Mote(
                angle = random.nextFloat() * 2f * PI.toFloat(),
                distance = 1.6f + random.nextFloat() * 2.4f,
                size = 1.2f + random.nextFloat() * 2.2f,
                delay = random.nextFloat() * 160f,
                swirl = (random.nextFloat() - 0.5f) * 1.4f,
            )
        }
    }
    private val mark: Image by lazy { Image.makeFromEncoded(javaClass.getResourceAsStream("/exhale.png")!!.use { it.readAllBytes() }) }

    private const val Green = 0x3FBF4A
    private const val GreenLight = 0xC8F56A
    private const val LogoStart = 300f
    private const val LogoEnd = 750f
    private const val ShineStart = 700f
    private const val ShineMs = 350f
    private const val ShineEveryMs = 1_700f

    /** How long it takes to have been seen: the mark formed and shone on once. */
    const val ShownMs = 1_050f
    const val ExitMs = 450f

    /** How far from the middle anything is drawn, in dp. */
    const val Reach = 240f
    private const val Radius = 56f

    /** How much of its picture the mark fills. */
    private const val MarkFill = 0.94f

    /** [t] is milliseconds since the splash began, [exit] how far it has gone away, 0 to 1. */
    fun draw(canvas: SkiaCanvas, cx: Float, cy: Float, dp: Float, t: Float, exit: Float, still: Boolean) {
        val r0 = Radius * dp
        if (!still) {
            Paint().use { paint ->
                for (m in motes) {
                    val p = phase(t, m.delay, 550f)
                    if (p <= 0f || p >= 1f) continue
                    val e = inOutCubic(p)
                    val d = r0 * m.distance * (1f - e)
                    val a = m.angle + m.swirl * (1f - e)
                    val alpha = sin(PI.toFloat() * p).coerceIn(0f, 1f) * 0.9f
                    val x = cx + cos(a) * d
                    val y = cy + sin(a) * d
                    paint.color = argb(alpha * 0.35f, Green)
                    canvas.drawCircle(x, y, m.size * dp * 2.6f, paint)
                    paint.color = argb(alpha, GreenLight)
                    canvas.drawCircle(x, y, m.size * dp, paint)
                }
            }
        }

        val shrink = if (still) 0f else exit * exit * exit
        val scale = (if (still) 1f else outBack(phase(t, LogoStart, LogoEnd))) * (1f - shrink)
        if (scale <= 0.001f) return
        val shine = if (still || t < ShineStart) 0f else ((t - ShineStart) % ShineEveryMs / ShineMs).takeIf { it < 1f } ?: 0f
        val breath = if (still || t < ShownMs) 0f else 0.06f * (1f - cos((t - ShownMs) / 1_700f * 2f * PI.toFloat()))

        val glow = (0.22f + breath + 0.18f * sin(PI.toFloat() * shine)) * (1f - shrink)
        val glowRadius = r0 * 2.2f * scale.coerceAtLeast(0.3f)
        Shader.makeRadialGradient(cx, cy, glowRadius, gradient(argb(glow, Green), argb(0f, Green))).use { shader ->
            Paint().use { paint ->
                paint.shader = shader
                canvas.drawCircle(cx, cy, glowRadius, paint)
            }
        }

        val half = r0 / MarkFill * scale
        val bounds = Rect.makeLTRB(cx - half, cy - half, cx + half, cy + half)
        // The mark, then a gloss and the shine on its own pixels only.
        canvas.saveLayer(bounds, null)
        Paint().use { paint ->
            paint.alpha = ((if (still) 1f else phase(t, LogoStart, LogoStart + 160f)) * (if (still) 1f - exit else 1f) * 255).roundToInt()
            canvas.drawImageRect(mark, Rect.makeWH(mark.width.toFloat(), mark.height.toFloat()), bounds, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), paint, true)
        }
        if (shine > 0f) {
            val band = half * 0.7f
            val x = bounds.left - band + (half * 2f + band * 2f) * inOutCubic(shine)
            Shader.makeLinearGradient(
                x - band, bounds.top, x + band, bounds.top + band * 0.6f,
                gradient(0x00FFFFFF, argb(0.75f, 0xFFFFFF), 0x00FFFFFF),
            ).use { shader ->
                Paint().use { paint ->
                    paint.shader = shader
                    paint.blendMode = BlendMode.SRC_ATOP
                    canvas.drawRect(bounds, paint)
                }
            }
        }
        canvas.restore()
    }

    private fun gradient(vararg colors: Int) = Gradient(Gradient.Colors(Array(colors.size) { Color4f(colors[it]) }, null, FilterTileMode.CLAMP), Gradient.Interpolation())
    private fun argb(alpha: Float, rgb: Int) = ((alpha.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or rgb
    private fun phase(t: Float, start: Float, end: Float) = ((t - start) / (end - start)).coerceIn(0f, 1f)
    private fun inOutCubic(x: Float) = if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
    private fun outBack(x: Float): Float = 1f + 2.70158f * (x - 1f).pow(3) + 1.70158f * (x - 1f).pow(2)
}

/** The one clock of both windows the splash is drawn in, so the second takes over where the first is. */
private object SplashClock {
    @Volatile private var start = 0L

    @Synchronized
    fun elapsed(): Float {
        if (start == 0L) start = System.nanoTime()
        return (System.nanoTime() - start) / 1e6f
    }
}

/**
 * The splash as the app's own window has it: the same picture as [LaunchWindow]'s underneath it, then,
 * once the app has something to show ([EarlyStart.ready]), its way out with the app coming up behind.
 */
@Composable
fun LaunchSplash(window: Window) {
    var gone by remember { mutableStateOf(false) }
    if (gone) return
    val still = AppSettings.current.reducedMotion
    var t by remember { mutableFloatStateOf(0f) }
    var exit by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { t = SplashClock.elapsed() } }
        LaunchWindow.stayOver(window)
        withTimeoutOrNull(15_000) {
            EarlyStart.drawn.first { it }
            withTimeoutOrNull(LongestWaitMs) { EarlyStart.ready.first { it } }
        }
        val left = if (still) 0f else SplashArt.ShownMs - SplashClock.elapsed()
        if (left > 0f) delay(left.toLong())
        repeat(2) { withFrameNanos { t = SplashClock.elapsed() } }
        LaunchWindow.close()
        // At most two frames' worth at a time: a frame that comes late slows it down, and skips nothing.
        var last = withFrameNanos { it }
        val length = if (still) 160f else SplashArt.ExitMs
        while (exit < 1f) {
            withFrameNanos { now ->
                exit = (exit + ((now - last) / 1e6f).coerceAtMost(34f) / length).coerceAtMost(1f)
                t = SplashClock.elapsed()
                last = now
            }
        }
        gone = true
    }
    Canvas(Modifier.fillMaxSize()) {
        val lift = ((exit - 0.15f) / 0.85f).coerceIn(0f, 1f)
        drawRect(androidx.compose.ui.graphics.Color.Black.copy(alpha = 1f - lift * lift * (3f - 2f * lift)))
        drawIntoCanvas { SplashArt.draw(it.nativeCanvas, center.x, center.y, density, t, exit, still) }
    }
}

/**
 * The splash from the first moment there can be anything on screen, in a window of its own: it has its own
 * thread to draw on, so it runs on smoothly while the app behind it is busy being built.
 */
object LaunchWindow {
    /** Where the app's window opens, in the middle of the main display. */
    val bounds: Rectangle by lazy {
        val room = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        Rectangle(
            room.x + ((room.width - WindowWidth) / 2).coerceAtLeast(0),
            room.y + ((room.height - WindowHeight) / 2).coerceAtLeast(0),
            WindowWidth,
            WindowHeight,
        )
    }

    private var window: JWindow? = null
    @Volatile private var over = false

    fun show() {
        thread(name = "exhale-launch-window", isDaemon = true) {
            runCatching {
                val shell = JWindow()
                shell.background = java.awt.Color.BLACK
                // Never takes the keyboard: the real window is a moment behind it.
                shell.focusableWindowState = false
                // Painted from here only: the thread that answers Windows is busy building the app.
                shell.ignoreRepaint = true
                shell.setBounds(bounds.x + HiddenFrame, bounds.y, bounds.width - 2 * HiddenFrame, bounds.height - HiddenFrame)
                shell.addNotify()
                round(shell)
                synchronized(this) {
                    if (over) return@thread
                    window = shell
                }
                shell.isVisible = true
                fill(shell)
                StartupTrace.mark("launch window shown")
                // The splash needs Skia, which is on its way; until then the window is black, as the splash is.
                EarlyStart.skia.await()
                animate(shell)
                // Closed while it was still opening.
                synchronized(this) { if (over) shell.dispose() }
            }
        }
    }

    private fun fill(shell: JWindow) {
        val g = shell.graphics ?: return
        g.color = java.awt.Color.BLACK
        g.fillRect(0, 0, shell.width, shell.height)
        g.dispose()
    }

    private fun animate(shell: JWindow) {
        val scale = shell.graphicsConfiguration.defaultTransform.scaleX.toFloat()
        val dp = scale * AppSettings.current.uiScale
        val still = AppSettings.current.reducedMotion
        val side = (SplashArt.Reach * 2 * dp).roundToInt().coerceAtMost((shell.height * scale).toInt())
        val picture = BufferedImage(side, side, BufferedImage.TYPE_INT_RGB)
        val pixels = (picture.raster.dataBuffer as DataBufferInt).data
        val info = ImageInfo.makeN32(side, side, ColorAlphaType.PREMUL)
        val x = ((shell.width * scale - side) / 2).roundToInt()
        val y = ((shell.height * scale - side) / 2).roundToInt()
        org.jetbrains.skia.Bitmap().use { bitmap ->
            bitmap.allocPixels(info)
            Surface.makeRasterDirect(bitmap.peekPixels()!!).use { surface ->
                while (!over) {
                    val began = System.nanoTime()
                    surface.canvas.clear(0xFF000000.toInt())
                    SplashArt.draw(surface.canvas, side / 2f, side / 2f, dp, SplashClock.elapsed(), 0f, still)
                    val bytes = bitmap.readPixels(info) ?: return
                    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(pixels)
                    synchronized(this) {
                        if (over) return
                        (shell.graphics as? Graphics2D)?.let { g ->
                            // In the screen's own pixels: the picture was made for them.
                            g.scale(1.0 / scale, 1.0 / scale)
                            g.drawImage(picture, x, y, null)
                            g.dispose()
                        }
                        java.awt.Toolkit.getDefaultToolkit().sync()
                    }
                    Thread.sleep((14 - (System.nanoTime() - began) / 1_000_000).coerceAtLeast(2))
                }
            }
        }
    }

    /** The app's [main] window has come up: this stays in front of it, and of nothing else. */
    fun stayOver(main: Window) {
        synchronized(this) {
            val shell = window ?: return
            runCatching {
                val own = Pointer(Native.getComponentID(shell))
                User32.lib.SetWindowLongPtrW(own, OwnerIndex, Pointer(Native.getComponentID(main)))
                User32.lib.SetWindowPos(own, Pointer.NULL, 0, 0, 0, 0, NoSizeMoveActivate)
            }
        }
        // Dragged or resized meanwhile: the app's own splash carries on there.
        main.addComponentListener(object : java.awt.event.ComponentAdapter() {
            override fun componentMoved(e: java.awt.event.ComponentEvent) = check()
            override fun componentResized(e: java.awt.event.ComponentEvent) = check()
            private fun check() {
                if (!over && main.bounds != bounds) close()
                if (over) main.removeComponentListener(this)
            }
        })
    }

    fun close() {
        synchronized(this) {
            over = true
            window?.dispose()
            window = null
        }
    }

    /** The rounded corners Windows 11 gives the app's window, which a bare one has to ask for. */
    private fun round(shell: JWindow) {
        runCatching { Dwm.lib.DwmSetWindowAttribute(Pointer(Native.getComponentID(shell)), CornerPreference, IntByReference(2), 4) }
    }

    private const val CornerPreference = 33
    private const val OwnerIndex = -8
    private const val NoSizeMoveActivate = 0x13

    @Suppress("FunctionName")
    private interface User32 : Library {
        fun SetWindowLongPtrW(window: Pointer, index: Int, value: Pointer): Pointer?
        fun SetWindowPos(window: Pointer, after: Pointer?, x: Int, y: Int, width: Int, height: Int, flags: Int): Boolean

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
