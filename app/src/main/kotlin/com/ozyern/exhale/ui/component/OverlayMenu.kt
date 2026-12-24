/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.ozyern.exhale.ui.component

import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

/**
 * Where the finger last went down, in window pixels. Written by MainActivity's
 * dispatchTouchEvent, which sees every touch before any composable does, so the menu
 * opened by a tap or long-press knows the point it should grow out of without the ~30
 * `menuState.show { }` call sites passing anything.
 */
object MenuAnchor {
    var lastDown: Offset = Offset.Unspecified
}

/**
 * True inside the menu panel: groups and action rows drop their own card backgrounds
 * and draw flat on the panel, as the design system menu items do.
 */
val LocalInMenuPanel = compositionLocalOf { false }

/**
 * Bottom padding a menu's list needs: the navigation bar inset as a sheet, nothing inside
 * the floating panel (which never reaches the bar), where it was just dead space.
 */
@Composable
fun menuBottomInset(): androidx.compose.ui.unit.Dp =
    if (LocalInMenuPanel.current) 0.dp
    else androidx.compose.foundation.layout.WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
