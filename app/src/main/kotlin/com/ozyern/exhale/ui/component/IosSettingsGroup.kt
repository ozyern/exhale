/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.component

import androidx.compose.foundation.layout.size
import com.ozyern.exhale.ui.ios.component.IosCheckmark
import androidx.compose.foundation.background
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.ui.ios.component.IosBadge
import com.ozyern.exhale.ui.ios.component.IosChevron
import com.ozyern.exhale.ui.ios.component.IosText
import com.ozyern.exhale.ui.ios.foundation.IosMetrics
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.ios.foundation.iosRowPress
import com.ozyern.exhale.ui.ios.foundation.LocalIosContentColor
import com.ozyern.exhale.ui.ios.foundation.LocalIosTextStyle

/**
 * An inset-grouped settings section: a sentence-case header over one rounded card
 * whose rows are split by separators inset to the text column.
 *
 * @param title the section header. The design system sets these in sentence case, not caps.
 */
@Composable
fun IosSettingsGroup(
    title: String? = null,
    items: List<IosSettingsItem>,
) {
    val colors = IosTheme.colors

    Column(
        Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(durationMillis = 220)),
    ) {
        title?.let {
            IosText(
                text = it,
                style = IosTheme.typography.subheadline,
                color = colors.secondaryLabel,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .groupedCard()
        ) {
            items.forEachIndexed { index, item ->
                if (index > 0) {
                    Box(
                        Modifier
                            // The separator starts at the text, not the card edge —
                            // and clears the icon column when there is one.
                            .padding(start = if (item.hasLeading) 16.dp + IosMetrics.IconTileSize + 14.dp else 16.dp)
                            .fillMaxWidth()
                            .height(IosMetrics.SeparatorThickness)
                            .background(colors.separator)
                    )
                }
                IosSettingsItemRow(item)
            }
        }
    }
}

@Composable
private fun IosSettingsItemRow(item: IosSettingsItem) {
    val colors = IosTheme.colors
    val contentColor = if (item.enabled) colors.label else colors.tertiaryLabel

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .iosRowPress(
                enabled = item.enabled,
                onClick = item.onClick?.let { click -> { click() } },
            )
            .defaultMinSize(minHeight = maxOf(IosMetrics.ListRowHeight, 56.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.leadingContent != null) {
            item.leadingContent.invoke()
            Spacer(Modifier.width(14.dp))
        } else item.icon?.let { icon ->
            IosSettingsIconTile(icon, item)
            Spacer(Modifier.width(14.dp))
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CompositionLocalProvider(
                LocalIosTextStyle provides IosTheme.typography.body,
                LocalIosContentColor provides contentColor,
            ) { item.title() }

            item.description?.let { description ->
                CompositionLocalProvider(
                    LocalIosTextStyle provides IosTheme.typography.footnote,
                    LocalIosContentColor provides
                        if (item.enabled) colors.secondaryLabel else colors.tertiaryLabel,
                ) { description() }
            }
        }

        if (item.trailingContent != null) {
            Spacer(Modifier.width(12.dp))
            CompositionLocalProvider(
                LocalIosTextStyle provides IosTheme.typography.body,
                LocalIosContentColor provides colors.secondaryLabel,
            ) { item.trailingContent.invoke() }
        } else if (item.selected != null) {
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                if (item.selected) IosCheckmark(color = if (item.enabled) IosTheme.tint else colors.tertiaryLabel)
            }
        } else if (item.onClick != null) {
            // A row that goes somewhere gets a chevron; one that just toggles does not.
            Spacer(Modifier.width(8.dp))
            IosChevron()
        }
    }
}

@Composable
private fun IosSettingsIconTile(icon: Painter, item: IosSettingsItem) {
    Box(contentAlignment = Alignment.TopEnd) {
        SettingsGlyph(icon, enabled = item.enabled)
        if (item.showBadge) IosBadge("", Modifier.padding(start = 4.dp))
    }
}

/** One row of an [IosSettingsGroup]. */
data class IosSettingsItem(
    val icon: Painter? = null,
    val leadingContent: (@Composable () -> Unit)? = null,
    val title: @Composable () -> Unit,
    val description: (@Composable () -> Unit)? = null,
    val trailingContent: (@Composable () -> Unit)? = null,
    /** Set on a row that is one of several choices: a tick marks the chosen one, and there is no chevron. */
    val selected: Boolean? = null,
    val showBadge: Boolean = false,
    val isHighlighted: Boolean = false,
    val enabled: Boolean = true,
    val onClick: (() -> Unit)? = null,
) {
    internal val hasLeading: Boolean get() = icon != null || leadingContent != null
}
