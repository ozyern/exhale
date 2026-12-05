package com.ozyern.exhale.ui.player

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageMorphTest {
    // A 393-wide hero: the banner 524 tall, the title on its dissolving foot, the thumbnail at 30,90.
    private val cover = Rect(0f, 0f, 393f, 524f)
    private val thumb = Rect(30f, 90f, 90f, 150f)
    private val titleRest = 32f to 499f
    private val titleSize = 280f to 48f

    @Test
    fun theTitleNeverCrossesTheArtworkOnceItsFootHasGone() {
        for (step in 0..1000) {
            val p = step / 1000f
            val art = PageMorph.artRect(p, cover, thumb)
            val scale = 1f + (PageMorph.HEADER_TITLE_SCALE - 1f) * PageMorph.art(p)
            val (x, y) = title(p, art)
            val box = Rect(x, y, x + titleSize.first * scale, y + titleSize.second * scale)
            if (PageMorph.mask(p) > 0f) continue
            assertFalse("title over the artwork at p=$p", box.overlaps(art))
        }
    }

    @Test
    fun theTitleEndsBesideTheThumbnailAndTheArtInIt() {
        assertEquals(thumb, PageMorph.artRect(1f, cover, thumb))
        val (x, y) = title(1f, thumb)
        assertEquals(thumb.right + 12f, x, 0.01f)
        assertEquals(thumb.center.y - titleSize.second * PageMorph.HEADER_TITLE_SCALE / 2f, y, 0.01f)
    }

    @Test
    fun atRestNothingHasMoved() {
        assertEquals(cover, PageMorph.artRect(0f, cover, thumb))
        assertEquals(titleRest, title(0f, cover))
        assertEquals(1f, PageMorph.mask(0f))
        assertEquals(0f, PageMorph.lyricLine(0f, opening = true, slot = 0))
    }

    @Test
    fun lyricsComeInLateAndStaggeredAndLeaveEarly() {
        assertEquals(0f, PageMorph.lyricLine(PageMorph.LYRICS_IN_START, opening = true, slot = 0))
        assertEquals(1f, PageMorph.lyricLine(1f, opening = true, slot = PageMorph.STAGGERED_LINES))
        val mid = 0.7f
        assertTrue(PageMorph.lyricLine(mid, true, 0) > PageMorph.lyricLine(mid, true, 3))
        // Closing, everything is gone by LYRICS_OUT_END.
        assertEquals(0f, PageMorph.lyricLine(PageMorph.LYRICS_OUT_END, opening = false, slot = 0))
        for (step in 0..100) {
            val p = step / 100f
            val shown = PageMorph.lyricLine(p, true, 2)
            assertTrue(shown in 0f..1f)
        }
    }

    private fun title(p: Float, art: Rect): Pair<Float, Float> = PageMorph.titleTopLeft(
        p = p,
        restLeft = titleRest.first,
        restTop = titleRest.second,
        art = art,
        restArtBottom = cover.bottom,
        headerLeft = thumb.right + 12f,
        headerTop = thumb.center.y - titleSize.second * PageMorph.HEADER_TITLE_SCALE / 2f,
        gap = 8f,
    )
}
