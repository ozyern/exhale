/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A round liquid-glass button: a clear, slightly lit body over whatever is behind it, a bright rim
 * that catches the light along its top, and a soft press that sinks it a little.
 *
 * The watch draws its glass by hand rather than sampling a backdrop: the background behind every
 * control is the blurred artwork, which the clear body lets through.
 */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "glassPress",
    )
    Box(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = press
                scaleY = press
                alpha = if (enabled) 1f else 0.4f
            }
            .clip(CircleShape)
            .glassBody(lit = pressed)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The glass fill and rim for a circle the size of the element. */
fun Modifier.glassBody(lit: Boolean = false): Modifier = drawBehind {
    val radius = size.minDimension / 2f
    val centre = Offset(size.width / 2f, size.height / 2f)
    // Body: clear at the bottom, brighter where light comes in at the top.
    drawCircle(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (lit) 0.34f else 0.24f),
            1f to Color.White.copy(alpha = if (lit) 0.18f else 0.08f),
        ),
        radius = radius,
        center = centre,
    )
    // Rim: a bright arc along the top fading round to a faint one at the foot.
    val rim = 1.2.dp.toPx()
    drawCircle(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.65f),
            0.5f to Color.White.copy(alpha = 0.12f),
            1f to Color.White.copy(alpha = 0.28f),
        ),
        radius = radius - rim / 2f,
        center = centre,
        style = Stroke(width = rim),
    )
}
