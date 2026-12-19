package com.ozyern.exhale.ui.component.glass

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * White light caught in the bevel of a small pane that has no lens of its own: it pools in the top-left
 * corner, is answered at the bottom right, and is all but gone along the sides between them. Built up
 * from the edge inwards so it fades out instead of ending in a line.
 */
fun Modifier.specularRim(shape: Shape, strength: Float = 0.55f, width: Dp = 0.8.dp): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val edge = Path().apply { addOutline(outline) }
    val light = Brush.linearGradient(
        0f to Color.White,
        0.3f to Color.White.copy(alpha = 0.16f),
        0.7f to Color.White.copy(alpha = 0.10f),
        1f to Color.White.copy(alpha = 0.7f),
        start = Offset.Zero,
        end = Offset(size.width, size.height),
    )
    onDrawWithContent {
        drawContent()
        clipPath(edge) {
            BevelSteps.forEach { (reach, share) ->
                drawPath(edge, light, alpha = strength * share, style = Stroke(width.toPx() * reach * 2f))
            }
        }
    }
}

/** How far in each layer of the bevel reaches, in widths, and its share of the light. */
private val BevelSteps = listOf(1f to 0.55f, 1.8f to 0.18f)
