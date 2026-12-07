package com.ozyern.exhale.ui.component.classicdock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The dock lens's motion and its haptics, frame by frame at 120 Hz (simulated time), for the three
 * cases the dock must get right: a slow drag Home -> Search, a fast flick, and taps. Prints the
 * haptic timeline it checks.
 */
class LiquidPillMotionTest {
    private class Rig(tabs: Int, start: Int) {
        var nowNs = 0L
        val events = mutableListOf<String>()
        val motion = LiquidPillMotion(
            // A cancelled scope: nothing runs on its own, the test steps every frame.
            animationScope = CoroutineScope(Job().apply { cancel() }),
            initialValue = start.toFloat(),
            valueRange = 0f..(tabs - 1).toFloat(),
            cellWidthDp = { 80f },
            liftedScale = 60f / 48f,
            onDragStarted = {},
            onDragStopped = { updateValue(landingIndex().toFloat()) },
            onDrag = { _, _ -> },
            onTabCrossed = { events += "TICK($it) @${nowNs / 1_000_000}ms" },
            onLanded = { events += "SELECT($it) @${nowNs / 1_000_000}ms" },
            clock = { nowNs },
        )

        fun frame() {
            nowNs += FrameNs
            motion.tick(nowNs / 1e9, FrameNs / 1e9f)
        }

        fun press() = motion.press().also { frame() }

        /** Drag [tabs] over [ms] at a constant speed, one step per frame. */
        fun drag(tabs: Float, ms: Int) {
            val frames = (ms * 1_000_000L / FrameNs).toInt().coerceAtLeast(1)
            repeat(frames) {
                motion.dragBy(tabs / frames)
                frame()
                // 1:1: the lens is exactly where the finger is, every frame.
                assertEquals(motion.targetValue, motion.value, 1e-3f)
            }
        }

        fun release() {
            motion.onDragStopped(motion)
            motion.release()
        }

        fun settle(maxMs: Int = 2000) = repeat((maxMs * 1_000_000L / FrameNs).toInt()) { frame() }
    }

    @Test
    fun slowDragTicksOncePerTabAndSelectsOnceOnLanding() {
        val rig = Rig(tabs = 4, start = 0)
        rig.press()
        rig.drag(3f, ms = 1500) // 2 tabs/s: Home -> Search
        val ticks = rig.events.toList()
        rig.release()
        rig.settle()
        println("slow drag: ${rig.events}")
        assertEquals(listOf("TICK(1)", "TICK(2)", "TICK(3)"), ticks.map { it.substringBefore(" @") })
        assertEquals(1, rig.events.count { it.startsWith("SELECT") })
        assertEquals(3f, rig.motion.value, 1e-3f)
    }

    @Test
    fun aFlickCarriesOnAndSelectsWhereItLandsNotOnFingerUp() {
        val rig = Rig(tabs = 5, start = 0)
        rig.press()
        rig.drag(0.7f, ms = 70) // 10 tabs/s
        val upAt = rig.nowNs
        rig.release()
        assertTrue("flick should carry past the nearest tab", rig.motion.targetValue >= 2f)
        rig.settle()
        println("flick: ${rig.events}")
        val select = rig.events.single { it.startsWith("SELECT") }
        val selectMs = select.substringAfter("@").removeSuffix("ms").toLong()
        assertTrue("SELECT fires on landing, after finger-up", selectMs > upAt / 1_000_000 + 50)
        assertEquals(1, rig.events.count { it.startsWith("TICK") })
        assertEquals(rig.motion.targetValue, rig.motion.value, 1e-3f)
    }

    @Test
    fun aTapSelectsOnceOnArrivalAndTheSelectedTabIsSilent() {
        val rig = Rig(tabs = 4, start = 1)
        rig.motion.animateToValue(3f, user = true)
        rig.settle()
        rig.motion.animateToValue(3f, user = true) // the tab already selected
        rig.settle()
        println("tap: ${rig.events}")
        assertEquals(listOf("SELECT(3)"), rig.events.map { it.substringBefore(" @") })
    }

    @Test
    fun aChangeFromElsewhereTravelsSilently() {
        val rig = Rig(tabs = 4, start = 0)
        rig.motion.animateToValue(2f)
        rig.settle()
        assertTrue(rig.events.isEmpty())
        assertEquals(2f, rig.motion.value, 1e-3f)
    }

    @Test
    fun wobbleOnATabBoundaryDoesNotChatter() {
        val rig = Rig(tabs = 4, start = 0)
        rig.press()
        rig.drag(0.48f, ms = 200)
        repeat(6) { i -> rig.drag(if (i % 2 == 0) 0.05f else -0.05f, ms = 30) }
        assertTrue(rig.events.isEmpty())
    }

    @Test
    fun theLiftMatchesThePackage() {
        val rig = Rig(tabs = 4, start = 0)
        rig.press()
        repeat(60) { rig.frame() }
        // Held: the lens stands at the lifted size (12 of 48), the glass fully on.
        assertEquals(60f / 48f, rig.motion.scaleY, 0.01f)
        assertTrue(abs(rig.motion.pressProgress - 1f) < 0.01f)
    }

    private companion object {
        const val FrameNs = 1_000_000_000L / 120
    }
}
