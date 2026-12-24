/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.ios.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.ui.ios.foundation.IosMenuMaterial
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.ios.foundation.iosMenuSurface

/** One entry of an [IosMenu]. */
@Immutable
data class IosMenuItem(
    val title: String,
    /** The second, dimmer line the design system menus can carry under the title. */
    val description: String? = null,
    val icon: (@Composable (Color) -> Unit)? = null,
    val role: IosButtonRole? = null,
    /** Draws a leading checkmark, the way a Picker inside a Menu marks its selection. */
    val selected: Boolean = false,
    val enabled: Boolean = true,
    /** Where the row belongs among the everyday actions, which also gives it its glyph. */
    val place: com.ozyern.exhale.ui.component.MenuPlace? = null,
    val onClick: () -> Unit = {},
)

/** A group of items with a separator band above it, and an optional small header. */
@Immutable
data class IosMenuSection(
    val items: List<IosMenuItem>,
    val header: String? = null,
)

/**
 * A context menu with optional quick actions.
 *
 * The rows are the same ones every More menu draws, so a press-and-hold menu and a
 * three-dot menu read as one component.
 */
@Composable
fun IosMenu(
    sections: List<IosMenuSection>,
    modifier: Modifier = Modifier,
    quickActions: List<IosMenuItem> = emptyList(),
    onDismissRequest: () -> Unit = {},
) {
    // Window px through the current density: the V2 player rescales dp, where
    // screenHeightDp overshot and the panel ran off the bottom in landscape.
    val maximumHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
        (androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp() - 24.dp).coerceAtLeast(48.dp)
    }
    val ink = IosMenuMaterial.colors.label
    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides ink) {
        Column(
            modifier = modifier
                .width(IosMenuMaterial.Width)
                .heightIn(max = maximumHeight)
                .iosMenuSurface(IosMenuMaterial.PanelShape)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 10.dp),
        ) {
            com.ozyern.exhale.ui.component.MoreMenuSections(sections, quickActions, onDismissRequest)
        }
    }
}

/**
 * Anchors a menu to [content], opening it below on tap — the design system's Menu.
 */
@Composable
fun IosMenuAnchor(
    sections: List<IosMenuSection>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier) {
        Box(Modifier.clickable { onExpandedChange(true) }) { content() }

        com.ozyern.exhale.ui.component.HostedGlassMenu(expanded, { onExpandedChange(false) }) {
            com.ozyern.exhale.ui.component.MoreMenuSections(sections, emptyList()) { onExpandedChange(false) }
        }
    }
}

/** The checkmark the design system draws next to a selected menu row. */
@Composable
fun IosCheckmark(modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val stroke = if (color == Color.Unspecified) IosTheme.tint else color
    androidx.compose.foundation.Canvas(modifier.size(width = 16.dp, height = 12.dp)) {
        drawPath(
            path = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, size.height * 0.55f)
                lineTo(size.width * 0.35f, size.height)
                lineTo(size.width, 0f)
            },
            color = stroke,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 2.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
    }
}
