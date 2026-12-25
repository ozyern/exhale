/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DotMatrixTest {
    @Test
    fun `a flake is the same in all eight directions`() {
        for (motif in listOf(Motif.Rose, Motif.Crystal, Motif.Frost, Motif.Star, Motif.Snowflake, Motif.rose(12))) {
            val dots = motif.dots.associate { (it.x to it.y) to it.ivory }
            for ((at, ivory) in dots) {
                val (x, y) = at
                for (mirror in listOf(-x to y, x to -y, y to x, -y to -x)) assertEquals("$at", ivory, dots[mirror])
            }
        }
    }

    @Test
    fun `dots sit on whole pixels at even distances on every kind of screen`() {
        for ((w, h, density) in Screens) {
            val grid = KnitScene.Page.grid(w, h, density)
            for (column in 1 until grid.columns) {
                assertEquals(grid.pitch.toFloat(), grid.centreX(column - 1) - grid.centreX(column), 0f)
                assertEquals(0.5f, grid.centreX(column).mod(1f), 0f)
            }
            for (row in 1 until grid.rows) assertEquals(grid.pitch.toFloat(), grid.centreY(row) - grid.centreY(row - 1), 0f)
        }
    }

    @Test
    fun `the page's flakes stay quiet enough to read over`() {
        for ((w, h, density) in Screens) {
            val grid = KnitScene.Page.grid(w, h, density)
            var count = 0
            grid.each { x, y, color ->
                count++
                val alpha = (color ushr 24) / 255f
                assertTrue("$alpha", alpha <= 0.85f)
                if (x > w * 0.42f && x < w * 0.58f && y > h * 0.36f && y < h * 0.64f) assertTrue("$alpha in the middle", alpha <= 0.42f)
            }
            assertTrue("$w x $h has $count dots", count > 700)
        }
    }

    @Test
    fun `a flake goes from ivory through blush to pink and never into the velvet`() {
        fun light(rgb: Int) = 0.2126f * (rgb shr 16 and 0xFF) + 0.7152f * (rgb shr 8 and 0xFF) + 0.0722f * (rgb and 0xFF)
        assertEquals(0xFFF1DE, DotGrid.tone(true, 0f))
        assertEquals(0xFFE0AE, DotGrid.tone(false, 0f))
        assertEquals(0xE85A74, DotGrid.tone(true, 1f))
        for (step in 0..100) for (ivory in listOf(true, false)) {
            val out = step / 100f
            assertTrue(DotGrid.weight(out) in 0.28f..0.84f)
            assertTrue("$out", light(DotGrid.tone(ivory, out)) * DotGrid.weight(out) > 30f)
        }
    }

    @Test
    fun `the page's pattern runs from its top to its foot`() {
        val grid = KnitScene.Page.grid(1440f, 3216f, 4f)
        val bands = IntArray(8)
        grid.each { _, y, _ -> bands[(y / 3216f * 8).toInt().coerceAtMost(7)]++ }
        for ((i, count) in bands.withIndex()) assertTrue("band $i has $count", count > 90)
    }

    @Test
    fun `the card and the poster are laid out around the mark`() {
        for ((w, h, density) in Screens) {
            centred(KnitScene.Poster.grid(w, h, density), KNIT_POSTER_MIDDLE, listOf(-17, 17))
            for (wide in listOf(1f, 2.6f)) centred(KnitScene.Card.grid(w, w / wide, density), KNIT_CARD_MIDDLE, listOf(-41, 41))
        }
    }

    private fun centred(grid: DotGrid, middle: Float, sides: List<Int>) {
        val column = (grid.columns - 1) / 2
        val row = ((grid.rows - 1) * middle).toInt()
        for (side in sides) assertTrue(grid.cells[row * grid.columns + column + side] != 0)
        assertEquals(grid.w / 2f, grid.centreX(column), grid.pitch.toFloat())
        assertEquals(grid.h * middle, grid.centreY(row), grid.pitch * 1.5f)
    }

    @Test
    fun `no dot shows through the mark on the card and the poster`() {
        for ((w, h, density) in Screens) {
            clear(KnitScene.Poster.grid(w, h, density), KNIT_POSTER_MIDDLE, KNIT_POSTER_MARK * density)
            clear(KnitScene.Card.grid(w, w, density), KNIT_CARD_MIDDLE, KNIT_CARD_MARK * w)
        }
    }

    private fun clear(grid: DotGrid, middle: Float, size: Float) = grid.each { x, y, _ ->
        assertTrue(kotlin.math.hypot(x - grid.w / 2f, y - grid.h * middle) >= size / 2f)
    }

    @Test
    fun `the card is quiet behind its name and its status`() {
        val grid = KnitScene.Card.grid(1312f, 1312f, 4f)
        grid.each { x, y, color ->
            val written = y < grid.h * 0.2f || y > grid.h * 0.82f
            if (written && kotlin.math.abs(x / grid.w - 0.5f) < 0.18f) assertTrue((color ushr 24) / 255f < 0.35f)
        }
    }

    private companion object {
        /** Width, height and density: a tall phone, the same on its side, an unfolded foldable, a tablet. */
        val Screens = listOf(Triple(1440f, 3216f, 4f), Triple(3216f, 1440f, 4f), Triple(1968f, 2184f, 2.5f), Triple(2560f, 1600f, 2f))
    }
}
