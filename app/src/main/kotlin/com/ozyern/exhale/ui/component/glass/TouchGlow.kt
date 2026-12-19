/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import com.ozyern.exhale.ui.component.backdrop.catalog.utils.InteractiveHighlight

/**
 * Glass lights up under the finger: the pane lifts a little and a soft spot follows the touch, clipped
 * to [shape]. [reach] is the spot's radius against the pane's shorter side. Watches touches without
 * taking them.
 */
@Composable
fun Modifier.touchGlow(shape: Shape, reach: Float = 1.5f): Modifier {
    val scope = rememberCoroutineScope()
    val glow = remember(scope, reach) { InteractiveHighlight(scope, radiusScale = reach) }
    return clip(shape).then(glow.modifier).then(glow.watchModifier)
}
