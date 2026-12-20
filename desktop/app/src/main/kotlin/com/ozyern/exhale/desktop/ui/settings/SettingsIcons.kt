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
    "general", "account" -> Color(0xFF8C94A6)
    "audio" -> Color(0xFF34C759)
    "playback" -> Color(0xFFFF453A)
    "video" -> Color(0xFF5E5CE6)
    "stage" -> Color(0xFFE0479E)
    "sources" -> Color(0xFFF2A33A)
    "devices" -> Color(0xFF30B0C7)
    "listen_together" -> Color(0xFF3D8BFF)
    "performance" -> Color(0xFF5AB55E)
    "equalizer" -> Color(0xFF34C759)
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
