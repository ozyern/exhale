/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import java.awt.Cursor

/**
 * Dragging rows of one height into another order. The row under the pointer follows it, and the moment
 * it passes the middle of its neighbour [onMove] swaps the two; the neighbour's own placement animation
 * does the rest. Rows are told apart by [Any] key, so it works as the list changes beneath the pointer.
 */
@Stable
class DragReorder internal constructor(private val move: (from: Int, to: Int) -> Unit) {
    var dragged by mutableStateOf<Any?>(null)
        private set
    internal var offset by mutableFloatStateOf(0f)
        private set

    /** Where the row is now. Kept here: several moves can arrive before the list is next drawn. */
    private var at = 0

    internal fun start(key: Any, index: Int) {
        dragged = key
        at = index
        offset = 0f
    }

    internal fun drag(by: Float, last: Int, rowHeight: Float) {
        offset += by
        while (offset > rowHeight / 2f && at < last) {
            move(at, ++at)
            offset -= rowHeight
        }
        while (offset < -rowHeight / 2f && at > 0) {
            move(at, --at)
            offset += rowHeight
        }
    }

    internal fun end() {
        dragged = null
        offset = 0f
    }
}

@Composable
fun rememberDragReorder(onMove: (from: Int, to: Int) -> Unit): DragReorder {
    val move by rememberUpdatedState(onMove)
    return remember { DragReorder { from, to -> move(from, to) } }
}

/** The whole row: lifted a little and carried with the pointer while it is the one being dragged. */
fun Modifier.reorderable(state: DragReorder, key: Any): Modifier =
    zIndex(if (state.dragged == key) 1f else 0f).graphicsLayer {
        if (state.dragged == key) {
            translationY = state.offset
            scaleX = 1.015f
            scaleY = 1.015f
        }
    }

/** The grip that starts it. */
fun Modifier.reorderHandle(state: DragReorder, key: Any, index: Int, last: Int, rowHeight: Float): Modifier = composed {
    val at by rememberUpdatedState(index)
    val end by rememberUpdatedState(last)
    val height by rememberUpdatedState(rowHeight)
    pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR)))
        .pointerInput(key) {
            detectDragGestures(
                onDragStart = { state.start(key, at) },
                onDragEnd = state::end,
                onDragCancel = state::end,
            ) { change, amount ->
                change.consume()
                state.drag(amount.y, end, height)
            }
        }
        .size(28.dp)
        .drawBehind {
            listOf(-3.5f, 0f, 3.5f).forEach { row ->
                val y = center.y + row.dp.toPx()
                drawLine(Color.White.copy(alpha = 0.42f), Offset(center.x - 7.dp.toPx(), y), Offset(center.x + 7.dp.toPx(), y), 1.5.dp.toPx(), StrokeCap.Round)
            }
        }
}
