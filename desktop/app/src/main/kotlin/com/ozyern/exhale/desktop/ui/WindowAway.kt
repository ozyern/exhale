/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.first

/**
 * Whether the window this is drawn in is minimised, hidden or wholly behind another. A clock that moves something waits here
 * while it is: Windows goes on drawing a minimised window for as long as anything in it changes.
 */
class WindowAway(private val away: () -> Boolean) {
    /** Another window lies over all of this one; see [rememberWindowCovered]. */
    var covered by mutableStateOf(false)

    val now: Boolean get() = covered || away()

    suspend fun awaitBack() {
        if (now) snapshotFlow { now }.first { !it }
    }

    companion object {
        val Never = WindowAway { false }
    }
}

val LocalWindowAway = staticCompositionLocalOf { WindowAway.Never }
