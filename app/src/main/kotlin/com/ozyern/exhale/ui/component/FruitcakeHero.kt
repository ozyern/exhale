/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.theme.Fruitcake

/** The About card's picture: a knitted star opening out from behind the mark on dark cranberry velvet. */
@Composable
fun BoxScope.FruitcakeCard(modifier: Modifier = Modifier) {
    val pureBlack = AppTheme.colorScheme.background == Color.Black
    Box(modifier) {
        Knit(KnitScene.Card, pureBlack)
        Box(
            Modifier.fillMaxSize().drawBehind {
                candlelight(size.height * KNIT_CARD_MIDDLE, size.minDimension * 0.62f)
                drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.06f), 1f to Color.Transparent, endY = size.height * 0.36f))
            },
        )
        FruitcakeMark(KNIT_CARD_MARK.dp, Modifier.align(BiasAlignment(0f, KNIT_CARD_MIDDLE * 2f - 1f)))
    }
}

/** The update page's picture, the same star on a whole page of velvet. Without [mark] behind a page of text. */
@Composable
internal fun FruitcakePoster(modifier: Modifier = Modifier, mark: Boolean = true) {
    val pureBlack = AppTheme.colorScheme.background == Color.Black
    Box(modifier) {
        Knit(if (mark) KnitScene.Poster else KnitScene.Unmarked, pureBlack, light = 1.35f)
        Box(Modifier.fillMaxSize().drawBehind { candlelight(size.height * KNIT_POSTER_MIDDLE, size.minDimension * 0.7f) })
        if (mark) FruitcakeMark(KNIT_POSTER_MARK.dp, Modifier.align(BiasAlignment(0f, KNIT_POSTER_MIDDLE * 2f - 1f)))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.candlelight(y: Float, reach: Float) {
    drawRect(
        Brush.radialGradient(
            0f to Fruitcake.CranberryCore.copy(alpha = 0.34f),
            0.45f to Fruitcake.CranberryCore.copy(alpha = 0.12f),
            1f to Color.Transparent,
            center = Offset(size.width / 2f, y),
            radius = reach,
        ),
    )
}

@Composable
private fun FruitcakeMark(size: Dp, modifier: Modifier = Modifier) =
    Image(painterResource(R.drawable.fruitcake_mark), contentDescription = null, modifier = modifier.size(size))
