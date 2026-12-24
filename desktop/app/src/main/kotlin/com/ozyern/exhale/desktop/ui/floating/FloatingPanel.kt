/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.floating

import com.ozyern.exhale.desktop.ui.signature
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.ui.FluidArtwork
import com.ozyern.exhale.desktop.ui.glass.LocalPageBackdrop
import com.ozyern.exhale.desktop.ui.glass.pointerGlow
import com.ozyern.exhale.desktop.ui.glass.recordBackdrop
import com.ozyern.exhale.desktop.ui.glass.specularRim
import com.ozyern.exhale.desktop.ui.pressScale
import com.ozyern.exhale.desktop.ui.resizedThumbnail

/**
 * A pane that floats over the desktop rather than over Exhale. Windows doesn't hand an app the pixels
 * behind its window, so the light in this glass is the song's own: its cover, moving slowly, or the
 * Doomsday hall. It is recorded like a page, for the glass controls on top of it.
 */
@Composable
internal fun FloatingPanel(cover: String?, shape: Shape, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val settings = LocalSettings.current
    val ground = rememberLayerBackdrop()
    Box(modifier.clip(shape).specularRim(shape, strength = 0.7f).pointerGlow(shape)) {
        Box(Modifier.matchParentSize().recordBackdrop(ground).background(Color(0xFF101012))) {
            val signature = settings.signature
            if (signature != null) {
                signature.ground(settings.pureBlack, Modifier.matchParentSize(), false, 1f)
            } else {
                FluidArtwork(cover?.resizedThumbnail(120), Modifier.matchParentSize(), brightness = 0.62f)
            }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.46f)))))
        }
        CompositionLocalProvider(LocalPageBackdrop provides ground, LocalContentColor provides Color.White) { content() }
    }
}

/** A round symbol button that lights under the pointer and gives when pressed. */
@Composable
internal fun PanelButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    tint: Color = Color.White,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, pressedScale = 0.86f)
    val wash by animateFloatAsState(if (hovered && enabled) 0.14f else 0f, tween(140), label = "panel_button")
    Box(
        modifier
            .size(diameter)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.35f
            }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = wash))
            .hoverable(interaction)
            .clickable(interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = tint, modifier = Modifier.size(iconSize)) }
}
