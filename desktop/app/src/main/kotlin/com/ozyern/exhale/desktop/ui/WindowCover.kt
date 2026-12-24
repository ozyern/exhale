/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Windows' own handle of the window this is drawn in, once it has one. */
val LocalWindowHandle = staticCompositionLocalOf<() -> Long?> { { null } }

/**
 * Whether one other window lies over the whole of this one, asked twice a second while [watch] is true.
 * Only a plain opaque window counts: anything that may be seen through leaves this one on show.
 */
@Composable
fun rememberWindowCovered(watch: Boolean): State<Boolean> {
    val handle = LocalWindowHandle.current
    return produceState(false, watch, handle) {
        value = false
        while (watch) {
            delay(LOOK_EVERY_MS)
            value = withContext(Dispatchers.IO) { handle()?.let(WindowCover::covered) ?: false }
        }
    }
}

private const val LOOK_EVERY_MS = 500L

private object WindowCover {
    private val user32 by lazy { runCatching { Native.load("user32", User32::class.java) }.getOrNull() }
    private val dwm by lazy { runCatching { Native.load("dwmapi", Dwm::class.java) }.getOrNull() }

    fun covered(handle: Long): Boolean = runCatching {
        val windows = user32 ?: return false
        val own = Pointer(handle)
        val room = frame(own) ?: return false
        var above = windows.GetWindow(own, GW_HWNDPREV)
        var looked = 0
        while (above != null && looked++ < MOST_WINDOWS) {
            if (solid(windows, above)) {
                val over = frame(above)
                if (over != null && over[0] <= room[0] && over[1] <= room[1] && over[2] >= room[2] && over[3] >= room[3]) return true
            }
            above = windows.GetWindow(above, GW_HWNDPREV)
        }
        false
    }.getOrDefault(false)

    private fun solid(windows: User32, window: Pointer): Boolean =
        windows.IsWindowVisible(window) && !windows.IsIconic(window) &&
            windows.GetWindowLongW(window, GWL_EXSTYLE) and SEEN_THROUGH == 0 && !cloaked(window)

    /** On another desktop, or put away by the shell. */
    private fun cloaked(window: Pointer): Boolean = Memory(4).use { it.clear(); dwm?.DwmGetWindowAttribute(window, DWMWA_CLOAKED, it, 4); it.getInt(0) != 0 }

    /** Left, top, right and bottom as drawn, without the invisible borders for resizing. */
    private fun frame(window: Pointer): IntArray? = Memory(16).use {
        if (dwm?.DwmGetWindowAttribute(window, DWMWA_EXTENDED_FRAME_BOUNDS, it, 16) == 0) it.getIntArray(0, 4) else null
    }

    @Suppress("FunctionName")
    private interface User32 : Library {
        fun GetWindow(window: Pointer, which: Int): Pointer?
        fun IsWindowVisible(window: Pointer): Boolean
        fun IsIconic(window: Pointer): Boolean
        fun GetWindowLongW(window: Pointer, index: Int): Int
    }

    @Suppress("FunctionName")
    private interface Dwm : Library {
        fun DwmGetWindowAttribute(window: Pointer, attribute: Int, value: Pointer, size: Int): Int
    }

    private const val GW_HWNDPREV = 3
    private const val GWL_EXSTYLE = -20
    private const val DWMWA_EXTENDED_FRAME_BOUNDS = 9
    private const val DWMWA_CLOAKED = 14
    private const val MOST_WINDOWS = 400

    /** Layered, click-through, or drawn without a surface of its own to be opaque with. */
    private const val SEEN_THROUGH = 0x00080000 or 0x00000020 or 0x00200000
}
