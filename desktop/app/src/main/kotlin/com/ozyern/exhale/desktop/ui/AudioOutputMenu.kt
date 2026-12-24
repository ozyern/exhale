/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.integrations.DesktopConnect
import com.ozyern.exhale.desktop.player.AudioOutputStatus
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.ui.player.GlassTrack

/**
 * Sound Output: what's playing, the volume, then every way out of the PC with a tick on the one in use,
 * and the paired phone as one more place to play while Exhale Connect has it. The format under the
 * ticked output is what its driver opened, not what was asked of it.
 */
@Composable
fun AudioOutputMenu(
    player: DesktopPlayer,
    outputs: List<DesktopPlayer.AudioOutput>,
    expanded: Boolean,
    onDismiss: () -> Unit,
) {
    var current by remember { mutableStateOf(player.currentAudioOutput()) }
    LaunchedEffect(expanded) { if (expanded) current = player.currentAudioOutput() }
    OptionsMenu(expanded = expanded, onDismiss = onDismiss, width = 304.dp) {
        val state by player.state.collectAsState()
        val phones by DesktopConnect.connected.collectAsState()
        val paired by DesktopConnect.devices.collectAsState()
        val mirrored by player.remoteDevice.collectAsState()
        val opened by AudioOutputStatus.state.collectAsState()

        state.current?.let { song ->
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    song.thumbnail.resizedThumbnail(160),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(13.dp)),
                )
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        song.artists.joinToString { it.name },
                        fontSize = 13.sp,
                        color = OptionsMenuStyle.SecondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(TransportIcons.VolumeDown, contentDescription = null, tint = OptionsMenuStyle.SecondaryLabel, modifier = Modifier.size(17.dp))
            GlassTrack(
                value = state.volume / 100f,
                onCommit = { player.setVolume((it * 100).toInt()) },
                onChange = { player.setVolume((it * 100).toInt()) },
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                restHeight = 5.dp,
            )
            Icon(TransportIcons.VolumeUp, contentDescription = null, tint = OptionsMenuStyle.SecondaryLabel, modifier = Modifier.size(17.dp))
        }

        if (outputs.isEmpty()) OptionsMenuRow("No outputs found", OptionsIcons.Speaker, enabled = false, onClick = onDismiss)
        outputs.forEach { output ->
            val inUse = output.name == current && mirrored == null
            OptionsMenuRow(
                title = output.description,
                icon = outputIcon(output.description),
                description = opened?.takeIf { inUse }?.let { out ->
                    listOfNotNull(out.layout, out.sampleRate?.let { "${"%.1f".format(it / 1000.0).removeSuffix(".0")} kHz" }, if (out.exclusive) "Exclusive" else "Shared").joinToString(" · ")
                },
                checked = inUse,
            ) {
                player.setAudioOutput(output.name)
                current = output.name
            }
        }
        paired.filter { it.id in phones }.forEach { phone ->
            OptionsMenuRow(
                title = phone.name,
                icon = OptionsIcons.Phone,
                description = if (mirrored != null) "Playing there now. Click to play here" else "Exhale Connect",
                checked = mirrored != null,
                enabled = mirrored != null || state.current != null,
            ) {
                if (mirrored != null) DesktopConnect.takeOverFromPhone() else DesktopConnect.handOffToPhone(phone.id)
                onDismiss()
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

/** Windows names an endpoint "Headphones (WH-1000XM5)" or "Speakers (Realtek Audio)". */
internal fun outputIcon(name: String): ImageVector {
    val n = name.lowercase()
    return when {
        listOf("headphone", "headset", "earphone", "earbud", "buds", "airpods", "hands-free").any { it in n } -> NavIcons.Headphones
        listOf("dac", "usb", "digital", "spdif", "optical").any { it in n } -> NavIcons.Chip
        listOf("hdmi", "display", "monitor", "nvidia", "tv").any { it in n } -> NavIcons.Video
        else -> OptionsIcons.Speaker
    }
}
