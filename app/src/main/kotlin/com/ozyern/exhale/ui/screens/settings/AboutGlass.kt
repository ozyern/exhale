/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.constants.PureBlackKey
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.theme.Doomsday
import com.ozyern.exhale.ui.theme.Fruitcake
import com.ozyern.exhale.ui.theme.LocalSignature
import com.ozyern.exhale.utils.rememberPreference

/** The smoked glass the About page is made of, in the colours of the theme being worn. */
@Immutable
internal class AboutGlass(
    /** The release card, top and foot. Dark in every theme, as the emblem is lit for the dark. */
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
    /** The dots in the card's corners. */
    val motif: Color,
    val chip: Color,
    val glyph: Color,
)

@Composable
internal fun rememberAboutGlass(): AboutGlass {
    val theme = LocalSignature.current?.id
    val colors = IosTheme.colors
    val light = colors.systemGroupedBackground.luminance() > 0.5f
    val blackChosen by rememberPreference(PureBlackKey, false)
    val black = blackChosen && !light
    return remember(theme, colors, light, black) { aboutGlass(theme, black, light, colors.systemBlue) }
}

internal fun aboutGlass(theme: String?, black: Boolean, light: Boolean, accent: Color): AboutGlass {
    val oled = listOf(Color.Black, Color.Black)
    return when (theme) {
        Fruitcake.Id -> AboutGlass(
            card = if (black) oled else listOf(Color(0xFF160509), Color(0xFF0C0305)),
            tile = if (black) listOf(Color(0xFF0D0406), Color(0xFF070203)) else listOf(Color(0xF51D070D), Color(0xF5120408)),
            rim = Color(0x3DFFECDA),
            rimFar = Color(0x0DFFFFFF),
            tileRim = Color(0x33FFECDA),
            tileRimFar = Color(0x0AFFFFFF),
            metal = Color(0xFFF4D5A0),
            motif = Fruitcake.Flash,
            chip = Fruitcake.Cranberry.copy(alpha = 0.18f),
            glyph = Fruitcake.Flash,
        )
        Doomsday.Id -> AboutGlass(
            card = if (black) oled else listOf(Color(0xFF0A1410), Color(0xFF040907)),
            tile = if (black) listOf(Color(0xFF060C09), Color(0xFF030604)) else listOf(Color(0xF50F1814), Color(0xF5080E0B)),
            rim = Color(0x3DEFF7F0),
            rimFar = Color(0x0DFFFFFF),
            tileRim = Color(0x2EEFF7F0),
            tileRimFar = Color(0x0AFFFFFF),
            metal = Color(0xFFC6D98A),
            motif = Color(0xFFA9D8B8),
            chip = Doomsday.Emerald.copy(alpha = 0.15f),
            glyph = Color(0xFFDDEBE1),
        )
        else -> AboutGlass(
            card = if (black) oled else listOf(Color(0xFF131419), Color(0xFF08090B)),
            tile = when {
                light -> listOf(Color.White, Color.White)
                black -> listOf(Color(0xFF0B0B0D), Color(0xFF060607))
                else -> listOf(Color(0xFF1B1C20), Color(0xFF141518))
            },
            rim = Color(0x3DF6F4F0),
            rimFar = Color(0x0DFFFFFF),
            tileRim = if (light) Color(0x0F000000) else Color(0x2EFFFFFF),
            tileRimFar = if (light) Color(0x14000000) else Color(0x0AFFFFFF),
            metal = Color(0xFFC9CDD6),
            motif = Color(0xFFD5DAE6),
            chip = accent.copy(alpha = 0.16f),
            glyph = accent,
        )
    }
}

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
