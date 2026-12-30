/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.ui.component.backdrop.internal.ShapeProvider
import com.ozyern.exhale.ui.component.backdrop.shadow.Shadow
import com.ozyern.exhale.ui.component.backdrop.shadow.ShadowNode
import com.ozyern.exhale.ui.component.shapes.circularEnds

/**
 * Compose's `Modifier.shadow`, drawn as a blur instead of a platform elevation. Use this one
 * everywhere in the app.
 *
 * HWUI only draws an elevation analytically for a circular rounded rect at a uniform scale. A
 * glass pill stretching under the finger, a rotated sticker or uneven corners all send it to
 * Skia's shadow tessellator, whose concave case (`stitchConcaveRings`) can fail to line up its
 * two rings and then spins until an int overflows: the render thread hangs for some 25 seconds
 * and the app stops responding. A blur has no such path, whatever the shape or transform.
 *
 * [fraction] fades the shadow and is read while drawing.
 */
internal fun Modifier.shadow(
    elevation: Dp,
    shape: Shape,
    clip: Boolean = elevation > 0.dp,
    ambientColor: Color = Color.Black,
    spotColor: Color = Color.Black,
    fraction: (() -> Float)? = null,
): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        // Mask blurs are not hardware accelerated here; the elevation is all there is.
        return graphicsLayer {
            shadowElevation = elevation.toPx() * (fraction?.invoke() ?: 1f)
            this.shape = shape.circularEnds
            this.clip = clip
            ambientShadowColor = ambientColor
            spotShadowColor = spotColor
        }
    }
    val cast = if (elevation > 0.dp) then(SoftShadowElement(elevation, shape.circularEnds, spotColor, fraction)) else this
    return if (clip) {
        cast.graphicsLayer {
            this.shape = shape
            this.clip = true
        }
    } else {
        cast
    }
}

/** Blur, drop and strength that land where the platform's light puts an elevation of this height. */
internal fun elevationShadow(elevation: Dp, color: Color, fraction: Float): Shadow = Shadow(
    radius = elevation * 1.4f,
    offset = DpOffset(0.dp, elevation),
    color = color,
    alpha = ShadowStrength * fraction.coerceIn(0f, 1f),
)

private const val ShadowStrength = 0.2f

private data class SoftShadowElement(
    val elevation: Dp,
    val shape: Shape,
    val color: Color,
    val fraction: (() -> Float)?,
) : ModifierNodeElement<ShadowNode>() {

    override fun create() = ShadowNode(ShapeProvider { shape }, ::current)

    override fun update(node: ShadowNode) {
        node.shapeProvider = ShapeProvider { shape }
        node.shadow = ::current
        node.invalidateDraw()
    }

    private fun current(): Shadow? {
        val shown = fraction?.invoke() ?: 1f
        return if (shown > 0f) elevationShadow(elevation, color, shown) else null
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "shadow"
        properties["elevation"] = elevation
        properties["shape"] = shape
    }
}
