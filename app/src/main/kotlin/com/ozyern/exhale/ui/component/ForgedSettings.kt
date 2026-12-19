/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.foundation.IosMetrics
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.theme.Doomsday
import com.ozyern.exhale.ui.theme.LocalDoomsday

/**
 * The plate a group of settings rows sits on. On the Doomsday ground it is smoked gunmetal with a
 * brushed-steel edge lit from the top left; everywhere else the plain grouped fill.
 *
 * @param solid for a plate that rows scroll behind, which must not show them through.
 */
@Composable
fun Modifier.groupedCard(
    shape: Shape = ContinuousRoundedRectangle(IosMetrics.GroupedCornerRadius),
    solid: Boolean = false,
): Modifier {
    val colors = IosTheme.colors
    if (!LocalDoomsday.current) return clip(shape).background(colors.secondarySystemGroupedBackground)
    val fill = when {
        colors.systemGroupedBackground == Color.Black -> OledPlate
        solid -> SmokedPlate.compositeOver(colors.systemGroupedBackground)
        else -> SmokedPlate
    }
    return clip(shape).drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val rim = Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.26f),
            0.35f to Doomsday.Steel.copy(alpha = 0.10f),
            0.7f to Doomsday.Steel.copy(alpha = 0.06f),
            1f to Doomsday.Steel.copy(alpha = 0.22f),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        // Twice the width it shows: the clip keeps the inner half.
        val line = Stroke(1.5.dp.toPx())
        onDrawWithContent {
            drawRect(fill)
            drawContent()
            drawOutline(outline, rim, style = line)
        }
    }
}

/** The icon at the head of a settings row: a bare glyph in its own colours, as ColorOS sets them. */
@Composable
fun SettingsGlyph(icon: Painter, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Image(
        painter = icon,
        contentDescription = null,
        modifier = modifier.size(IosMetrics.IconTileSize),
        alpha = if (enabled) 1f else 0.4f,
    )
}

private val SmokedPlate = Color(0xFF151B19).copy(alpha = 0.70f)
private val OledPlate = Color(0xFF0D1210)
