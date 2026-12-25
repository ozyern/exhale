/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import android.animation.ValueAnimator
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import com.ozyern.exhale.constants.ReduceDynamicBlurKey
import com.ozyern.exhale.constants.UnderArtGlowKey
import com.ozyern.exhale.ui.component.LocalAppMotionFrozen
import com.ozyern.exhale.ui.component.rememberAmbientSeconds
import com.ozyern.exhale.ui.component.stretchedFrom
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import com.ozyern.exhale.constants.UnderArtGlow as GlowLevel

/**
 * Where the open player has its cover, in the player's own pixels, so the light under it knows
 * which edge to spill from. The cover reports itself when it is laid out, which is rare (open,
 * rotation, a fold), so this redraws the light only then.
 */
object UnderArtStage {
    /** The cover's bounds; empty until the player has laid one out. */
    var cover: Rect by mutableStateOf(Rect.Zero)

    /** Side-by-side player: the cover's right edge faces the controls instead of its foot. */
    var sideBySide: Boolean by mutableStateOf(false)

    /** Side by side, with a full-bleed cover fading away towards the controls instead of ending at an edge. */
    var dissolves: Boolean by mutableStateOf(false)

    /** 0 on the player, 1 on lyrics or the queue. */
    var pageProgress: () -> Float by mutableStateOf({ 0f })
}

/** The light the cover casts: the spill under its edge and the two pools that drift behind the controls. */
@androidx.compose.runtime.Immutable
internal data class UnderArtPalette(val spill: Color, val aura: Color, val accent: Color)

/**
 * The palette for [gradient], cleaned up to read as light. A cover's average is often a grey or a
 * brown, and a grey light only fogs the ground, so every colour is lifted to a clean, bright tone
 * of its hue and colourless ones become a soft neutral white instead of a dirty one.
 */
internal fun underArtPalette(gradient: NowPlayingGradient): UnderArtPalette {
    val vivid = gradient.vivid
    val spill = lightTone(vivid ?: gradient.top)
    val aura = lightTone(gradient.second ?: vivid ?: gradient.bottom)
    val accent = lightTone(gradient.bottom, borrowHue = vivid)
    return UnderArtPalette(spill, aura, accent)
}

private fun lightTone(argb: Int, borrowHue: Int? = null): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    // A muddy mid tone (greyed browns, olives, khaki) borrows the cover's clean hue if it has one.
    val muddy = hsv[1] in 0.08f..0.45f && hsv[2] < 0.75f
    if (muddy && borrowHue != null) {
        val vivid = FloatArray(3)
        android.graphics.Color.colorToHSV(borrowHue, vivid)
        hsv[0] = vivid[0]
        hsv[1] = vivid[1]
    }
    if (hsv[1] < 0.12f) {
        // Colourless: a soft white light rather than grey paint.
        hsv[1] = 0.04f
        hsv[2] = 0.92f
    } else {
        hsv[1] = hsv[1].coerceIn(0.38f, 0.82f)
        hsv[2] = 1f
    }
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * Light from the cover, under it: a soft reflection just past its lower edge (its right edge on the
 * side-by-side player), and two pools of its colour breathing slowly behind the title, the seek bar
 * and the transport. Brighter and moving while music plays, settling dimmer and still when it stops.
 *
 * One AGSL pass at half resolution on Android 13+, a few radial gradients below it. The palette is
 * worked out once per cover; only the clock moves, and only in the draw phase, stepped with the rest
 * of the player's ambient motion so it shares their frames. It is still whenever nobody would see it
 * move: paused, folded into the mini player, scrolling, low-power or reduced motion.
 *
 * Under [pureBlack] it melts into true black before the transport, so the deck stays #000000.
 */
@Composable
internal fun UnderArtGlow(
    gradient: NowPlayingGradient?,
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
) {
    val (level) = rememberEnumPreference(UnderArtGlowKey, GlowLevel.SOFT)
    if (level == GlowLevel.OFF || gradient == null) return
    val palette = remember(gradient) { underArtPalette(gradient) }
    // Track changes and swipes fade from one cover's light into the next, through Oklab, so no hue
    // pops and no grey shows half-way.
    val spill = animateColorAsState(palette.spill, tween(GLOW_FADE_MS), label = "underArtSpill")
    val aura = animateColorAsState(palette.aura, tween(GLOW_FADE_MS), label = "underArtAura")
    val accent = animateColorAsState(palette.accent, tween(GLOW_FADE_MS), label = "underArtAccent")

    val playing = com.ozyern.exhale.LocalPlayerConnection.current?.isPlaying
        ?.collectAsState()?.value ?: false
    val energy = animateFloatAsState(
        if (playing) 1f else 0f,
        tween(if (playing) 900 else 1_600, easing = FastOutSlowInEasing),
        label = "underArtEnergy",
    )
    val folded by remember { derivedStateOf { PlayerMorph.progress < 0.01f } }
    val frozen by LocalAppMotionFrozen.current
    val (reduceMotion) = rememberPreference(ReduceDynamicBlurKey, false)
    val still = reduceMotion || !ValueAnimator.areAnimatorsEnabled()
    // Lyrics and the queue cover it completely.
    val covered by remember { derivedStateOf { UnderArtStage.pageProgress() > 0.99f } }
    val clock = rememberAmbientSeconds(running = playing && !folded && !frozen && !still && !covered)
    val strength = if (level == GlowLevel.VIVID) 1f else 0.62f

    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(GlowAgsl) }.getOrNull()
        } else null
    }
    val brush = remember(shader) { shader?.let { ShaderBrush(it) } }

    Box(
        modifier
            .fillMaxSize()
            // Its own layer: a step of the light redraws the light, not the bleed under it.
            .graphicsLayer { alpha = (1f - UnderArtStage.pageProgress()).coerceIn(0f, 1f) },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .stretchedFrom(RENDER_SCALE)
                .drawBehind {
                    val edge = glowEdge(size.width, size.height, RENDER_SCALE)
                    val t = clock.value
                    val e = energy.value
                    if (shader != null && brush != null) {
                        shader.setFloatUniform("size", size.width, size.height)
                        shader.setFloatUniform("time", t)
                        shader.setFloatUniform("edge", edge.seam, (if (edge.sideways) 1f else 0f) + if (UnderArtStage.dissolves) 2f else 0f, edge.from, edge.to)
                        shader.setColorUniform("spill", spill.value.toArgb())
                        shader.setColorUniform("aura", aura.value.toArgb())
                        shader.setColorUniform("accent", accent.value.toArgb())
                        shader.setFloatUniform("energy", e)
                        shader.setFloatUniform("strength", strength)
                        shader.setFloatUniform("melt", if (pureBlack) 1f else 0f)
                        drawRect(brush)
                    } else {
                        drawGlowFallback(edge, t, e, strength, pureBlack, spill.value, aura.value, accent.value)
                    }
                },
        )
    }
}

/** The cover edge the light leaves from, in the (scaled-down) drawing's pixels. */
private class GlowEdge(val seam: Float, val sideways: Boolean, val from: Float, val to: Float)

private fun glowEdge(width: Float, height: Float, scale: Int): GlowEdge {
    val cover = UnderArtStage.cover
    val sideways = UnderArtStage.sideBySide
    if (cover.isEmpty) {
        // Not laid out yet: where the hero cover ends on a portrait player.
        val seam = heroSeamPx(width, height)
        return GlowEdge(seam, false, 0f, width)
    }
    val r = Rect(cover.left / scale, cover.top / scale, cover.right / scale, cover.bottom / scale)
    return if (sideways) GlowEdge(r.right, true, r.top, r.bottom) else GlowEdge(r.bottom, false, r.left, r.right)
}

/**
 * Below Android 13: the same light from radial gradients, the spill squashed into an ellipse along
 * the cover's edge and the pools drifting on the same curves as the shader's.
 */
private fun DrawScope.drawGlowFallback(
    edge: GlowEdge,
    t: Float,
    energy: Float,
    strength: Float,
    pureBlack: Boolean,
    spill: Color,
    aura: Color,
    accent: Color,
) {
    // Draw as if the edge were horizontal; sideways players turn the canvas a quarter.
    val w = if (edge.sideways) size.height else size.width
    val h = if (edge.sideways) size.width else size.height
    val level = strength * (0.55f + 0.45f * energy)
    val deck = (h - edge.seam).coerceAtLeast(1f)
    val melt = if (pureBlack) 0.55f else 1f
    withTransform({
        if (edge.sideways) {
            // x' = y, y' = x: a mirror across the diagonal.
            rotate(90f, Offset.Zero)
            scale(1f, -1f, Offset.Zero)
        }
    }) {
        val span = (edge.to - edge.from).coerceAtLeast(1f)
        val centre = Offset((edge.from + edge.to) / 2f + sin(t * 0.21f) * 0.04f * span * energy, edge.seam)
        val reach = span * 0.62f
        withTransform({ scale(1f, 0.32f, centre) }) {
            drawCircle(
                Brush.radialGradient(
                    0f to spill.copy(alpha = 0.42f * level),
                    0.45f to spill.copy(alpha = 0.16f * level),
                    1f to Color.Transparent,
                    center = centre,
                    radius = reach,
                ),
                radius = reach,
                center = centre,
            )
        }
        fun pool(colour: Color, x: Float, y: Float, radius: Float, phase: Float) {
            val breathe = 0.82f + 0.18f * sin(t * 0.55f + phase) * energy
            val c = Offset(w * x, edge.seam + deck * y)
            val r = w * radius
            drawCircle(
                Brush.radialGradient(
                    0f to colour.copy(alpha = 0.20f * level * breathe * melt),
                    1f to Color.Transparent,
                    center = c,
                    radius = r,
                ),
                radius = r,
                center = c,
            )
        }
        pool(aura, 0.5f + 0.26f * sin(t * 0.07f), 0.28f + 0.06f * cos(t * 0.05f), 0.62f, 0f)
        // The lower pool sits where pure black has to be black.
        if (!pureBlack) pool(accent, 0.28f + 0.14f * sin(t * 0.05f + 2f), 0.62f + 0.07f * cos(t * 0.06f + 1f), 0.5f, 2.1f)
    }
}

/**
 * The light, in one pass. Everything is worked out in a frame where the cover's edge runs along
 * x and the deck lies below it, so the side-by-side player is the same light turned a quarter.
 * Output is premultiplied and mostly additive: light on the ground rather than paint over it.
 */
private const val GlowAgsl = """
uniform float2 size;
uniform float time;
uniform float4 edge;      // seam, sideways (0/1) plus 2 for a cover that fades away, edge start, edge end
layout(color) uniform half4 spill;
layout(color) uniform half4 aura;
layout(color) uniform half4 accent;
uniform float energy;
uniform float strength;
uniform float melt;

half pool(float2 q, float2 c, float r) {
    float2 d = (q - c) / r;
    return half(exp(-dot(d, d) * 2.2));
}

half4 main(float2 fragCoord) {
    bool sideways = mod(edge.y, 2.0) > 0.5;
    float2 p = sideways ? fragCoord.yx : fragCoord;
    float2 s = sideways ? size.yx : size;
    float seam = edge.x;
    float span = max(edge.w - edge.z, 1.0);
    float deck = max(s.y - seam, 1.0);
    // A cover that fades away shows the ground before its edge: the light comes up with the fade, or
    // the stretch it left unlit would stand there as a dark band.
    bool fading = edge.y > 1.5;
    if (!fading && p.y < seam - 2.0) return half4(0.0);
    half enter = fading ? half(smoothstep(seam * 0.42, seam * 1.04, p.y)) : half(1.0);

    // The reflection: as wide as the cover, hugging its edge, gone within a short reach.
    float drift = sin(time * 0.21) * 0.04 * energy;
    float u = (p.x - (edge.z + edge.w) * 0.5) / span - drift;
    float v = max(p.y - seam, 0.0) / deck;
    // Under a cover that fades away it is a wide, low light: a tight one would draw a bright bar at the join.
    half glint = half(exp(-u * u * (fading ? 1.6 : 4.6)) * (fading ? 0.3 * exp(-v * 1.8) : exp(-v * 7.5)) * (fading ? 1.0 : smoothstep(-2.0, 6.0, p.y - seam)));

    // Two pools drifting behind the controls, breathing on slow, unrelated beats.
    float2 q = float2(p.x / s.x, v * deck / s.x);
    float aspect = deck / s.x;
    half b1 = half(0.82 + 0.18 * sin(time * 0.55) * energy);
    half b2 = half(0.82 + 0.18 * sin(time * 0.55 + 2.1) * energy);
    half a = pool(q, float2(0.5 + 0.26 * sin(time * 0.07), (0.28 + 0.06 * cos(time * 0.05)) * aspect), 0.62) * b1;
    half c = pool(q, float2(0.28 + 0.14 * sin(time * 0.05 + 2.0), (0.62 + 0.07 * cos(time * 0.06 + 1.0)) * aspect), 0.5) * b2;

    half level = half(strength * (0.55 + 0.45 * energy));
    half3 light = spill.rgb * glint * 0.42 + aura.rgb * a * 0.20 + accent.rgb * c * 0.20;
    // Pure black: the colour leaves the deck well before the transport, so the ground there is #000000.
    light *= half(1.0 - melt * smoothstep(0.18, 0.62, v)) * level * enter;

    // Dither where there is light, never on black: a smooth falloff on an 8-bit panel bands otherwise.
    half peak = max(light.r, max(light.g, light.b));
    float n = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
    light += half(n / 160.0) * step(half(0.003), peak);
    light = max(light, half3(0.0));
    peak = max(light.r, max(light.g, light.b));
    return half4(light, clamp(peak * half(0.6), half(0.0), half(1.0)));
}
"""

/** The light is soft all over: half resolution is the same picture at a quarter of the pixels. */
private const val RENDER_SCALE = 2

/** A new cover's light fades in slower than the artwork crossfade, so it settles after it. */
private const val GLOW_FADE_MS = 1_200
