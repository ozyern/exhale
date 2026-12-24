/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.utils

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import com.ozyern.exhale.constants.AppIconBeforeThemeKey
import com.ozyern.exhale.constants.AppIconKey
import com.ozyern.exhale.constants.AppIconThemeKey
import com.ozyern.exhale.constants.AppThemeKey
import com.ozyern.exhale.R
import com.ozyern.exhale.WelcomeActivity
import com.ozyern.exhale.ui.theme.LocalSignature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Launcher icon aliases; one is enabled at a time and the selection is mirrored in DataStore.
 * [previewRes] is the full 108dp adaptive canvas; the picker zooms it to the 72dp a launcher shows.
 * [aboutCardRes] and [updateArtRes] are the About card's and the software update page's artwork,
 * so the app inside matches the icon on the home screen. [FRUITCAKE] has neither: both are drawn for it.
 */
enum class AppIcon(
    val id: String,
    val alias: String,
    @DrawableRes val previewRes: Int,
    @StringRes val labelRes: Int,
    @DrawableRes val aboutCardRes: Int = R.drawable.exhale_about_card,
    @DrawableRes val updateArtRes: Int = R.drawable.exhale_update_bg,
) {
    DOOMSDAY(
        "doomsday", ".LauncherDoomsday", R.drawable.ic_launcher_doomsday_preview, R.string.app_icon_doomsday,
        aboutCardRes = R.drawable.exhale_about_card_doomsday,
        updateArtRes = R.drawable.exhale_update_bg_doomsday,
    ),
    FRUITCAKE(
        "fruitcake", ".LauncherFruitcake", R.drawable.ic_launcher_fruitcake_preview, R.string.theme_fruitcake,
    ),
    GTAVI(
        "gtavi", ".LauncherGtavi", R.drawable.ic_launcher_gtavi_preview, R.string.app_icon_gtavi,
        aboutCardRes = R.drawable.exhale_about_card_gtavi,
        updateArtRes = R.drawable.exhale_update_bg_gtavi,
    ),
    // The gold icon keeps the "white" id and .LauncherWhite alias it shipped under, so people who
    // picked it before GTA VI stay on it and pinned shortcuts keep resolving.
    GOLD("white", ".LauncherWhite", R.drawable.ic_launcher_gold_preview, R.string.app_icon_white),
    YELLOW("yellow", ".LauncherYellow", R.drawable.ic_launcher_yellow_preview, R.string.app_icon_yellow),
    ;

    companion object {
        val DEFAULT = FRUITCAKE

        /** Unknown ids, including the retired colour variants, fall back to [DEFAULT]. */
        fun fromId(id: String?): AppIcon = entries.firstOrNull { it.id == id } ?: DEFAULT

        /**
         * Matches the icon to [theme] when it has changed: a theme with an icon of its own brings it along, and
         * the one before comes back when the theme goes. An icon picked by hand in between stays.
         */
        fun matchTheme(prefs: MutablePreferences, theme: String) {
            val before = prefs[AppIconThemeKey]
            if (before.orEmpty() == theme) return
            prefs[AppIconThemeKey] = theme
            val now = fromId(prefs[AppIconKey])
            val own = entries.firstOrNull { it.id == theme }
            when {
                // The theme was already on when icons began to follow it: only the standard icon gives way.
                before == null && own != null && now != DEFAULT -> Unit
                own != null -> {
                    if (AppIconBeforeThemeKey !in prefs) prefs[AppIconBeforeThemeKey] = now.id
                    prefs[AppIconKey] = own.id
                }
                else -> {
                    val earlier = prefs.remove(AppIconBeforeThemeKey)
                    if (earlier != null && now.id == before) prefs[AppIconKey] = earlier
                }
            }
        }

        /** Keeps the saved icon matched to the theme for as long as the app runs. */
        suspend fun followTheme(context: Context) {
            context.dataStore.data.map { it[AppThemeKey].orEmpty() }.distinctUntilChanged().collect { theme ->
                context.dataStore.edit { matchTheme(it, theme) }
            }
        }

        /**
         * Puts the saved icon on the home screen once Exhale has left the screen: Android closes an app whose
         * launcher entry is switched off under it.
         */
        fun applyWhenHidden(app: Application, scope: CoroutineScope) {
            app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                private var shown = 0
                private var waiting: Job? = null

                override fun onActivityStarted(activity: Activity) {
                    shown++
                    waiting?.cancel()
                }

                override fun onActivityStopped(activity: Activity) {
                    if (--shown > 0) return
                    waiting = scope.launch(Dispatchers.IO) {
                        // Longer than a rotation or a step from one screen to the next.
                        delay(700)
                        reconcile(app, app.dataStore.data.first()[AppIconKey])
                    }
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            })
        }

        /** Brings the launcher aliases in line with the saved choice. Touches nothing when they already are. */
        private fun reconcile(context: Context, savedId: String?) {
            val wanted = fromId(savedId)
            val pm = context.packageManager
            val consistent = entries.all { icon ->
                val component = componentFor(context, icon)
                val enabled = when (pm.getComponentEnabledSetting(component)) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT ->
                        runCatching { pm.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS).enabled }
                            .getOrDefault(false)
                    else -> false
                }
                enabled == (icon == wanted)
            }
            if (!consistent) apply(context, wanted)
        }

        /** Enables the new alias before disabling the old one, keeping a launcher entry active. */
        private fun apply(context: Context, icon: AppIcon) {
            fun set(target: AppIcon, state: Int) =
                context.packageManager.setComponentEnabledSetting(componentFor(context, target), state, PackageManager.DONT_KILL_APP)
            set(icon, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            for (other in entries) if (other != icon) set(other, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        }

        /** Aliases resolve against the namespace, which can differ from applicationId in debug builds. */
        private fun componentFor(context: Context, icon: AppIcon): ComponentName {
            val namespace = WelcomeActivity::class.java.name.substringBeforeLast('.')
            return ComponentName(context.packageName, namespace + icon.alias)
        }
    }
}

/** The icon chosen in Settings, followed live, for screens whose artwork matches it. */
@Composable
fun rememberAppIcon(): AppIcon {
    val (id, _) = rememberPreference(AppIconKey, defaultValue = AppIcon.DEFAULT.id)
    return remember(id) { AppIcon.fromId(id) }
}

/**
 * The icon whose artwork the About card and the update page wear: the signature theme's own while one
 * is worn, so the app inside matches its theme, otherwise the one on the home screen.
 */
@Composable
fun rememberArtworkIcon(): AppIcon {
    val icon = rememberAppIcon()
    val worn = LocalSignature.current?.id
    return remember(icon, worn) { AppIcon.entries.firstOrNull { it.id == worn } ?: icon }
}
