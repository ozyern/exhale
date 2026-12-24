/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.ui.NavIcons

/** Dolby Atmos, beside a title in the bar. */
@Composable
fun AtmosBadge(ink: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier.clip(shape).border(1.dp, ink.copy(alpha = 0.35f), shape).padding(horizontal = 5.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(NavIcons.DolbyAtmos, contentDescription = null, tint = ink.copy(alpha = 0.9f), modifier = Modifier.size(11.dp))
        Text("Dolby Atmos", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 9.sp, letterSpacing = 0.4.sp), color = ink.copy(alpha = 0.9f))
    }
}

/**
 * The Lossless waveform, the very glyph the Android app draws (its `ic_lossless`, exported from the
 * reference Figma): 15 × 8, filled. Drawn fitted into whatever box it is given, never stretched.
 */
@Composable
fun LosslessWaveformIcon(
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.graphics.vector.rememberVectorPainter(LosslessGlyph),
        contentDescription = null,
        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(tint),
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = modifier,
    )
}

private val LosslessGlyph: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "Lossless",
        defaultWidth = 15.dp,
        defaultHeight = 8.dp,
        viewportWidth = 15f,
        viewportHeight = 8f,
    ).addPath(
        pathData = androidx.compose.ui.graphics.vector.PathParser().parsePathString(LOSSLESS_PATH).toNodes(),
        fill = androidx.compose.ui.graphics.SolidColor(Color.White),
    ).build()
}

private const val LOSSLESS_PATH = "M8.18396 0C9.94395 0 10.7029 2.946 11.3379 4.888C11.6729 3.492 11.4969 3.192 11.8569 3.192C11.9899 3.192 12.1259 3.283 12.1259 3.448C12.1259 3.459 12.1229 3.489 12.1169 3.533L12.0909 3.708C12.0199 4.172 11.8449 5.144 11.6539 5.794C13.1979 9.841 14.3449 4.511 14.4739 3.422C14.4929 3.265 14.6119 3.192 14.7309 3.192C14.8909 3.192 15.0219 3.312 14.9969 3.493C14.7199 5.255 14.2949 8 12.5469 8C11.5819 8 11.0399 7.245 10.6109 6.38C9.53995 4.276 9.04696 0.743 7.99696 0.743C7.65996 0.743 7.41096 1.094 7.39396 1.094C7.36196 1.094 7.33696 0.951 7.02297 0.559C7.32196 0.217 7.73396 0 8.18396 0ZM2.45799 0.00400001C5.21097 0.00400001 5.45597 7.268 7.01397 7.268C7.19696 7.268 7.39396 7.157 7.60996 6.906C7.72896 7.108 7.85096 7.288 7.97796 7.446C7.66696 7.801 7.27996 8 6.79497 8C5.05398 7.999 4.30598 5.084 3.66298 3.116C3.51098 3.747 3.43198 4.319 3.40198 4.575C3.38198 4.738 3.26298 4.813 3.14298 4.813C3.00899 4.813 2.87399 4.721 2.87399 4.558L2.87699 4.52C2.96599 3.873 3.14598 2.893 3.34698 2.21C3.07898 1.508 2.74499 0.741 2.25199 0.741C1.25699 0.741 0.686997 3.241 0.526997 4.575C0.507998 4.738 0.387998 4.813 0.267999 4.813C0.134999 4.813 0 4.721 0 4.558C0 4.546 0.000999995 4.533 0.00199999 4.52C0.282999 2.486 0.807996 0.00400001 2.45799 0.00400001ZM5.31497 0C5.80897 0 6.33897 0.258 6.79697 0.861C6.82197 0.891 7.07797 1.289 7.15897 1.427C8.27696 3.452 8.81796 7.277 9.88095 7.277C10.0649 7.277 10.264 7.163 10.4839 6.906C10.6039 7.108 10.7259 7.288 10.8519 7.446C10.5419 7.8 10.155 8 9.66995 8C6.93297 7.999 6.63597 0.74 5.12797 0.74C4.78798 0.74 4.53598 1.094 4.51898 1.094C4.48698 1.094 4.46198 0.951 4.14798 0.559C4.45498 0.208 4.86998 0 5.31497 0Z"

/**
 * The quality of the song playing, between the player's two times: the waveform and the tier's name in one
 * quiet ink on a small soft plate. It holds still, and lights up under the pointer.
 */
@Composable
fun LosslessQualityBadge(hiRes: Boolean, lit: Boolean, modifier: Modifier = Modifier) {
    val ink = Color.White.copy(alpha = if (lit) 0.92f else 0.66f)
    Row(
        modifier
            .height(20.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White.copy(alpha = if (lit) 0.17f else 0.10f))
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LosslessWaveformIcon(tint = ink, modifier = Modifier.size(width = 17.dp, height = 9.dp))
        Spacer(Modifier.width(5.dp))
        Text(
            if (hiRes) "Hi-Res Lossless" else "Lossless",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em),
            color = ink,
            maxLines = 1,
        )
    }
}
