/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.ozyern.exhale.ui.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent

/** True while the open player hides the pages and the dock completely. Read it in draw or an effect. */
val LocalPageCovered = staticCompositionLocalOf<() -> Boolean> { { false } }

/**
 * Leaves this out of the frame while [covered]. An expanded player is opaque, yet the page and the
 * glass chrome beneath it would still be rendered in full on every frame the player draws.
 */
fun Modifier.skipWhenCovered(covered: () -> Boolean): Modifier =
    drawWithContent { if (!covered()) drawContent() }

/**
 * Whether a finger is moving glass over the page. A backdrop that drifts on its own redraws the
 * whole screen each step, and with it all the glass on top, so it comes to rest until this clears.
 */
object BackdropStillness {
    var held by mutableStateOf(false)
}
