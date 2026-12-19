/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.StreamSource
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.OpenFlacSongs
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.player.SaavnStreams
import com.ozyern.exhale.desktop.player.SongSources
import com.ozyern.exhale.desktop.player.StreamLog
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.OptionsDivider
import com.ozyern.exhale.desktop.ui.OptionsIcons
import com.ozyern.exhale.desktop.ui.OptionsMenu
import com.ozyern.exhale.desktop.ui.OptionsMenuRow
import com.ozyern.exhale.desktop.ui.OptionsMenuStyle
import com.ozyern.exhale.desktop.ui.OptionsMenuTitle
import com.ozyern.exhale.desktop.ui.TransportIcons
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import kotlinx.coroutines.delay

/**
 * Behind the quality badge: which copy of the song to play, and what the audio engine reports about
 * the one playing. A line the engine has no reading for is left out rather than guessed at.
 */
@Composable
internal fun AudioInfoMenu(state: PlayerState, player: DesktopPlayer, expanded: Boolean, onDismiss: () -> Unit) {
    val song = state.current ?: return
    OptionsMenu(expanded, onDismiss, width = 292.dp) {
        val picked by SongSources.picked.collectAsState()
        val watching by player.videoMode.collectAsState()
        val videoAvailable by player.videoAvailable.collectAsState()
        // A file of its own, or a song only JioSaavn has, comes from one place.
        if (!OpenFlacSongs.isFlacId(song.id) && !SaavnStreams.isSaavnId(song.id)) {
            OptionsMenuTitle("Play from")
            val choice = picked[song.id]
            fun choose(source: StreamSource?) {
                player.playFrom(source)
                onDismiss()
            }
            OptionsMenuRow("Automatic", OptionsIcons.Tick, checked = choice == null && !watching) { choose(null) }
            OptionsMenuRow("Lossless", TransportIcons.Equalizer, enabled = AppSettings.current.preferLossless, checked = choice == StreamSource.LOSSLESS && !watching) { choose(StreamSource.LOSSLESS) }
            OptionsMenuRow("JioSaavn", NavIcons.Radio, checked = choice == StreamSource.SAAVN && !watching) { choose(StreamSource.SAAVN) }
            OptionsMenuRow("YouTube Music", NavIcons.MusicNote, checked = choice == StreamSource.YOUTUBE && !watching) { choose(StreamSource.YOUTUBE) }
            if (videoAvailable || watching) {
                OptionsMenuRow("Music video", NavIcons.Image, checked = watching) {
                    player.setVideoMode(true)
                    onDismiss()
                }
            }
            OptionsDivider()
        }
        OptionsMenuTitle("Measured while playing")
        val facts by produceState(emptyList<Pair<String, String>>(), song.id, expanded) {
            while (expanded) {
                value = player.measured()
                delay(1_000)
            }
        }
        Column(Modifier.padding(horizontal = 22.dp, vertical = 2.dp)) {
            state.sourceLabel?.let { Fact("Source", it) }
            facts.forEach { (name, value) -> Fact(name, value) }
        }
        OptionsDivider()
        OptionsMenuRow("Copy playback log", OptionsIcons.Link) {
            runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(StreamLog.text()), null) }
            onDismiss()
        }
    }
}

@Composable
private fun Fact(name: String, value: String) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
    Text(name, fontSize = 12.sp, color = OptionsMenuStyle.SecondaryLabel, modifier = Modifier.width(96.dp))
    Text(
        value,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = OptionsMenuStyle.Label,
        textAlign = TextAlign.End,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
    )
}
