/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.settings

import androidx.compose.ui.graphics.Color

/**
 * The colour each settings page wears, the same in every theme: a page is recognised by its hue the way
 * it is in a phone's own settings, so these are fixed and vivid rather than taken from the accent.
 */
internal fun categoryHue(id: String): Color? = when (id) {
    "account" -> Color(0xFF3D8BFF)
    "appearance" -> Color(0xFFFF8A3D)
    "player" -> Color(0xFF34C759)
    "lyrics" -> Color(0xFFB45CF0)
    "content" -> Color(0xFF22A6F2)
    "privacy" -> Color(0xFFFFA020)
    "storage" -> Color(0xFF1FC8B4)
    "backup" -> Color(0xFF4C7DFF)
    "integrations" -> Color(0xFF6E7BFF)
    "shortcuts" -> Color(0xFF8C94A6)
    "updates" -> Color(0xFFFF5C6C)
    "about" -> Color(0xFF9AA3B5)
    else -> null
}
