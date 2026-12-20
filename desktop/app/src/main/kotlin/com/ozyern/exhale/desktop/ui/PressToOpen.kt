/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput

/**
 * [clickable] for a button that opens something: it acts as the mouse goes down, as Windows' own menus do,
 * rather than the tenth of a second later that it comes up. The keyboard still works it as usual.
 */
fun Modifier.pressToOpen(interaction: MutableInteractionSource, enabled: Boolean = true, onOpen: () -> Unit): Modifier = composed {
    val open by rememberUpdatedState(onOpen)
    val held = remember { booleanArrayOf(false) }
    pointerInput(enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            held[0] = true
            open()
            // Until the click that ends this press has been and gone.
            do { val event = awaitPointerEvent(PointerEventPass.Final) } while (event.changes.any { it.pressed })
            held[0] = false
        }
    }.clickable(interactionSource = interaction, indication = null, enabled = enabled) { if (!held[0]) open() }
}
