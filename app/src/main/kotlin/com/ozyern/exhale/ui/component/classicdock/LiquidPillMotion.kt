/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 *
 * The capsule's physics are ported from liquid_glass_easy 4.3.4 (Flutter, MIT License),
 * Copyright (c) 2025 Ahmed Gamil: the travel spring, the finger follow, the held lift on two
 * per-axis springs plus a fast material spring, the acceleration squash
 * (LiquidGlassLensMotion) with its direction key, and the glass hand-off on landing
 * (LiquidGlassAnimatedNavBar._onTick). Constants are the package's defaults, and the springs
 * integrate on its fixed 1/240 s sub-step.
 *
 * Deliberate departures from the package, for Exhale's dock:
 *  - the lens sits under the finger 1:1 while dragged (the package chases it with a 50 ms lag);
 *    only the jump of a press away from the lens is eased, with the package's 50 ms constant;
 *  - release keeps the finger's velocity and a flick carries on to the tab it is heading for
 *    (the package lands on the nearest tab with the velocity zeroed).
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
    /** While dragged: the nearest tab changed (with a little hysteresis). The dock's TICK. */
    private val onTabCrossed: (Int) -> Unit = {},
    /** A user travel (release or tap) has arrived on its tab, once. The dock's SELECT. */
    private val onLanded: (Int) -> Unit = {},
    /** Nanosecond clock for the finger's velocity; tests drive it. */
    private val clock: () -> Long = System::nanoTime,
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
    /** What is left of a press-away jump, eased out; the finger's own motion is never lagged. */
    private var catchUp = 0f
    private var tickIndex = Math.round(initialValue)
    private val fingerHistory = ArrayDeque<Pair<Float, Long>>()
    private var userTravel = false
    private var landedFired = true
    /** The drag mapping: the lens is at dragStartIndex + totalDrag (in tabs), clamped to the tabs. */
    private var dragStartIndex = initialValue
    private var totalDrag = 0f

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
            catchUp = follow - followTarget
            tickIndex = Math.round(followTarget)
            dragStartIndex = followTarget
            totalDrag = 0f
            fingerHistory.clear()
            recordFinger()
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
        if (dragging) userTravel = true
        dragging = false
        fingerHistory.clear()
        start()
    }

    /** The finger's position, in tabs. */
    fun followTo(value: Float) {
        if (!dragging) aimed = true
        val next = value.coerceIn(valueRange)
        // A press away from the lens: keep it where it is drawn and ease over (50 ms);
        // from then on the lens moves exactly as the finger does.
        if (!dragging) catchUp = shown.floatValue - next
        followTarget = next
        if (dragging) {
            recordFinger()
            if (abs(next - tickIndex) > 0.5f + TickHysteresis) {
                tickIndex = Math.round(next)
                onTabCrossed(tickIndex)
            }
        }
        val sign = signOf(followTarget - shown.floatValue)
        if (sign != 0f) travelSign = sign
        start()
    }

    /**
     * The finger moved [deltaTabs] (its movement divided by the tab step, signed for the layout
     * direction). absoluteIndex = dragStartIndex + totalDrag / tabStep, clamped to the tabs, and
     * the lens is drawn exactly there.
     */
    fun dragBy(deltaTabs: Float) {
        totalDrag += deltaTabs
        followTo(dragStartIndex + totalDrag)
    }

    /** Travel to [value] from where the capsule is drawn now. */
    fun updateValue(value: Float) {
        val target = value.coerceIn(valueRange)
        val from = shown.floatValue
        if (travelActive && travelTarget == target && !dragging) return
        travelPos = from
        // From a drag, the travel starts with the finger's velocity: a flick carries on.
        travelVel = if (dragging) fingerVelocity() else if (travelActive) travelVel else 0f
        travelFrom = from
        travelTarget = target
        travelActive = true
        // A release lands even where it lets go, if the drag moved the lens; a press-and-release that
        // never moved it (a tap on the selected tab) and a travel to where it already is stay silent.
        val dragMoved = dragging && (abs(totalDrag) > 0.2f || tickIndex != Math.round(dragStartIndex))
        landedFired = !dragMoved && abs(target - from) < 0.01f
        followTarget = target
        val sign = signOf(target - from)
        if (sign != 0f) travelSign = sign
        start()
    }

    /**
     * A tab change from elsewhere: lift, travel, land, the same as a tap. [user] marks a travel the
     * user asked for (a tap), which reports [onLanded] when it arrives.
     */
    fun animateToValue(value: Float, user: Boolean = false) {
        lifted = true
        userTravel = user
        updateValue(value)
    }

    /**
     * Where a release now lands: the nearest tab, or for a flick the tab it is heading for (its
     * position carried [FlickCarry] seconds on at the finger's velocity), one tab at least in the
     * flick's direction.
     */
    fun landingIndex(): Int {
        val last = valueRange.endInclusive.toInt()
        val pos = if (dragging) followTarget else shown.floatValue
        val v = fingerVelocity()
        val landing = if (abs(v) >= FlickMinVelocity) {
            val projected = Math.round(pos + v * FlickCarry)
            val nearest = Math.round(pos)
            if (v > 0f) maxOf(projected, nearest) else minOf(projected, nearest)
        } else Math.round(pos)
        return landing.coerceIn(0, last)
    }

    /** The finger's velocity in tabs per second, over the last [VelocityWindowMs]. */
    fun fingerVelocity(): Float {
        if (fingerHistory.size < 2) return 0f
        val (x1, t1) = fingerHistory.last()
        val (x0, t0) = fingerHistory.first()
        val dt = (t1 - t0) / 1e9f
        return if (dt <= 0f) 0f else (x1 - x0) / dt
    }

    private fun recordFinger() {
        val now = clock()
        fingerHistory.addLast(followTarget to now)
        while (fingerHistory.size > 2 && now - fingerHistory.first().second > VelocityWindowMs * 1_000_000L) {
            fingerHistory.removeFirst()
        }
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

    /** One frame of everything. Returns whether anything is still moving. Internal for tests. */
    internal fun tick(now: Double, dt: Float): Boolean {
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

        // The lens has arrived on its tab: a user travel reports it once, here, not on finger-up.
        if (travelActive && !landedFired && !dragging && abs(travelPos - travelTarget) < LandedDistance) {
            landedFired = true
            if (userTravel) onLanded(Math.round(travelTarget))
            userTravel = false
        }

        // 2) The finger: 1:1, less what is left of a press-away jump.
        if (dragging) {
            catchUp *= exp(-dt / FollowTau)
            if (abs(catchUp) < 0.0005f) catchUp = 0f
            follow = followTarget + catchUp
        }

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

        // Exhale's additions (not in the package): see the file header.
        /** How far past a tab's midpoint the finger must go before the next TICK. */
        const val TickHysteresis = 0.06f
        /** Finger velocity (tabs/s) above which a release is a flick. */
        const val FlickMinVelocity = 2.5f
        /** How far ahead (s) a flick's landing is projected. */
        const val FlickCarry = 0.12f
        const val VelocityWindowMs = 80L
        /** The lens has "landed" within this many tabs of its tab. */
        const val LandedDistance = 0.02f
    }
}

/**
 * A unit-mass spring on liquid_glass_easy's integrator (liquidGlassSpringStep): semi-implicit
 * Euler on fixed 1/240 s sub-steps, so the motion is the same at 60, 90 or 120 Hz.
 */
internal fun springStep(x: Float, v: Float, target: Float, dt: Float, stiffness: Float, damping: Float): Pair<Float, Float> {
    var px = x
    var pv = v
    var t = dt
    while (t > 0f) {
        val h = if (t > SpringSubStep) SpringSubStep else t
        val a = stiffness * (target - px) - damping * pv
        pv += a * h
        px += pv * h
        t -= h
    }
    return px to pv
}

private const val SpringSubStep = 1f / 240f
