package com.ozyern.exhale.desktop.ui.player

import com.ozyern.exhale.desktop.lyrics.LyricLine
import com.ozyern.exhale.desktop.lyrics.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LyricPanTest {
    private val start = 10_000L
    private val span = 5_000L
    private val sung = 4_500L
    private val width = 1_400f
    private val view = 600f
    private val max = width - view

    /** Sung evenly from the first letter to the last. */
    private val head: (Long) -> Float = { ((it - start).toFloat() / sung).coerceIn(0f, 1f) * width }

    private fun follow(ms: Long) = LyricPan.following(start + ms, start, span, view, max, head)
    private fun glide(ms: Long) = LyricPan.gliding(start + ms, start, span, view, max) { 0f }

    @Test
    fun aLineThatFitsNeverMoves() {
        for (ms in 0L..span step 100) {
            assertEquals(0f, LyricPan.following(start + ms, start, span, view, 0f, head), 0f)
            assertEquals(0f, LyricPan.gliding(start + ms, start, span, view, 0f, head), 0f)
        }
    }

    @Test
    fun theFirstWordsAreHeld() {
        assertEquals(500L, LyricPan.readInMs(2_000))
        assertEquals(900L, LyricPan.readInMs(5_000))
        assertEquals(1_200L, LyricPan.readInMs(20_000))
        assertEquals(300L, LyricPan.readInMs(900))
        assertEquals(0f, follow(0), 0f)
        assertEquals(0f, follow(LyricPan.readInMs(span)), 0f)
        assertEquals(0f, glide(1_000), 0f)
    }

    @Test
    fun theSungWordStaysInViewAndTheLineArrivesFirst() {
        for (ms in 0L..span step 16) {
            val offset = follow(ms)
            val onScreen = head(start + ms) - offset
            assertTrue("at $ms: $onScreen", onScreen in 0f..view + 0.01f)
            if (offset < max) assertTrue("at $ms: $onScreen", onScreen <= view * 0.83f)
        }
        assertEquals(max, follow(sung - 500), 0.01f)
    }

    @Test
    fun aLongLastWordIsReachedBeforeItEnds() {
        // The last word is most of the line and is held for a second.
        val late: (Long) -> Float = {
            val t = it - start
            if (t < 3_500) t / 3_500f * 700f else 700f + ((t - 3_500) / 1_000f).coerceAtMost(1f) * 700f
        }
        assertEquals(max, LyricPan.following(start + sung - 100, start, span, view, max, late), 0.01f)
    }

    @Test
    fun theLineOnlyMovesForwardAndWithoutJumps() {
        for (at in listOf(::follow, ::glide)) {
            var last = 0f
            for (ms in 0L..span step 16) {
                val now = at(ms)
                assertTrue("back at $ms", now >= last - 0.01f)
                assertTrue("jump at $ms", abs(now - last) < 25f)
                last = now
            }
            assertEquals(max, last, 0.01f)
        }
    }

    @Test
    fun aLineWithOneTimeGlidesFromAFifthToFourFifths() {
        assertEquals(0f, glide(1_000), 0f)
        assertEquals(max / 2f, glide(2_550), 1f)
        assertEquals(max, glide(4_100), 0.01f)
        assertEquals(max, glide(9_000), 0.01f)
    }

    @Test
    fun edgesFadeOnlyWhereTextIsCut() {
        assertEquals(0f, LyricPan.startFade(0f, 60f), 0f)
        assertEquals(0.5f, LyricPan.startFade(30f, 60f), 0f)
        assertEquals(1f, LyricPan.startFade(400f, 60f), 0f)
        assertEquals(1f, LyricPan.endFade(0f, max, 80f), 0f)
        assertEquals(0.5f, LyricPan.endFade(max - 40f, max, 80f), 0f)
        assertEquals(0f, LyricPan.endFade(max, max, 80f), 0f)
        assertEquals(0f, LyricPan.endFade(0f, 0f, 80f), 0f)
    }

    private fun line(at: Long, vararg words: LyricWord, timed: Boolean = true) =
        NoteLine.of(listOf(LyricLine(at, words.joinToString("") { it.text }, words.toList(), timed))).single()

    @Test
    fun aLongBreakDoesNotSlowTheLineDown() {
        val line = line(1_000, LyricWord("one ", 1_000, 1_900), LyricWord("two", 1_900, 2_800))
        assertEquals(2_000L, panSpanMs(line, 40_000))
        assertEquals(1_900L, panSpanMs(line, 2_900))
        assertEquals(4_000L, panSpanMs(NoteLine.plain(listOf("one")).single(), null))
    }

    @Test
    fun lettersAreRevealedWithTheirWords() {
        val line = line(1_000, LyricWord("one ", 1_000, 2_000), LyricWord("two", 2_500, 3_000), LyricWord("(ooh)", 2_600, 3_200, isBackground = true))
        assertEquals("one two", line.lead.text)
        assertEquals("(ooh)", line.echo!!.text)
        assertEquals(0f, line.lead.revealed(999), 0f)
        assertEquals(1.5f, line.lead.revealed(1_500), 0.001f)
        assertEquals(3f, line.lead.revealed(2_300), 0f)
        assertEquals(5.5f, line.lead.revealed(2_750), 0.001f)
        assertEquals(7f, line.lead.revealed(9_000), 0f)
        assertEquals(3_200L, line.endMs)
    }

    @Test
    fun anEmptyLineIsNotSet() {
        val lines = NoteLine.of(listOf(LyricLine(1_000, "one"), LyricLine(2_000, " "), LyricLine(3_000, "two")))
        assertEquals(listOf("one", "two"), lines.map { it.lead.text })
        assertEquals(-1, NoteLine.indexAt(lines, 0))
        assertEquals(0, NoteLine.indexAt(lines, 2_100))
        assertEquals(1, NoteLine.indexAt(lines, 2_750))
        assertEquals(3f, lines[0].lead.revealed(1_000), 0f)
    }

    @Test
    fun bracketsLean() {
        val spans = withItalicAsides("Hold on (hold on) now").spanStyles
        assertEquals(8 to 17, spans.single().let { it.start to it.end })
        assertTrue(withItalicAsides("no (end").spanStyles.isEmpty())
    }
}
