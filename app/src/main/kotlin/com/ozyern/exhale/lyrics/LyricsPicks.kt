/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.lyrics

import android.content.Context

/**
 * Songs whose lyrics the listener chose by hand: a source from the switcher, a search result or
 * their own edit. The automatic lookup leaves those alone until they ask for a refetch.
 */
class LyricsPicks(context: Context) {
    private val store = context.applicationContext.getSharedPreferences("lyrics_picks", Context.MODE_PRIVATE)

    fun pin(songId: String, provider: String) = store.edit().putString(songId, provider).apply()

    fun release(songId: String) = store.edit().remove(songId).apply()

    /** True while the stored lyrics are still the ones that were chosen. */
    fun holds(songId: String, storedProvider: String): Boolean = store.getString(songId, null) == storedProvider
}
