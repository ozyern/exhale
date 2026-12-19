package com.ozyern.exhale.utils

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFoldTest {
    private suspend fun finds(typed: String, title: String) =
        SearchSpellings.of(title).any { foldForSearch(typed) in it }

    @Test
    fun `accents and case do not matter`() {
        assertEquals(foldForSearch("beyonce"), foldForSearch("Beyoncé"))
        assertEquals(foldForSearch("sigur ros"), foldForSearch("Sigur Rós"))
        assertEquals(foldForSearch("MO"), foldForSearch("MØ"))
    }

    @Test
    fun `titles are found by how they sound`() = runTest {
        assertTrue(finds("sarang", "사랑"))
        assertTrue(finds("sakura", "さくら"))
    }
}
