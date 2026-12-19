/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.glass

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
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.effects.runtimeShaderEffect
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

/**
 * White light caught in the bevel of a pane: it pools in the top-left corner, is answered at the bottom
 * right, and is all but gone along the sides between them.
 */
fun Modifier.specularRim(shape: Shape, strength: Float = 0.5f, width: Dp = 0.8.dp): Modifier = drawWithCache {
    val edge = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    val light = Brush.linearGradient(
        0f to Color.White,
        0.3f to Color.White.copy(alpha = 0.16f),
        0.7f to Color.White.copy(alpha = 0.10f),
        1f to Color.White.copy(alpha = 0.7f),
        start = Offset.Zero,
        end = Offset(size.width, size.height),
    )
    onDrawWithContent {
        drawContent()
        val lit = (strength * GlassDial.curve.rimScale).coerceIn(0f, 1f)
        clipPath(edge) {
            drawPath(edge, light, alpha = lit * 0.55f, style = Stroke(width.toPx() * 2f))
            drawPath(edge, light, alpha = lit * 0.18f, style = Stroke(width.toPx() * 3.6f))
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

/**
 * Keeps white labels readable on clear glass: an even [shade], and glare behind the pane pulled in while
 * darker colour is left alone, so covers still glow through.
 */
internal fun BackdropEffectScope.settle(shade: Float) {
    val film = glassFilm
    runtimeShaderEffect("GlassSettle", SettleShader, "content") {
        setFloatUniform("shade", shade.coerceIn(0f, ExhaleGlassTokens.MaxTintAlpha))
        setFloatUniform("film", film?.red ?: 0f, film?.green ?: 0f, film?.blue ?: 0f, film?.alpha ?: 0f)
    }
}

private const val SettleShader = """
uniform shader content;
uniform float shade;
uniform float4 film;
half4 main(float2 at) {
    half4 c = content.eval(at);
    float l = dot(float3(c.rgb), float3(0.2126, 0.7152, 0.0722));
    float pull = 0.5 * smoothstep(0.45, 0.95, l);
    half3 lit = c.rgb * half(1.0 - clamp(shade + pull, 0.0, 0.92));
    return half4(mix(lit, half3(film.rgb) * c.a, half(film.a)), c.a);
}
"""
