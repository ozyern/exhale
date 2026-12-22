/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import com.ozyern.exhale.desktop.data.DesktopPrefs
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Every crash in one place, `%APPDATA%\Exhale\crashes`, newest ten kept.
 *
 * An exception nothing caught is written there as it happens. A crash inside native code takes the
 * whole process before any of this can run, so the runtime leaves its own report in the folder the app
 * was started from; the next launch moves those in beside the rest.
 */
object CrashLog {
    private const val Kept = 10
    private val dir: File get() = File(DesktopPrefs.dataDir, "crashes")
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    fun install() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(thread, error) }
            before?.uncaughtException(thread, error)
        }
        Thread(::gatherNative, "crash-log").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    private fun write(thread: Thread, error: Throwable) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }
        val text = buildString {
            appendLine("Exhale ${System.getProperty("exhale.version").orEmpty()}")
            appendLine("${System.getProperty("os.name")} ${System.getProperty("os.version")}, Java ${System.getProperty("java.version")}")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(trace)
        }
        dir.mkdirs()
        File(dir, "crash-${LocalDateTime.now().format(stamp)}.txt").writeText(text)
        prune()
    }

    private fun gatherNative() = runCatching {
        val launchedFrom = System.getProperty("jpackage.app-path")?.let { File(it).parentFile } ?: File(System.getProperty("user.dir"))
        val reports = launchedFrom.listFiles { f -> f.name.startsWith("hs_err_pid") && f.name.endsWith(".log") }.orEmpty()
        if (reports.isEmpty()) return@runCatching
        dir.mkdirs()
        for (report in reports) {
            val moved = File(dir, "native-${LocalDateTime.now().format(stamp)}-${report.name}")
            // The install folder can be read-only for this user; then the report is copied and left.
            if (!report.renameTo(moved)) runCatching { report.copyTo(moved, overwrite = true) }
        }
        prune()
    }

    private fun prune() {
        dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(Kept).forEach { it.delete() }
    }
}
