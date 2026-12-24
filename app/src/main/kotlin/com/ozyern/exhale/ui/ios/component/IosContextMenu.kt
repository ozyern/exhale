/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.ios.component

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * The design system "hold to open" context menu: press and hold anything, the pressed thing lifts out
 * of a dimmed screen and a glass menu materialises beside it.
 *
 * Timing read off the reference comparison clip (AQPov…, 30fps): the panel is up in about
 * four frames, arriving as a small, heavily blurred, half-transparent shape that resolves
 * into a crisp full-size card -- a blur that clears, not just an alpha ramp, which is what
 * makes it read as glass condensing rather than a popup appearing. Dismissal is faster and
 * plain (no blur on the way out), as it is on the design system.
 *
 * The panel itself is [IosMenu]; this adds the gesture, the lift, the scrim and the motion.
 */
@Composable
fun IosContextMenu(
    sections: List<IosMenuSection>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    /** The reference design's Add / Favourite / Share row across the top of the panel. */
    quickActions: List<IosMenuItem> = emptyList(),
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var anchor by remember { mutableStateOf(Rect.Zero) }
    var open by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .onGloballyPositioned { anchor = it.boundsInWindow() }
            .pointerInput(enabled, onClick) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        open = true
                    },
                    onTap = { onClick?.invoke() },
                )
            }
    ) {
        content()
    }

    IosContextMenuOverlay(
        sections = sections,
        anchor = anchor.takeIf { open },
        onDismissRequest = { open = false },
        quickActions = quickActions,
    )
}

/**
 * The same menu for callers that already know where the press was and run their own long press (the
 * floating bar's tabs, whose cells are the bar's own click targets). A non-null [anchor] opens it.
 */
@Composable
fun IosContextMenuOverlay(
    sections: List<IosMenuSection>,
    anchor: Rect?,
    onDismissRequest: () -> Unit,
    quickActions: List<IosMenuItem> = emptyList(),
) {
    com.ozyern.exhale.ui.component.HostedGlassMenu(anchor != null, onDismissRequest) {
        com.ozyern.exhale.ui.component.MoreMenuSections(sections, quickActions, onDismissRequest)
    }
}
