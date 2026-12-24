/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.ozyern.exhale.desktop.data.AppSettings
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * What a minimized window has no use for goes back to Windows: the covers kept decoded for drawing, and
 * every page of memory not touched since. They are read again as they are needed.
 */
internal object MemoryShed {
    private const val SettleMs = 6_000L

    @Suppress("FunctionName")
    private interface Kernel : Library {
        fun GetCurrentProcess(): Pointer
        fun K32EmptyWorkingSet(process: Pointer): Int
    }

    private val kernel by lazy { runCatching { Native.load("kernel32", Kernel::class.java) }.getOrNull() }

    /** Waits first, so a window only put aside for a moment comes back to everything it had. */
    @Composable
    fun WhileAway(away: Boolean) = LaunchedEffect(away) {
        if (!away || !AppSettings.current.shedMemory) return@LaunchedEffect
        delay(SettleMs)
        withContext(Dispatchers.IO) {
            runCatching { SingletonImageLoader.get(PlatformContext.INSTANCE).memoryCache?.clear() }
            System.gc()
            runCatching { kernel?.let { it.K32EmptyWorkingSet(it.GetCurrentProcess()) } }
        }
    }
}
