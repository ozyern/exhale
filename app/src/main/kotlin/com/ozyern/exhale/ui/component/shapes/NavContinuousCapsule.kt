/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.ozyern.exhale.ui.component.shapes

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs

/**
 * The design system's continuous (G2) capsule, for the nav bar only (user ask).
 *
 * App-wide shapes emit a plain rrect because a path outline costs a CPU mask + upload
 * whenever a clipped surface moves (see [ContinuousRoundedRectangle]). The bar's pills are
 * the exception the user asked for; they are few, and static except during their own
 * transitions. A square (the search / inline tab circle) stays a TRUE circle, as on the design system --
 * a G2 capsule of a square would read as a squircle -- and stays on the cheap rrect path.
 *
 * Clip and cast shadows with [circularEnds], never with this.
 */
@Immutable
object NavContinuousCapsule : CornerBasedShape(
    topStart = CornerSize(50),
    topEnd = CornerSize(50),
    bottomEnd = CornerSize(50),
    bottomStart = CornerSize(50),
) {
    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection,
    ): Outline {
        val radius = size.minDimension / 2f
        if (abs(size.width - size.height) < 1f || radius <= 0f) {
            return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius, radius)))
        }
        return Continuity.Default.createCapsuleOutline(size)
    }

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize,
    ): CornerBasedShape = this
}

private val CircularCapsule = RoundedCornerShape(50)

/**
 * The capsule to clip or cast a shadow with. HWUI handles an rrect analytically, but a path goes
 * through a mask rasterized on the CPU and uploaded again whenever anything inside it moves
 * (1282x273 for the bar, every frame of a scroll). The glass itself draws the G2 edge; as a clip
 * or under a blurred shadow the two ends are indistinguishable.
 */
val Shape.circularEnds: Shape get() = if (this === NavContinuousCapsule) CircularCapsule else this
