/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 *
 * The capsule's physics are ported from liquid_glass_easy 4.3.4 (Flutter, MIT License),
 * Copyright (c) 2025 Ahmed Gamil: the travel spring, the finger follow, the held lift on two
 * per-axis springs plus a fast material spring, the acceleration squash
 * (LiquidGlassLensMotion) with its direction key, and the glass hand-off on landing
 * (LiquidGlassAnimatedNavBar._onTick). Constants are the package's defaults.
 */

package com.ozyern.exhale.ui.component.classicdock

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/**
 * The tab bar capsule's motion, as liquid_glass_easy runs its nav-bar pill.
 *
 * - **Travel**: a spring (stiffness 280, damping 31.4) carries the capsule to a tab.
 * - **Follow**: while a finger is down the capsule chases it with a 50 ms time constant.
 * - **Lift**: a *held* state. Pressed, or travelling, the capsule inflates on two under-damped
 *   springs (one per axis, so the width overshoots a shade further than the height) to
 *   [liftedScale]; it comes down only once it has landed ([HandoverStart] of the journey), dipping
 *   under its rest size and back.
 * - **Squash**: the capsule's acceleration over the last 0.3 s, eased over 0.18 s, scales it
 *   oppositely on the two axes (at most [MaxDeformation]). Its sign follows the direction of
 *   travel, so it deforms one way for the whole journey and a reversal crosses over in 0.25 s.
 * - **Hand-off**: [pressProgress] is how much of the capsule is glass. It leaves on landing
 *   (90 ms) and returns faster (50 ms), so a tap mid-hand-off turns it straight back.
 *
 * Exposes the members the bar used on the old damped drag animation, so the bar's gestures,
 * haptics and the icon pop ride it unchanged.
 */
internal class LiquidPillMotion(
    private val animationScope: CoroutineScope,
    initialValue: Float,
    val valueRange: ClosedRange<Float>,
    /** One tab's width in dp: the squash model works in the package's logical pixels. */
    private val cellWidthDp: () -> Float,
    /** Scale of the lifted capsule: (rest height + 12dp) / rest height. */
    private val liftedScale: Float,
    val onDragStarted: LiquidPillMotion.(position: Offset) -> Unit,
    val onDragStopped: LiquidPillMotion.() -> Unit,
    val onDrag: LiquidPillMotion.(size: IntSize, dragAmount: Offset) -> Unit,
) {
    private val shown = mutableFloatStateOf(initialValue)
    private val glass = mutableFloatStateOf(0f)
    private val sx = mutableFloatStateOf(1f)
    private val sy = mutableFloatStateOf(1f)

    private var travelPos = initialValue
    private var travelVel = 0f
    private var travelFrom = initialValue
    private var travelTarget = initialValue
    private var travelActive = false

    private var dragging = false
    private var follow = initialValue
    private var followTarget = initialValue
    private var aimed = false

    private var lifted = false
    private var liftX = 0f
    private var liftXVel = 0f
    private var liftY = 0f
    private var liftYVel = 0f
    private var material = 0f
    private var materialVel = 0f
    private var handover = 1f

    private val history = ArrayDeque<Pair<Float, Double>>()
    private var deviation = 0f
    private var travelSign = 0f
    private var travelSignEased = 0f

    private var ticker: Job? = null

    /** Where the capsule is drawn, in tabs. */
    val value: Float get() = shown.floatValue
    /** Where it is heading: the finger while held, else the tab it travels to. */
    val targetValue: Float get() = if (dragging) followTarget else travelTarget
    /** How much of the capsule is glass, 0 at rest, 1 while held or travelling. */
    val pressProgress: Float get() = glass.floatValue
    val scaleX: Float get() = sx.floatValue
    val scaleY: Float get() = sy.floatValue

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        inspectDragGestures(
            onDragStart = { down ->
                onDragStarted(down.position)
                press()
            },
            onDragEnd = {
                onDragStopped()
                release()
            },
            onDragCancel = {
                onDragStopped()
                release()
            },
        ) { _, dragAmount ->
            onDrag(size, dragAmount)
        }
    }

    /** A finger is down: lift, and start chasing it from wherever the capsule is. */
    fun press() {
        if (!dragging) {
            follow = shown.floatValue
            // A grab on the capsule itself has no finger target yet: hold it where it is.
            if (!aimed) followTarget = follow
        }
        aimed = false
        dragging = true
        lifted = true
        val sign = signOf(followTarget - follow)
        if (sign != 0f) travelSign = sign
        start()
    }

    /** The finger is up; the capsule travels from where it is to the last [updateValue]. */
    fun release() {
        dragging = false
        start()
    }

    /** The finger's position, in tabs. */
    fun followTo(value: Float) {
        if (!dragging) aimed = true
        followTarget = value.coerceIn(valueRange)
        val sign = signOf(followTarget - shown.floatValue)
        if (sign != 0f) travelSign = sign
        start()
    }

    /** Travel to [value] from where the capsule is drawn now. */
    fun updateValue(value: Float) {
        val target = value.coerceIn(valueRange)
        val from = shown.floatValue
        if (travelActive && travelTarget == target && !dragging) return
        travelPos = from
        if (!travelActive) travelVel = 0f
        travelFrom = from
        travelTarget = target
        travelActive = true
        followTarget = target
        val sign = signOf(target - from)
        if (sign != 0f) travelSign = sign
        start()
    }

    /** A tab change from elsewhere: lift, travel, land, the same as a tap. */
    fun animateToValue(value: Float) {
        lifted = true
        updateValue(value)
    }

    private fun start() {
        if (ticker?.isActive == true) return
        ticker = animationScope.launch {
            var last = 0L
            while (isActive) {
                val keepGoing = withFrameNanos { now ->
                    val dt = if (last == 0L) 1f / 120f else ((now - last) / 1e9f).coerceIn(0f, 1f / 30f)
                    last = now
                    tick(now / 1e9, dt)
                }
                if (!keepGoing) break
            }
        }
    }

    /** One frame of everything. Returns whether anything is still moving. */
    private fun tick(now: Double, dt: Float): Boolean {
        // 1) Travel.
        var travelSettled = true
        if (travelActive) {
            val (x, v) = springStep(travelPos, travelVel, travelTarget, dt, TravelStiffness, TravelDamping)
            travelPos = x
            travelVel = v
            travelSettled = abs(travelPos - travelTarget) < 0.003f && abs(travelVel) < 0.05f
            if (travelSettled) {
                travelPos = travelTarget
                travelVel = 0f
            }
        }

        // 2) Follow the finger.
        if (dragging) follow += (followTarget - follow) * (1f - exp(-dt / FollowTau))

        // 3) The lift is held for the journey and released on landing.
        if (!dragging && (travelSettled || travelProgress() >= HandoverStart)) lifted = false
        val liftTarget = if (lifted) 1f else 0f
        stepLift(liftX, liftXVel, liftTarget, dt, LiftStiffness, LiftDampingX).let { liftX = it.first; liftXVel = it.second }
        stepLift(liftY, liftYVel, liftTarget, dt, LiftStiffness, LiftDampingY).let { liftY = it.first; liftYVel = it.second }
        stepLift(material, materialVel, liftTarget, dt, MaterialStiffness, MaterialDamping)
            .let { material = it.first; materialVel = it.second }
        val liftSettled = !lifted && liftX == 0f && liftY == 0f && material == 0f

        if (travelActive && travelSettled && liftSettled && !dragging) travelActive = false

        // 4) The squash, sampled where the capsule is drawn this frame, keyed to the direction.
        val pos = if (dragging) follow else travelPos
        history.addLast((pos * cellWidthDp()) to now)
        while (history.isNotEmpty() && history.first().second < now - SampleWindow) history.removeFirst()
        val raw = (averageAcceleration() * Sensitivity).coerceIn(-MaxDeformation, MaxDeformation)
        deviation += (raw - deviation) * (dt / ResponseTime).coerceIn(0f, 1f)
        if (travelSignEased == 0f) {
            travelSignEased = travelSign
        } else if (travelSignEased != travelSign) {
            travelSignEased += (travelSign - travelSignEased) * (1f - exp(-dt / SignTau))
            if (abs(travelSign - travelSignEased) < 0.01f) travelSignEased = travelSign
        }
        var drawnDeviation = deviation
        val key = travelSignEased
        if (key != 0f) drawnDeviation = deviation * (1f - abs(key)) - key * abs(deviation)

        // 5) The hand-off.
        val handoverTarget = if (lifted) 0f else 1f
        val tau = if (handoverTarget > handover) HandoverTau else GlassReturnTau
        handover += (handoverTarget - handover) * (1f - exp(-dt / tau))
        if (abs(handoverTarget - handover) < 0.002f) handover = handoverTarget

        shown.floatValue = pos
        // The material's own fast spring brings the glass in; the hand-off takes it out.
        glass.floatValue = minOf(material.coerceIn(0f, 1f), 1f - handover)
        val envelopeX = 1f + (liftedScale - 1f) * liftX
        val envelopeY = 1f + (liftedScale - 1f) * liftY
        sx.floatValue = envelopeX * (1f + drawnDeviation)
        sy.floatValue = envelopeY * (1f - drawnDeviation)

        val settled = !travelActive && !dragging && liftSettled && abs(drawnDeviation) < 0.0005f && handover >= 1f
        if (settled) {
            history.clear()
            deviation = 0f
            travelSign = 0f
            travelSignEased = 0f
            sx.floatValue = 1f
            sy.floatValue = 1f
            glass.floatValue = 0f
        }
        return !settled
    }

    private fun travelProgress(): Float {
        val span = abs(travelTarget - travelFrom)
        if (span < 1e-6f) return 1f
        return (1f - abs(travelTarget - travelPos) / span).coerceIn(0f, 1f)
    }

    /** Velocities between samples, accelerations between velocities, averaged (x only here). */
    private fun averageAcceleration(): Float {
        if (history.size < 3) return 0f
        val velocities = ArrayList<Pair<Double, Double>>(history.size)
        for (i in 1 until history.size) {
            val dt = history[i].second - history[i - 1].second
            if (dt <= 0) continue
            velocities += ((history[i].first - history[i - 1].first) / dt) to (history[i].second + history[i - 1].second) / 2
        }
        if (velocities.size < 2) return 0f
        var total = 0.0
        var count = 0
        for (i in 1 until velocities.size) {
            val dt = velocities[i].second - velocities[i - 1].second
            if (dt <= 0) continue
            total += (velocities[i].first - velocities[i - 1].first) / dt
            count++
        }
        return if (count == 0) 0f else (total / count).toFloat()
    }

    private fun signOf(span: Float) = if (abs(span) < 1e-6f) 0f else span.sign

    private fun stepLift(x: Float, v: Float, target: Float, dt: Float, k: Float, c: Float): Pair<Float, Float> {
        val r = springStep(x, v, target, dt, k, c)
        return if (abs(r.first - target) < 0.0008f && abs(r.second) < 0.01f) target to 0f else r
    }

    private companion object {
        const val TravelStiffness = 280f
        const val TravelDamping = 31.4f
        const val LiftStiffness = 250f
        const val LiftDampingX = 19.0f
        const val LiftDampingY = 22.1f
        const val MaterialStiffness = 1000f
        const val MaterialDamping = 63.3f
        const val FollowTau = 0.05f
        const val SignTau = 0.25f
        const val HandoverStart = 0.92f
        const val HandoverTau = 0.09f
        const val GlassReturnTau = 0.05f
        const val SampleWindow = 0.3
        const val Sensitivity = 0.00007f
        const val MaxDeformation = 0.12f
        const val ResponseTime = 0.18f
    }
}

/** A unit-mass spring, in four semi-implicit Euler sub-steps: stable at these stiffnesses on a 30 Hz frame. */
internal fun springStep(x: Float, v: Float, target: Float, dt: Float, stiffness: Float, damping: Float): Pair<Float, Float> {
    var px = x
    var pv = v
    val h = dt / 4f
    repeat(4) {
        val a = stiffness * (target - px) - damping * pv
        pv += a * h
        px += pv * h
    }
    return px to pv
}
