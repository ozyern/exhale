/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.setup

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.glass.GlassDial
import com.ozyern.exhale.desktop.ui.glass.LiquidSlider
import com.ozyern.exhale.desktop.ui.glass.glassPlate
import com.ozyern.exhale.desktop.ui.glass.sampleGlass
import com.ozyern.exhale.desktop.ui.glass.specularRim

/** The four kinds of glass as small live samples, and the slider between them. */
@Composable
internal fun GlassStep(choices: SetupChoices, onChange: (SetupChoices) -> Unit) {
    val palette = LocalPalette.current
    val lite = Graphics.detectedLite
    val chosen = choices.glass(lite)
    fun choose(glass: GlassChoice) {
        glass.intensity?.let(GlassDial::preview)
        onChange(choices.withGlass(glass, lite))
    }
    GlassChoice.entries.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { glass -> GlassSample(glass, glass == chosen, choices.doomsday, { choose(glass) }, Modifier.weight(1f).height(124.dp)) }
        }
    }
    val small = TextStyle(fontFamily = Body, fontSize = 12.sp, lineHeight = 16.sp, color = palette.secondary)
    if (chosen != GlassChoice.Solid) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Clear", style = small)
            LiquidSlider(
                value = choices.glassIntensity,
                onValueChange = {
                    GlassDial.preview(it)
                    onChange(choices.copy(glassIntensity = it))
                },
                accent = palette.accent,
                modifier = Modifier.weight(1f),
            )
            Text("Tinted", style = small)
        }
    }
    Text(
        when {
            lite && chosen == GlassChoice.Solid -> "Solid suits this PC's graphics best. Live glass works too, but may be less smooth."
            lite -> "Live glass may be less smooth on this PC. Solid is the lightest."
            else -> "You can change this any time in Settings, under Appearance."
        },
        style = small,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun GlassSample(glass: GlassChoice, chosen: Boolean, doomsday: Boolean, onChoose: () -> Unit, modifier: Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(16.dp)
    val picture = rememberLayerBackdrop()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val on by animateFloatAsState(if (chosen) 1f else 0f, spring(0.6f, 300f), label = "glass_chosen")
    val press by animateFloatAsState(if (pressed) 0.97f else 1f, spring(0.6f, 500f), label = "glass_press")
    Box(
        modifier
            .graphicsLayer {
                scaleX = press
                scaleY = press
            }
            .clip(shape)
            .clickable(interaction, indication = null, onClick = onChoose)
            .drawWithCache {
                val ring = CornerRadius(16.dp.toPx())
                onDrawWithContent {
                    drawContent()
                    val width = 2.dp.toPx()
                    val reached = focused && !chosen
                    val strength = if (reached) 1f else on.coerceIn(0f, 1f)
                    drawRoundRect(
                        if (reached) Color.White else palette.accent,
                        topLeft = Offset(width / 2, width / 2),
                        size = Size(size.width - width, size.height - width),
                        cornerRadius = ring,
                        alpha = strength,
                        style = Stroke(width),
                    )
                }
            }
            .semantics {
                selected = chosen
                role = Role.RadioButton
            },
    ) {
        SampleGround(doomsday, Modifier.layerBackdrop(picture))
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(9.dp)
                .fillMaxWidth()
                .sample(RoundedCornerShape(14.dp), picture, glass.intensity) { glass.intensity ?: 0f }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(glass.title, style = TextStyle(fontFamily = Body, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White), maxLines = 1)
            Text(glass.detail, style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, lineHeight = 15.sp, color = Color.White.copy(alpha = 0.8f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(9.dp)
                .graphicsLayer {
                    alpha = on.coerceIn(0f, 1f)
                    scaleX = 0.4f + 0.6f * on
                    scaleY = scaleX
                }
                .size(20.dp)
                .clip(CircleShape)
                .background(palette.accent),
            contentAlignment = Alignment.Center,
        ) { Icon(NavIcons.Check, contentDescription = null, tint = palette.onAccent, modifier = Modifier.size(13.dp)) }
    }
}

/** The glass as it stands, slider and all, over a page drifting slowly beneath it. */
@Composable
internal fun GlassPreview(choices: SetupChoices) {
    val shape = RoundedCornerShape(24.dp)
    val picture = rememberLayerBackdrop()
    val live = choices.glass(Graphics.detectedLite) != GlassChoice.Solid
    val intensity by rememberUpdatedState(choices.glassIntensity)
    val still = remember { mutableFloatStateOf(0.5f) }
    val drift = if (AppSettings.current.reducedMotion) still
    else rememberInfiniteTransition(label = "glass_page").animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
    Box(Modifier.fillMaxSize().clip(shape).specularRim(shape, 0.35f)) {
        SampleGround(choices.doomsday, Modifier.layerBackdrop(picture)) { drift.value }
        Column(
            Modifier.align(Alignment.CenterStart).padding(start = 18.dp).size(104.dp, 188.dp)
                .sample(RoundedCornerShape(18.dp), picture, if (live) intensity else null) { intensity }
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { listOf(0.9f, 0.6f, 0.75f, 0.5f, 0.7f, 0.6f).forEach { Line(it) } }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(18.dp).fillMaxWidth().height(60.dp)
                .sample(CircleShape, picture, if (live) intensity else null) { intensity }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(groundColours(choices.doomsday).take(2))))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Line(0.7f)
                Line(0.45f, 0.5f)
            }
            Icon(TransportIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

private fun Modifier.sample(shape: Shape, picture: Backdrop, live: Float?, intensity: () -> Float): Modifier =
    if (live == null) glassPlate(shape, base = Color(0xE6141014)) else sampleGlass(shape, picture, intensity, blurRadius = 40.dp)

@Composable
private fun Line(width: Float, alpha: Float = 0.9f) =
    Spacer(Modifier.fillMaxWidth(width).height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = alpha)))

private fun groundColours(doomsday: Boolean): List<Color> =
    if (doomsday) listOf(Color(0xFFE0A24A), Color(0xFF1F8A5B), Color(0xFF8FA3A0), Color(0xFF7A4A1E))
    else listOf(Color(0xFFFF2D55), Color(0xFF5E5CE6), Color(0xFF32ADE6), Color(0xFFFF9F0A))

/** A page of covers and titles, with edges and colour enough for glass to show what it does to them. */
@Composable
private fun SampleGround(doomsday: Boolean, modifier: Modifier = Modifier, drift: () -> Float = { 0.5f }) = Spacer(
    modifier.fillMaxSize().drawWithCache {
        val colours = groundColours(doomsday)
        val ground = if (doomsday) Color(0xFF0D0B08) else Color(0xFF0B0B10)
        val gap = 10.dp.toPx()
        val cover = 62.dp.toPx()
        val step = cover + gap + 16.dp.toPx()
        val columns = (size.width / (cover + gap)).toInt() + 2
        val rows = (size.height / step).toInt() + 3
        val covers = (0 until rows * columns).map { i ->
            val at = Offset(i % columns * (cover + gap) - cover * 0.3f, i / columns * step - step * 0.75f)
            val first = colours[(i + i / columns) % colours.size]
            at to Brush.linearGradient(listOf(first, colours[(i * 3 + 1) % colours.size]), start = at, end = at + Offset(cover, cover))
        }
        onDrawBehind {
            drawRect(ground)
            translate(top = (drift() - 0.5f) * step) {
                covers.forEach { (at, fill) ->
                    drawRoundRect(fill, at, Size(cover, cover), CornerRadius(9.dp.toPx()))
                    drawRoundRect(Color.White.copy(alpha = 0.8f), at + Offset(0f, cover + 5.dp.toPx()), Size(cover * 0.7f, 4.dp.toPx()), CornerRadius(4.dp.toPx()))
                }
            }
        }
    },
)
