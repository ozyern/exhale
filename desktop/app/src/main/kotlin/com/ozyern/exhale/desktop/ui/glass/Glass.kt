/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.designsystem.glass.ExhaleGlassTokens
import com.ozyern.exhale.designsystem.glass.GlassIntensity
import com.ozyern.exhale.desktop.data.AppSettings

/**
 * Recording of the page content, for chrome that floats *over* it (the rail, the player bar).
 * Content must never sample this — a layer cannot draw itself. Same rule as the Android app.
 */
val LocalAppBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * True when glass is drawn as still frosted plates: Liquid glass switched off, Lite graphics (an older
 * PC, see [com.ozyern.exhale.desktop.data.Graphics]), or a bench run that measures without it.
 */
fun glassOff(): Boolean =
    !AppSettings.current.liquidGlass || com.ozyern.exhale.desktop.data.Graphics.lite || com.ozyern.exhale.desktop.ui.Bench.off("glass")

/**
 * Records the page into [backdrop] for glass to bend — unless no glass will read it, in which case the
 * recording, a second full draw of the page every frame, is skipped.
 */
fun Modifier.recordBackdrop(backdrop: LayerBackdrop): Modifier = if (glassOff()) this else layerBackdrop(backdrop)

/** Recording of what is painted *behind* a page's content, for glass inside that content. */
val LocalPageBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * The window's glass: what is behind saturated and frosted, held back just enough for white labels, then
 * bent at the rim, with light caught in two corners. [tintAlpha] and [blurRadius] are the surface's own
 * weight; the Clear ↔ Tinted slider ([GlassDial]) scales them, read while drawing.
 */
fun Modifier.liquidGlass(
    shape: Shape,
    backdrop: Backdrop,
    tintAlpha: Float = 0.32f,
    blurRadius: Dp = 48.dp,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier {
    // Appearance → Liquid glass off: a frosted plate with enough body to read over anything.
    if (glassOff()) return glassPlate(shape, base = Color(0xE6141014))
    // The shadow sits inside the layer block's own layer, so it moves and scales along with the pane.
    return (if (layerBlock != null) graphicsLayer(layerBlock) else this).paneShadow(shape, radius = 14.dp, alpha = 0.34f).glassPane(
        backdrop = backdrop,
        shape = shape,
        layerBlock = layerBlock,
        look = { liquidLook(tintAlpha, blurRadius) },
    ).specularRim(shape)
}

/**
 * [liquidGlass] at an [intensity] of its own, for choosing between them in setup: live even where the app's
 * own glass is still off.
 */
internal fun Modifier.sampleGlass(shape: Shape, backdrop: Backdrop, intensity: () -> Float, tintAlpha: Float = 0.32f, blurRadius: Dp = 48.dp): Modifier =
    paneShadow(shape, radius = 14.dp, alpha = 0.34f)
        .glassPane(backdrop = backdrop, shape = shape, look = { liquidLook(tintAlpha, blurRadius, ExhaleGlassTokens.intensity(intensity())) })
        .specularRim(shape, curve = { ExhaleGlassTokens.intensity(intensity()) })

private fun androidx.compose.ui.unit.Density.liquidLook(tintAlpha: Float, blurRadius: Dp, curve: GlassIntensity = GlassDial.curve): PaneLook {
    val frost = blurRadius.toPx() * 0.25f
    return PaneLook(
        blur = (frost * curve.blurScale).coerceAtMost(maxOf(ExhaleGlassTokens.MaxBlurDp.dp.toPx(), frost)).let { if (it > 0.5f) it else 0f },
        vibrant = true,
        shade = tintAlpha * ShadeShare * curve.tintScale,
        bend = 14.dp.toPx(),
        reach = 28.dp.toPx() * curve.refractionScale,
        deep = true,
    )
}

/** What's drawn by [liquidGlass] for a whole row of panes of the same [shape] at once, behind them. */
internal fun Modifier.liquidGlassParts(parts: GlassParts, shape: Shape, backdrop: Backdrop, tintAlpha: Float, blurRadius: Dp): Modifier =
    if (glassOff()) this else glassPane(backdrop, shape, parts = parts, look = { liquidLook(tintAlpha, blurRadius) })

/** One pane of such a row: its shadow and its rim, over glass the row has drawn. */
internal fun Modifier.liquidGlassPart(part: GlassParts.Part, shape: Shape): Modifier =
    if (glassOff()) glassPlate(shape, base = Color(0xE6141014))
    else paneShadow(shape, radius = 14.dp, alpha = 0.34f).onGloballyPositioned { part.at = it }.specularRim(shape)

/** Half the old black tint: the glass already pulls glare in, so the pane stays clear over dark pages. */
private const val ShadeShare = 0.5f

private val FlatShape = androidx.compose.foundation.shape.RoundedCornerShape(0.dp)

/** The sidebar pane's corners: a capsule like the player bar while it's down to its symbols, rounded inside the window's own once it's out. */
val SidebarShape = androidx.compose.foundation.shape.RoundedCornerShape(SidebarCorner)

private object SidebarCorner : androidx.compose.foundation.shape.CornerSize {
    private val Out = 16.dp
    private val Settled = 200.dp

    override fun toPx(shapeSize: androidx.compose.ui.geometry.Size, density: androidx.compose.ui.unit.Density): Float = with(density) {
        val narrow = com.ozyern.exhale.desktop.ui.shell.SidebarRailWidth.toPx()
        val out = ((shapeSize.width - narrow) / (Settled.toPx() - narrow)).coerceIn(0f, 1f)
        narrow / 2f + (Out.toPx() - narrow / 2f) * out
    }
}

/**
 * The sidebar: a pane of glass floating inside the window, inset from its edges, with
 * rounded corners, a hairline rim and a soft shadow lifting it off the page. What's behind is
 * saturated and heavily blurred under a neutral graphite, so the frost reads clean rather than tinted.
 */
fun Modifier.sidebarGlass(backdrop: Backdrop): Modifier {
    if (glassOff()) return background(Color(0xF5222224), SidebarShape).specularRim(SidebarShape, 0.3f)
    return paneShadow(SidebarShape, radius = 18.dp, alpha = 0.30f).glassPane(
        backdrop = backdrop,
        shape = SidebarShape,
        look = {
            val curve = GlassDial.curve
            PaneLook(
                blur = (40.dp.toPx() * curve.blurScale).coerceIn(10.dp.toPx(), 60.dp.toPx()),
                vibrant = true,
                shade = 0.20f * curve.tintScale,
                bend = 10.dp.toPx(),
                reach = 18.dp.toPx() * curve.refractionScale,
            )
        },
    ).specularRim(SidebarShape, 0.42f)
}

/**
 * The blur at the foot of the sidebar, under you: the rows scrolling beneath are recorded in
 * [backdrop] and drawn back here blurred. Feathered at the top by [featherHeight], so the blur
 * comes on gradually instead of starting at a hard line.
 */
fun Modifier.progressiveBlur(backdrop: Backdrop, featherHeight: Dp, blurRadius: Dp = 10.dp): Modifier = if (glassOff()) this else composed {
    var height by remember { mutableIntStateOf(1) }
    onSizeChanged { height = it.height.coerceAtLeast(1) }.glassPane(
        backdrop = backdrop,
        shape = FlatShape,
        look = { PaneLook(blur = blurRadius.toPx(), fade = PaneFade(0f, featherHeight.toPx() / height, 1f, 1f)) },
    )
}

/**
 * The same blur hung from the top edge, where a page's rows leave the window: strongest there, gone by its foot.
 * Where the rows are cut off [edge] of the way down it, it comes in over that much, without a line of its own.
 */
fun Modifier.topEdgeBlur(backdrop: Backdrop, blurRadius: Dp = 9.dp, edge: Float = 0f): Modifier = if (glassOff()) this else glassPane(
    backdrop = backdrop,
    shape = FlatShape,
    look = { PaneLook(blur = blurRadius.toPx(), fade = if (edge > 0f) PaneFade(0f, edge, 1f, 0f) else TopEdge) },
)

private val TopEdge = PaneFade(1f, 0.45f, 0.85f, 0f)

/**
 * Fades what's drawn out toward the bottom: fully there down to [fadeEnd] minus [fadeLength], gone
 * by [fadeEnd] above the bottom edge. The sharp copy of the sidebar's rows, under the blurred one.
 */
fun Modifier.fadeOutBottom(fadeLength: Dp, fadeEnd: Dp): Modifier =
    graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val end = (size.height - fadeEnd.toPx()).coerceAtLeast(1f)
            val start = (end - fadeLength.toPx()).coerceAtLeast(0f)
            drawRect(
                Brush.verticalGradient(0f to Color.Black, (start / size.height) to Color.Black, (end / size.height) to Color.Transparent, 1f to Color.Transparent),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
            )
        }

/**
 * The tonal glass plate for cards and placeholders, where there is nothing worth refracting:
 * gradient fill, diagonal sheen, bright rim. Port of the Android `liquidGlassSurface` (dark branch).
 */
fun Modifier.glassPlate(shape: Shape, base: Color = Color.Unspecified): Modifier {
    val fill = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.045f)))
    val sheen = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.11f),
        0.42f to Color.Transparent,
        1f to Color.Transparent,
    )
    val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.04f)))
    return clip(shape)
        .then(if (base != Color.Unspecified) Modifier.background(base) else Modifier)
        .background(fill)
        .background(sheen)
        .border(1.dp, rim, shape)
}

/**
 * Whether the glass here travels with a page. A pane that moves has to frost what is behind it again on every
 * frame of a scroll, so on a page it is [stillGlass], and only what stays put over the page is the real thing.
 */
val LocalGlassTravels = staticCompositionLocalOf { false }

/** Around something fixed over a page, such as its toolbar: its glass is live. */
@Composable
fun FixedGlass(content: @Composable () -> Unit) = CompositionLocalProvider(LocalGlassTravels provides false, content = content)

/**
 * Glass for what scrolls: the same body, film and rim as [liquidGlass] with nothing recorded or blurred
 * behind it. The Clear ↔ Tinted slider still moves it.
 */
fun Modifier.stillGlass(shape: Shape, tintAlpha: Float = 0.22f, rim: Float = 0.5f): Modifier = clip(shape)
    .drawWithCache {
        val sheen = Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.13f),
            0.45f to Color.White.copy(alpha = 0.045f),
            1f to Color.White.copy(alpha = 0.07f),
            start = androidx.compose.ui.geometry.Offset.Zero,
            end = androidx.compose.ui.geometry.Offset(size.width, size.height),
        )
        onDrawBehind {
            val film = glassFilm
            drawRect(Color.Black.copy(alpha = (tintAlpha * GlassDial.curve.tintScale).coerceIn(0f, 0.7f)))
            if (film != null) drawRect(film.copy(alpha = (film.alpha * 2.2f).coerceAtMost(0.4f)))
            drawRect(sheen)
        }
    }
    .specularRim(shape, rim)

/**
 * Paints [background] into a layer and draws [content] over it as a sibling, publishing that layer
 * as [LocalPageBackdrop] — so glass inside the page refracts the page's own ground.
 */
@Composable
fun PageBackdropHost(
    modifier: Modifier = Modifier,
    backdrop: LayerBackdrop = rememberLayerBackdrop(),
    background: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier) {
        Box(Modifier.matchParentSize().recordBackdrop(backdrop), content = background)
        CompositionLocalProvider(LocalPageBackdrop provides backdrop, LocalGlassTravels provides true) {
            Box(Modifier.fillMaxSize(), content = content)
        }
    }
}
