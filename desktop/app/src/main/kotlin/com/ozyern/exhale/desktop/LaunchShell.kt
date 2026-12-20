/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.ui.Doomsday
import com.ozyern.exhale.desktop.ui.setup.SetupLaunch
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import javax.swing.JWindow
import kotlin.concurrent.thread

private const val WindowWidth = 1320
private const val WindowHeight = 860
private const val GroundKey = "launch_ground"

/** One of the app's panes before there is anything in it, in dp. */
private class Slab(val x: Float, val y: Float, val width: Float, val height: Float, val radius: Float, val light: Float)

/** The sidebar, the player bar and the head of Home, where the app is about to put them. */
private fun slabs(width: Float, height: Float): List<Slab> {
    // Setup and the first run fill the window themselves, and a narrow one is laid out another way.
    if (width < 1040f || !DesktopPrefs.onboardingCompleted || SetupLaunch.open.value) return emptyList()
    val sidebar = DesktopPrefs.sidebar.value
    val side = if (sidebar.hidden) 0f else 8f + sidebar.width
    val bar = minOf(760f, width - side - 40f)
    return buildList {
        if (!sidebar.hidden) {
            add(Slab(8f, 8f, sidebar.width, height - 16f, 16f, 0.055f))
            repeat(9) { add(Slab(26f, 62f + it * 34f, 96f + (it * 37 % 60), 12f, 6f, 0.05f)) }
        }
        add(Slab(side + 28f, 66f, 108f, 26f, 8f, 0.05f))
        repeat(4) { add(Slab(side + 28f + it * 262f, 124f, 246f, 190f, 14f, 0.05f)) }
        add(Slab(side + 16f + (width - side - 40f - bar) / 2f, height - 78f, bar, 58f, 29f, 0.055f))
    }
}

/** The window's own first frame, until the app has been built behind it. */
@Composable
fun LaunchShell(settings: Settings) {
    val ground = MaterialTheme.colorScheme.background
    SideEffect {
        val saved = ground.toArgb().toString()
        if (DesktopPrefs.raw(GroundKey) != saved) DesktopPrefs.putAll(mapOf(GroundKey to saved))
    }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(if (settings.doomsday && !settings.pureBlack) Doomsday.Canvas else ground)
        for (slab in slabs(size.width / density, size.height / density)) {
            drawRoundRect(
                Color.White.copy(alpha = slab.light),
                Offset(slab.x.dp.toPx(), slab.y.dp.toPx()),
                Size(slab.width.dp.toPx(), slab.height.dp.toPx()),
                CornerRadius(slab.radius.dp.toPx()),
            )
        }
    }
}

/**
 * Something to look at while the graphics driver starts: the same shell, painted by Windows rather than
 * Skia, exactly where the window is about to open, and gone once the window is over it.
 */
object LaunchWindow {
    /** Where the window opens, in the middle of the main display. */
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
    private var over = false

    fun show() {
        thread(name = "exhale-launch-window", isDaemon = true) {
            runCatching {
                val settings = AppSettings.current
                val ground = when {
                    settings.pureBlack -> java.awt.Color.BLACK
                    settings.doomsday -> java.awt.Color(Doomsday.Canvas.toArgb())
                    else -> java.awt.Color(DesktopPrefs.raw(GroundKey)?.toIntOrNull() ?: 0xFF121014.toInt())
                }
                val shell = JWindow()
                shell.background = ground
                // Never takes the keyboard: the real window is a moment behind it.
                shell.focusableWindowState = false
                // Painted once, from here: the thread that answers Windows is busy building the app.
                shell.ignoreRepaint = true
                shell.bounds = bounds
                synchronized(this) {
                    if (over) return@thread
                    window = shell
                }
                shell.isVisible = true
                (shell.graphics as? Graphics2D)?.let { g ->
                    paint(g, ground, settings.uiScale)
                    g.dispose()
                }
                StartupTrace.mark("launch window shown")
                // Closed while it was still opening.
                synchronized(this) { if (over) shell.dispose() }
            }
        }
    }

    private fun paint(g: Graphics2D, ground: java.awt.Color, scale: Float) {
        g.color = ground
        g.fillRect(0, 0, bounds.width, bounds.height)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.scale(scale.toDouble(), scale.toDouble())
        for (slab in slabs(bounds.width / scale, bounds.height / scale)) {
            // The colour worked out here rather than blended, which is many times the work in software.
            fun mix(c: Int) = (c + (255 - c) * slab.light).toInt()
            g.color = java.awt.Color(mix(ground.red), mix(ground.green), mix(ground.blue))
            g.fill(RoundRectangle2D.Float(slab.x, slab.y, slab.width, slab.height, slab.radius * 2, slab.radius * 2))
        }
    }

    /** The real window has been drawn. */
    fun close() {
        synchronized(this) {
            over = true
            window?.dispose()
            window = null
        }
    }
}
