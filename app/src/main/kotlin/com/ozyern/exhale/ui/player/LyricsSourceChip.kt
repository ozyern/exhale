/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.lyrics.LyricsProviderRegistry
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.ui.component.LocalMenuState
import com.ozyern.exhale.ui.component.LyricsProviderMenu
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.player.controls.rememberPlayerHaptics
import com.ozyern.exhale.ui.player.controls.rememberPressMotion
import com.ozyern.exhale.ui.player.controls.tactileScale

/** Where these lyrics came from; a tap looks for them somewhere else. */
@Composable
internal fun LyricsSourceChip(song: MediaMetadata, modifier: Modifier = Modifier) {
    val connection = LocalPlayerConnection.current ?: return
    val menu = LocalMenuState.current
    val haptics = rememberPlayerHaptics()
    val lyrics by connection.currentLyrics.collectAsState(initial = null)
    val source = lyrics?.takeIf { it.id == song.id }?.provider?.takeUnless { it == "Unknown" }
    val touch = remember { MutableInteractionSource() }
    val press = rememberPressMotion(touch)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .tactileScale(press, 0.94f)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(interactionSource = touch, indication = null) {
                haptics.light()
                menu.show { LyricsProviderMenu(metadata = song, lyrics = lyrics, onBack = menu::dismiss) }
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            source?.let(LyricsProviderRegistry::getDisplayName) ?: stringResource(R.string.lyrics_choose_provider),
            color = Color.White.copy(alpha = 0.82f),
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(6.dp))
        SymbolIcon(symbol = sf("chevron.up.chevron.down"), contentDescription = null, size = 10.dp, tint = Color.White.copy(alpha = 0.6f))
    }
}
