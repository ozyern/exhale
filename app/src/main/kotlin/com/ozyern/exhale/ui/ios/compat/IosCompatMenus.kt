/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:Suppress("FunctionName")

package com.ozyern.exhale.ui.ios.compat

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.ozyern.exhale.ui.ios.foundation.IosMetrics
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import com.ozyern.exhale.ui.ios.foundation.IosMenuMaterial
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.ios.foundation.iosRowPress
import com.ozyern.exhale.ui.ios.foundation.LocalIosContentColor
import com.ozyern.exhale.ui.ios.foundation.LocalIosTextStyle

/** Applies the shared menu panel colors to Material's anchored exposed-dropdown behavior. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExposedDropdownMenuBox(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.material3.ExposedDropdownMenuBoxScope.() -> Unit,
) {
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    val typography = androidx.compose.material3.MaterialTheme.typography
    val shapes = androidx.compose.material3.MaterialTheme.shapes
    val panel = if (IosTheme.colors.isDark) IosMenuMaterial.DarkPanelFill else Color(0xFFF5F5F5)
    val menuScheme = scheme.copy(
        surfaceContainerLowest = panel,
        surfaceContainerLow = panel,
        surfaceContainer = panel,
        surfaceContainerHigh = panel,
        surfaceContainerHighest = panel,
    )
    androidx.compose.material3.MaterialTheme(
        colorScheme = menuScheme,
        typography = typography,
        shapes = shapes,
    ) {
        androidx.compose.material3.ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = onExpandedChange,
            modifier = modifier,
            content = content,
        )
    }
}

/**
 * Material's [DropdownMenu] call shape over the app's floating glass menu: the rows show in the menu
 * host, in the page's own window. [offset] and [properties] are Material's and have no meaning there.
 *
 * [surfaceModifier] is for controls over a full-screen video, which plays above the menu host on its
 * own surface: those keep a popup of their own.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    properties: PopupProperties = PopupProperties(focusable = true),
    surfaceModifier: Modifier? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (surfaceModifier != null) {
        if (expanded) VideoMenuPopup(onDismissRequest, properties, modifier.then(surfaceModifier), content)
        return
    }
    com.ozyern.exhale.ui.component.HostedGlassMenu(expanded, onDismissRequest) {
        CompositionLocalProvider(LocalInIosMenu provides true) {
            Column(modifier.fillMaxWidth()) { content() }
        }
    }
}

@Composable
private fun VideoMenuPopup(
    onDismissRequest: () -> Unit,
    properties: PopupProperties,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val margin = with(LocalDensity.current) { 12.dp.roundToPx() }
    val provider = remember(margin) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ) = IntOffset(
                (anchorBounds.right - popupContentSize.width)
                    .coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)),
                anchorBounds.top.coerceAtMost(windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin),
            )
        }
    }
    Popup(popupPositionProvider = provider, onDismissRequest = onDismissRequest, properties = properties) {
        CompositionLocalProvider(LocalInIosMenu provides true) {
            Column(modifier.width(IosMenuMaterial.Width).padding(vertical = 10.dp)) { content() }
        }
    }
}

/**
 * Press and slide from the trigger: the finger that opened the menu is still owned by the trigger, so
 * its position is tested against [rows] here, and lifting it picks the row under it.
 */
@Composable
internal fun MenuSlideEffect(rows: MenuRows) {
    val haptics = com.ozyern.exhale.ui.theme.rememberAppHaptics()
    val openedAtRelease = remember(rows) { MenuSlide.release }
    LaunchedEffect(rows) {
        snapshotFlow { MenuSlide.pointer }.collect { p ->
            val over = p?.let { rows.at(it) }
            if (over != null && over !== rows.hovered) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (p != null) rows.hovered = over
        }
    }
    LaunchedEffect(rows, MenuSlide.release) {
        if (MenuSlide.release != openedAtRelease) {
            rows.hovered?.let { row -> if (row.enabled) row.onClick() }
            rows.hovered = null
        }
    }
}

/**
 * The live press on a menu trigger ([menuTrigger]): where the finger is, in screen pixels,
 * and a counter that ticks when it lifts. One press at a time, so one global is enough.
 */
internal object MenuSlide {
    var pointer by mutableStateOf<Offset?>(null)
    var release by mutableIntStateOf(0)
}

/** The rows of the open panel, for [MenuSlide] hit-testing. */
internal class MenuRows {
    val rows = mutableListOf<MenuRowHandle>()
    var hovered by mutableStateOf<MenuRowHandle?>(null)

    fun at(screen: Offset): MenuRowHandle? = rows.firstOrNull { row ->
        val c = row.coords ?: return@firstOrNull false
        if (!c.isAttached) return@firstOrNull false
        val tl = c.localToScreen(Offset.Zero)
        Rect(tl, Size(c.size.width.toFloat(), c.size.height.toFloat())).contains(screen)
    }
}

internal class MenuRowHandle {
    var coords: LayoutCoordinates? = null
    var onClick: () -> Unit = {}
    var enabled: Boolean = true
}

internal val LocalMenuRows = compositionLocalOf<MenuRows?> { null }

/**
 * Makes this the trigger of a [DropdownMenu], system-style: the menu opens on touch-down,
 * and the finger can slide straight onto a row and lift to choose it — no second tap.
 * A plain tap just opens the menu.
 */
fun Modifier.menuTrigger(onOpen: () -> Unit): Modifier = composed {
    val open by rememberUpdatedState(onOpen)
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    this
        .onGloballyPositioned { coords[0] = it }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                open()
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull() ?: break
                    val c = coords[0]
                    if (c != null && c.isAttached) MenuSlide.pointer = c.localToScreen(change.position)
                    change.consume()
                    if (!change.pressed) break
                }
                MenuSlide.release++
                MenuSlide.pointer = null
            }
        }
}

/**
 * True inside a [DropdownMenu] panel. [DropdownMenuItem] then draws as a menu row;
 * outside one — a few call sites reuse it as a plain list row — it draws a list row.
 */
private val LocalInIosMenu = compositionLocalOf { false }

/**
 * One row of a context menu: label left, glyph right, hairline above every row but
 * the first. The design system separates menu rows with a line; Material separates them with nothing.
 */
@Composable
fun DropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
) {
    val colors = IosTheme.colors
    val contentColor = if (enabled) colors.label else colors.tertiaryLabel

    if (LocalInIosMenu.current) {
        // Highlight the active row and add a trailing glow for touch feedback.
        com.ozyern.exhale.ui.component.MoreMenuRow(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            icon = leadingIcon,
            trailing = trailingIcon,
            label = text,
        )
        return
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .iosRowPress(enabled = enabled, onClick = onClick)
            .defaultMinSize(minHeight = IosMetrics.ListRowHeight)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(
            LocalIosContentColor provides contentColor,
            LocalIosTextStyle provides IosTheme.typography.body,
            LocalContentColor provides contentColor,
        ) {
            leadingIcon?.let {
                it()
                Spacer(Modifier.width(12.dp))
            }
            Box(Modifier.weight(1f)) {
                ProvideTextStyle(IosTheme.typography.body) { text() }
            }
            trailingIcon?.let {
                Spacer(Modifier.width(12.dp))
                it()
            }
        }
    }
}

/** The design system's `Divider()`: a full-bleed hairline on a list, nothing at all on the glass menu. */
@Composable
fun IosMenuDivider() {
    if (LocalInIosMenu.current) return
    Box(
        Modifier
            .fillMaxWidth()
            .height(IosMetrics.SeparatorThickness)
            .background(IosTheme.colors.separator)
    )
}

/**
 * M3's ListItem call shape, drawn as a list row: 44pt minimum, body/footnote type,
 * secondary-label supporting text, and no tonal elevation.
 */
@Composable
fun ListItem(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: androidx.compose.material3.ListItemColors? = null,
    tonalElevation: androidx.compose.ui.unit.Dp = 0.dp,
    shadowElevation: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val colors = IosTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = IosMetrics.ListRowHeight)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingContent?.let {
            CompositionLocalProvider(
                LocalIosContentColor provides colors.label,
                LocalContentColor provides colors.label,
            ) { it() }
            Spacer(Modifier.width(12.dp))
        }

        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            overlineContent?.let {
                CompositionLocalProvider(
                    LocalIosContentColor provides colors.secondaryLabel,
                    LocalIosTextStyle provides IosTheme.typography.caption,
                    LocalContentColor provides colors.secondaryLabel,
                ) { ProvideTextStyle(IosTheme.typography.caption, it) }
            }
            CompositionLocalProvider(
                LocalIosContentColor provides colors.label,
                LocalIosTextStyle provides IosTheme.typography.body,
                LocalContentColor provides colors.label,
            ) { ProvideTextStyle(IosTheme.typography.body, headlineContent) }
            supportingContent?.let {
                CompositionLocalProvider(
                    LocalIosContentColor provides colors.secondaryLabel,
                    LocalIosTextStyle provides IosTheme.typography.footnote,
                    LocalContentColor provides colors.secondaryLabel,
                ) { ProvideTextStyle(IosTheme.typography.footnote, it) }
            }
        }

        trailingContent?.let {
            Spacer(Modifier.width(8.dp))
            CompositionLocalProvider(
                LocalIosContentColor provides colors.secondaryLabel,
                LocalContentColor provides colors.secondaryLabel,
            ) { it() }
        }
    }
}
