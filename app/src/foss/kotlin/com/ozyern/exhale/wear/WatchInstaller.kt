/*
 * Exhale Project (2026)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The FOSS build carries no watch app: Exhale for Wear OS talks to the phone over Google Play
 * services, which this build leaves out. Same shape as the GMS installer, always unavailable.
 */
object WatchInstaller {
    val watches: StateFlow<List<WatchEntry>?> = MutableStateFlow(emptyList())
    val update: StateFlow<WatchUpdateState> = MutableStateFlow(WatchUpdateState.Idle)
    val pairing: StateFlow<WatchPairingState> = MutableStateFlow(WatchPairingState.Idle)

    @Suppress("UNUSED_PARAMETER")
    fun available(context: Context): Boolean = false

    @Suppress("UNUSED_PARAMETER")
    fun refresh(context: Context) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun sendUpdate(context: Context, nodeId: String) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun startPairing(context: Context) = Unit

    fun stopPairing() = Unit

    @Suppress("UNUSED_PARAMETER")
    fun pairAndInstall(context: Context, nodeId: String, code: String) = Unit
}
