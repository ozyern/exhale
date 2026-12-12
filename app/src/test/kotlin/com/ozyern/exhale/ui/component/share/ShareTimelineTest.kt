/*
 * Exhale (2026, ozyern, GPL-3.0). Third-party portions: see NOTICE.
 */

package com.ozyern.exhale.ui.component.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins how picked lines become the stretches of song a share video plays. */
class ShareTimelineTest {

    private fun line(text: String, start: Long?, end: Long?) = LyricsShareLine(text, startMs = start, endMs = end)

    @Test
    fun `lines that run on from each other play as one take`() {
        val timeline = shareTimeline(listOf(line("a", 10_000, 12_000), line("b", 12_000, 15_000)))!!
        assertEquals(listOf(10_000L to 15_000L), timeline.segments)
        assertEquals(5_000L, timeline.durationMs)
        assertEquals(11_000L, timeline.trackMsAt(1_000_000))
        assertEquals(13_000L, timeline.trackMsAt(3_000_000))
    }

    @Test
    fun `the pause between neighbouring lines plays through as one take`() {
        // Word-timed lines end on their last word, a breath before the next one starts.
        val timeline = shareTimeline(listOf(line("a", 10_000, 11_600), line("b", 12_000, 14_000)))!!
        assertEquals(listOf(10_000L to 14_000L), timeline.segments)
        assertEquals(4_000L, timeline.durationMs)
        // The second line is lit from where it is sung, after the pause.
        assertEquals(2_000_000L, timeline.windows[1].fromUs)
        assertEquals(11_800L, timeline.trackMsAt(1_800_000))
    }

    @Test
    fun `overlapping word timings join without repeating audio`() {
        val timeline = shareTimeline(listOf(line("a", 10_000, 12_300), line("b", 12_000, 14_000)))!!
        assertEquals(listOf(10_000L to 14_000L), timeline.segments)
        assertEquals(4_000L, timeline.durationMs)
    }

    @Test
    fun `a long instrumental break between lines is still cut`() {
        val timeline = shareTimeline(listOf(line("a", 10_000, 12_000), line("b", 30_000, 32_000)))!!
        assertEquals(listOf(10_000L to 12_000L, 30_000L to 32_000L), timeline.segments)
        assertEquals(4_000L, timeline.durationMs)
    }

    @Test
    fun `a gap between picked lines cuts straight on`() {
        val timeline = shareTimeline(
            listOf(line("a", 10_000, 12_000), LyricsShareLine.Gap, line("b", 40_000, 43_000)),
        )!!
        assertEquals(listOf(10_000L to 12_000L, 40_000L to 43_000L), timeline.segments)
        // Two seconds in is the cut: the second stretch starts there.
        assertEquals(40_500L, timeline.trackMsAt(2_500_000))
        assertEquals(listOf(0, 2), timeline.windows.map { it.line })
    }

    @Test
    fun `unsynced lines have no timeline`() {
        assertNull(shareTimeline(listOf(line("a", null, null))))
    }

    @Test
    fun `a video stops at a minute`() {
        val timeline = shareTimeline(listOf(line("long", 0, 120_000)))!!
        assertEquals(60_000L, timeline.durationMs)
    }

    @Test
    fun `picked lines skip a verse with a gap row`() {
        val source = listOf("one", "two", "three", "four", "five")
        val rows = pickedShareLines(listOf(4, 0, 1)) { source.getOrNull(it)?.let(::LyricsShareLine) }
        assertEquals(listOf("one", "two", "", "five"), rows.map { it.text })
        assertTrue(rows[2].isGap)
    }

    @Test
    fun `blank lines are never picked`() {
        val rows = pickedShareLines(listOf(0, 1)) { if (it == 0) LyricsShareLine("  ") else LyricsShareLine("x") }
        assertEquals(listOf("x"), rows.map { it.text })
    }
}
