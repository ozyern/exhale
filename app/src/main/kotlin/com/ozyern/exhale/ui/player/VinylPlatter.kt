/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import com.ozyern.exhale.ui.player.controls.rememberIsForeground
import kotlin.math.acos
import kotlin.math.exp

/**
 * The motor under every record: up to speed when the song plays, running down when it stops, and
 * keeping its angle in between. One platter for the whole player, so a record that shrinks into the
 * page header is still at the angle it left the stage with.
 */
internal class Platter {
    val angle = mutableFloatStateOf(0f)
    var speed = 0f
        private set
    private var last = 0L

    val moving: Boolean get() = speed > AT_REST

    /** Moves on to [now]. A second caller in the same frame changes nothing. */
    fun step(now: Long, spinning: Boolean) {
        if (now <= last) return
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(LONGEST_FRAME_S)
        last = now
        speed = speedAfter(speed, spinning, dt)
        angle.floatValue = (angle.floatValue + DEGREES_PER_SECOND * speed * dt) % 360f
    }

    /** No frames for a while: the next one starts from where the record stands. */
    fun rest() {
        speed = 0f
        last = 0L
    }

    /** The clock stopped but the motor did not. */
    fun hold() {
        last = 0L
    }

    companion object {
        /** Twenty turns a minute: slower than a real record, and calmer to look at. */
        const val DEGREES_PER_SECOND = 120f
        private const val AT_REST = 0.004f
        private const val LONGEST_FRAME_S = 0.05f
        private const val SPIN_UP_S = 0.42f
        private const val COAST_S = 0.85f

        fun speedAfter(speed: Float, spinning: Boolean, seconds: Float): Float {
            val target = if (spinning) 1f else 0f
            return target + (speed - target) * exp(-seconds / if (spinning) SPIN_UP_S else COAST_S)
        }
    }
}

private val playerPlatter = Platter()

/** The platter's angle. Asks for frames only while [visible] and turning. */
@Composable
internal fun rememberPlatterAngle(spinning: Boolean, visible: Boolean = true, own: Boolean = false): State<Float> {
    val platter = if (own) remember { Platter() } else playerPlatter
    val foreground = rememberIsForeground()
    LaunchedEffect(platter, spinning, visible, foreground) {
        platter.hold()
        if (!visible || !foreground) {
            if (!spinning) platter.rest()
            return@LaunchedEffect
        }
        while (spinning || platter.moving) withFrameNanos { platter.step(it, spinning) }
        platter.rest()
    }
    return platter.angle
}

/** Where the arm stands and how it swings, in record radii from the record's centre. */
internal object ArmGeometry {
    const val PIVOT_X = 0.98f
    const val PIVOT_Y = -0.98f
    const val LENGTH = 1.20f

    /** Clear of the record's edge, in degrees clockwise from pointing right. */
    const val REST_DEGREES = 76.5f
    private const val LEAD_IN = 0.84f
    private const val RUN_OUT = 0.78f
    private const val PIVOT_DISTANCE = 1.38593f

    /** The arm's angle with the stylus in the groove at [progress] through the song. */
    fun playing(progress: Float): Float {
        val groove = LEAD_IN + (RUN_OUT - LEAD_IN) * progress.coerceIn(0f, 1f)
        val cos = (PIVOT_DISTANCE * PIVOT_DISTANCE + LENGTH * LENGTH - groove * groove) /
            (2f * PIVOT_DISTANCE * LENGTH)
        return 135f - Math.toDegrees(acos(cos.coerceIn(-1f, 1f)).toDouble()).toFloat()
    }
}
