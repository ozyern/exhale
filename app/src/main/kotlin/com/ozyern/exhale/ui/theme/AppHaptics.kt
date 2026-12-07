/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback

/**
 * Compose's [HapticFeedback] for the app: [OHaptics] underneath, so every haptic follows the
 * app's Haptic feedback switch and the system's Touch feedback setting.
 */
@Composable
fun rememberAppHaptics(): HapticFeedback {
    val haptics = LocalOHaptics.current
    return remember(haptics) { OHapticFeedback(haptics) }
}
