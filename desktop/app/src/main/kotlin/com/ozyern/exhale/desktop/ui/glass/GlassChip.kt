/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.glass

import androidx.compose.ui.graphics.Shape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A pill of clear glass to pick or press. Chosen, the accent fills it; pressed, it gives and springs back. */
@Composable
fun GlassChip(
    label: String?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val shape = ChipShape
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.92f else 1f, spring(0.55f, 600f), label = "chip_press")
    val on by animateFloatAsState(if (selected) 1f else 0f, spring(1f, 700f), label = "chip_on")
    val accent = MaterialTheme.colorScheme.primary
    val ink = lerp(Color.White.copy(alpha = 0.86f), MaterialTheme.colorScheme.onPrimary, on)
    Row(
        modifier
            .graphicsLayer {
                scaleX = press
                scaleY = press
            }
            .chipGlass()
            .clip(shape)
            .drawBehind { if (on > 0f) drawRect(accent.copy(alpha = on)) }
            .pointerGlow(shape, radius = 70.dp, strength = 0.16f)
            .clickable(interaction, indication = null, onClick = onClick)
            .height(32.dp)
            .padding(horizontal = if (label == null) 9.dp else 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = label, tint = ink, modifier = Modifier.size(14.dp))
        if (icon != null && label != null) Spacer(Modifier.width(7.dp))
        if (label != null) Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = ink, maxLines = 1)
    }
}

private val ChipShape = RoundedCornerShape(12.dp)
private val ChipBlur = 28.dp
private const val ChipTint = 0.22f

private val LocalChipRow = compositionLocalOf<GlassParts?> { null }

/** Around a row of [GlassChip]s: their glass is drawn in one go, where each drawing its own added up. */
@Composable
fun GlassChipRow(content: @Composable () -> Unit) {
    val backdrop = LocalPageBackdrop.current
    if (backdrop == null || LocalGlassTravels.current) return content()
    val parts = remember { GlassParts() }
    Box(Modifier.liquidGlassParts(parts, ChipShape, backdrop, ChipTint, ChipBlur)) {
        CompositionLocalProvider(LocalChipRow provides parts, content = content)
    }
}

@Composable
private fun Modifier.chipGlass(): Modifier {
    val row = LocalChipRow.current ?: return pageGlass(ChipShape, ChipTint)
    val part = remember { GlassParts.Part() }
    DisposableEffect(row, part) {
        row.parts += part
        onDispose { row.parts -= part }
    }
    return liquidGlassPart(part, ChipShape)
}

/** Clear glass over whatever the page has behind it, for the small things that float on one. */
@Composable
fun Modifier.pageGlass(shape: Shape, tintAlpha: Float = ChipTint): Modifier {
    val backdrop = LocalPageBackdrop.current
    if (LocalGlassTravels.current) return stillGlass(shape, tintAlpha)
    return if (backdrop != null) liquidGlass(shape, backdrop, tintAlpha = tintAlpha, blurRadius = ChipBlur) else glassPlate(shape)
}
