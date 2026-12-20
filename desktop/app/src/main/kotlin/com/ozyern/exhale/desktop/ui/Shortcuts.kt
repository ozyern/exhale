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
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.ozyern.exhale.desktop.data.AppSettings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.ui.glass.GlassSheet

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
        (Chord.of(event) in KeyMap.keys(Command.ShowKeys)).also { if (it && event.type == KeyEventType.KeyDown) onDismiss() }
    },
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 26.dp)) {
        Text("Keyboard shortcuts", fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 14.dp))
        val settings by AppSettings.state.collectAsState()
        val groups = remember(settings.keyMap) { KeyScope.entries.associateWith { scope -> Command.entries.filter { it.scope == scope && KeyMap.keys(it).isNotEmpty() } } }
        val anywhere = groups.getValue(KeyScope.Anywhere)
        Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
            Column(Modifier.weight(1f)) { Keys(KeyScope.Anywhere.title, anywhere.take(19)) }
            Column(Modifier.weight(1f)) {
                Keys("", anywhere.drop(19))
                Keys(KeyScope.Player.title, groups.getValue(KeyScope.Player))
                Keys(KeyScope.Video.title, groups.getValue(KeyScope.Video))
            }
        }
    }
}

@Composable
private fun Keys(title: String, commands: List<Command>) {
    if (title.isNotEmpty()) Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = OptionsMenuStyle.SecondaryLabel, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)) else Box(Modifier.height(30.dp))
    commands.forEach { command ->
        Row(Modifier.fillMaxWidth().height(31.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(command.label, style = LocalTextStyle.current.merge(OptionsMenuStyle.RowText), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { KeyMap.keys(command).first().caps.forEach { Keycap(it) } }
        }
    }
}
