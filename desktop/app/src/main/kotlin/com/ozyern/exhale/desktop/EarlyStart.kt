/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import com.ozyern.exhale.desktop.ui.warmFonts
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlin.concurrent.thread

/**
 * What a launch can do beside the window coming up instead of in front of it, and what it can leave
 * until the window is up and answering.
 */
object EarlyStart {
    private val _settled = MutableStateFlow(false)

    /** True once the window has been on screen and usable for a moment; nothing optional starts before it. */
    val settled: StateFlow<Boolean> = _settled.asStateFlow()

    suspend fun awaitSettled() {
        settled.first { it }
    }

    private val _drawn = MutableStateFlow(false)
    private val _ready = MutableStateFlow(false)

    /** True once the app itself, rather than the splash, has been drawn. */
    val drawn: StateFlow<Boolean> = _drawn.asStateFlow()

    /** True once the page it opens on has something in it: the splash has nothing left to cover. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    fun ready() {
        _ready.value = true
    }

    /** Called when the app itself has been drawn, with room for Home to finish arriving. */
    suspend fun shellDrawn() {
        _drawn.value = true
        delay(1_500)
        _settled.value = true
    }

    /** Open once Skia can be drawn with: its own loading lets a second caller through before it is done. */
    val skia = java.util.concurrent.CountDownLatch(1)

    /** First thing in main: each of these is waited for by the window, and none of them needs its thread. */
    fun begin() {
        thread(name = "exhale-warm-graphics", isDaemon = true) {
            runCatching {
                org.jetbrains.skiko.Library.load()
                skia.countDown()
                ShaderCache.install()
            }.onFailure { println("Exhale: shaders are compiled each launch — $it") }
            runCatching { warmFonts() }
            runCatching { appIcon }
        }
        thread(name = "exhale-warm-system-fonts", isDaemon = true) {
            // Java reads the name of every font installed before it makes its first window, though nothing
            // here is drawn with them.
            runCatching {
                java.awt.Font(java.awt.Font.DIALOG, java.awt.Font.PLAIN, 12)
                    .createGlyphVector(java.awt.font.FontRenderContext(null, false, false), "E").visualBounds
            }
        }
        // Not the Direct3D device as well: opened here while Skia was choosing its own, the graphics driver
        // now and then locked up for good, and a window that never comes is no price for a quicker one.
    }
}
