/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.lifecycleScope
import com.ozyern.exhale.constants.AppLanguageKey
import com.ozyern.exhale.constants.DisableScreenshotKey
import com.ozyern.exhale.constants.SYSTEM_DEFAULT
import com.ozyern.exhale.constants.StopMusicOnTaskClearKey
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.di.ValueProvider
import com.ozyern.exhale.history.ListenHistoryRepository
import com.ozyern.exhale.history.ListenHistorySettingsRepository
import com.ozyern.exhale.library.ObservePlaylists
import com.ozyern.exhale.playback.DownloadUtil
import com.ozyern.exhale.playback.MusicService
import com.ozyern.exhale.playback.PlaybackServiceConnector
import com.ozyern.exhale.playback.PlayerConnection
import com.ozyern.exhale.utils.SyncUtils
import com.ozyern.exhale.utils.dataStore
import com.ozyern.exhale.utils.get
import com.ozyern.exhale.utils.setAppLocale
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_PLAY_INTRO = "com.ozyern.exhale.extra.PLAY_INTRO"

        /**
         * The intro belongs to the process, not the activity: leaving the app ends the activity
         * while the music keeps the process running, and coming back to it is not a cold start.
         */
        @Volatile private var introPlayedThisProcess = false
        internal const val ACTION_SEARCH = "com.ozyern.exhale.action.SEARCH"
        internal const val ACTION_LIBRARY = "com.ozyern.exhale.action.LIBRARY"
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        com.ozyern.exhale.ui.component.handleDacVolumeKey(event) || super.dispatchKeyEvent(event)

    private val database: MusicDatabase by inject()
    private val downloadUtil: DownloadUtil by inject()
    private val syncUtils: SyncUtils by inject()
    private val listenHistoryRepository: ListenHistoryRepository by inject()
    private val listenHistorySettingsRepository: ListenHistorySettingsRepository by inject()
    private val observePlaylists: ObservePlaylists by inject()
    private val listenTogetherManager: com.ozyern.exhale.listentogether.ListenTogetherManager by inject()
    private val partyManager: com.ozyern.exhale.jam.JamManager by inject()
    private val playbackServiceConnector: PlaybackServiceConnector by inject()

    private var pendingIntent: Intent? = null

    private var playerConnection by mutableStateOf<PlayerConnection?>(null)
    private var activityStarted = false
    private var pendingPlaybackBind: Runnable? = null

    override fun onStart() {
        super.onStart()
        activityStarted = true
        downloadUtil.resumeUnfinished()
        if (MusicService.isRunning) {
            bindPlaybackService()
        } else {
            val bind = Runnable {
                pendingPlaybackBind = null
                if (activityStarted) bindPlaybackService()
            }
            pendingPlaybackBind = bind
            window.decorView.postDelayed(bind, 32L)
        }
    }

    override fun onStop() {
        activityStarted = false
        pendingPlaybackBind?.let(window.decorView::removeCallbacks)
        pendingPlaybackBind = null
        playbackServiceConnector.unbind(this)
        super.onStop()
    }

    private fun bindPlaybackService() {
        // The service promotes itself when bound, so bind only while this activity is visible.
        playbackServiceConnector.bind(this, lifecycleScope) { connection ->
            playerConnection = connection
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Handle back navigation here; swiping the task away is handled by the service.
        if (dataStore.get(StopMusicOnTaskClearKey, false) &&
            playerConnection?.isPlaying?.value == true &&
            isFinishing
        ) {
            // onStop already unbound the connection; only stop the service here.
            stopService(Intent(this, MusicService::class.java))
            playerConnection = null
        }
    }

    internal fun takePendingIntent(): Intent? {
        val current = pendingIntent
        pendingIntent = null
        return current
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Retain the intent until Compose's listener is ready to handle it.
        pendingIntent = intent
    }

    @SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
    @OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            com.ozyern.exhale.ui.component.MenuAnchor.lastDown =
                androidx.compose.ui.geometry.Offset(ev.x, ev.y)
        }
        com.ozyern.exhale.ui.component.GroundTouch.follow(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        // Held until the first composition, then removed with no fade: it is plain black, the
        // intro's first frame is the same black, so the hand-over cannot be seen.
        var composed = false
        splash.setKeepOnScreenCondition { !composed }
        splash.setOnExitAnimationListener { it.remove() }
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_LTR
        WindowCompat.setDecorFitsSystemWindows(window, false)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val locale = dataStore[AppLanguageKey]
                ?.takeUnless { it == SYSTEM_DEFAULT }
                ?.let { Locale.forLanguageTag(it) }
                ?: Locale.getDefault()
            setAppLocale(this, locale)
        }

        lifecycleScope.launch {
            dataStore.data
                .map { it[DisableScreenshotKey] ?: false }
                .distinctUntilChanged()
                .collectLatest {
                    if (it) {
                        window.setFlags(
                            WindowManager.LayoutParams.FLAG_SECURE,
                            WindowManager.LayoutParams.FLAG_SECURE,
                        )
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
        }

        // Cold launch from the launcher only (WelcomeActivity hands off with this extra);
        // notification/deep-link opens go straight to the app.
        // Exhale master's intros, drawn over the already-composed app: the liquid lens film (the
        // default) or the neon mark (the retro one). Off leaves the system splash alone.
        val introStyle = runCatching {
            com.ozyern.exhale.constants.IntroStyle.valueOf(
                dataStore[com.ozyern.exhale.constants.IntroStyleKey] ?: com.ozyern.exhale.constants.IntroStyle.LENS.name,
            )
        }.getOrDefault(com.ozyern.exhale.constants.IntroStyle.LENS)
        val playIntro = savedInstanceState == null &&
            !introPlayedThisProcess &&
            introStyle != com.ozyern.exhale.constants.IntroStyle.OFF &&
            intent.getBooleanExtra(EXTRA_PLAY_INTRO, false)
        // Fruitcake plays the chosen intro in its own mark and dots.
        val fruitcake = playIntro && dataStore[com.ozyern.exhale.constants.AppThemeKey] == com.ozyern.exhale.ui.theme.Fruitcake.Id &&
            when (dataStore[com.ozyern.exhale.constants.DarkModeKey]) {
                "ON" -> true
                "OFF" -> false
                else -> resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
        // The symbol warm-up must finish before anything composes: the library's caches aren't thread-safe.
        com.ozyern.exhale.ui.component.SymbolWarmup.await()
        window.decorView.postDelayed(
            { com.ozyern.exhale.ui.component.SymbolWarmup.finishRecording(applicationContext) },
            4_000L,
        )
        setContent {
            var showIntro by rememberSaveable { mutableStateOf(playIntro) }
            androidx.compose.runtime.SideEffect { composed = true }
            // Home settles from 1.04x as the intro hands over; 1 (no layer effect) otherwise.
            val homeReveal = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(if (playIntro) 0f else 1f) }
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (homeReveal.value < 1f) {
                                Modifier.graphicsLayer {
                                    val s = 1.04f - 0.04f * homeReveal.value
                                    scaleX = s
                                    scaleY = s
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                AppRootContent(
                    activity = this@MainActivity,
                    intentRouter = deepLinkRouter,
                    playerConnection = playerConnection,
                    database = ValueProvider { database },
                    downloadUtil = ValueProvider { downloadUtil },
                    syncUtils = ValueProvider { syncUtils },
                    listenHistoryRepository = ValueProvider { listenHistoryRepository },
                    listenHistorySettingsRepository = ValueProvider { listenHistorySettingsRepository },
                    observePlaylists = observePlaylists,
                )
                }
                if (showIntro) {
                    val introDone = {
                        introPlayedThisProcess = true
                        showIntro = false
                        // The optional startup work waited for the intro, so it never competed
                        // with the film for a frame.
                        (application as App).initializeAfterFirstDraw()
                    }
                    when {
                        introStyle == com.ozyern.exhale.constants.IntroStyle.LENS && fruitcake ->
                            com.ozyern.exhale.ui.component.DotBootSplash(
                                mark = R.drawable.fruitcake_mark,
                                pureBlack = dataStore[com.ozyern.exhale.constants.PureBlackKey] == true,
                                onReveal = { homeReveal.value = it },
                                onFinished = {
                                    homeReveal.value = 1f
                                    introDone()
                                },
                            )
                        introStyle == com.ozyern.exhale.constants.IntroStyle.LENS ->
                            com.ozyern.exhale.ui.component.lensboot.LensBootSplash(
                                onReveal = { homeReveal.value = it },
                                onFinished = {
                                    homeReveal.value = 1f
                                    introDone()
                                },
                            )
                        else -> com.ozyern.exhale.ui.component.BootSplash(
                            markRes = if (fruitcake) R.drawable.fruitcake_mark else R.drawable.splash_logo_gold,
                            onReveal = { homeReveal.value = it },
                            onFinished = {
                                homeReveal.value = 1f
                                introDone()
                            },
                        )
                    }
                }
            }
        }
        if (!playIntro) window.decorView.doOnPreDraw {
            // A frame-clock callback runs before drawing. Post first, then wait for
            // the queue to become idle so optional startup never competes for that frame.
            window.decorView.post {
                android.os.Looper.myQueue().addIdleHandler {
                    (application as App).initializeAfterFirstDraw()
                    false
                }
            }
        }
    }

    internal val deepLinkRouter by lazy {
        AppIntentRouter(
            this,
            { playerConnection },
            ValueProvider { listenTogetherManager },
            ValueProvider { partyManager },
        )
    }
}
