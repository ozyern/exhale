/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.event.KeyEvent

class KeyMapTest {
    @Test
    fun noTwoCommandsShareAKeyInOnePlace() {
        KeyScope.entries.forEach { scope ->
            val keys = Command.entries.filter { it.scope == scope }.flatMap { it.keys }
            assertEquals(keys.size, keys.distinct().size)
        }
    }

    @Test
    fun changesSurviveBeingSaved() {
        val changes = mapOf(
            Command.Next to listOf(Chord(KeyEvent.VK_J, ctrl = true, alt = true), Chord(KeyEvent.VK_F5)),
            Command.Mute to emptyList(),
        )
        assertEquals(changes, KeyMap.read(KeyMap.write(changes)))
    }

    @Test
    fun onlyWhatDiffersIsSaved() {
        assertEquals("", KeyMap.write(mapOf(Command.Next to Command.Next.keys)))
        assertTrue(KeyMap.read("").isEmpty())
        assertTrue(KeyMap.read("NoSuchCommand:65;").isEmpty())
    }

    @Test
    fun theNearestPlaceHasTheKeyFirst() {
        val l = Chord(KeyEvent.VK_L)
        assertEquals(Command.OpenLyrics, KeyMap.find(l, listOf(KeyScope.Player, KeyScope.Anywhere)))
        assertEquals(Command.VideoForward, KeyMap.find(l, listOf(KeyScope.Video, KeyScope.Player, KeyScope.Anywhere)))
        assertEquals(Command.OpenStage, KeyMap.find(l.copy(shift = true), listOf(KeyScope.Anywhere)))
    }

    @Test
    fun typingKeepsItsOwnKeys() {
        assertFalse(Chord(KeyEvent.VK_L).whileTyping)
        assertFalse(Chord(KeyEvent.VK_LEFT, ctrl = true).whileTyping)
        assertFalse(Chord(KeyEvent.VK_A, ctrl = true).whileTyping)
        assertTrue(Chord(KeyEvent.VK_K, ctrl = true).whileTyping)
        assertTrue(Chord(KeyEvent.VK_F11).whileTyping)
    }
}
