/** GPL-3.0. Third-party portions: see NOTICE. */
package com.ozyern.exhale.ui.player.controls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.ozyern.exhale.ui.theme.LocalOHaptics
import com.ozyern.exhale.ui.theme.OHaptic
import com.ozyern.exhale.ui.theme.OHaptics

/**
 * What each player control feels like. [OHaptics] picks the motor's own primitives, short pulses
 * or a view constant, whichever the phone has, and honours the app's and the system's switches.
 */
internal class PlayerHaptics(private val haptics: OHaptics) {
    /** Play, pause, favourite. */
    fun primary() = haptics.play(OHaptic.Press)

    /** Skips, shuffle, repeat, lyrics, queue. */
    fun light() = haptics.play(OHaptic.Tick)

    /** A finger takes hold of a bar, or lets it go. */
    fun grip() = haptics.play(OHaptic.Grip)
}

@Composable
internal fun rememberPlayerHaptics(): PlayerHaptics {
    val haptics = LocalOHaptics.current
    return remember(haptics) { PlayerHaptics(haptics) }
}
