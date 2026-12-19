/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.utils

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.ozyern.exhale.constants.AppBackgroundColorKey
import com.ozyern.exhale.constants.AppIconKey
import com.ozyern.exhale.constants.AppTextColorKey
import com.ozyern.exhale.constants.AppThemeKey
import com.ozyern.exhale.constants.DynamicThemeKey
import com.ozyern.exhale.constants.SelectedThemeColorKey
import com.ozyern.exhale.ui.theme.Doomsday
import kotlinx.coroutines.flow.first

/**
 * Moves anyone on the retired winter look to [Doomsday], which took its place: its colours are
 * cleared, since the theme brings its own, and its launcher icon becomes the Doomsday one.
 */
object ThemeMigration {
    private const val RetiredIcon = "fruitcake"
    private val RetiredPage = 0xFF10241A.toInt()
    private val RetiredBackdrop = booleanPreferencesKey("homeFestiveBackdrop")

    suspend fun run(context: Context) {
        val saved = context.dataStore.data.first()
        val wornLook = saved[AppBackgroundColorKey] == RetiredPage
        val wornIcon = saved[AppIconKey] == RetiredIcon
        if (!wornLook && !wornIcon && RetiredBackdrop !in saved) return
        context.dataStore.edit { prefs ->
            if (wornLook) {
                prefs[AppThemeKey] = Doomsday.Id
                prefs.remove(AppBackgroundColorKey)
                prefs.remove(AppTextColorKey)
                prefs.remove(SelectedThemeColorKey)
                prefs.remove(DynamicThemeKey)
            }
            if (wornIcon) prefs[AppIconKey] = AppIcon.DOOMSDAY.id
            prefs.remove(RetiredBackdrop)
        }
    }
}
