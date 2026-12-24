/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.utils

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.ozyern.exhale.constants.AppIconKey
import com.ozyern.exhale.constants.AppThemeKey
import com.ozyern.exhale.constants.DarkModeKey
import com.ozyern.exhale.constants.IsFirstRunKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThemeMigrationTest {
    @Test
    fun `a new install starts in Fruitcake with its icon`() {
        val prefs = mutablePreferencesOf()
        ThemeMigration.dressNewInstall(prefs)
        assertEquals("fruitcake", prefs[AppThemeKey])
        assertEquals("ON", prefs[DarkModeKey])
        AppIcon.matchTheme(prefs, prefs[AppThemeKey].orEmpty())
        assertEquals("fruitcake", prefs[AppIconKey])
        assertEquals(AppIcon.FRUITCAKE, AppIcon.fromId(null))
    }

    @Test
    fun `an install already set up keeps its look`() {
        val prefs = mutablePreferencesOf(IsFirstRunKey to false)
        ThemeMigration.dressNewInstall(prefs)
        assertNull(prefs[AppThemeKey])
        assertNull(prefs[DarkModeKey])
    }

    @Test
    fun `turning the theme off during setup sticks`() {
        val prefs = mutablePreferencesOf(AppThemeKey to "")
        ThemeMigration.dressNewInstall(prefs)
        assertEquals("", prefs[AppThemeKey])
    }
}
