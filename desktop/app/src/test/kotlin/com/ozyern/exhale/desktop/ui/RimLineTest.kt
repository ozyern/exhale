/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.desktop.ui.glass.specularRim
import org.jetbrains.skia.Bitmap
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The quick way of drawing a rim leaves the same line as the one that cuts a stroke to shape. */
class RimLineTest {
    /** The same outline as a bare path, which only the cut stroke can draw. */
    private fun asPath(shape: Shape): Shape = GenericShape { size, way -> addOutline(shape.createOutline(size, way, Density(1.5f))) }

    private fun draw(shape: Shape): Bitmap {
        val scene = ImageComposeScene(300, 300, Density(1.5f)) {
            Box(Modifier.padding(10.dp).size(180.dp).specularRim(shape, strength = 1f))
        }
        return Bitmap.makeFromImage(scene.render()).also { scene.close() }
    }

    @Test
    fun sameLineEitherWay() {
        for (shape in listOf(RoundedCornerShape(14.dp), RoundedCornerShape(20.dp), CircleShape)) {
            val quick = draw(shape)
            val cut = draw(asPath(shape))
            var worst = 0
            var lit = 0
            for (y in 0 until 300) for (x in 0 until 300) {
                val a = quick.getColor(x, y) ushr 24
                val b = cut.getColor(x, y) ushr 24
                if (b > 0) lit++
                worst = maxOf(worst, abs(a - b))
            }
            println("rim $shape lit=$lit worst=$worst of 255")
            assertTrue("the rim was not drawn", lit > 500)
            // The two smooth the corners a little differently: an eighth of full light is past seeing in a line this faint.
            assertTrue("a pixel is off by $worst", worst <= 32)
        }
    }
}
