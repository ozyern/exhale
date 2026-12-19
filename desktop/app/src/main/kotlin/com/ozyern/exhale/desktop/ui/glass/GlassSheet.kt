/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.ozyern.exhale.desktop.ui.AppShortcuts
import com.ozyern.exhale.desktop.ui.UiMotion

/**
 * A pane of glass in the upper middle of the window, over whatever is there. [onKey] hears every key
 * before the app does; Escape and a click outside put the pane away.
 */
@Composable
fun GlassSheet(
    open: Boolean,
    width: Dp,
    onDismiss: () -> Unit,
    onKey: (KeyEvent) -> Boolean = { false },
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = LocalGlassHost.current ?: return
    var shown by remember { mutableStateOf(false) }
    if (open && !shown) shown = true
    if (!shown) return

    val locals = currentCompositionLocalContext
    val visible by rememberUpdatedState(open)
    val dismiss by rememberUpdatedState(onDismiss)
    val keys by rememberUpdatedState(onKey)
    val rows by rememberUpdatedState(content)
    DisposableEffect(host) {
        val remove = host.show { backdrop ->
            CompositionLocalProvider(locals) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Pane(backdrop, visible, width, { dismiss() }, { keys(it) }, onGone = { shown = false }) { rows() }
                }
            }
        }
        onDispose { remove() }
    }
}

@Composable
private fun Pane(
    backdrop: LayerBackdrop,
    visible: Boolean,
    width: Dp,
    onDismiss: () -> Unit,
    onKey: (KeyEvent) -> Boolean,
    onGone: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val rise = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        UiMotion.poke(500)
        if (visible) {
            rise.animateTo(1f, spring(0.8f, 480f))
        } else {
            rise.animateTo(0f, tween(130))
            onGone()
        }
    }
    DisposableEffect(visible) {
        if (visible) {
            AppShortcuts.modal = { event ->
                if (event.key == Key.Escape) {
                    if (event.type == KeyEventType.KeyDown) onDismiss()
                    true
                } else {
                    onKey(event)
                }
            }
        }
        onDispose { if (visible) AppShortcuts.modal = null }
    }
    val shape = RoundedCornerShape(28.dp)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .then(if (visible) Modifier.pointerInput(Unit) { detectTapGestures(onPress = { onDismiss() }) } else Modifier),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = rise.value.coerceIn(0f, 1f) }.background(Color.Black.copy(alpha = 0.34f)))
        Column(
            Modifier
                .offset(y = maxHeight * 0.13f)
                .padding(horizontal = 24.dp)
                .widthIn(max = width)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.74f)
                .liquidGlass(shape, backdrop, tintAlpha = 0.5f, blurRadius = 96.dp) {
                    val t = rise.value
                    scaleX = 0.95f + 0.05f * t
                    scaleY = 0.95f + 0.05f * t
                    translationY = (1f - t) * -14.dp.toPx()
                    alpha = t.coerceIn(0f, 1f)
                }
                .pointerGlow(shape)
                .clip(shape)
                .pointerInput(Unit) { detectTapGestures { } },
            content = content,
        )
    }
}
