/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.jetbrains.WindowDecorations
import com.ozyern.exhale.desktop.data.AccountSession
import com.ozyern.exhale.desktop.data.AppLifecycle
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.AppStorage
import com.ozyern.exhale.desktop.data.ContentLocale
import com.ozyern.exhale.desktop.data.NetworkProxy
import com.ozyern.exhale.desktop.integrations.DiscordPresence
import com.ozyern.exhale.desktop.integrations.Integrations
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.MediaKeys
import com.ozyern.exhale.desktop.player.WindowsMediaSession
import com.ozyern.exhale.desktop.ui.AppShortcuts
import com.ozyern.exhale.desktop.ui.ExhaleApp
import com.ozyern.exhale.desktop.ui.ExhaleTheme
import com.ozyern.exhale.desktop.ui.LocalWindowState
import com.ozyern.exhale.desktop.ui.ThemeSeed
import com.ozyern.exhale.desktop.ui.account.SignInBrowser
import com.ozyern.exhale.desktop.ui.floating.ExhaleTray
import com.ozyern.exhale.desktop.ui.floating.MiniPlayer
import com.ozyern.exhale.desktop.ui.floating.MiniPlayerWindow
import com.ozyern.exhale.desktop.ui.floating.TaskbarControls
import com.ozyern.exhale.desktop.ui.shell.ExhaleTitleBar
import com.ozyern.exhale.desktop.ui.shell.LocalTitleBarHeight
import com.ozyern.exhale.desktop.ui.shell.ResizeHandles
import com.ozyern.exhale.desktop.ui.shell.TitleBarHeight
import com.ozyern.exhale.desktop.ui.shell.WindowChrome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Path.Companion.toOkioPath
import org.jetbrains.skia.Image
import java.awt.GraphicsEnvironment

/** Title bar + taskbar icon. The installer's icon is icons/exhale.ico, set in build.gradle.kts. */
internal val appIcon: BitmapPainter by lazy {
    val bytes = object {}.javaClass.getResourceAsStream("/exhale.png")!!.use { it.readAllBytes() }
    BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
}

fun main(args: Array<String>) {
    StartupTrace.mark("main entered")
    // One Exhale at a time: a second start brings the open window forward and says so, then quits.
    if (!SingleInstance.acquire()) {
        SingleInstance.showRunning()
        runCatching {
            javax.swing.JOptionPane.showMessageDialog(
                null,
                "Exhale is already open in another window.",
                "Exhale",
                javax.swing.JOptionPane.INFORMATION_MESSAGE,
            )
        }
        return
    }
    // Direct3D 12 on Windows: the glass, the moving artwork shader and the blurred lyric lines all
    // render on the GPU at the display's refresh rate. `-Dskiko.renderApi=OPENGL` still overrides it.
    if (System.getProperty("skiko.renderApi") == null) System.setProperty("skiko.renderApi", "DIRECT3D")
    // On a laptop with two GPUs, render on the fast one. Windows otherwise hands a Java app the
    // integrated chip, which can't keep refraction and blur at a 2560×1600 / 240 Hz panel's pace.
    // `-Dskiko.directx.gpu.priority=integrated` puts it back for battery life.
    if (System.getProperty("skiko.directx.gpu.priority") == null) System.setProperty("skiko.directx.gpu.priority", "discrete")
    // The FLAC page's Creative Commons shelf, from the build's secrets like Last.fm's keys.
    com.ozyern.exhale.openflac.OpenFlac.jamendoClientId = System.getProperty("exhale.jamendo.id").orEmpty()
    // Archive copies and the uploads they came from, kept across launches as the Android app keeps them.
    StartupTrace.timed("archive copies") { com.ozyern.exhale.desktop.player.ArchiveCopies.init() }

    // The listener's languages (or Content overrides) decide hl/gl before any request leaves — not
    // the JVM default, which let YouTube localise purely by IP. Half a second of setup that has nothing
    // to do with the window, so it runs while the window and the GPU come up; nothing that talks to
    // YouTube is composed until it has finished (see [boot] below).
    val boot = kotlin.concurrent.thread(name = "exhale-boot", isDaemon = true) {
        StartupTrace.timed("content locale") { ContentLocale.apply() }
        StartupTrace.timed("network proxy") {
            NetworkProxy.apply()
            com.ozyern.exhale.desktop.player.IpFamily.install()
        }
        StartupTrace.timed("saved account") { AccountSession.applySaved() }
        StartupTrace.mark("boot thread done")
    }

    // First opens of pages and the player hitched on classes loading mid-frame; load them early, off it.
    ClassWarmup.start()
    // Settings → Graphics on Auto: judge this PC once (older integrated chips get Lite).
    StartupTrace.timed("graphics detect") { com.ozyern.exhale.desktop.data.Graphics.detectOnce() }

    // Artwork cache on disk, sized by Storage → Image cache.
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .diskCache {
                DiskCache.Builder()
                    .directory(AppStorage.imageCacheDir.toOkioPath())
                    .maxSizeBytes(AppSettings.current.imageCacheMb * 1024L * 1024L)
                    .build()
            }
            // Decoded artwork lives in native memory. Uncapped, Coil sizes this cache from the JVM's heap
            // limit — hundreds of megabytes of bitmaps held for covers long scrolled past.
            // A PC with under 8 GB keeps a smaller one, so the cache doesn't push the rest into the page file.
            .memoryCache {
                val small = (com.ozyern.exhale.desktop.data.Graphics.memoryGb ?: 16) < 8
                MemoryCache.Builder().maxSizeBytes((if (small) 64L else 160L) * 1024 * 1024).build()
            }
            // On Lite graphics covers appear at once rather than drawing old and new together for a fade.
            .crossfade(!com.ozyern.exhale.desktop.data.Graphics.lite)
            .build()
    }
    // Native pixels (covers, backgrounds, video frames) freed on time; see MemoryGuard.
    MemoryGuard.start()
    com.ozyern.exhale.desktop.ui.setup.SetupLaunch.decide(args)
    StartupTrace.mark("main setup done")

    application {
        val scope = rememberCoroutineScope()
        // Null until the player exists. Creating it loads libmpv and starts its engine, which is worth
        // doing beside the window coming up rather than in front of it.
        val player by produceState<Result<DesktopPlayer>?>(null) {
            value = withContext(Dispatchers.Default) {
                boot.join()
                runCatching { StartupTrace.timed("player engine") { DesktopPlayer(scope) } }
                    .also { StartupTrace.mark("player ready") }
            }
        }
        LaunchedEffect(player) {
            player?.getOrNull()?.let {
                Integrations.start(it, scope)
                com.ozyern.exhale.desktop.player.Downloads.start()
                // The phone's Wi-Fi link: always listening, so a paired phone connects by itself.
                com.ozyern.exhale.desktop.integrations.DesktopConnect.start(it, scope)
                // Listen Together rooms, shared with the Android app.
                com.ozyern.exhale.desktop.integrations.DesktopListenTogether.attach(it, scope)
            }
        }
        DisposableEffect(Unit) {
            onDispose {
                player?.getOrNull()?.close()
                DiscordPresence.close()
            }
        }
        val settings by AppSettings.state.collectAsState()
        val artworkSeed by ThemeSeed.artwork.collectAsState()
        val windowState = rememberWindowState(width = 1320.dp, height = 860.dp)
        val closeApp: () -> Unit = {
            SignInBrowser.shutdown()
            exitApplication()
        }
        // An update's installer closes Exhale the same way the window's close button does.
        AppLifecycle.exit = closeApp

        // Closed with "Keep playing when closed" on, the window only hides: the music, the media
        // session and the integrations carry on, and the notification area brings it back.
        var windowVisible by remember { mutableStateOf(true) }
        LaunchedEffect(windowState) {
            androidx.compose.runtime.snapshotFlow { !windowVisible || windowState.isMinimized }
                .collect { MemoryGuard.windowAway = it }
        }
        val closeWindow: () -> Unit = {
            if (AppSettings.current.closeToTray) windowVisible = false else closeApp()
        }
        if (settings.trayIcon || !windowVisible) {
            ExhaleTray(player?.getOrNull(), onShow = SingleInstance::requestShow, onQuit = closeApp)
        }
        val mini by MiniPlayer.open.collectAsState()
        player?.getOrNull()?.takeIf { mini }?.let {
            MiniPlayerWindow(it) {
                MiniPlayer.close()
                SingleInstance.requestShow()
            }
        }

        Window(
            visible = windowVisible,
            onCloseRequest = closeWindow,
            title = "Exhale",
            icon = appIcon,
            state = windowState,
            // Windows' title bar is replaced by Exhale's own; see WindowChrome.
            undecorated = !WindowChrome.nativeSupported,
            onPreviewKeyEvent = { AppShortcuts.dispatch(it) },
            // After the focused field has had its say: Space belongs to whatever is being typed into.
            onKeyEvent = { AppShortcuts.dispatchPlain(it) },
        ) {
            window.minimumSize = java.awt.Dimension(960, 640)
            StartupTrace.mark("window composed")
            LaunchedEffect(Unit) { androidx.compose.runtime.withFrameNanos { StartupTrace.mark("first frame") } }

            player?.getOrNull()?.let { TaskbarControls(it, window) }

            // The tray, the mini player or another start of Exhale asked for this window: show it,
            // restore it, bring it forward.
            LaunchedEffect(Unit) {
                SingleInstance.showRequests.collect { requests ->
                    if (requests == 0) return@collect
                    windowVisible = true
                    windowState.isMinimized = false
                    window.toFront()
                    window.requestFocus()
                }
            }

            // Join Windows' media list, so Exhale appears in the quick settings panel and the keyboard's
            // media keys reach it from any window. Needs the window itself, which only exists here.
            LaunchedEffect(player) {
                val playing = player?.getOrNull() ?: return@LaunchedEffect
                val handle = runCatching { com.sun.jna.Native.getComponentID(window) }.getOrNull() ?: return@LaunchedEffect
                val joined = WindowsMediaSession.start(handle) { button ->
                    when (button) {
                        WindowsMediaSession.MediaButton.Play, WindowsMediaSession.MediaButton.Pause -> playing.togglePlayPause()
                        WindowsMediaSession.MediaButton.Next -> playing.next()
                        WindowsMediaSession.MediaButton.Previous -> playing.previous()
                    }
                }
                // Windows now delivers the keys as session buttons; claiming them as hotkeys too would
                // act on every press twice.
                if (joined) MediaKeys.stop()
            }
            var titleBar by remember { mutableStateOf<WindowDecorations.CustomTitleBar?>(null) }
            // The native caption strip is sized in window units; Interface size scales our dp.
            val barHeight = TitleBarHeight.value * settings.uiScale
            DisposableEffect(barHeight) {
                if (WindowChrome.nativeSupported) {
                    titleBar = WindowChrome.install(window, barHeight)
                } else {
                    // An undecorated window maximises over the taskbar unless told where to stop.
                    window.maximizedBounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
                }
                onDispose { }
            }

            val away = remember { com.ozyern.exhale.desktop.ui.WindowAway { !windowVisible || windowState.isMinimized } }
            CompositionLocalProvider(
                LocalWindowState provides windowState,
                LocalTitleBarHeight provides TitleBarHeight,
                com.ozyern.exhale.desktop.ui.LocalWindowAway provides away,
            ) {
                ExhaleTheme(settings, artworkSeed) {
                    // Surface rather than a background modifier: it also sets LocalContentColor,
                    // without which any Text that doesn't pass a colour renders black.
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize()) {
                            player?.fold(
                                onSuccess = { com.ozyern.exhale.desktop.ui.glass.GlassHost { ExhaleApp(it) } },
                                onFailure = { error -> PlayerUnavailable(error) },
                            )
                            ExhaleTitleBar(titleBar, windowState, onClose = closeWindow)
                            if (!WindowChrome.nativeSupported && windowState.placement == WindowPlacement.Floating) {
                                ResizeHandles(window)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerUnavailable(error: Throwable) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            "Couldn't start the audio engine: ${error.message}\n\n" +
                "libmpv-2.dll is missing — run desktop/scripts/fetch-libmpv.ps1.",
            color = MaterialTheme.colorScheme.error,
        )
    }
}
