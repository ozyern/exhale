/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.glass

import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.isSimple
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.designsystem.glass.ExhaleGlassTokens
import com.ozyern.exhale.designsystem.glass.GlassIntensity
import kotlinx.coroutines.launch

/**
 * Settings → Liquid glass → Clear ↔ Tinted, where every pane reads it while drawing: the slider moves
 * all of the window's glass at once without recomposing any of it.
 */
object GlassDial {
    var intensity by mutableFloatStateOf(AppSettings.current.glassIntensity)
        private set

    val curve: GlassIntensity get() = ExhaleGlassTokens.intensity(intensity)

    fun preview(value: Float) {
        intensity = value.coerceIn(0f, 1f)
    }

    fun commit() = AppSettings.update { it.copy(glassIntensity = intensity) }
}

/** A theme's film over the glass, e.g. Doomsday's gunmetal; null for plain crystal. */
var glassFilm: Color? by mutableStateOf(null)

/** The light a theme catches in the edge of its glass, the colour that answers it at the far corner, and how strongly. */
class RimMetal(val lit: Color, val answer: Color, val strength: Float = 1f)

/** Null for plain white light. */
var glassRim: RimMetal? by mutableStateOf(null)

/**
 * White light caught in the bevel of a pane: it pools in the top-left corner, is answered at the bottom
 * right, and is all but gone along the sides between them.
 */
fun Modifier.specularRim(shape: Shape, strength: Float = 0.5f, width: Dp = 0.8.dp, curve: () -> GlassIntensity = { GlassDial.curve }): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val metal = glassRim
    val lit = metal?.lit ?: Color.White
    val answer = metal?.answer ?: Color.White
    val shine = metal?.strength ?: 1f
    val light = Brush.linearGradient(
        0f to lit,
        0.3f to lit.copy(alpha = 0.16f),
        0.7f to answer.copy(alpha = 0.10f),
        1f to answer.copy(alpha = if (metal != null) 0.9f else 0.7f),
        start = Offset.Zero,
        end = Offset(size.width, size.height),
    )
    val round = (outline as? Outline.Rounded)?.roundRect?.takeIf { it.isSimple }
    if (round != null) {
        // The same line as below, along a path that is already inside the edge: nothing to cut to shape,
        // which on a page of cards was a fifth of every frame.
        fun DrawScope.line(thick: Float, alpha: Float) {
            if (round.width <= thick || round.height <= thick) return
            val corner = (round.topLeftCornerRadius.x - thick / 2f).coerceAtLeast(0f)
            drawRoundRect(light, Offset(thick / 2f, thick / 2f), Size(size.width - thick, size.height - thick), CornerRadius(corner), alpha, Stroke(thick))
        }
        return@drawWithCache onDrawWithContent {
            drawContent()
            val shown = (strength * shine * curve().rimScale).coerceIn(0f, 1f)
            line(width.toPx(), shown * 0.55f)
            line(width.toPx() * 1.8f, shown * 0.18f)
        }
    }
    val edge = Path().apply { addOutline(outline) }
    onDrawWithContent {
        drawContent()
        val shown = (strength * shine * curve().rimScale).coerceIn(0f, 1f)
        clipPath(edge) {
            drawPath(edge, light, alpha = shown * 0.55f, style = Stroke(width.toPx() * 2f))
            drawPath(edge, light, alpha = shown * 0.18f, style = Stroke(width.toPx() * 3.6f))
        }
    }
}

/**
 * Light under the pointer: a soft spot follows it across the pane and brightens while a button is held,
 * clipped to [shape]. Watches the pointer without taking anything from what is inside.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.pointerGlow(shape: Shape, radius: Dp = 120.dp, strength: Float = 0.10f): Modifier = composed {
    val scope = rememberCoroutineScope()
    val presence = remember { Animatable(0f) }
    var at by remember { mutableStateOf(Offset.Zero) }
    fun aim(target: Float) {
        if (presence.targetValue != target) scope.launch { presence.animateTo(target, spring(0.8f, 300f)) }
    }
    onPointerEvent(PointerEventType.Enter, PointerEventPass.Initial) { at = it.changes.first().position; aim(0.6f) }
        .onPointerEvent(PointerEventType.Move, PointerEventPass.Initial) { event ->
            at = event.changes.first().position
            aim(if (event.changes.any { it.pressed }) 1f else 0.6f)
        }
        .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { at = it.changes.first().position; aim(1f) }
        .onPointerEvent(PointerEventType.Release, PointerEventPass.Initial) { aim(0.6f) }
        .onPointerEvent(PointerEventType.Exit, PointerEventPass.Initial) { aim(0f) }
        .drawWithContent {
            val shown = presence.value
            if (shown > 0.005f) {
                val pane = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithContent)) }
                clipPath(pane) {
                    drawRect(
                        Brush.radialGradient(
                            0f to Color.White.copy(alpha = strength * shown),
                            0.35f to Color.White.copy(alpha = strength * 0.6f * shown),
                            1f to Color.Transparent,
                            center = at,
                            radius = radius.toPx(),
                        ),
                        blendMode = BlendMode.Plus,
                    )
                }
            }
            drawContent()
        }
}
