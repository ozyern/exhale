/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.constants.PureBlackKey
import com.ozyern.exhale.ui.theme.Fruitcake
import com.ozyern.exhale.ui.theme.LocalSignature
import com.ozyern.exhale.utils.rememberPreference

/** The smoked glass the About page is made of. */
@Immutable
internal class AboutGlass(
    /** The release card, top and foot. */
    val card: List<Color>,
    /** An info tile, top and foot. */
    val tile: List<Color>,
    /** The rim where the light lands, and where it has faded out. */
    val rim: Color,
    val rimFar: Color,
    val tileRim: Color,
    val tileRimFar: Color,
    /** The edition line and the status glyph. */
    val metal: Color,
    val chip: Color,
    val glyph: Color,
)

/** The page's glass in the Fruitcake theme, or null where About keeps its plain cards: every other theme, and pure black. */
@Composable
internal fun rememberAboutGlass(): AboutGlass? {
    val theme = LocalSignature.current?.id
    val black by rememberPreference(PureBlackKey, false)
    return FruitcakeGlass.takeIf { theme == Fruitcake.Id && !black }
}

internal val FruitcakeGlass = AboutGlass(
    card = listOf(Color(0xFF160509), Color(0xFF0C0305)),
    tile = listOf(Color(0xF51D070D), Color(0xF5120408)),
    rim = Color(0x3DFFECDA),
    rimFar = Color(0x0DFFFFFF),
    tileRim = Color(0x33FFECDA),
    tileRimFar = Color(0x0AFFFFFF),
    metal = Color(0xFFF4D5A0),
    chip = Fruitcake.Cranberry.copy(alpha = 0.18f),
    glyph = Fruitcake.Flash,
)

/** A pane filled with [fill] top to foot, its hairline lit from the top left and fading towards the far corner. */
internal fun Modifier.aboutPane(shape: Shape, fill: List<Color>, rim: Color, rimFar: Color): Modifier =
    clip(shape).drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val body = Brush.verticalGradient(fill)
        val edge = Brush.linearGradient(
            0f to rim,
            0.45f to rimFar.copy(alpha = (rim.alpha + rimFar.alpha) / 2.6f),
            1f to rimFar,
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        // Twice the width it shows: the clip keeps the inner half.
        val line = Stroke(2.dp.toPx())
        onDrawWithContent {
            drawRect(body)
            drawContent()
            drawOutline(outline, edge, style = line)
        }
    }
