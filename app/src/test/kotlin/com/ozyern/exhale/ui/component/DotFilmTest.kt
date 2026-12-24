/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class DotFilmTest {
    private data class Seen(val x: Float, val y: Float, val radius: Float, val color: Int)

    /** A red disc with a hole in it, off the middle of its picture. */
    private val mark = IntArray(400 * 400) {
        if (hypot(it % 400 - 210f, it / 400 - 190f) in 60f..150f) 0xFFC01020.toInt() else 0
    }

    private fun DotFilm.at(t: Float, gone: Float = 0f) = buildList { each(t, gone) { x, y, radius, color -> add(Seen(x, y, radius, color)) } }

    @Test
    fun `it comes out of nothing and goes back to it`() {
        val film = DotFilm(mark, 400).apply { fit(1440f, 3216f) }
        assertTrue(film.at(0f).isEmpty())
        assertTrue(film.at(DotFilm.SETTLED).size > 1_000)
        assertTrue(film.at(2f, gone = 1f).isEmpty())
    }

    @Test
    fun `the mark and its snowflake are whole and in the middle on every screen`() {
        for ((w, h) in listOf(1440f to 3216f, 1080f to 2400f, 720f to 1520f, 2200f to 2480f, 3216f to 1440f)) {
            val film = DotFilm(mark, 400).apply { fit(w, h) }
            val near = film.at(DotFilm.SETTLED).filter { hypot(it.x, it.y) < 46.5f * film.pitch }
            val reach = 46 * film.pitch
            assertEquals(reach.toFloat(), near.maxOf { it.x }, 0f)
            assertEquals(-reach.toFloat(), near.minOf { it.x }, 0f)
            assertEquals(reach.toFloat(), near.maxOf { it.y }, 0f)
            assertEquals(-reach.toFloat(), near.minOf { it.y }, 0f)
            assertTrue("$w x $h", reach < w / 2 && reach < h / 2)
        }
    }

    @Test
    fun `snow keeps away from the mark`() {
        val film = DotFilm(mark, 400).apply { fit(1440f, 3216f) }
        fun around(t: Float) = film.at(t).filter { hypot(it.x, it.y) > 47f * film.pitch }
        assertTrue(around(1.2f).isNotEmpty())
        val still = film.at(1.3f).filter { hypot(it.x, it.y) < 45f * film.pitch }.map { it.x to it.y }
        assertEquals(still, film.at(2.1f).filter { hypot(it.x, it.y) < 45f * film.pitch }.map { it.x to it.y })
        assertTrue(around(1.3f).any { a -> around(2.1f).none { b -> abs(a.x - b.x) < 1f && abs(a.y - b.y) < 1f } })
    }
}
