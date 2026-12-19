package com.ozyern.exhale.ui.theme

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * The lightest tick under every tap that something answered, felt from the root so no row or button has
 * to ask for it. Drags, scrolls, long presses and taps on nothing stay silent, and a control with its
 * own pattern keeps it: that one plays first and [OHaptics.touch] gives way.
 */
@Composable
fun Modifier.touchTicks(): Modifier {
    val haptics = LocalOHaptics.current
    return pointerInput(haptics) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (event.changes.size > 1 || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                if (!change.pressed) {
                    if (change.isConsumed && change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                        haptics.touch()
                    }
                    break
                }
            }
        }
    }
}

/** Keeps taps on a panel's empty glass from reaching what closes it, without answering them. */
fun Modifier.holdTouches(): Modifier = pointerInput(Unit) {
    awaitEachGesture { awaitFirstDown().consume() }
}
