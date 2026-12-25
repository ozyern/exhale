package com.ozyern.exhale.playback.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MixLanesTest {
    private fun song(bpm: Double, first: Double = 0.0, bars: Int = 60) = TrackAnalysis(
        status = TrackAnalysis.STATUS_READY,
        duration = 240.0,
        bpm = bpm,
        beatInterval = 60 / bpm,
        beatConfidence = 0.9,
        firstBeat = first,
        downbeats = List(bars) { first + it * 240 / bpm },
    )

    private fun lanes(id: MixStyleId, beat: Double? = 0.5): MixLanes {
        val plan = MixPlanner.plan(MixPlanInput(song(120.0), song(120.0), "a", "b", 240.0, 240.0, 0.0))
        return MixLanes(plan.copy(style = MixStyles[id], beatSec = beat))
    }

    @Test
    fun everyStyleOpensOnTheOldSongAndEndsOnTheNewOneUntouched() {
        for (id in MixStyleId.entries) {
            val lanes = lanes(id)
            assertEquals("$id", 1f, lanes.gain(true, 0f), 1e-4f)
            assertEquals("$id", 0f, lanes.gain(false, 0f), 1e-4f)
            assertEquals("$id", 0f, lanes.gain(true, 1f), 1e-4f)
            assertEquals("$id", 1f, lanes.gain(false, 1f), 1e-4f)
            for (lane in listOf(MixLane.LOW, MixLane.MID, MixLane.HIGH, MixLane.HP, MixLane.LP)) {
                val rest = MixStyles.rest(lane).toFloat()
                assertEquals("$id $lane out", rest, lanes.value(true, lane, 0f), 0.1f)
                assertEquals("$id $lane in", rest, lanes.value(false, lane, 1f), 0.1f)
            }
        }
    }

    @Test
    fun noStyleLeavesAHoleBetweenTheSongs() {
        for (id in MixStyleId.entries - MixStyleId.SEAM) {
            val lanes = lanes(id)
            for (step in 0..100) {
                val at = step / 100f
                val loudest = maxOf(lanes.outgoingLevel(at, 8_000f), lanes.gain(false, at))
                assertTrue("$id is down to $loudest at $at", loudest > 0.35f)
            }
        }
    }

    @Test
    fun anEchoIsHeardOutBeforeTheMixIsOver() {
        val lanes = lanes(MixStyleId.ECHO_OUT, beat = 1.5)
        assertEquals(0.75f, lanes.echoSeconds, 1e-4f)
        assertFalse(lanes.finishedBy(1f, 8_000f))
        assertTrue(lanes.finishedBy(0.65f + 3_750f / 8_000f + 0.01f, 8_000f))
        assertTrue(lanes.finishedBy(1f, 20_000f))
        assertTrue(lanes(MixStyleId.BASS_SWAP).finishedBy(1f, 8_000f))
    }

    @Test
    fun beatsAreMeasuredApartAtTheRateTheSongPlays() {
        val out = BeatMap.of(song(120.0), outgoing = true)!!
        val same = BeatMap.of(song(120.0), outgoing = false)!!
        assertEquals(0.02, BeatMap.phaseError(out, 100.0, same, 30.02, 1.0)!!, 1e-6)
        assertEquals(-0.03, BeatMap.phaseError(out, 100.0, same, 29.97, 1.0)!!, 1e-6)
        // 100 BPM played at 1.2 is 120 BPM: a quarter of a beat ahead is so in either song.
        val slower = BeatMap.of(song(100.0), outgoing = false)!!
        assertEquals(0.15, BeatMap.phaseError(out, 100.0, slower, 30.15, 1.2)!!, 1e-6)
        assertNull(BeatMap.phaseError(out, 100.0, same, 30.24, 1.0))
        assertNull(BeatMap.of(TrackAnalysis(), outgoing = true))
    }

    @Test
    fun aDriftingSongIsReadByItsOwnBars() {
        val drifting = song(120.0).copy(downbeats = listOf(0.0, 2.0, 4.1, 6.3))
        val beat = BeatMap.of(drifting, outgoing = true)!!.beatAt(4.1 + 0.55 + 0.1)
        assertEquals(0.55, beat.length, 1e-9)
        assertEquals(0.1, beat.since, 1e-9)
    }
}
