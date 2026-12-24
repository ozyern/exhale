/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.ui.ios.compat.AppTheme
import kotlin.math.ceil

/** The design system's activity indicator has eight spokes. */
private const val SPOKES = 8

/** One spoke's step while spinning: eight steps a turn, about one turn a second, as the design system does. */
private const val STEP_MS = 125L

/**
 * The pull-to-refresh indicator as the design system draws it (UIRefreshControl): eight grey spokes that come in
 * one at a time, clockwise from the top, as the list is pulled down; once let go past the
 * threshold they spin in the design system's stepped way, a bright head and a fading tail; when the refresh ends
 * the spinner shrinks and fades. It rides down with the pull and waits at the threshold while
 * refreshing. A drop-in for `PullToRefreshDefaults.LoadingIndicator` in a `PullToRefreshBox`.
 *
 * Composes nothing animated while idle: the spin clock runs only while refreshing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IosRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
    color: Color = AppTheme.colorScheme.onSurfaceVariant,
) {
    val pull = state.distanceFraction
    // Shown while pulled or refreshing; it shrinks and fades away when the refresh ends.
    val presence by animateFloatAsState(
        targetValue = if (isRefreshing || pull > 0f) 1f else 0f,
        animationSpec = if (isRefreshing || pull > 0f) spring(stiffness = Spring.StiffnessHigh) else tween(220),
        label = "iosRefreshPresence",
    )
    if (presence <= 0.01f && !isRefreshing && pull <= 0f) return

    // The spin: the bright spoke steps round while refreshing.
    val head = remember { mutableIntStateOf(0) }
    LaunchedEffect(isRefreshing) {
        if (!isRefreshing) return@LaunchedEffect
        var last = 0L
        while (true) {
            withInfiniteAnimationFrameMillis { now ->
                if (now - last >= STEP_MS) {
                    head.intValue = (head.intValue + 1) % SPOKES
                    last = now
                }
            }
        }
    }

    val threshold = PullToRefreshDefaults.PositionalThreshold
    Canvas(
        modifier
            .size(28.dp)
            .graphicsLayer {
                // Rides down with the pull (the design system's spinner sits in the gap the pull opens), and
                // waits at the threshold while the refresh runs.
                val travel = if (isRefreshing) 1f else pull.coerceAtMost(1.4f)
                translationY = travel * threshold.toPx() * 0.5f
                alpha = presence
                val scale = 0.6f + 0.4f * presence
                scaleX = scale
                scaleY = scale
            },
    ) {
        val spokeLength = size.minDimension * 0.26f
        val spokeWidth = size.minDimension * 0.09f
        val inner = size.minDimension * 0.22f
        val centre = Offset(size.width / 2f, size.height / 2f)
        // While pulling, spokes appear one by one: a full ring at the threshold.
        val shown = if (isRefreshing) SPOKES else ceil(pull.coerceIn(0f, 1f) * SPOKES).toInt()
        for (i in 0 until shown) {
            val alpha = if (isRefreshing) {
                // Head brightest, each spoke behind it a step dimmer.
                val behind = (head.intValue - i + SPOKES) % SPOKES
                1f - behind * (0.75f / SPOKES)
            } else {
                0.9f
            }
            rotate(degrees = i * (360f / SPOKES), pivot = centre) {
                drawLine(
                    color = color.copy(alpha = color.alpha * alpha),
                    start = Offset(centre.x, centre.y - inner),
                    end = Offset(centre.x, centre.y - inner - spokeLength),
                    strokeWidth = spokeWidth,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
