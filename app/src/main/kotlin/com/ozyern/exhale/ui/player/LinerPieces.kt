/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.lyrics.LyricsProviderRegistry
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.ui.component.LocalMenuState
import com.ozyern.exhale.ui.component.LyricsProviderMenu
import com.ozyern.exhale.ui.lyricsflow.LinerInk
import com.ozyern.exhale.ui.player.controls.rememberPlayerHaptics
import com.ozyern.exhale.ui.utils.resize
import java.util.Locale

/** The song's record at the size of a badge, on the same motor as the one on the turntable. */
@Composable
internal fun MiniVinyl(song: MediaMetadata, spinning: Boolean, modifier: Modifier = Modifier) {
    val angle = rememberPlatterAngle(spinning)
    val finish = rememberVinylFinish()
    val pressing = remember(song) { pressingFor(song) }
    Box(modifier.graphicsLayer { rotationZ = angle.value }) {
        Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            if (pressing != null) {
                Image(painterResource(pressing), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                Spacer(Modifier.fillMaxSize().drawBehind { drawVinylDisc(MINI_LABEL) })
                AsyncImage(
                    model = song.thumbnailUrl?.resize(120, 120),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.align(Alignment.Center).fillMaxSize(MINI_LABEL).clip(CircleShape),
                )
                Spacer(Modifier.fillMaxSize().drawBehind { drawVinylLabel(finish, MINI_LABEL) })
            }
        }
    }
}

private const val MINI_LABEL = 0.5f

/** What is printed under the title: the speed, the channels and what is really being decoded. */
@Composable
internal fun rememberCatalogueLine(): String {
    val connection = LocalPlayerConnection.current ?: return catalogueLine(null, null, null)
    val live = rememberLiveAudioFormat(connection)
    val stored = connection.currentFormat.collectAsState(initial = null).value?.takeIf { it.agreesWith(live) }
    val mime = stored?.mimeType ?: live?.sampleMimeType
    val codecs = stored?.codecs ?: live?.codecs
    val rate = live?.sampleRate?.takeIf { it > 0 } ?: stored?.sampleRate?.takeIf { it > 0 }
    val depth = pcmBitDepth(live?.pcmEncoding) ?: stored?.archiveBitDepth()
    val bitrate = stored?.bitrate?.takeIf { it > 0 } ?: live?.averageBitrate?.takeIf { it > 0 }
    val quality = audioQualityLabel(mime, codecs, bitrate, rate, depth)
    val detail = quality?.let {
        if (it.lossless) listOf(it.label, audioQualityDetail(mime, codecs, null, rate, depth)).joinToString(" · ")
        else listOfNotNull(it.label, rate?.let(::formatKhz)).joinToString(" · ")
    }
    return remember(live?.channelCount, detail) { catalogueLine(live?.channelCount, detail, Locale.getDefault()) }
}

internal fun catalogueLine(channels: Int?, quality: String?, locale: Locale?): String = listOfNotNull(
    "33⅓ RPM",
    when (channels) {
        null, 0, -1 -> null
        1 -> "MONO"
        2 -> "STEREO"
        else -> "$channels CHANNELS"
    },
    quality?.uppercase(locale ?: Locale.ROOT),
).joinToString(" · ")

/** Dark wood with a cream edge, for what sits on the page. */
internal fun Modifier.espressoPane(shape: Shape): Modifier = this
    .clip(shape)
    .background(
        Brush.verticalGradient(
            listOf(LinerInk.Cream.copy(alpha = 0.13f), LinerInk.Cream.copy(alpha = 0.05f), LinerInk.Brass.copy(alpha = 0.09f)),
        ),
    )
    .border(0.75.dp, Brush.verticalGradient(listOf(LinerInk.Cream.copy(alpha = 0.30f), LinerInk.Brass.copy(alpha = 0.16f))), shape)

/** Where these lyrics came from; a tap looks for them somewhere else. */
@Composable
internal fun LyricsSourceChip(song: MediaMetadata, modifier: Modifier = Modifier) {
    val connection = LocalPlayerConnection.current ?: return
    val menu = LocalMenuState.current
    val haptics = rememberPlayerHaptics()
    val lyrics by connection.currentLyrics.collectAsState(initial = null)
    val source = lyrics?.takeIf { it.id == song.id }?.provider?.takeUnless { it == "Unknown" }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .espressoPane(CircleShape)
            .clickable {
                haptics.light()
                menu.show { LyricsProviderMenu(metadata = song, lyrics = lyrics, onBack = menu::dismiss) }
            }
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        BasicText(
            source?.let(LyricsProviderRegistry::getDisplayName) ?: stringResource(R.string.lyrics_choose_provider),
            style = TextStyle(color = LinerInk.Cream, fontFamily = FontFamily.Serif, fontSize = 14.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(8.dp))
        SymbolIcon(symbol = sf("chevron.up.chevron.down"), contentDescription = null, size = 11.dp, tint = LinerInk.Gold)
    }
}
