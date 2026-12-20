/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import com.ozyern.exhale.desktop.ui.UiMotion
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

/**
 * Where menus, cards and dialogs float: above the whole window, in the window itself, so the glass they
 * are made of bends the live page and player under them. The window is only recorded while one is up.
 */
@Stable
class GlassHostState(
    /** Over a video: there is nothing of ours behind a menu to bend, so panels are drawn solid. */
    internal val solid: Boolean = false,
) {
    internal class Overlay(val content: @Composable (LayerBackdrop) -> Unit)

    internal val overlays = mutableStateListOf<Overlay>()

    /** The last press anywhere in the window: the point a menu pours out of. */
    var press: Offset = Offset.Unspecified
        internal set
    var pressWasSecondary = false
        internal set

    fun show(content: @Composable (LayerBackdrop) -> Unit): () -> Unit {
        val overlay = Overlay(content)
        overlays += overlay
        return { overlays -= overlay }
    }
}

val LocalGlassHost = staticCompositionLocalOf<GlassHostState?> { null }

@Composable
fun GlassHost(solid: Boolean = false, content: @Composable () -> Unit) {
    val host = remember { GlassHostState(solid) }
    val window = rememberLayerBackdrop {
        // Asked while drawing, so the frame a menu first appears in already has the window to bend.
        if (host.overlays.isNotEmpty() && !solid && !glassOff()) drawContent()
    }
    Box(
        Modifier.fillMaxSize().pointerInput(host) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    UiMotion.touched()
                    if (event.type == PointerEventType.Press) {
                        host.press = event.changes.first().position
                        host.pressWasSecondary = event.buttons.isSecondaryPressed
                    }
                }
            }
        },
    ) {
        CompositionLocalProvider(LocalGlassHost provides host) {
            Box(Modifier.fillMaxSize().then(if (solid) Modifier else Modifier.layerBackdrop(window))) {
                content()
            }
            // Composed while the window is laid out, which comes after the click's own recomposition in the same
            // frame; composed here in the ordinary way, what was shown would wait for the next.
            SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
                val shown = host.overlays.toList().flatMap { overlay -> subcompose(overlay) { overlay.content(window) } }.map { it.measure(constraints) }
                layout(constraints.maxWidth, constraints.maxHeight) { shown.forEach { it.place(0, 0) } }
            }
        }
    }
}
