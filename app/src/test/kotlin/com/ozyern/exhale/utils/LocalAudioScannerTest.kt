/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalAudioScannerTest {
    private val known = setOf("content://a/1", "content://a/2", "content://card/1")

    @Test
    fun onlySongsMissingFromTheirOwnStorageGo() {
        assertEquals(listOf("content://a/2"), LocalAudioScanner.deletedSongs(known, "content://a/", setOf("content://a/1")))
    }

    @Test
    fun aStorageThatListsNothingKeepsItsSongs() {
        assertEquals(emptyList<String>(), LocalAudioScanner.deletedSongs(known, "content://a/", emptySet()))
    }
}
