/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.utils

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/** The window's width by the platform's breakpoints: a phone, a small tablet or unfolded phone, a tablet. */
enum class WidthClass { COMPACT, MEDIUM, EXPANDED }

/**
 * The window as layouts need to know it: how wide it is, and on a foldable, where the fold runs
 * and how the device is being held.
 */
@Immutable
data class WindowPosture(
    val width: WidthClass,
    /** The fold, in window pixels, when it splits the window: content should not straddle it. */
    val hinge: Rect? = null,
    /** Half open with the fold across the screen: the bottom half lies on the table. */
    val tabletop: Boolean = false,
    /** The fold runs top to bottom: two pages side by side, like a book. */
    val book: Boolean = false,
)

/** The window this composition is drawn in; provided once at the app's root. */
val LocalWindowPosture = compositionLocalOf { WindowPosture(WidthClass.COMPACT) }

/**
 * Follows the window's size class and any fold. The fold is reported by the system as the device
 * opens and closes, so a fold or an unfold re-lays out the app without restarting anything.
 */
@Composable
fun rememberWindowPosture(): WindowPosture {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val fold by produceState<FoldingFeature?>(null, activity) {
        if (activity == null) return@produceState
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { info ->
            value = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
        }
    }
    val size = LocalWindowInfo.current.containerDpSize
    val sizeClass = WindowSizeClass.BREAKPOINTS_V1.computeWindowSizeClass(size.width.value, size.height.value)
    val width = when {
        sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) -> WidthClass.EXPANDED
        sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) -> WidthClass.MEDIUM
        else -> WidthClass.COMPACT
    }
    val feature = fold
    // A flat, seamless fold (most unfolded phones lying open) is just more screen; only a fold that
    // is bent or has a physical gap gets content steered around it.
    val splits = feature != null && (feature.isSeparating || feature.state == FoldingFeature.State.HALF_OPENED)
    val hinge = feature?.takeIf { splits }?.bounds?.let { Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
    return WindowPosture(
        width = width,
        hinge = hinge,
        tabletop = splits && feature?.state == FoldingFeature.State.HALF_OPENED &&
            feature.orientation == FoldingFeature.Orientation.HORIZONTAL,
        book = splits && feature?.orientation == FoldingFeature.Orientation.VERTICAL,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
