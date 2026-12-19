/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.player

import com.ozyern.exhale.ui.component.popupStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.R
import com.ozyern.exhale.playback.SleepTimer
import com.ozyern.exhale.ui.component.DialogTitle
import com.ozyern.exhale.ui.component.GlassDialog
import com.ozyern.exhale.ui.component.WheelPicker
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.compat.LocalContentColor
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.compat.TextButton

private enum class SleepStep { Choose, Duration, Songs }

private const val MaxSongs = 99

/** Asks how to stop the music, by the clock or by the song, and sets [timer] going. */
@Composable
fun SleepTimerDialog(timer: SleepTimer, onDismiss: () -> Unit) {
    var step by remember { mutableStateOf(SleepStep.Choose) }
    when (step) {
        SleepStep.Choose -> ChooseDialog(
            timer = timer,
            onStep = { step = it },
            onDismiss = onDismiss,
        )
        SleepStep.Duration -> DurationDialog(
            onStart = { minutes ->
                timer.start(minutes)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
        SleepStep.Songs -> SongsDialog(
            onStart = { songs ->
                timer.startAfterSongs(songs)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun ChooseDialog(timer: SleepTimer, onStep: (SleepStep) -> Unit, onDismiss: () -> Unit) {
    GlassDialog(
        onDismissRequest = onDismiss,
        actions = {
            if (timer.isActive) {
                TextButton(onClick = { timer.clear(); onDismiss() }) { Text(stringResource(R.string.sleep_turn_off)) }
                TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) }
            } else {
                TextButton(
                    onClick = onDismiss,
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                        contentColor = com.ozyern.exhale.ui.ios.foundation.IosTheme.colors.systemRed,
                    ),
                ) { Text(stringResource(android.R.string.cancel)) }
            }
        },
    ) {
        Spacer(Modifier.height(18.dp))
        DialogTitle { Text(stringResource(R.string.sleep_timer)) }
        Spacer(Modifier.height(10.dp))
        ChoiceRow(R.string.sleep_after_duration, R.string.sleep_after_duration_detail) { onStep(SleepStep.Duration) }
        Hairline()
        ChoiceRow(R.string.sleep_after_songs, R.string.sleep_after_songs_detail) { onStep(SleepStep.Songs) }
        Hairline()
        ChoiceRow(R.string.sleep_end_of_song, R.string.sleep_end_of_song_detail) {
            timer.start(-1)
            onDismiss()
        }
    }
}

@Composable
private fun ChoiceRow(title: Int, detail: Int, onClick: () -> Unit) {
    val ink = LocalContentColor.current
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(stringResource(title), style = popupStyle(TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp)))
        Text(stringResource(detail), style = popupStyle(TextStyle(fontSize = 12.sp, lineHeight = 16.sp)), color = ink.copy(alpha = 0.6f))
    }
}

@Composable
private fun Hairline() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(0.75.dp).background(LocalContentColor.current.copy(alpha = 0.14f)))
}

@Composable
private fun DurationDialog(onStart: (minutes: Int) -> Unit, onDismiss: () -> Unit) {
    var hours by remember { mutableIntStateOf(0) }
    var minutes by remember { mutableIntStateOf(30) }
    val total = hours * 60 + minutes
    GlassDialog(
        onDismissRequest = onDismiss,
        actions = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            TextButton(onClick = { onStart(total) }, enabled = total > 0) { Text(stringResource(android.R.string.ok)) }
        },
    ) {
        val ink = LocalContentColor.current
        Spacer(Modifier.height(18.dp))
        DialogTitle { Text(stringResource(R.string.sleep_select_duration)) }
        Spacer(Modifier.height(6.dp))
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
            Box(Modifier.fillMaxWidth().height(34.dp).background(ink.copy(alpha = 0.1f), ContinuousRoundedRectangle(9.dp)))
            Row(verticalAlignment = Alignment.CenterVertically) {
                WheelPicker(24, hours, { hours = it }, Modifier.weight(1f)) { it.toString() }
                WheelUnit(R.string.sleep_hours)
                WheelPicker(60, minutes, { minutes = it }, Modifier.weight(1f)) { it.toString() }
                WheelUnit(R.string.sleep_minutes)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun WheelUnit(label: Int) {
    Text(stringResource(label), style = popupStyle(TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)), modifier = Modifier.padding(end = 10.dp))
}

@Composable
private fun SongsDialog(onStart: (songs: Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val songs = text.toIntOrNull()?.takeIf { it in 1..MaxSongs }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        focus.requestFocus()
    }
    GlassDialog(
        onDismissRequest = onDismiss,
        actions = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            TextButton(onClick = { songs?.let(onStart) }, enabled = songs != null) { Text(stringResource(android.R.string.ok)) }
        },
    ) {
        val ink = LocalContentColor.current
        val fieldStyle = popupStyle(TextStyle(color = ink, fontSize = 17.sp, textAlign = TextAlign.Center))
        Spacer(Modifier.height(18.dp))
        DialogTitle { Text(stringResource(R.string.sleep_enter_songs)) }
        BasicTextField(
            value = text,
            onValueChange = { typed -> text = typed.filter(Char::isDigit).take(2) },
            singleLine = true,
            textStyle = fieldStyle,
            cursorBrush = SolidColor(ink),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { songs?.let(onStart) }),
            modifier = Modifier
                .padding(horizontal = 18.dp, vertical = 16.dp)
                .fillMaxWidth()
                .clip(ContinuousRoundedRectangle(11.dp))
                .background(ink.copy(alpha = 0.1f))
                .focusRequester(focus)
                .padding(vertical = 11.dp),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.Center) {
                    if (text.isEmpty()) Text("5", style = fieldStyle, color = ink.copy(alpha = 0.35f))
                    field()
                }
            },
        )
    }
}
