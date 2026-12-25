/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The glass plate under the row you're on. There is one for the whole sidebar and it slides from row
 * to row, its leading edge a little ahead of the other so it draws out on the way and gathers again.
 */
@Stable
internal class SidebarPlate {
    internal var column: LayoutCoordinates? = null
    internal val top = Animatable(0f)
    internal val bottom = Animatable(0f)
    internal val shown = Animatable(0f)
    internal var owner by mutableStateOf<Any?>(null)
        private set
    private var slide: Job? = null

    /** [row] is lit and sits at [from]..[to]. The same row moving (a section folding over it) carries the plate along. */
    internal fun place(scope: CoroutineScope, row: Any, from: Float, to: Float) {
        if (owner == row && top.targetValue == from && bottom.targetValue == to) return
        val sameRow = owner == row
        val hidden = shown.targetValue == 0f
        owner = row
        val down = from > top.value
        slide?.cancel()
        slide = scope.launch {
            launch { shown.animateTo(1f, Crisp) }
            if (sameRow && !top.isRunning || hidden) {
                top.snapTo(from)
                bottom.snapTo(to)
            } else {
                launch { top.animateTo(from, if (down) Settle else Crisp) }
                launch { bottom.animateTo(to, if (down) Crisp else Settle) }
            }
        }
    }

    internal fun forget(row: Any) {
        if (owner == row) owner = null
    }
}

internal val LocalSidebarPlate = compositionLocalOf<SidebarPlate?> { null }

private val Crisp = spring<Float>(1f, 900f)
private val Settle = spring<Float>(0.86f, 420f)

/** [strength] is how solid the fill is: a faint grey under a row, the full accent under one of the rail's symbols. */
internal fun Modifier.slidingPlate(plate: SidebarPlate, ink: Color, strength: Float = 0.10f, corner: Dp = 8.dp): Modifier = composed {
    // Another row lit in the same frame takes the plate over; with none, it fades where it is.
    LaunchedEffect(plate.owner == null) { if (plate.owner == null) plate.shown.animateTo(0f, Crisp) }
    onGloballyPositioned { plate.column = it }.drawBehind {
        val alpha = plate.shown.value
        val height = plate.bottom.value - plate.top.value
        if (alpha <= 0f || height <= 0f) return@drawBehind
        val round = CornerRadius(corner.toPx())
        val at = Offset(0f, plate.top.value)
        val area = Size(size.width, height)
        drawRoundRect(ink.copy(alpha = strength * alpha), at, area, round)
        val hairline = 0.75.dp.toPx()
        drawRoundRect(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.30f * alpha),
                0.45f to Color.White.copy(alpha = 0.04f * alpha),
                1f to Color.White.copy(alpha = 0.18f * alpha),
                start = at,
                end = Offset(area.width, at.y + area.height),
            ),
            at + Offset(hairline / 2, hairline / 2),
            Size(area.width - hairline, area.height - hairline),
            round,
            style = Stroke(hairline),
        )
    }
}

/** On every row: where it is, for when it is the one lit. */
internal fun Modifier.marksPlate(plate: SidebarPlate?, lit: Boolean): Modifier = if (plate == null || !lit) this else composed {
    val scope = rememberCoroutineScope()
    val row = remember { Any() }
    DisposableEffect(Unit) { onDispose { plate.forget(row) } }
    onGloballyPositioned { here ->
        val column = plate.column?.takeIf { it.isAttached } ?: return@onGloballyPositioned
        val y = column.localPositionOf(here, Offset.Zero).y
        plate.place(scope, row, y, y + here.size.height)
    }
}
