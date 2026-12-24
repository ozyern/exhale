/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.ui.glass.GlassDial
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.system.exitProcess

/**
 * EXHALE_BENCH=1: a self-driving run through the app that records how long every frame took, then
 * writes a report and quits. No input is simulated — the app scrolls its own lists and opens its own
 * pages — so it measures exactly what a listener would see, and nothing else on the PC is touched.
 * The report goes to EXHALE_BENCH_OUT, or exhale-bench.txt in the temp folder.
 */
object Bench {
    val enabled: Boolean = System.getenv("EXHALE_BENCH") == "1"

    /**
     * EXHALE_BENCH_OFF=glass,backdrop,shadow,shared,tilt,fluid switches single effects off for a run,
     * to see what each one costs. Empty (the default) leaves everything as the listener has it.
     */
    private val disabled: Set<String> = (System.getenv("EXHALE_BENCH_OFF") ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun off(effect: String): Boolean = effect in disabled

    /**
     * EXHALE_AT=-4000,0 opens the window there instead of in the middle of the screen, and it never takes the
     * keyboard: a run out of sight of whoever is using the PC.
     */
    val aside: java.awt.Point? = System.getenv("EXHALE_AT")?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 }?.let { java.awt.Point(it[0], it[1]) }

    private var small: java.awt.Rectangle? = null

    /** The size of a maximized window, for one put aside: really maximizing it would bring it onto the screen. */
    fun grow(window: java.awt.Window): Boolean {
        val at = aside ?: return false
        if (small == null) small = window.bounds
        window.bounds = java.awt.Rectangle(at, window.toolkit.screenSize)
        return true
    }

    fun shrink(window: java.awt.Window): Boolean {
        if (aside == null) return false
        small?.let { window.bounds = it }
        small = null
        return true
    }

    internal var furthest = 0
    @Volatile var homeList: LazyListState? = null
    @Volatile var pageList: LazyListState? = null

    /** What the screens on show let the bench do to them, by name. */
    internal val actions = java.util.concurrent.ConcurrentHashMap<String, () -> Unit>()

    class Phase(val name: String) {
        val frames = ArrayList<Float>()

        /** Processor time the interface's thread spent on it. */
        var uiMs = 0f
    }
}

/** Lets the bench find a scrolling list. Does nothing unless the bench is running. */
@Composable
fun BenchList(state: LazyListState, home: Boolean) {
    if (!Bench.enabled) return
    DisposableEffect(state) {
        if (home) Bench.homeList = state else Bench.pageList = state
        onDispose {
            if (home && Bench.homeList === state) Bench.homeList = null
            if (!home && Bench.pageList === state) Bench.pageList = null
        }
    }
}

/** Lets the bench press a button: a menu, a panel of the player, the window's own. Nothing unless it is running. */
@Composable
fun BenchAction(name: String, act: () -> Unit) {
    if (!Bench.enabled) return
    val latest by rememberUpdatedState(act)
    DisposableEffect(name) {
        Bench.actions[name] = { latest() }
        onDispose { Bench.actions.remove(name) }
    }
}

@Composable
fun BenchRunner(openArtist: () -> Unit, back: () -> Unit, openPlayer: () -> Unit, closePlayer: () -> Unit, pages: List<Pair<String, () -> Unit>> = emptyList()) {
    if (!Bench.enabled) return
    LaunchedEffect(Unit) {
        val phases = ArrayList<Bench.Phase>()

        suspend fun measure(name: String, block: suspend () -> Unit) {
            val phase = Bench.Phase(name)
            // Put away by something else on the PC, the window draws nothing and the run is worth nothing.
            java.awt.Window.getWindows().filterIsInstance<androidx.compose.ui.awt.ComposeWindow>().firstOrNull { it.isMinimized }?.let {
                println("BENCH-MINIMISED before $name")
                it.isMinimized = false
                delay(900)
            }
            println("BENCH-PHASE $name ${System.currentTimeMillis()}")
            phases += phase
            val cpu = java.lang.management.ManagementFactory.getThreadMXBean()
            val before = cpu.currentThreadCpuTime
            coroutineScope {
                val recorder = launch {
                    var last = -1L
                    while (isActive) {
                        withFrameNanos { now ->
                            Bench.homeList?.let { Bench.furthest = maxOf(Bench.furthest, it.firstVisibleItemIndex) }
                            if (last > 0) {
                                val ms = (now - last) / 1_000_000f
                                phase.frames += ms
                                // Long frames, with the wall clock, to line up against a flight recording.
                                if (ms > 30f) println("BENCH-LONG $name %.1f ms at %d".format(ms, System.currentTimeMillis()))
                            }
                            last = now
                        }
                    }
                }
                block()
                recorder.cancel()
            }
            phase.uiMs = (cpu.currentThreadCpuTime - before) / 1_000_000f
        }

        suspend fun scroll(state: LazyListState?, distance: Float) {
            state ?: return
            state.animateScrollBy(distance, tween(2_200, easing = LinearEasing))
            state.animateScrollBy(-distance, tween(2_200, easing = LinearEasing))
        }

        // The wheel turned over the middle of the page, as a hand turns it: a run of notches one way, then back.
        suspend fun wheel(notches: Int, gapMs: Long) {
            val window = java.awt.Window.getWindows().firstOrNull { it is androidx.compose.ui.awt.ComposeWindow && it.isShowing } ?: return
            val x = (window.width * 0.62f).toInt()
            val y = (window.height * 0.5f).toInt()
            val target = javax.swing.SwingUtilities.getDeepestComponentAt(window, x, y) ?: return
            val at = javax.swing.SwingUtilities.convertPoint(window, x, y, target)
            for (way in listOf(1, -1)) {
                repeat(notches) {
                    // Queued as Windows' own are: handled from in here, it would run Compose inside itself.
                    java.awt.Toolkit.getDefaultToolkit().systemEventQueue.postEvent(
                        java.awt.event.MouseWheelEvent(
                            target, java.awt.event.MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0, at.x, at.y, 0, 0, 0, false,
                            java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, way, way.toDouble(),
                        ),
                    )
                    delay(gapMs)
                }
                delay(500)
            }
        }

        // Home's feed and the artwork arrive; the page run also waits out the warm-up of the heavier pages.
        delay(when (System.getenv("EXHALE_BENCH_MODE")) { "pages" -> 30_000L; "scroll" -> 9_000L; else -> 16_000L })
        if (System.getenv("EXHALE_BENCH_MODE") == "pages") {
            // Every sidebar page twice over: the first visit builds it, the second shows what a return costs.
            measure("idle, Home on screen") { delay(2_000) }
            repeat(2) { round ->
                for ((name, open) in pages) measure("$name #${round + 1}") { open(); delay(1_200) }
            }
            writeReport(phases)
        }
        if (System.getenv("EXHALE_BENCH_MODE") == "scroll") {
            if (Bench.aside == null) java.awt.Window.getWindows().firstOrNull { it is androidx.compose.ui.awt.ComposeWindow && it.isShowing }?.isAlwaysOnTop = true
            Bench.actions["search sample"]?.invoke()
            delay(3_000)
            // EXHALE_BENCH_PAGES=Home,Songs keeps to those: a shorter run, for comparing one effect with another.
            val wanted = System.getenv("EXHALE_BENCH_PAGES")?.split(',')?.toSet() ?: setOf("Home", "Search", "Settings", "Songs")
            for ((name, open) in pages.filter { it.first in wanted }) {
                open()
                delay(2_500)
                // Once unmeasured, so covers met for the first time don't count against either build.
                wheel(24, 45)
                measure("$name at rest") { delay(1_200) }
                measure("$name scrolled") { wheel(32, 45) }
                measure("$name flung") { wheel(44, 16) }
                // A feed that came back short has less to draw: two runs only compare over the same page.
                if (name == "Home") Bench.homeList?.layoutInfo?.let { println("BENCH-HOME ${it.totalItemsCount} shelves, reached ${Bench.furthest}") }
            }
            writeReport(phases)
        }
        if (System.getenv("EXHALE_BENCH_MODE") == "record") {
            // Everything a listener can open, once, at both sizes of the window: what the installer's build
            // records its classes and shaders from, so that none of it is a first time on their PC.
            suspend fun press(name: String, wait: Long = 700) = measure(name) { Bench.actions[name]?.invoke(); delay(wait) }
            suspend fun tour() {
                repeat(2) { press("more"); press("more"); press("output"); press("output") }
                for ((name, open) in pages) measure(name) { open(); delay(1_200) }
                pages.first().second()
                delay(900)
                measure("scroll Home") { scroll(Bench.homeList, 3_000f) }
                measure("artist") { openArtist(); delay(2_500); scroll(Bench.pageList, 2_000f); back(); delay(900) }
                measure("player") { openPlayer(); delay(1_600) }
                repeat(2) { press("player output"); press("player output"); press("player more"); press("player more") }
                for (panel in listOf("player lyrics", "player queue", "player artist", "player artist", "player immersive")) press(panel, 1_500)
                measure("close the player") { closePlayer(); delay(1_300) }
            }
            // A song on, for the covers, the player and its lyrics; and an artist to open, the song's own.
            press("play", 8_000)
            tour()
            // Doomsday's hall and steel are drawn by shaders of their own.
            press("doomsday", 2_500)
            tour()
            press("maximize", 1_500)
            tour()
            press("doomsday", 2_500)
            tour()
            // Fruitcake's metal, snow and knitted ground too, at this size and then the smaller one.
            press("fruitcake", 2_500)
            tour()
            press("restore", 1_500)
            for ((name, open) in pages) measure(name) { open(); delay(1_200) }
            press("fruitcake", 1_500)
            press("maximize", 1_500)
            // Each width of blur is a shader of its own: the whole of the Clear to Tinted slider.
            val dial = GlassDial.intensity
            press("more")
            measure("glass slider") { for (i in 0..40) { GlassDial.preview(i / 40f); delay(70) } }
            GlassDial.preview(dial)
            press("more")
            repeat(2) { press("restore", 1_200); press("maximize", 1_200) }
            press("restore", 1_200)
            writeReport(phases)
        }
        if (System.getenv("EXHALE_BENCH_MODE") == "immersive") {
            measure("play") { Bench.actions["play"]?.invoke(); delay(6_000) }
            measure("open the player") { openPlayer(); delay(1_600) }
            measure("into the stage") { Bench.actions["player immersive"]?.invoke(); delay(2_000) }
            repeat(4) { measure("stage #${it + 1}") { delay(10_000) } }
            measure("out of the stage") { Bench.actions["player immersive"]?.invoke(); delay(2_000) }
            measure("player after it") { delay(3_000) }
            writeReport(phases)
        }
        if (System.getenv("EXHALE_BENCH_MODE") == "vinyl") {
            // The record deck with the restored queue on it: turning, stopped, put away, and on pure black. At rest
            // nothing may ask for frames, so those stretches are timed by the processor alone.
            suspend fun press(name: String, wait: Long) { Bench.actions[name]?.invoke(); delay(wait) }
            suspend fun rest(name: String, ms: Long) {
                val os = java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean
                println("BENCH-REST $name")
                val before = os.processCpuTime
                delay(ms)
                println("BENCH-CPU $name %.2f%% of one core".format((os.processCpuTime - before) / 10_000.0 / ms))
            }
            val window = java.awt.Window.getWindows().firstOrNull { it is androidx.compose.ui.awt.ComposeWindow && it.isShowing } as? androidx.compose.ui.awt.ComposeWindow
            openPlayer()
            delay(3_000)
            press("player pause", 9_000)
            measure("deck and notes") { delay(8_000) }
            press("player lyrics", 1_500)
            measure("deck alone") { delay(6_000) }
            press("player lyrics", 1_500)
            rest("playing", 5_000)
            println("BENCH-REST pure black")
            AppSettings.update { it.copy(pureBlack = true) }
            delay(3_500)
            AppSettings.update { it.copy(pureBlack = false) }
            println("BENCH-REST stopping")
            press("player pause", 9_000)
            rest("paused", 6_000)
            press("player pause", 3_000)
            // Last: a window brought back from the taskbar would come up in front of whoever is using the PC.
            window?.isMinimized = true
            delay(2_500)
            rest("playing, minimised", 6_000)
            press("player pause", 6_000)
            rest("paused, minimised", 5_000)
            writeReport(phases)
        }
        if (System.getenv("EXHALE_BENCH_MODE") == "vinyl sizes") {
            // The same deck in the smallest window, with its notes and alone, then filling the stage, then stacked in a tall window.
            val window = java.awt.Window.getWindows().firstOrNull { it is androidx.compose.ui.awt.ComposeWindow && it.isShowing }
            AppSettings.update { it.copy(stageStyle = "ESPRESSO_VINYL") }
            openPlayer()
            delay(2_000)
            Bench.actions["player pause"]?.invoke()
            window?.let { it.size = it.minimumSize }
            delay(6_000)
            measure("small, notes") { delay(4_000) }
            Bench.actions["player lyrics"]?.invoke()
            delay(1_500)
            measure("small, alone") { delay(4_000) }
            Bench.actions["player immersive"]?.invoke()
            delay(2_000)
            measure("stage") { delay(5_000) }
            Bench.actions["player immersive"]?.invoke()
            window?.let { it.setSize(it.minimumSize.width, it.minimumSize.width * 5 / 4) }
            delay(2_500)
            measure("tall, alone") { delay(4_000) }
            Bench.actions["player lyrics"]?.invoke()
            delay(1_500)
            measure("tall, notes") { delay(4_000) }
            writeReport(phases)
        }
        if (System.getenv("EXHALE_BENCH_MODE") == "watch") {
            // A song seen as well as heard: its picture, the controls over it, the small window and back.
            suspend fun run(name: String, wait: Long, act: () -> Unit) = measure(name) { act(); delay(wait) }
            fun command(command: Command) { AppShortcuts.run?.invoke(command) }
            run("play", 7_000) { Bench.actions["play"]?.invoke() }
            run("to the picture", 14_000) { command(Command.WatchVideo) }
            run("picture settings", 2_000) { Bench.actions["video sheet"]?.invoke() }
            run("settings away", 4_500) { Bench.actions["video sheet"]?.invoke() }
            run("maximize", 3_000) { Bench.actions["maximize"]?.invoke() }
            run("restore", 2_500) { Bench.actions["restore"]?.invoke() }
            run("full screen", 4_000) { command(Command.Fullscreen) }
            run("out of it", 2_500) { command(Command.Fullscreen) }
            run("small window", 8_000) { com.ozyern.exhale.desktop.ui.player.VideoPip.open = true }
            run("back from it", 8_000) { com.ozyern.exhale.desktop.ui.player.VideoPip.open = false }
            run("to the song", 4_000) { command(Command.WatchVideo) }
            run("close the player", 2_000) { closePlayer() }
            run("settings", 3_000) { command(Command.OpenSettings) }
            repeat(3) {
                run("maximize settings #${it + 1}", 1_200) { Bench.actions["maximize"]?.invoke() }
                run("restore settings #${it + 1}", 1_200) { Bench.actions["restore"]?.invoke() }
            }
            writeReport(phases)
        }
        if (System.getenv("EXHALE_BENCH_MODE") == "player") {
            // Just the dock-to-player animation, three times over, so a first-open hitch and the steady
            // state can be told apart.
            measure("idle, Home on screen") { delay(2_000) }
            repeat(3) { round ->
                measure("open the player #${round + 1}") { openPlayer(); delay(1_300) }
                measure("player open #${round + 1}") { delay(1_500) }
                measure("close the player #${round + 1}") { closePlayer(); delay(1_300) }
                measure("home after close #${round + 1}") { delay(800) }
            }
            writeReport(phases)
        }
        measure("idle, Home on screen") { delay(3_000) }
        measure("scroll Home") { scroll(Bench.homeList, 5_000f) }
        measure("scroll Home again") { scroll(Bench.homeList, 5_000f) }
        measure("open an artist page") { openArtist(); delay(2_500) }
        measure("scroll the artist page") { scroll(Bench.pageList, 3_000f) }
        measure("back to Home") { back(); delay(1_500) }
        measure("open the player") { openPlayer(); delay(1_600) }
        measure("idle, player open") { delay(2_000) }
        measure("close the player") { closePlayer(); delay(1_600) }
        writeReport(phases)
    }
}

/** Frame percentiles per phase, to EXHALE_BENCH_OUT (or the temp folder); then the app quits. */
private fun writeReport(phases: List<Bench.Phase>) {
    val report = buildString {
        val idle = phases.first().frames.sorted()
        val vsync = idle.getOrElse(idle.size / 2) { 16.7f }
        appendLine("Exhale frame report · ${java.time.LocalDateTime.now()}")
        appendLine("off=${System.getenv("EXHALE_BENCH_OFF").orEmpty()} mode=${System.getenv("EXHALE_BENCH_MODE").orEmpty()}")
        appendLine("renderApi=${System.getProperty("skiko.renderApi")} gpu=${System.getProperty("skiko.directx.gpu.priority")} vsync≈%.2f ms (%.0f Hz)".format(vsync, 1000f / vsync))
        appendLine()
        appendLine("%-26s %6s %7s %7s %7s %7s %7s %7s %6s %7s %8s".format("phase", "frames", "fps", "1% low", "p50", "p95", "p99", "max", "janks", "dropped", "ui ms/f"))
        for (phase in phases) {
            val f = phase.frames.sorted()
            if (f.isEmpty()) {
                appendLine("%-26s (no frames)".format(phase.name))
                continue
            }
            fun pct(p: Float) = f[((f.size - 1) * p).toInt()]
            val fps = 1000f / (f.sum() / f.size)
            // A jank: a frame that took more than twice the display's own interval.
            val janks = f.count { it > vsync * 2.2f }
            val low = 1000f / f.takeLast((f.size / 100).coerceAtLeast(1)).average().toFloat()
            // Refreshes of the display that went by without a new picture.
            val dropped = f.sumOf { (Math.round(it / vsync) - 1).coerceAtLeast(0) }
            appendLine("%-26s %6d %7.1f %7.1f %7.2f %7.2f %7.2f %7.2f %6d %7d %8.2f".format(phase.name, f.size, fps, low, pct(0.5f), pct(0.95f), pct(0.99f), f.last(), janks, dropped, phase.uiMs / f.size))
        }
    }
    val out = System.getenv("EXHALE_BENCH_OUT")?.let(::File) ?: File(System.getProperty("java.io.tmpdir"), "exhale-bench.txt")
    out.writeText(report)
    println(report)
    exitProcess(0)
}
