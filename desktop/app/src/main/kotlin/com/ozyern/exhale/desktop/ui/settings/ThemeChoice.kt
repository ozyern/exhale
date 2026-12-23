/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.desktop.ui.AppleColors
import com.ozyern.exhale.desktop.ui.DoomsdayBackdrop
import com.ozyern.exhale.desktop.ui.FruitcakeBackdrop
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.data.ThemeDefault
import com.ozyern.exhale.desktop.ui.DoomsdaySignature
import com.ozyern.exhale.desktop.ui.FruitcakeSignature
import com.ozyern.exhale.desktop.ui.glass.liquidGlass
import com.ozyern.exhale.desktop.ui.glass.pointerGlow
import com.ozyern.exhale.desktop.ui.glass.specularRim

/**
 * The signature themes side by side, then Exhale's own look, each a small live picture of the app
 * wearing it. [theme] is the theme id in use; [onChoose] gets the id picked.
 */
@Composable
internal fun ThemeChoice(theme: String, onChoose: (String) -> Unit, modifier: Modifier = Modifier, height: Dp = 188.dp) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val doomsday = DoomsdaySignature
        ThemePreview(doomsday.name, doomsday.tagline, theme == doomsday.id, doomsday.accent, doomsday.onAccent, { onChoose(doomsday.id) }, Modifier.weight(1f).height(height), { PictureEmblem("welcome_icon_doomsday") }) {
            DoomsdayBackdrop(pureBlack = false, modifier = Modifier.fillMaxSize(), dim = 0.25f)
        }
        val fruitcake = FruitcakeSignature
        ThemePreview(fruitcake.name, fruitcake.tagline, theme == fruitcake.id, fruitcake.accent, fruitcake.onAccent, { onChoose(fruitcake.id) }, Modifier.weight(1f).height(height), { PictureEmblem("welcome_icon_fruitcake") }) {
            FruitcakeBackdrop(pureBlack = false, modifier = Modifier.fillMaxSize(), dim = 0.25f)
        }
        ThemePreview("Default", "Colour from what's playing", theme == ThemeDefault, AppleColors.Accent, Color.White, { onChoose(ThemeDefault) }, Modifier.weight(1f).height(height), { PictureEmblem("theme_icon_dark") }) { DefaultGround() }
    }
}

@Composable
private fun PictureEmblem(name: String) = Image(
    Artwork.of(name),
    contentDescription = null,
    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(15.dp)).specularRim(RoundedCornerShape(15.dp)),
)

/** A page of the app in miniature, its name on a glass plate that bends the ground it floats on. */
@Composable
private fun ThemePreview(
    name: String,
    detail: String,
    chosen: Boolean,
    accent: Color,
    onAccent: Color,
    onChoose: () -> Unit,
    modifier: Modifier,
    emblem: @Composable () -> Unit,
    ground: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val picture = rememberLayerBackdrop()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val on by animateFloatAsState(if (chosen) 1f else 0f, spring(0.6f, 300f), label = "theme_chosen")
    val press by animateFloatAsState(if (pressed) 0.97f else 1f, spring(0.6f, 500f), label = "theme_press")
    Box(
        modifier
            .graphicsLayer {
                scaleX = (0.97f + 0.03f * on) * press
                scaleY = scaleX
            }
            .clip(shape)
            .clickable(interaction, indication = null, onClick = onChoose)
            .specularRim(shape, strength = 0.35f + 0.45f * on.coerceIn(0f, 1f), width = (0.8f + 0.8f * on.coerceIn(0f, 1f)).dp)
            .semantics {
                selected = chosen
                role = Role.RadioButton
            },
    ) {
        Box(Modifier.fillMaxSize().layerBackdrop(picture).pointerGlow(shape)) {
            ground()
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Bar(0.34f, 8, 0.85f)
                Spacer(Modifier.height(6.dp))
                Bar(0.22f, 5, 0.35f)
            }
            Box(Modifier.align(Alignment.Center).padding(bottom = 34.dp)) { emblem() }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(8.dp)
                .fillMaxWidth()
                .liquidGlass(RoundedCornerShape(15.dp), picture, tintAlpha = 0.30f, blurRadius = 40.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(name, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
            Text(detail, fontSize = 11.5.sp, lineHeight = 15.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .graphicsLayer {
                    alpha = on.coerceIn(0f, 1f)
                    scaleX = 0.4f + 0.6f * on
                    scaleY = scaleX
                }
                .size(22.dp)
                .clip(CircleShape)
                .drawBehind { drawRect(accent) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(NavIcons.Check, contentDescription = null, tint = onAccent, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun Bar(width: Float, height: Int, alpha: Float) =
    Spacer(Modifier.fillMaxWidth(width).height(height.dp).clip(CircleShape).drawBehind { drawRect(Color.White.copy(alpha = alpha)) })

/** The default look's light comes from the artwork playing; this is a record sleeve's worth of it. */
@Composable
internal fun DefaultGround(modifier: Modifier = Modifier) = Spacer(
    modifier.fillMaxSize().drawWithCache {
        val glows = listOf(
            Triple(Color(0xFFFF2D55), Offset(0.12f, 0.15f), 0.70f),
            Triple(Color(0xFF5E5CE6), Offset(0.95f, 0.35f), 0.75f),
            Triple(Color(0xFF32ADE6), Offset(0.25f, 1.05f), 0.70f),
        ).map { (color, at, reach) ->
            Brush.radialGradient(
                listOf(color.copy(alpha = 0.50f), color.copy(alpha = 0f)),
                center = Offset(at.x * size.width, at.y * size.height),
                radius = reach * size.width,
            )
        }
        onDrawBehind {
            drawRect(Color(0xFF0B0B10))
            glows.forEach { drawRect(it) }
        }
    },
)
