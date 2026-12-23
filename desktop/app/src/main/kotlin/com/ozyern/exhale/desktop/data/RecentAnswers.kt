/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.data

/** The last [size] answers, each kept for [lifeMs]: going back over a search asks nothing twice. */
class RecentAnswers<V : Any>(private val size: Int = 48, private val lifeMs: Long = 5 * 60_000L, private val now: () -> Long = System::currentTimeMillis) {
    private class Kept<V>(val value: V, val at: Long)

    private val kept = object : LinkedHashMap<String, Kept<V>>(size, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Kept<V>>) = size > this@RecentAnswers.size
    }

    @Synchronized
    operator fun get(key: String): V? {
        val found = kept[key] ?: return null
        if (now() - found.at <= lifeMs) return found.value
        kept.remove(key)
        return null
    }

    @Synchronized
    operator fun set(key: String, value: V) {
        kept[key] = Kept(value, now())
    }

    inline fun getOrAsk(key: String, ask: () -> V?): V? = get(key) ?: ask()?.also { set(key, it) }
}
