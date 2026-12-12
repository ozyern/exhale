/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.ui.component

import android.content.Context
import com.composables.sfsymbols.SfScale
import com.composables.sfsymbols.SfWeight
import java.io.File

/**
 * Decodes the SF Symbols the first screen draws off the main thread, while the rest of start-up
 * runs. The symbol library decodes its glyph data (Base64 blocks, inflated) the first time a glyph
 * is drawn, and at launch that decode was about a quarter of the main thread's work.
 *
 * Which symbols: each launch records the names [sf] resolves in its first seconds and saves them;
 * the next launch decodes that list. The library's caches are plain HashMaps, so the warm-up never
 * runs at the same time as the UI: [start] begins it in Application.onCreate and [await] waits for
 * it before the activity composes anything. Thread.join makes its writes visible to the main
 * thread. Past [AwaitBudgetMs] the warm-up stops after its current symbol, so it never holds the
 * launch back by much more than that.
 */
object SymbolWarmup {
    private const val FileName = "sf_startup_symbols.txt"
    private const val MaxNames = 96
    private const val AwaitBudgetMs = 700L

    @Volatile private var recording = true
    @Volatile private var stop = false
    private val seen = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    private var thread: Thread? = null

    /** Called by [sf] for every name it resolves. */
    fun record(name: String) {
        if (recording && seen.size < MaxNames) seen.add(name)
    }

    fun start(context: Context) {
        val file = File(context.filesDir, FileName)
        val names = runCatching { file.readLines() }.getOrNull()
            ?.map(String::trim)?.filter(String::isNotEmpty)?.take(MaxNames)
            ?: return
        if (names.isEmpty()) return
        thread = Thread({
            for (name in names) {
                if (stop) break
                runCatching {
                    val symbol = sf(name)
                    // SymbolIcon draws bold at the medium scale: the same glyph, decoded and cached.
                    symbol.bounds(SfWeight.Bold, SfScale.Medium)
                    symbol.layers
                }
            }
        }, "sf-warmup").apply {
            priority = Thread.NORM_PRIORITY
            start()
        }
    }

    /** On the main thread, before the first composition. */
    fun await() {
        val t = thread ?: return
        t.join(AwaitBudgetMs)
        if (t.isAlive) {
            stop = true
            t.join()
        }
        thread = null
    }

    /** Ends recording and saves this launch's list for the next one. */
    fun finishRecording(context: Context) {
        if (!recording) return
        recording = false
        val names = synchronized(seen) { seen.toList() }
        if (names.isEmpty()) return
        runCatching { File(context.filesDir, FileName).writeText(names.joinToString("\n")) }
    }
}
