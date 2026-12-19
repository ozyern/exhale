/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.lyricsflow

/**
 * Whether a plain lyric line is one of Genius's section markers — `[Chorus]`,
 * `[Verse 2: Artist]` — rather than words to sing.
 */
fun isGeniusSectionHeader(text: String): Boolean {
    val trimmed = text.trim()
    return trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length in 3..60
}
