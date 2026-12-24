/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.lang.management.ManagementFactory
import java.util.concurrent.TimeUnit

/**
 * How much drawing this PC can take. Full is everything: live glass that bends what's behind it,
 * moving artwork, the blur under the sidebar. Lite keeps the look — the same panes, now plain frosted
 * plates — but nothing is re-recorded or re-blurred every frame, which is what an older integrated
 * GPU can't keep up with.
 *
 * Settings → Appearance → Graphics picks Full or Lite; Auto (the default) judges the PC once, on its
 * first launch, from its graphics chip, memory and cores, and remembers the verdict.
 */
object Graphics {
    /** What Auto decided for this PC; Full until the first check has run. */
    var detectedLite by mutableStateOf(DesktopPrefs.raw("graphics_detected_lite") == "true")
        private set

    /** The graphics chip the check found, for Settings to show. */
    var detectedGpu by mutableStateOf(DesktopPrefs.raw("graphics_detected_gpu"))
        private set

    /** True when drawing should be kept cheap. Read in composition, so a change restyles the app. */
    val lite: Boolean
        // EXHALE_GRAPHICS=LITE or FULL overrides the setting, for measuring one against the other.
        get() = when (System.getenv("EXHALE_GRAPHICS")?.uppercase() ?: AppSettings.current.graphics) {
            "FULL" -> false
            "LITE" -> true
            else -> detectedLite
        }

    /**
     * Physical memory in GB, or null where the JVM can't say. Throwables are caught, not just
     * exceptions: a runtime without the jdk.management module throws NoClassDefFoundError here, and
     * Main.kt reads this while building the image loader — one escape and no artwork loads at all.
     */
    val memoryGb: Long? by lazy {
        try {
            (ManagementFactory.getOperatingSystemMXBean() as? com.sun.management.OperatingSystemMXBean)
                ?.totalMemorySize?.div(1024L * 1024 * 1024)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Judges the PC, once: Windows is asked for its graphics chips (about a second, off the UI thread),
     * the rest comes from the JVM. Later launches reuse the stored verdict.
     */
    fun detectOnce() {
        // Judged for the integrated chip: verdicts from when Exhale drew on the graphics card don't hold.
        if (DesktopPrefs.raw("graphics_detected_lite") != null && DesktopPrefs.raw("graphics_detected_for") == DrawnOn) return
        Thread({
            val gpus = runCatching { videoControllers() }.getOrDefault(emptyList())
            val cores = Runtime.getRuntime().availableProcessors()
            val lite = judge(gpus, cores, memoryGb)
            detectedGpu = gpus.joinToString(", ").ifBlank { null }
            detectedLite = lite
            DesktopPrefs.putAll(mapOf("graphics_detected_lite" to lite.toString(), "graphics_detected_gpu" to detectedGpu, "graphics_detected_for" to DrawnOn))
        }, "exhale-graphics-check").apply { isDaemon = true }.start()
    }

    /**
     * Lite for a PC with little memory or few cores, or whose integrated chip is an older one: Intel HD
     * and UHD Graphics, AMD's Vega and R-series APUs, or no real driver at all. Exhale draws on the
     * integrated chip even beside a graphics card (see Main.kt), so a card only counts when it's alone.
     */
    internal fun judge(gpus: List<String>, cores: Int, memoryGb: Long?): Boolean {
        if (cores <= 4) return true
        if (memoryGb != null && memoryGb < 8) return true
        if (gpus.isEmpty()) return false
        return gpus.filterNot(::isCard).ifEmpty { return false }.all { gpu ->
            val g = gpu.lowercase()
            "basic display" in g || "basic render" in g ||
                "hd graphics" in g || "uhd graphics" in g ||
                "vega" in g || Regex("radeon\\(tm\\) r\\d|radeon r\\d").containsMatchIn(g)
        }
    }

    /** A graphics card of its own, rather than one inside the processor. */
    private fun isCard(gpu: String): Boolean {
        val g = gpu.lowercase()
        return "nvidia" in g || "geforce" in g || "quadro" in g || "radeon rx" in g || "radeon pro" in g || "arc(tm) a" in g || "arc a" in g
    }

    /** The chip beside a graphics card, for whatever has to be told by name which to use; null with only one kind. */
    val integratedGpu: String?
        get() {
            val gpus = detectedGpu?.split(", ").orEmpty()
            return if (gpus.any(::isCard)) gpus.firstOrNull { !isCard(it) && !it.contains("basic", ignoreCase = true) } else null
        }

    private const val DrawnOn = "integrated"

    private fun videoControllers(): List<String> {
        val process = ProcessBuilder(
            "powershell", "-NoProfile", "-NonInteractive", "-Command",
            "(Get-CimInstance Win32_VideoController).Name",
        ).redirectErrorStream(true).start()
        // Waited on first: reading first blocked until PowerShell exited, so a hung one was never cut
        // off. A few lines of chip names can't fill the pipe meanwhile.
        if (!process.waitFor(8, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return emptyList()
        }
        val out = process.inputStream.bufferedReader().readText()
        return out.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }
}
