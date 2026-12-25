/** GPL-3.0. Third-party portions: see NOTICE. */
package com.ozyern.exhale.ui.player.controls

import androidx.compose.ui.graphics.Path
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.atan

/**
 * Play and pause as one shape. Each half of the triangle owns one bar: five corners a side, listed
 * clockwise from the top left as x, y and corner radius, so every corner has a partner to travel to.
 * Halfway down the triangle the two halves share an edge, which is why its corners there are sharp.
 */
internal object PlayPauseMorph {
    const val VIEWPORT = 960f
    private const val CORNERS = 5
    private const val STRIDE = 3

    private val playLeft = floatArrayOf(
        280.59f, 227.76f, 37.03f,
        480f, 343.21f, 0f,
        480f, 480f, 0f,
        480f, 616.79f, 0f,
        280.59f, 732.24f, 37.03f,
    )
    private val playRight = floatArrayOf(
        480f, 343.21f, 0f,
        598.15f, 411.61f, 0f,
        716.29f, 480f, 37.03f,
        598.15f, 548.39f, 0f,
        480f, 616.79f, 0f,
    )
    private val pauseLeft = bar(316.20f, 448.66f)
    private val pauseRight = bar(511.34f, 643.80f)

    private fun bar(left: Float, right: Float) = floatArrayOf(
        left, 260.65f, 28.49f,
        right, 260.65f, 28.49f,
        right, 480f, 0f,
        right, 699.35f, 28.49f,
        left, 699.35f, 28.49f,
    )

    /** Corner [index] of a half at [phase], 0 play and 1 pause: x, y, radius into [out]. */
    fun corner(right: Boolean, index: Int, phase: Float, out: FloatArray) {
        val from = if (right) playRight else playLeft
        val to = if (right) pauseRight else pauseLeft
        for (i in 0 until STRIDE) {
            val a = from[index * STRIDE + i]
            out[i] = a + (to[index * STRIDE + i] - a) * phase
        }
        if (out[2] < 0f) out[2] = 0f
    }

    /** How much of the glyph is the play triangle at [phase]: 1 at rest, 0 on the pause bars. */
    fun playness(phase: Float): Float = (1f - phase).coerceIn(0f, 1f)

    /** Rebuilds [path] in place. [scratch] holds one half's corners. */
    fun build(path: Path, phase: Float, scratch: Scratch) {
        path.rewind()
        half(path, false, phase, scratch)
        half(path, true, phase, scratch)
    }

    class Scratch {
        internal val corners = FloatArray(CORNERS * STRIDE)
        internal val one = FloatArray(STRIDE)
    }

    private fun half(path: Path, right: Boolean, phase: Float, scratch: Scratch) {
        val c = scratch.corners
        for (i in 0 until CORNERS) {
            corner(right, i, phase, scratch.one)
            scratch.one.copyInto(c, i * STRIDE)
        }
        for (i in 0 until CORNERS) {
            val at = i * STRIDE
            val before = ((i + CORNERS - 1) % CORNERS) * STRIDE
            val after = ((i + 1) % CORNERS) * STRIDE
            val x = c[at]
            val y = c[at + 1]
            var ax = c[before] - x
            var ay = c[before + 1] - y
            var bx = c[after] - x
            var by = c[after + 1] - y
            val aLength = hypot(ax, ay)
            val bLength = hypot(bx, by)
            ax /= aLength; ay /= aLength
            bx /= bLength; by /= bLength
            val cos = (ax * bx + ay * by).coerceIn(-1f, 0.999f)
            // Half the corner's angle, as a tangent; a straight corner needs no rounding.
            val inset = minOf(c[at + 2] * sqrt((1f + cos) / (1f - cos)), aLength / 2f, bLength / 2f)
            if (inset < 0.01f) {
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                continue
            }
            val halfAngle = atan(sqrt((1f - cos) / (1f + cos)))
            val radius = inset * tan(halfAngle)
            val turn = Math.PI.toFloat() - 2f * halfAngle
            val handle = 4f / 3f * tan(turn / 4f) * radius
            val startX = x + ax * inset
            val startY = y + ay * inset
            val endX = x + bx * inset
            val endY = y + by * inset
            if (i == 0) path.moveTo(startX, startY) else path.lineTo(startX, startY)
            path.cubicTo(
                startX - ax * handle, startY - ay * handle,
                endX - bx * handle, endY - by * handle,
                endX, endY,
            )
        }
        path.close()
    }
}
