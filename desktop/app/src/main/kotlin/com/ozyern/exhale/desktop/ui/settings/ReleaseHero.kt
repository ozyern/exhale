/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.settings

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.desktop.data.AppStorage
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.integrations.DesktopConnect
import com.ozyern.exhale.desktop.ui.DoomsdaySignature
import com.ozyern.exhale.desktop.ui.DotField
import com.ozyern.exhale.desktop.ui.Fruitcake
import com.ozyern.exhale.desktop.ui.FruitcakeSignature
import com.ozyern.exhale.desktop.ui.LocalSharedScopes
import com.ozyern.exhale.desktop.ui.Motif
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.Signature
import com.ozyern.exhale.desktop.ui.glass.liquidGlass
import com.ozyern.exhale.desktop.ui.glass.pointerGlow
import com.ozyern.exhale.desktop.ui.glass.specularRim
import com.ozyern.exhale.desktop.ui.pressScale
import com.ozyern.exhale.desktop.ui.signature
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Surface

/** What the ring around the mark is showing. */
internal sealed interface HeroRing {
    data object None : HeroRing
    data object Sweep : HeroRing
    data class Part(val fraction: Float) : HeroRing
    data object Whole : HeroRing
    data object Broken : HeroRing
}

/**
 * The picture at the head of About and of Software Update. It is one card in both: opening the one from
 * the other, it grows out of where it was rather than being replaced.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun ReleaseHero(
    title: String,
    status: String,
    badge: String,
    modifier: Modifier = Modifier,
    tall: Boolean = false,
    ring: HeroRing = HeroRing.None,
    onBadge: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val look = LocalSettings.current
    val signature = look.signature
    val shape = RoundedCornerShape(28.dp)
    val picture = rememberLayerBackdrop()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by pressScale(pressed, pressedScale = 0.985f)
    val scopes = LocalSharedScopes.current
    val shared = if (scopes == null) Modifier else with(scopes.transition) {
        Modifier.sharedBounds(
            rememberSharedContentState("release_hero"),
            scopes.visibility,
            boundsTransform = { _, _ -> spring(dampingRatio = 0.86f, stiffness = 320f) },
        )
    }
    Box(
        modifier
            .then(shared)
            .fillMaxWidth()
            .height(if (tall) 300.dp else 212.dp)
            .graphicsLayer {
                scaleX = press
                scaleY = press
            }
            .clip(shape)
            .then(if (onClick != null) Modifier.hoverable(interaction).clickable(interaction, indication = null, onClick = onClick) else Modifier)
            .specularRim(shape, 0.55f),
    ) {
        Box(Modifier.fillMaxSize().layerBackdrop(picture).pointerGlow(shape, radius = 220.dp)) {
            if (signature === FruitcakeSignature) {
                CranberryCard(look.pureBlack)
            } else if (signature != null) {
                Spacer(Modifier.fillMaxSize().drawWithCache {
                    val mist = Brush.radialGradient(listOf(Color(0xFF12382A), signature.canvas), Offset(size.width * 0.8f, size.height * 0.5f), size.width * 0.6f)
                    onDrawBehind { drawRect(mist) }
                })
            } else {
                Image(Artwork.of("exhale_about_card"), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.fillMaxSize().drawWithCache {
                val shade = Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.62f), 0.65f to Color.Transparent)
                onDrawBehind { drawRect(shade) }
            })
        }
        Mark(signature, ring, if (tall) 148 else 112, Modifier.align(Alignment.CenterEnd).padding(end = if (tall) 64.dp else 44.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(26.dp).fillMaxWidth(0.62f)) {
            Text(title, fontSize = if (tall) 38.sp else 32.sp, lineHeight = if (tall) 44.sp else 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp, color = Color.White)
            Text(status, fontSize = 14.5.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.78f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(
            Modifier
                .align(Alignment.TopStart)
                .padding(20.dp)
                .liquidGlass(CircleShape, picture, tintAlpha = 0.22f, blurRadius = 36.dp)
                .clip(CircleShape)
                .then(if (onBadge != null) Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onBadge) else Modifier)
                .padding(horizontal = 13.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(badge, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Color.White)
        }
        if (onClick != null) {
            Icon(NavIcons.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.TopEnd).padding(20.dp).size(22.dp))
        }
    }
}

/** Fruitcake's card: dark cranberry glass, a knitted star opening out from behind the mark. */
@Composable
private fun CranberryCard(pureBlack: Boolean) = Spacer(
    Modifier.fillMaxSize().drawWithCache {
        val glass = if (pureBlack) Brush.linearGradient(listOf(Color(0xFF0D0407), Color(0xFF050102)))
        else Brush.linearGradient(listOf(Color(0xFF260A12), Color(0xFF17070D), Color(0xFF0F0408)))
        val tall = size.height > 260.dp.toPx()
        val middle = (if (tall) 155.dp else 117.dp).toPx()
        val glow = Brush.radialGradient(
            0f to Fruitcake.CranberryCore.copy(alpha = 0.30f),
            0.45f to Fruitcake.CranberryCore.copy(alpha = 0.10f),
            1f to Color.Transparent,
            center = Offset(size.width - middle, size.height * 0.5f), radius = size.height * 1.2f,
        )
        // The sheen along the top of a pane.
        val sheen = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.06f), 1f to Color.Transparent, endY = size.height * 0.36f)
        val pitch = (DotField.PitchDp * density).roundToInt()
        val across = (middle / pitch - 0.5f).roundToInt()
        val down = (size.height * 0.5f / pitch - 0.5f).roundToInt()
        val dots = DotField(
            size.width, size.height, density,
            listOf(
                DotField.Flake(Motif.rose(if (tall) 12 else 9), across, down, 0.42f),
                DotField.Flake(Motif.Crystal, across + 38, 3, 0.20f),
                DotField.Flake(Motif.Star, across + 27, 2 * down - 4, 0.24f),
                DotField.Flake(Motif.Frost, across + 62, 2 * down, 0.13f),
            ),
        )
        // Painted once: the card is still, and there are hundreds of them.
        val picture = Surface.makeRasterN32Premul(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)).use {
            dots.paint(it.canvas)
            it.makeImageSnapshot()
        }
        onDrawBehind {
            drawRect(glass)
            drawRect(glow)
            drawIntoCanvas { it.skiaCanvas.drawImage(picture, 0f, 0f) }
            drawRect(sheen)
        }
    },
)

/** The mark on its own in a ring of frosted glass, for a theme whose picture of it brings a ground along. */
@Composable
private fun GlassMark(size: Int) {
    val mark = remember { Artwork.mark() }
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.03f))))
            .border(1.dp, Brush.linearGradient(0f to Fruitcake.Champagne.copy(alpha = 0.75f), 0.5f to Fruitcake.Champagne.copy(alpha = 0.12f), 1f to Fruitcake.Cranberry.copy(alpha = 0.55f)), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Image(mark, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size((size * 0.62f).dp))
    }
}

@Composable
private fun Mark(signature: Signature?, ring: HeroRing, size: Int, modifier: Modifier) {
    val accent = signature?.accent ?: Color(0xFFFFB340)
    Box(modifier.size((size + 34).dp), contentAlignment = Alignment.Center) {
        if (ring != HeroRing.None) Ring(ring, accent)
        if (signature === FruitcakeSignature) return@Box GlassMark(size)
        Image(
            Artwork.of(
                if (signature === DoomsdaySignature) "welcome_icon_doomsday" else "theme_icon_dark",
            ),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size.dp).clip(CircleShape),
        )
    }
}

@Composable
private fun Ring(ring: HeroRing, accent: Color) {
    val filled by animateFloatAsState(
        when (ring) {
            is HeroRing.Part -> ring.fraction
            HeroRing.Whole, HeroRing.Broken -> 1f
            else -> 0.24f
        },
        spring(1f, 120f),
        label = "ring_filled",
    )
    val turn = if (ring == HeroRing.Sweep) {
        rememberInfiniteTransition(label = "ring").animateFloat(0f, 360f, infiniteRepeatable(tween(1_300, easing = LinearEasing)), label = "ring_turn")
    } else {
        remember { mutableStateOf(0f) }
    }
    val ink = if (ring == HeroRing.Broken) Color(0xFFFF6259) else accent
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            val line = 4.dp.toPx()
            val inset = Offset(line / 2, line / 2)
            val box = Size(size.width - line, size.height - line)
            drawArc(Color.White.copy(alpha = 0.12f), 0f, 360f, false, inset, box, style = Stroke(line))
            drawArc(ink, turn.value - 90f, 360f * filled.coerceIn(0f, 1f), false, inset, box, style = Stroke(line, cap = StrokeCap.Round))
        },
    )
}

/** One fact about this install, as a tile of the grid under the picture. */
internal class Fact(val glyph: String, val label: String, val value: String, val detail: String? = null, val onClick: (() -> Unit)? = null)

@Composable
internal fun FactGrid(facts: List<Fact>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
        facts.chunked(3).forEach { row ->
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                row.forEach { FactTile(it, Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun FactTile(fact: Fact, modifier: Modifier) {
    val shape = RoundedCornerShape(22.dp)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, hovered && fact.onClick != null, pressedScale = 0.97f, hoverScale = 1.01f)
    Column(
        modifier
            .height(128.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .settingsGroup(shape)
            .pointerGlow(shape)
            .hoverable(interaction)
            .then(if (fact.onClick != null) Modifier.clickable(interaction, indication = null, onClick = fact.onClick) else Modifier)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsGlyph(fact.glyph, 22.dp)
            Spacer(Modifier.width(9.dp))
            Text(fact.label, fontSize = 13.sp, color = SettingsStyle.SecondaryLabel, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        Text(fact.value, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, color = SettingsStyle.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(fact.detail.orEmpty(), fontSize = 12.sp, lineHeight = 16.sp, color = SettingsStyle.SecondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** How much the picture cache holds right now; null until it has been counted. */
@Composable
internal fun rememberCacheSize(): String? {
    val size by produceState<String?>(null) {
        value = withContext(Dispatchers.IO) { AppStorage.format(AppStorage.sizeOf(AppStorage.imageCacheDir)) }
    }
    return size
}

internal fun connectFact(connected: Set<String>, paired: Int, onOpen: (() -> Unit)?): Fact = Fact(
    "devices",
    "Exhale Connect",
    if (connected.isNotEmpty()) "Connected" else if (paired > 0) "Not connected" else "Not paired",
    if (connected.isNotEmpty()) DesktopConnect.connectedPhoneName() else if (paired == 1) "1 device paired" else "$paired devices paired",
    onOpen,
)
