package com.ozyern.exhale.utils

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select

/**
 * Tries [entries] in order until one of them answers. An entry that is still thinking after its
 * [headStartMs] is joined by the next rather than waited for, and one that fails makes room at once.
 * The first answer wins and the rest are cancelled; null when none has one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun <T, R : Any> raceInOrder(
    entries: List<T>,
    headStartMs: (T) -> Long,
    maxParallel: Int = 3,
    attempt: suspend (T) -> R?,
): R? = coroutineScope {
    class Outcome(val value: R?)

    val outcomes = Channel<Outcome>(Channel.UNLIMITED)
    val waiting = ArrayDeque(entries)
    var running = 0
    var patienceMs = 0L

    fun startNext() {
        val entry = waiting.removeFirst()
        patienceMs = headStartMs(entry)
        running++
        launch { outcomes.send(Outcome(attempt(entry))) }
    }

    while (running > 0 || waiting.isNotEmpty()) {
        if (running == 0) startNext()
        val outcome = select {
            outcomes.onReceive { it }
            if (waiting.isNotEmpty() && running < maxParallel) onTimeout(patienceMs) { null }
        }
        if (outcome == null) {
            startNext()
            continue
        }
        running--
        if (outcome.value != null) {
            coroutineContext.cancelChildren()
            return@coroutineScope outcome.value
        }
        if (waiting.isNotEmpty()) startNext()
    }
    null
}
