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
import androidx.compose.ui.graphics.toArgb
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
import com.ozyern.exhale.desktop.ui.FruitcakeSignature
import com.ozyern.exhale.desktop.ui.floating.MiniPlayerWindow
import com.ozyern.exhale.desktop.ui.floating.TaskbarControls
import com.ozyern.exhale.desktop.ui.shell.ExhaleTitleBar
import com.ozyern.exhale.desktop.ui.signature
import com.ozyern.exhale.desktop.ui.shell.LocalTitleBarHeight
import com.ozyern.exhale.desktop.ui.shell.ResizeHandles
import com.ozyern.exhale.desktop.ui.shell.TitleBarHeight
import com.ozyern.exhale.desktop.ui.shell.WindowChrome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import okio.Path.Companion.toOkioPath
import org.jetbrains.skia.Image
import java.awt.GraphicsEnvironment

/** Title bar + taskbar icon. The installer's icon is icons/exhale.ico, set in build.gradle.kts. */
internal val appIcon: BitmapPainter by lazy {
    val bytes = object {}.javaClass.getResourceAsStream("/exhale.png")!!.use { it.readAllBytes() }
    BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
}

/** The window's and taskbar's icon while Fruitcake is worn. */
private val fruitcakeIcon: BitmapPainter by lazy {
    val bytes = object {}.javaClass.getResourceAsStream("/exhale_fruitcake.png")!!.use { it.readAllBytes() }
    BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
}

fun main(args: Array<String>) {
    StartupTrace.mark("main entered")
    CrashLog.install()
    // One Exhale at a time: a second start just brings the open window forward, the way any app
    // already running answers being opened again, then quits.
    if (!SingleInstance.acquire()) {
        SingleInstance.showRunning()
        return
    }
    // Direct3D 12 on Windows: the glass, the moving artwork shader and the blurred lyric lines all
    // render on the GPU at the display's refresh rate. `-Dskiko.renderApi=OPENGL` still overrides it.
    if (System.getProperty("skiko.renderApi") == null) System.setProperty("skiko.renderApi", "DIRECT3D")
    // Never a frame more than the display shows: 60 a second on a 60 Hz one. The second holds the same limit
    // where the picture is drawn without a graphics chip, which has no display to wait for by itself.
    for (limit in listOf("skiko.vsync.enabled", "skiko.vsync.framelimit.fallback.enabled")) {
        if (System.getProperty(limit) == null) System.setProperty(limit, "true")
    }
    // On a laptop with two GPUs, the integrated one: a music app has no business waking the graphics card.
    // `-Dskiko.directx.gpu.priority=discrete` asks for the fast one instead.
    if (System.getProperty("skiko.directx.gpu.priority") == null) {
        System.setProperty("skiko.directx.gpu.priority", if (com.ozyern.exhale.desktop.data.DesktopPrefs.raw("prefer_integrated") == "false") "discrete" else "integrated")
    }
    // Java's own drawing has a Direct3D pipeline too, started with the first window on whichever card the
    // display hangs off. Skia draws everything here, so it only cost start-up time and woke that card.
    if (System.getProperty("sun.java2d.d3d") == null) System.setProperty("sun.java2d.d3d", "false")
    EarlyStart.begin()
    com.ozyern.exhale.desktop.ui.setup.SetupLaunch.decide(args)
    LaunchWindow.show()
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
        StartupTrace.timed("saved home") { com.ozyern.exhale.desktop.ui.home.HomeSnapshots.load() }
        StartupTrace.mark("boot thread done")
    }

    // Loading libmpv and starting its engine goes on beside the window coming up rather than in front of it.
    val playerScope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)
    val engine = CompletableDeferred<Result<DesktopPlayer>>()
    kotlin.concurrent.thread(name = "exhale-player-start", isDaemon = true) {
        boot.join()
        engine.complete(runCatching { StartupTrace.timed("player engine") { DesktopPlayer(playerScope) } })
        StartupTrace.mark("player ready")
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
    StartupTrace.mark("main setup done")

    application {
        val scope = rememberCoroutineScope()
        // Null until the player exists.
        val player by produceState(engine.completedOrNull()) { value = engine.await() }
        val settled by EarlyStart.settled.collectAsState()
        LaunchedEffect(player) {
            player?.getOrNull()?.let {
                // The phone link, Discord, downloads and the rest answer to the network: after the window does.
                EarlyStart.awaitSettled()
                Integrations.start(it, scope)
                launch(Dispatchers.IO) {
                    GpuPreference.save()
                    // The Sound Output list, ready before it is first asked for.
                    it.audioOutputs()
                }
                com.ozyern.exhale.desktop.player.Downloads.start()
                com.ozyern.exhale.desktop.integrations.SoundChemCloud.start(scope)
                // The phone's Wi-Fi link: always listening, so a paired phone connects by itself.
                com.ozyern.exhale.desktop.integrations.DesktopConnect.start(it, scope)
                // Listen Together rooms, shared with the Android app.
                com.ozyern.exhale.desktop.integrations.DesktopListenTogether.attach(it, scope)
            }
        }
        DisposableEffect(Unit) {
            onDispose {
                LaunchWindow.close()
                player?.getOrNull()?.close()
                playerScope.cancel()
                DiscordPresence.close()
                com.ozyern.exhale.desktop.integrations.SoundChemCloud.finish()
            }
        }
        val settings by AppSettings.state.collectAsState()
        val artworkSeed by ThemeSeed.artwork.collectAsState()
        val windowState = rememberWindowState(
            position = LaunchWindow.bounds.let { androidx.compose.ui.window.WindowPosition(it.x.dp, it.y.dp) },
            width = LaunchWindow.bounds.width.dp,
            height = LaunchWindow.bounds.height.dp,
        )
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
        // The icon beside the clock takes a quarter of a second to make, so it comes after the window.
        if ((settings.trayIcon && settled) || !windowVisible) {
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
            icon = if (settings.signature === FruitcakeSignature) fruitcakeIcon else appIcon,
            state = windowState,
            focusable = com.ozyern.exhale.desktop.ui.Bench.aside == null,
            // Windows' title bar is replaced by Exhale's own; see WindowChrome.
            undecorated = !WindowChrome.nativeSupported,
            onPreviewKeyEvent = {
                com.ozyern.exhale.desktop.ui.UiMotion.touched()
                AppShortcuts.dispatch(it)
            },
            // After the focused field has had its say: Space belongs to whatever is being typed into.
            onKeyEvent = { AppShortcuts.dispatchPlain(it) },
        ) {
            window.minimumSize = java.awt.Dimension(960, 640)
            androidx.compose.runtime.remember(window) { HiddenPaint.install(window) }
            StartupTrace.mark("window composed")
            LaunchedEffect(Unit) { androidx.compose.runtime.withFrameNanos { StartupTrace.mark("first frame") } }

            if (settled) player?.getOrNull()?.let { TaskbarControls(it, window) }

            // The tray, the mini player or another start of Exhale asked for this window: show it,
            // restore it, bring it forward.
            LaunchedEffect(Unit) {
                SingleInstance.showRequests.collect { requests ->
                    if (requests == 0) return@collect
                    windowVisible = true
                    windowState.isMinimized = false
                    // Windows only lets the app in front hand focus on, so a window asked from outside
                    // would just flash in the taskbar. Pinned on top for a moment, it really comes forward.
                    window.isAlwaysOnTop = true
                    window.toFront()
                    window.requestFocus()
                    window.isAlwaysOnTop = false
                }
            }

            // Join Windows' media list, so Exhale appears in the quick settings panel and the keyboard's
            // media keys reach it from any window. Needs the window itself, which only exists here.
            LaunchedEffect(player) {
                val playing = player?.getOrNull() ?: return@LaunchedEffect
                // A bench run out of sight leaves the media keys to whatever is really playing.
                if (com.ozyern.exhale.desktop.ui.Bench.aside != null) return@LaunchedEffect
                EarlyStart.awaitSettled()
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

            com.ozyern.exhale.desktop.ui.BenchAction("maximize") { if (!com.ozyern.exhale.desktop.ui.Bench.grow(window)) WindowChrome.sysCommand(window, WindowChrome.ScMaximize) }
            com.ozyern.exhale.desktop.ui.BenchAction("restore") { if (!com.ozyern.exhale.desktop.ui.Bench.shrink(window)) WindowChrome.sysCommand(window, WindowChrome.ScRestore) }
            val away = remember { com.ozyern.exhale.desktop.ui.WindowAway { !windowVisible || windowState.isMinimized } }
            val handle = remember(window) { { runCatching { com.sun.jna.Native.getComponentID(window) }.getOrNull() } }
            MemoryShed.WhileAway(!windowVisible || windowState.isMinimized)
            CompositionLocalProvider(
                LocalWindowState provides windowState,
                LocalTitleBarHeight provides TitleBarHeight,
                com.ozyern.exhale.desktop.ui.LocalWindowAway provides away,
                com.ozyern.exhale.desktop.ui.LocalWindowHandle provides handle,
                com.ozyern.exhale.desktop.ui.player.LocalMixing provides (player?.getOrNull()?.mixing ?: com.ozyern.exhale.desktop.ui.player.NoMixing),
            ) {
                ExhaleTheme(settings, artworkSeed) {
                    val ground = MaterialTheme.colorScheme.background
                    LaunchedEffect(ground) { window.groundColor(java.awt.Color(ground.toArgb())) }
                    // Surface rather than a background modifier: it also sets LocalContentColor,
                    // without which any Text that doesn't pass a colour renders black.
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize()) {
                            player?.fold(
                                onSuccess = { com.ozyern.exhale.desktop.ui.glass.GlassHost { ExhaleApp(it) } },
                                onFailure = { error ->
                                    PlayerUnavailable(error)
                                    LaunchedEffect(Unit) {
                                        EarlyStart.ready()
                                        EarlyStart.shellDrawn()
                                    }
                                },
                            )
                            LaunchSplash(window)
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

/** What's already there, without waiting: the engine is usually up before the window is. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private fun <T> CompletableDeferred<T>.completedOrNull(): T? = if (isCompleted) getCompleted() else null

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
