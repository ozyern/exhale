/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import java.io.File
import java.lang.management.ManagementFactory
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.system.exitProcess

/**
 * Where launch time goes, measured from the moment Windows started the process (the JVM's own start
 * time), not from main(): the runtime coming up is part of what the listener waits through.
 *
 * Every mark is one line in the log ("Exhale startup: +412 ms window shown"). EXHALE_STARTUP_OUT=<file>
 * also writes them to a file, and EXHALE_STARTUP_EXIT=1 quits once Home has content, so cold starts
 * can be timed one after another by a script without anyone clicking.
 */
object StartupTrace {
    private val processStart: Long = runCatching { ManagementFactory.getRuntimeMXBean().startTime }.getOrDefault(System.currentTimeMillis())
    private val marks = ConcurrentLinkedQueue<Pair<String, Long>>()
    private val seen = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val exitWhenReady = System.getenv("EXHALE_STARTUP_EXIT") == "1"

    /** Milliseconds since the process started. */
    fun now(): Long = System.currentTimeMillis() - processStart

    /** Records [name] the first time it happens; later calls are ignored, so a mark can sit in a recomposing body. */
    fun mark(name: String) {
        if (!seen.add(name)) return
        val at = now()
        marks += name to at
        println("Exhale startup: +$at ms $name")
        if (name == READY) finish()
    }

    /** Runs [block], logging how long it took under [name]. */
    inline fun <T> timed(name: String, block: () -> T): T {
        val started = System.nanoTime()
        try {
            return block()
        } finally {
            println("Exhale startup:   $name took ${(System.nanoTime() - started) / 1_000_000} ms")
        }
    }

    private fun finish() {
        System.getenv("EXHALE_STARTUP_OUT")?.let { path ->
            runCatching { File(path).appendText(marks.joinToString(",", postfix = "\n") { "${it.first}=${it.second}" }) }
        }
        if (exitWhenReady) {
            // A moment for the frame that drew it to reach the screen, then out.
            Thread {
                Thread.sleep(1_500)
                exitProcess(0)
            }.apply { isDaemon = true }.start()
        }
    }

    const val READY = "home content shown"
}
