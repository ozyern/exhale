/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.component

import com.ozyern.exhale.ui.utils.MenuItemChrome
import com.ozyern.exhale.ui.utils.MenuIconChrome
import com.ozyern.exhale.ui.utils.additiveChrome
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isFinite
import com.ozyern.exhale.ui.component.shapes.ContinuousCapsule
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.component.IosText
import com.ozyern.exhale.ui.ios.foundation.IosMetrics
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.ios.foundation.LocalIosContentColor

/**
 * The action strip at the top of a menu sheet, drawn as SwiftUI's ControlGroup does it:
 * ONE capsule split into equal segments by hairlines, not a row of separate cards.
 *
 * A phone sheet is only about 320dp inside its inset. Cells narrower than
 * [MenuActionMinCellWidth] crush the labels ("Add S…"). Wider cells wrap onto another
 * row instead of packing every icon together.
 */
@Composable
fun NewActionGrid(
    actions: List<NewAction>,
    modifier: Modifier = Modifier,
    columns: Int = 3,
    /**
     * One short row, like the quick actions atop the Now Playing popup: smaller glyphs and
     * single-word labels, so every action fits across even a narrow panel.
     */
    compact: Boolean = false,
) {
    if (actions.isEmpty()) return
    val colors = IosTheme.colors
    // Inside the menu panel the quick actions sit bare on the panel (iOS 27 clip).
    val inPanel = LocalInMenuPanel.current
    // The panel drops the hairline, so the gap itself has to separate the icons.
    val gap = if (inPanel) 12.dp else 0.dp

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // The floating menu panel is ~250dp inside: at the sheet's 120dp minimum only one action
        // fits per row and they stack, so the panel takes three across.
        val minCell = when {
            compact -> MenuActionCompactCellWidth
            inPanel -> MenuActionPanelCellWidth
            else -> MenuActionMinCellWidth
        }
        val columnCount = menuActionColumnCount(maxWidth, minCell, gap, columns)
        Column(verticalArrangement = Arrangement.spacedBy(if (inPanel) 12.dp else 8.dp)) {
            actions.chunked(columnCount).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().then(
                        if (inPanel) Modifier else Modifier.clip(ContinuousCapsule())
                            .background(colors.secondarySystemGroupedBackground),
                    ),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    row.forEachIndexed { index, action ->
                        if (index > 0 && !inPanel) {
                            Box(Modifier.width(IosMetrics.SeparatorThickness).height(36.dp).background(colors.separator))
                        }
                        ActionSegment(action, Modifier.weight(1f), compact)
                    }
                    repeat(columnCount - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Narrowest action cell that still fits a two-line caption such as "Add to playlist". */
internal val MenuActionMinCellWidth = 120.dp

/** A cell in the floating menu panel: three across its ~250dp, captions wrapping to two lines. */
internal val MenuActionPanelCellWidth = 72.dp

/** A compact cell: a glyph over a one-word caption such as "Radio". */
internal val MenuActionCompactCellWidth = 64.dp

/**
 * How many actions fit across [width] without going under [minCell], and never above
 * [requestedColumns]. An unbounded width (a menu still being measured) keeps the request.
 */
internal fun menuActionColumnCount(width: Dp, minCell: Dp, gap: Dp, requestedColumns: Int): Int {
    val requested = requestedColumns.coerceAtLeast(1)
    if (!width.isFinite || width <= 0.dp) return requested
    val step = minCell + gap
    if (step <= 0.dp) return requested
    val fitted = ((width + gap) / step).toInt().coerceAtLeast(1)
    return minOf(requested, fitted)
}

@Composable
private fun ActionSegment(action: NewAction, modifier: Modifier, compact: Boolean = false) {
    val colors = IosTheme.colors
    val contentColor = when {
        action.contentColor.isSpecified -> action.contentColor
        LocalInMenuPanel.current -> com.ozyern.exhale.ui.ios.foundation.IosMenuMaterial.colors.label
        else -> IosTheme.tint
    }

    // NewAction.onClick is a @Composable lambda (several call sites open dialogs from
    // it), so it has to be invoked from composition rather than the click callback.
    var performAction by remember { mutableStateOf(false) }
    if (performAction) {
        action.onClick()
        LaunchedEffect(Unit) { performAction = false }
    }

    Column(
        modifier = modifier
            .clickable(enabled = action.enabled, interactionSource = null, indication = null) { performAction = true }
            .alpha(if (action.enabled) 1f else 0.4f)
            .padding(vertical = if (compact) 6.dp else 12.dp, horizontal = if (compact) 4.dp else 8.dp)
            .semantics { role = Role.Button },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp),
    ) {
        CompositionLocalProvider(
            LocalIosContentColor provides contentColor,
            com.ozyern.exhale.ui.ios.compat.LocalContentColor provides contentColor,
        ) {
            CompositionLocalProvider(LocalSymbolChrome provides MenuItemChrome, LocalSymbolIconSize provides if (compact) 22.dp else 24.dp) {
                Box(Modifier.size(if (compact) 24.dp else 28.dp), contentAlignment = Alignment.Center) { action.icon() }
            }
        }
        IosText(
            text = action.text,
            style = IosTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
            color = contentColor,
            textAlign = TextAlign.Center,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One segment of a [NewActionGrid]. */
data class NewAction(
    val icon: @Composable () -> Unit,
    val text: String,
    val onClick: @Composable () -> Unit,
    val enabled: Boolean = true,
    val backgroundColor: Color = Color.Unspecified,
    val contentColor: Color = Color.Unspecified,
)

/** A standalone tinted action tile: rounded rect, icon over label. */
@Composable
fun NewActionButton(
    icon: @Composable () -> Unit,
    text: String,
    onClick: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    backgroundColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
) {
    val colors = IosTheme.colors
    val fill = if (backgroundColor.isSpecified) backgroundColor else colors.secondarySystemGroupedBackground
    val content = if (contentColor.isSpecified) contentColor else IosTheme.tint

    var performAction by remember { mutableStateOf(false) }
    if (performAction) {
        onClick()
        LaunchedEffect(Unit) { performAction = false }
    }

    Column(
        modifier = modifier
            .clip(ContinuousRoundedRectangle(18.dp))
            .background(fill)
            .clickable(enabled = enabled) { performAction = true }
            .alpha(if (enabled) 1f else 0.4f)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CompositionLocalProvider(
            LocalIosContentColor provides content,
            com.ozyern.exhale.ui.ios.compat.LocalContentColor provides content,
        ) {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { icon() }
        }
        IosText(
            text = text,
            style = IosTheme.typography.caption,
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.basicMarquee(),
        )
    }
}

/** A single iOS list row, for the places that build rows outside an [IosMenuGroup]. */
@Composable
fun NewMenuItem(
    headlineContent: @Composable () -> Unit,
    leadingContent: @Composable (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    supportingContent: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = IosTheme.colors
    val contentColor = if (enabled) colors.label else colors.tertiaryLabel

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled && onClick != null) { onClick?.invoke() }
            .defaultMinSize(minHeight = IosMetrics.ListRowHeight)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingContent?.let {
            CompositionLocalProvider(
                LocalIosContentColor provides contentColor,
                com.ozyern.exhale.ui.ios.compat.LocalContentColor provides contentColor,
            ) { it() }
            Spacer(Modifier.width(16.dp))
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            CompositionLocalProvider(
                LocalIosContentColor provides contentColor,
                com.ozyern.exhale.ui.ios.compat.LocalContentColor provides contentColor,
            ) { headlineContent() }
            supportingContent?.let {
                CompositionLocalProvider(
                    LocalIosContentColor provides colors.secondaryLabel,
                    com.ozyern.exhale.ui.ios.compat.LocalContentColor provides colors.secondaryLabel,
                ) { it() }
            }
        }

        trailingContent?.let {
            Spacer(Modifier.width(8.dp))
            CompositionLocalProvider(
                LocalIosContentColor provides colors.secondaryLabel,
                com.ozyern.exhale.ui.ios.compat.LocalContentColor provides colors.secondaryLabel,
            ) { it() }
        }
    }
}

/** The grouped-list section header: sentence case, secondary label, inset to the text. */
@Composable
fun NewMenuSectionHeader(text: String, modifier: Modifier = Modifier) {
    IosText(
        text = text,
        style = IosTheme.typography.subheadline,
        color = IosTheme.colors.secondaryLabel,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
fun NewMenuContent(
    headerContent: @Composable (() -> Unit)? = null,
    actionGrid: @Composable (() -> Unit)? = null,
    menuItems: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        headerContent?.invoke()
        actionGrid?.invoke()
        menuItems?.invoke()
    }
}

/** A circular icon button on the iOS fill, no elevation. */
@Composable
fun NewIconButton(
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    backgroundColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
) {
    val colors = IosTheme.colors
    val fill = if (backgroundColor.isSpecified) backgroundColor else colors.secondarySystemFill
    val content = if (contentColor.isSpecified) contentColor else IosTheme.tint

    Box(
        modifier = modifier
            .size(44.dp)
            .clip(ContinuousCapsule())
            .background(fill)
            .clickable(enabled = enabled) { onClick() }
            .alpha(if (enabled) 1f else 0.4f),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalIosContentColor provides content,
            com.ozyern.exhale.ui.ios.compat.LocalContentColor provides content,
        ) { icon() }
    }
}

@Composable
fun NewMenuContainer(
    content: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 32.dp)
    ) {
        content()
    }
}
