/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.component.DoomsdayBackdrop
import com.ozyern.exhale.rememberGlassConfigState
import com.ozyern.exhale.ui.component.LocalAppBackdrop
import com.ozyern.exhale.ui.component.LocalGlassEffectConfig
import com.ozyern.exhale.ui.component.LocalSampledChromeDark
import com.ozyern.exhale.ui.component.OppoSans
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.backdrop.backdrops.layerBackdrop
import com.ozyern.exhale.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.ui.component.pageChromeGlass
import com.ozyern.exhale.ui.component.glass.specularRim
import com.ozyern.exhale.ui.component.glass.touchGlow
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.theme.DefaultThemeColor
import com.ozyern.exhale.ui.theme.Doomsday
import com.ozyern.exhale.ui.utils.ExhaleMotion
import com.ozyern.exhale.ui.utils.bounceClick

/** Exhale's own look beside Doomsday, each a small live picture of the app wearing it. */
@Composable
fun ThemeChoice(
    doomsday: Boolean,
    onDefault: () -> Unit,
    onDoomsday: () -> Unit,
    modifier: Modifier = Modifier,
    default: Boolean = !doomsday,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ThemePreview(
            name = stringResource(R.string.theme_default),
            detail = stringResource(R.string.theme_default_desc),
            chosen = default,
            accent = DefaultThemeColor,
            onChoose = onDefault,
            modifier = Modifier.weight(1f),
            emblem = R.drawable.theme_icon_dark,
            ground = { DefaultGround() },
        )
        ThemePreview(
            name = stringResource(R.string.app_icon_doomsday),
            detail = stringResource(R.string.theme_doomsday_short),
            chosen = doomsday,
            accent = Doomsday.Emerald,
            onChoose = onDoomsday,
            modifier = Modifier.weight(1f),
            ground = { DoomsdayBackdrop(pureBlack = false, modifier = Modifier.fillMaxSize(), dim = 0.2f) },
            emblem = R.drawable.welcome_icon_doomsday,
        )
    }
}

/**
 * A card that is a page of the app in miniature, with a glass dock and a glass name plate bending
 * the ground they float on. It lenses only its own picture, so it can stand on a captured page.
 */
@Composable
private fun ThemePreview(
    name: String,
    detail: String,
    chosen: Boolean,
    accent: Color,
    onChoose: () -> Unit,
    modifier: Modifier,
    ground: @Composable () -> Unit,
    @DrawableRes emblem: Int,
) {
    val shape = RoundedCornerShape(28.dp)
    val picture = rememberLayerBackdrop()
    val on by animateFloatAsState(if (chosen) 1f else 0f, ExhaleMotion.fluid(), label = "themeChosen")
    Box(
        modifier
            .aspectRatio(0.70f)
            .graphicsLayer {
                scaleX = 0.965f + 0.035f * on
                scaleY = scaleX
            }
            .bounceClick(onClick = onChoose)
            .clip(shape)
            .touchGlow(shape)
            .specularRim(shape, strength = 0.35f + 0.45f * on.coerceIn(0f, 1f), width = (0.8f + 0.8f * on.coerceIn(0f, 1f)).dp)
            .semantics {
                selected = chosen
                role = Role.RadioButton
            },
    ) {
        Box(Modifier.fillMaxSize().layerBackdrop(picture)) {
            ground()
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Bar(0.46f, 9, 0.85f)
                Spacer(Modifier.height(7.dp))
                Bar(0.30f, 5, 0.35f)
            }
            Image(
                painter = painterResource(emblem),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 26.dp)
                    .size(58.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .specularRim(RoundedCornerShape(16.dp), strength = 0.5f),
            )
        }
        // Both looks are pictured at night, whatever the page around them is wearing.
        CompositionLocalProvider(
            LocalAppBackdrop provides picture,
            LocalSampledChromeDark provides true,
            LocalGlassEffectConfig provides rememberGlassConfigState(artworkChromeDark = true).config,
        ) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(8.dp)
                    .fillMaxWidth()
                    .pageChromeGlass(RoundedCornerShape(20.dp), glow = false)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(name, fontFamily = OppoSans, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                Text(detail, fontFamily = OppoSans, fontSize = 11.5.sp, lineHeight = 14.sp, color = Color.White.copy(alpha = 0.68f), maxLines = 2, minLines = 2)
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
                    .size(28.dp)
                    .pageChromeGlass(CircleShape, glow = false)
                    .drawBehind { drawCircle(accent, radius = size.minDimension / 2f - 5.dp.toPx()) },
                contentAlignment = Alignment.Center,
            ) { SymbolIcon(symbol = sf("checkmark"), contentDescription = null, size = 10.dp, tint = if (accent == Doomsday.Emerald) Doomsday.OnEmerald else Color.White) }
        }
    }
}

@Composable
private fun Bar(width: Float, height: Int, alpha: Float) = Spacer(
    Modifier.fillMaxWidth(width).height(height.dp).clip(CircleShape).drawBehind { drawRect(Color.White.copy(alpha = alpha)) },
)

/** The default look's light comes from the artwork playing; this is a record sleeve's worth of it. */
@Composable
private fun DefaultGround() = Spacer(
    Modifier.fillMaxSize().drawWithCache {
        val glows = listOf(
            Triple(Color(0xFFFF2D55), Offset(0.15f, 0.20f), 0.85f),
            Triple(Color(0xFF5E5CE6), Offset(0.95f, 0.42f), 0.95f),
            Triple(Color(0xFF32ADE6), Offset(0.20f, 0.95f), 0.90f),
        ).map { (color, at, reach) ->
            Brush.radialGradient(
                listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0f)),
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
