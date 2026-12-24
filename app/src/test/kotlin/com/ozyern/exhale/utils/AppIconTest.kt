/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.utils

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.ozyern.exhale.constants.AppIconKey
import org.junit.Assert.assertEquals
import org.junit.Test

class AppIconTest {
    @Test
    fun `a theme brings its icon and takes it away again`() {
        val prefs = mutablePreferencesOf()
        AppIcon.matchTheme(prefs, "")
        AppIcon.matchTheme(prefs, "fruitcake")
        assertEquals("fruitcake", prefs[AppIconKey])
        AppIcon.matchTheme(prefs, "")
        assertEquals(AppIcon.DEFAULT.id, prefs[AppIconKey])
    }

    @Test
    fun `the icon from before any theme comes back after two`() {
        val prefs = mutablePreferencesOf(AppIconKey to "white")
        AppIcon.matchTheme(prefs, "")
        AppIcon.matchTheme(prefs, "doomsday")
        AppIcon.matchTheme(prefs, "fruitcake")
        assertEquals("fruitcake", prefs[AppIconKey])
        AppIcon.matchTheme(prefs, "")
        assertEquals("white", prefs[AppIconKey])
    }

    @Test
    fun `an icon picked by hand stays`() {
        val prefs = mutablePreferencesOf()
        AppIcon.matchTheme(prefs, "fruitcake")
        prefs[AppIconKey] = "yellow"
        AppIcon.matchTheme(prefs, "fruitcake")
        assertEquals("yellow", prefs[AppIconKey])
        AppIcon.matchTheme(prefs, "")
        assertEquals("yellow", prefs[AppIconKey])
    }

    @Test
    fun `a theme already on replaces only the standard icon`() {
        val standard = mutablePreferencesOf()
        AppIcon.matchTheme(standard, "fruitcake")
        assertEquals("fruitcake", standard[AppIconKey])
        val chosen = mutablePreferencesOf(AppIconKey to "gtavi")
        AppIcon.matchTheme(chosen, "doomsday")
        assertEquals("gtavi", chosen[AppIconKey])
    }
}
