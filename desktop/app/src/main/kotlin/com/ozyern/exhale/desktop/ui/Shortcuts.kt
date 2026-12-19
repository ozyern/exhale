/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.ui.glass.GlassSheet

/** Every key Exhale answers to: the Settings page and the Ctrl+/ sheet both read these. */
internal val AnywhereShortcuts = listOf(
    "Quick search" to listOf("Ctrl", "K"),
    "Search page" to listOf("Ctrl", "F"),
    "Play or pause" to listOf("Space"),
    "Next / previous song" to listOf("N", "P"),
    "Seek back / forward" to listOf("←", "→"),
    "Volume up / down" to listOf("+", "−"),
    "Mute" to listOf("M"),
    "Shuffle" to listOf("S"),
    "Open lyrics" to listOf("L"),
    "Up next" to listOf("Q"),
    "Mini player" to listOf("Ctrl", "M"),
    "Show or hide the sidebar" to listOf("Ctrl", "Alt", "S"),
    "Full screen window" to listOf("F11"),
    "This list" to listOf("Ctrl", "/"),
)

internal val PlayerShortcuts = listOf(
    "Play or pause" to listOf("Space"),
    "Seek back / forward" to listOf("←", "→"),
    "Lyrics" to listOf("L"),
    "Full-screen lyrics" to listOf("F"),
    "Up next" to listOf("Q"),
    "Lyrics earlier / later" to listOf("[", "]"),
    "Reset this song's lyric timing" to listOf("\\"),
    "Close" to listOf("Esc"),
)

@Composable
internal fun Keycap(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = Color.White.copy(alpha = 0.92f),
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(0.7.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f))), RoundedCornerShape(7.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Ctrl+/: the keys, over whatever page is open. */
@Composable
internal fun ShortcutsSheet(open: Boolean, onDismiss: () -> Unit) = GlassSheet(
    open = open,
    width = 760.dp,
    onDismiss = onDismiss,
    onKey = { event ->
        (event.isCtrlPressed && event.key == Key.Slash).also { if (it && event.type == KeyEventType.KeyDown) onDismiss() }
    },
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 26.dp)) {
        Text("Keyboard shortcuts", fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
            Keys("Anywhere", AnywhereShortcuts, Modifier.weight(1f))
            Keys("In the player", PlayerShortcuts, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Keys(title: String, keys: List<Pair<String, List<String>>>, modifier: Modifier) {
    Column(modifier) {
        Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = OptionsMenuStyle.SecondaryLabel, modifier = Modifier.padding(bottom = 4.dp))
        keys.forEach { (action, caps) ->
            Row(Modifier.fillMaxWidth().height(33.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(action, style = LocalTextStyle.current.merge(OptionsMenuStyle.RowText), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { caps.forEach { Keycap(it) } }
            }
        }
    }
}
