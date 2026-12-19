/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.data.AppStorage
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.Download
import com.ozyern.exhale.desktop.player.DownloadState
import com.ozyern.exhale.desktop.player.Downloads
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.home.ChromeInsets
import com.ozyern.exhale.desktop.ui.home.LargeTitle
import com.ozyern.exhale.desktop.ui.pages.PillButton
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.SongRow
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.glass.GlassChip
import java.awt.Desktop
import java.util.Locale

/** Songs kept on this PC: what is here, what is on its way, and what didn't make it. */
@Composable
internal fun DownloadsScreen(player: DesktopPlayer, state: PlayerState, insets: ChromeInsets) {
    val all by Downloads.all.collectAsState()
    val here = remember(all) { all.filter { it.state == DownloadState.DONE } }
    val songs = remember(here) { here.map { it.song() } }
    val coming = remember(all) { all.filter { it.state != DownloadState.DONE }.asReversed() }
    LazyColumn(contentPadding = PaddingValues(start = insets.start + 20.dp, end = 40.dp, top = 30.dp, bottom = insets.bottom + 16.dp), modifier = Modifier.fillMaxSize()) {
        item {
            LargeTitle("Downloads", Modifier.fillMaxWidth())
            Row(Modifier.padding(top = 6.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (songs.isNotEmpty()) {
                    PillButton("Play", TransportIcons.Play, primary = true) { player.play(songs, 0) }
                    PillButton("Shuffle", TransportIcons.Shuffle, primary = false) { player.play(songs.shuffled(), 0) }
                }
                GlassChip("Open folder", selected = false, icon = NavIcons.OpenInNew) {
                    runCatching { Downloads.folder.apply { mkdirs() }.let(Desktop.getDesktop()::open) }
                }
                if (songs.isNotEmpty()) {
                    Text(
                        "${songs.size} ${if (songs.size == 1) "song" else "songs"}, ${AppStorage.format(here.sumOf { it.bytes })}",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
            if (all.isEmpty()) {
                Text(
                    "Choose Download from a song's, album's or playlist's ⋯ menu. Songs are saved in Music\\Exhale with their covers, and play without a connection.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(max = 560.dp).padding(vertical = 12.dp),
                )
            }
        }
        items(coming, key = { "coming:" + it.id }) { download -> Box(Modifier.animateItem()) { ComingRow(download, player) } }
        items(here, key = { it.id }) { download ->
            Box(Modifier.animateItem()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        SongRow(download.song(), isActive = download.id == state.current?.id, onClick = { player.play(songs, here.indexOf(download)) }, player = player)
                    }
                    Text(quality(download), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(150.dp).padding(start = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun ComingRow(download: Download, player: DesktopPlayer) {
    val progress by Downloads.progress.collectAsState()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SongRow(download.song(), isActive = false, onClick = { player.playItem(download.song()) }, player = player) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.width(140.dp)) {
            val line = when (download.state) {
                DownloadState.FAILED -> download.error ?: "Didn't download"
                DownloadState.RUNNING -> progress?.takeIf { it.first == download.id }?.let { "${(it.second * 100).toInt()}%" } ?: "Starting"
                else -> "Waiting"
            }
            Text(line, fontSize = 12.sp, color = if (download.state == DownloadState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (download.state == DownloadState.FAILED) {
            GlassChip("Try again", selected = false) { Downloads.add(listOf(download.song())) }
        } else {
            GlassChip("Cancel", selected = false) { Downloads.remove(download.id) }
        }
    }
}

private fun quality(download: Download): String = listOfNotNull(
    download.file?.substringAfterLast('.')?.uppercase(Locale.US),
    if (download.lossless) download.bitDepth?.let { "$it-bit" } else download.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" },
).joinToString(" · ")
