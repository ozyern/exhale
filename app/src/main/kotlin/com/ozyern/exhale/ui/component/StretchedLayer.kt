/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

/**
 * Lays the content out [scale] times smaller in its own buffer and stretches that buffer back up,
 * so a soft picture is filled at a fraction of the pixels.
 */
internal fun Modifier.stretchedFrom(scale: Int): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val placeable = measurable.measure(
        Constraints.fixed(((width + scale - 1) / scale).coerceAtLeast(1), ((height + scale - 1) / scale).coerceAtLeast(1)),
    )
    layout(width, height) {
        placeable.placeWithLayer(0, 0) {
            compositingStrategy = CompositingStrategy.Offscreen
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = scale.toFloat()
            scaleY = scale.toFloat()
        }
    }
}
