/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.utils

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.ozyern.exhale.constants.AppBackgroundColorKey
import com.ozyern.exhale.constants.AppIconKey
import com.ozyern.exhale.constants.AppTextColorKey
import com.ozyern.exhale.constants.AppThemeKey
import com.ozyern.exhale.constants.DarkModeKey
import com.ozyern.exhale.constants.DynamicThemeKey
import com.ozyern.exhale.constants.IsFirstRunKey
import com.ozyern.exhale.constants.SelectedThemeColorKey
import com.ozyern.exhale.constants.SetupVersionKey
import com.ozyern.exhale.ui.screens.settings.DarkMode
import com.ozyern.exhale.ui.theme.Doomsday
import com.ozyern.exhale.ui.theme.Fruitcake
import kotlinx.coroutines.flow.first

/**
 * Moves anyone on the retired winter look to [Doomsday], which took its place: its colours are
 * cleared, since the theme brings its own. The icon follows the theme; see [AppIcon.matchTheme].
 */
object ThemeMigration {
    private val RetiredPage = 0xFF10241A.toInt()
    private val RetiredBackdrop = booleanPreferencesKey("homeFestiveBackdrop")

    /** A new install starts in Fruitcake, a night theme. One already set up, or a theme already chosen, is left alone. */
    fun dressNewInstall(prefs: MutablePreferences) {
        if (prefs[IsFirstRunKey] == false || SetupVersionKey in prefs || AppThemeKey in prefs) return
        prefs[AppThemeKey] = Fruitcake.Id
        prefs[DarkModeKey] = DarkMode.ON.name
    }

    suspend fun run(context: Context) {
        context.dataStore.edit(::dressNewInstall)
        val saved = context.dataStore.data.first()
        val wornLook = saved[AppBackgroundColorKey] == RetiredPage
        if (!wornLook && RetiredBackdrop !in saved) return
        context.dataStore.edit { prefs ->
            if (wornLook) {
                prefs[AppThemeKey] = Doomsday.Id
                prefs.remove(AppBackgroundColorKey)
                prefs.remove(AppTextColorKey)
                prefs.remove(SelectedThemeColorKey)
                prefs.remove(DynamicThemeKey)
                // Its icon went with it; the name now belongs to the Fruitcake theme's.
                if (prefs[AppIconKey] == "fruitcake") prefs.remove(AppIconKey)
            }
            prefs.remove(RetiredBackdrop)
        }
    }
}
