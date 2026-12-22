@file:OptIn(ExperimentalTextApi::class)

package com.ozyern.exhale

import com.ozyern.exhale.ui.theme.touchTicks
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.ozyern.exhale.constants.IsFirstRunKey
import com.ozyern.exhale.constants.SetupVersion
import com.ozyern.exhale.constants.SetupVersionKey
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.toArgb
import com.ozyern.exhale.constants.AppThemeKey
import com.ozyern.exhale.constants.DarkModeKey
import com.ozyern.exhale.constants.ListenerNameKey
import com.ozyern.exhale.constants.PureBlackKey
import com.ozyern.exhale.constants.SelectedThemeColorKey
import com.ozyern.exhale.ui.screens.onboarding.SetupFlow
import com.ozyern.exhale.ui.screens.onboarding.SetupLook
import com.ozyern.exhale.ui.screens.settings.DarkMode
import com.ozyern.exhale.ui.theme.DefaultThemeColor
import com.ozyern.exhale.ui.theme.SignatureThemes
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference
import com.ozyern.exhale.utils.setSystemBarAppearance
import com.ozyern.exhale.ui.theme.ExhaleTheme
import com.ozyern.exhale.utils.dataStore
import com.ozyern.exhale.utils.get
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.datastore.preferences.core.edit

class WelcomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Removed at once rather than faded: it is plain black, and so is the intro's first frame.
        installSplashScreen().setOnExitAnimationListener { it.remove() }
        super.onCreate(savedInstanceState)

        val setupDue = dataStore.get(IsFirstRunKey, true) || dataStore.get(SetupVersionKey, 0) < SetupVersion
        val forceShow = intent.getBooleanExtra("FORCE_SHOW", false)

        if (!setupDue && !forceShow) {
            finishOnboarding()
            return
        }

        val knownName = dataStore.get(ListenerNameKey, "")
        enableEdgeToEdge()
        setContent {
            val (theme) = rememberPreference(AppThemeKey, "")
            val mode by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
            val (blackened) = rememberPreference(PureBlackKey, defaultValue = false)
            val (accent) = rememberPreference(SelectedThemeColorKey, defaultValue = DefaultThemeColor.toArgb())
            val dark = if (mode == DarkMode.AUTO) isSystemInDarkTheme() else mode == DarkMode.ON
            val look = SetupLook(dark = dark, pureBlack = dark && blackened, signature = SignatureThemes.byId(theme)?.takeIf { dark })
            LaunchedEffect(dark) { setSystemBarAppearance(window, dark) }
            ExhaleTheme(darkTheme = dark, pureBlack = look.pureBlack, themeColor = Color(accent), signature = look.signature) {
                Box(Modifier.fillMaxSize().touchTicks()) {
                    SetupFlow(look, knownName) { name, route ->
                        lifecycleScope.launch {
                            dataStore.edit {
                                if (name.isNotEmpty()) it[ListenerNameKey] = name
                                it[IsFirstRunKey] = false
                                it[SetupVersionKey] = SetupVersion
                            }
                            when {
                                route != null -> openRoute(route, replay = forceShow && !isTaskRoot)
                                forceShow && !isTaskRoot -> leave()
                                else -> finishOnboarding()
                            }
                        }
                    }
                }
            }
        }
    }

    /** A replay asked for while this screen is still on its way out starts it over. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("FORCE_SHOW", false)) recreate()
    }

    /** Ends setup on the screen picked under Extras. */
    private fun openRoute(route: String, replay: Boolean) {
        val intent = Intent(this, MainActivity::class.java).putExtra(AppIntentRouter.EXTRA_OPEN_ROUTE, route)
        if (replay) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        else intent.putExtra(MainActivity.EXTRA_PLAY_INTRO, true)
        startActivity(intent)
        leave()
    }

    private fun finishOnboarding() {
        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_PLAY_INTRO, true))
        leave()
    }

    /** Setup ends on black and the intro starts on it; a window slide between them would show the seam. */
    private fun leave() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
