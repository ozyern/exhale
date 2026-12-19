/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.first

/**
 * Whether the window this is drawn in is minimised or hidden. A clock that moves something waits here
 * while it is: Windows goes on drawing a minimised window for as long as anything in it changes.
 */
class WindowAway(private val away: () -> Boolean) {
    val now: Boolean get() = away()

    suspend fun awaitBack() {
        if (away()) snapshotFlow(away).first { !it }
    }

    companion object {
        val Never = WindowAway { false }
    }
}

val LocalWindowAway = staticCompositionLocalOf { WindowAway.Never }
