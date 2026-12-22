/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import com.ozyern.exhale.desktop.ui.Fruitcake
import com.ozyern.exhale.desktop.ui.FruitcakeBackdrop

/** The Fruitcake card's picture: the room in miniature, with a knit catching the flash at its head. */
@Composable
internal fun FruitcakeCardGround() {
    Box(Modifier.fillMaxSize()) {
        FruitcakeBackdrop(pureBlack = false, modifier = Modifier.fillMaxSize(), dim = 0f, lift = 2.6f)
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val knit = ShaderBrush(ImageShader(KnitTile, TileMode.Repeated, TileMode.Repeated))
                    // Lit where the flash falls, gone into the shadows everywhere else.
                    val falloff = Brush.radialGradient(
                        listOf(Color.White, Color.White.copy(alpha = 0.35f), Color.Transparent),
                        center = Offset(size.width * 0.62f, size.height * 0.12f),
                        radius = size.maxDimension * 0.85f,
                    )
                    onDrawBehind {
                        drawRect(knit, alpha = 0.16f)
                        drawRect(falloff, blendMode = BlendMode.DstIn)
                    }
                },
        )
    }
}

/** One stitch of a knit, a small V, repeated: drawn once and shared. */
private val KnitTile: ImageBitmap by lazy {
    val side = 10
    val bitmap = ImageBitmap(side, side)
    val canvas = androidx.compose.ui.graphics.Canvas(bitmap)
    val paint = Paint().apply {
        color = Fruitcake.Flash
        strokeWidth = 1.2f
        isAntiAlias = true
        strokeCap = StrokeCap.Round
    }
    canvas.drawLine(Offset(1.2f, 1.2f), Offset(5f, 8f), paint)
    canvas.drawLine(Offset(8.8f, 1.2f), Offset(5f, 8f), paint)
    bitmap
}
