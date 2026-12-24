/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.ozyern.exhale.ui.component.glass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.ui.component.backdrop.Backdrop
import com.ozyern.exhale.ui.component.backdrop.drawPlainBackdrop
import com.ozyern.exhale.ui.component.backdrop.effects.blur
import com.ozyern.exhale.ui.component.backdrop.effects.colorControls
import com.ozyern.exhale.ui.component.backdrop.effects.runtimeShaderEffect
import org.intellij.lang.annotations.Language

/**
 * A panel of liquid and the droplet it came out of, in the pixels of the node that draws them.
 * While the two are closer than [neck] their surfaces join, so the panel pours out of the droplet,
 * stretches a neck and pinches off. A [dropRadius] of 0 leaves the panel alone.
 */
@Immutable
data class DropletGeometry(
    val panelCenter: Offset,
    val panelSize: Size,
    val cornerRadius: Float,
    val dropCenter: Offset,
    val dropRadius: Float,
    val neck: Float,
    /** How much of a lens it is yet, 0..1: frost, refraction and rim all grow with it. */
    val presence: Float = 1f,
) {}

/** How the liquid bends, frosts and catches light. Lengths in dp. */
@Immutable
data class DropletOptics(
    val blurDp: Float,
    val saturation: Float,
    val lensHeightDp: Float,
    val lensAmountDp: Float,
    val dispersion: Float,
    val rimAlpha: Float,
    val rimWidthDp: Float = 0.8f,
    /** Darkening inside the edge where no light lands. */
    val innerShade: Float = 0f,
    /** For panels that are clipped to their own corners: the edge matches the clip, and nothing is read from off the page. */
    val sealed: Boolean = false,
    /** Bends towards the middle as well as away from the edge, so the pane magnifies like a dome. */
    val depth: Boolean = false,
    /**
     * How far the glass gives way to the page for its labels. Read from the page's overall brightness,
     * not pixel by pixel: a bright button on a dark page keeps shining through.
     */
    val legibility: Float,
    /** Even shade over the whole pane, on top of [legibility]. */
    val shade: Float,
    val shadowAlpha: Float,
    /** Lift on what comes through, so blurred colour glows instead of going grey. */
    val gain: Float = 1f,
    val dark: Boolean,
    /** How much brighter than its surroundings a light under the glass is made to shine. */
    val glow: Float = 0f,
)

/**
 * Draws [geometry] as one body of glass over the live [backdrop]: frost, then a single AGSL pass for
 * silhouette, refraction, rim and shadow, all off the same distance field. [geometry] is read while
 * drawing, so animating it never recomposes.
 */
fun Modifier.liquidDroplet(
    backdrop: Backdrop,
    optics: DropletOptics,
    geometry: Density.(Size) -> DropletGeometry?,
): Modifier = drawPlainBackdrop(
    backdrop = backdrop,
    shape = { RectangleShape },
    effects = {
        val g = geometry(size)
        colorControls(saturation = optics.saturation)
        val presence = (g?.presence ?: 1f).coerceIn(0f, 1f)
        val frost = optics.blurDp.dp.toPx() * presence
        if (frost > 0.5f) blur(frost)
        val inset = padding
        runtimeShaderEffect("LiquidDroplet", LiquidDropletShader, "content") {
            setFloatUniform("inset", inset)
            setFloatUniform("panelCenter", g?.panelCenter?.x ?: 0f, g?.panelCenter?.y ?: 0f)
            setFloatUniform("panelHalf", (g?.panelSize?.width ?: 0f) / 2f, (g?.panelSize?.height ?: 0f) / 2f)
            setFloatUniform("extent", size.width + inset * 2f, size.height + inset * 2f)
            val half = (g?.panelSize?.minDimension ?: 0f) / 2f
            val radius = g?.cornerRadius ?: 0f
            // A capsule has nowhere to start its curve from, so a corner goes round as it nears one.
            val smooth = if (optics.sealed || half <= 0f) 0f else ((1f - radius / half) / 0.3f).coerceIn(0f, 1f)
            setFloatUniform("corner", dropletCorner(radius * (1f + ContinuousReach * smooth), g?.panelSize ?: Size.Zero))
            setFloatUniform("squircle", 2f + 0.5f * smooth)
            setFloatUniform("closed", if (optics.sealed) 1f else 0f)
            setFloatUniform("dropCenter", g?.dropCenter?.x ?: 0f, g?.dropCenter?.y ?: 0f)
            setFloatUniform("dropRadius", g?.dropRadius ?: 0f)
            setFloatUniform("neck", (g?.neck ?: 1f).coerceAtLeast(1f))
            setFloatUniform("lens", optics.lensHeightDp.dp.toPx().coerceAtLeast(1f), optics.lensAmountDp.dp.toPx() * presence)
            setFloatUniform("dispersion", optics.dispersion)
            setFloatUniform("rim", optics.rimWidthDp.dp.toPx(), optics.rimAlpha * presence)
            setFloatUniform("legibility", optics.legibility, optics.shade)
            setFloatUniform("gain", optics.gain)
            setFloatUniform("body", optics.innerShade * presence, if (optics.depth) 1f else 0f)
            setFloatUniform("shadow", 24.dp.toPx(), optics.shadowAlpha)
            setFloatUniform("dark", if (optics.dark) 1f else 0f)
            setFloatUniform("glow", optics.glow, GlowReachDp.dp.toPx())
            setFloatUniform("drawn", if (g == null) 0f else 1f)
        }
    },
)

/** How much further out a continuous corner starts than a round one that looks the same size. */
private const val ContinuousReach = 0.21f

/** The corner the field is measured with. At least a pixel, since a corner of 0 has no outside to measure. */
internal fun dropletCorner(radius: Float, panel: Size): Float =
    radius.coerceAtMost(panel.minDimension / 2f).coerceAtLeast(1f)

/** Just past a transport glyph's half width: near enough to be its surroundings, far enough to miss it. */
private const val GlowReachDp = 24f

@Language("AGSL")
private const val LiquidDropletShader = """
uniform shader content;
uniform float inset;
uniform float2 extent;
uniform float2 panelCenter;
uniform float2 panelHalf;
uniform float corner;
uniform float squircle;
uniform float closed;
uniform float2 dropCenter;
uniform float dropRadius;
uniform float neck;
uniform float2 lens;
uniform float dispersion;
uniform float2 rim;
uniform float2 legibility;
uniform float gain;
uniform float2 body;
uniform float2 shadow;
uniform float dark;
uniform float drawn;
uniform float2 glow;

float panelField(float2 p) {
    float2 q = abs(p - panelCenter) - (panelHalf - float2(corner));
    float2 o = max(q, 0.0) / corner;
    float bend = pow(pow(o.x, squircle) + pow(o.y, squircle), 1.0 / squircle);
    return bend * corner - corner + min(max(q.x, q.y), 0.0);
}

float field(float2 p) {
    float panel = panelField(p);
    if (dropRadius <= 0.5) return panel;
    float drop = length(p - dropCenter) - dropRadius;
    float h = clamp(0.5 + 0.5 * (drop - panel) / neck, 0.0, 1.0);
    return mix(drop, panel, h) - neck * h * (1.0 - h);
}

float luma(half3 c) { return dot(float3(c), float3(0.2126, 0.7152, 0.0722)); }

// The page at a point. A closed panel never reads outside what was captured, and gets back the light
// a half-covered pixel lost: a bent ray that ran off the page would paint its corners black.
half3 page(float2 at) {
    if (closed < 0.5) return content.eval(at).rgb;
    half4 s = content.eval(clamp(at, float2(0.5), extent - float2(0.5)));
    half3 tone = dark > 0.5 ? half3(0.11) : half3(0.96);
    return mix(tone, min(s.rgb / max(s.a, half(0.004)), half3(1.0)), smoothstep(half(0.0), half(0.25), s.a));
}

float ground() {
    float2 at = panelCenter + float2(inset);
    float2 d = panelHalf * 0.62;
    return (luma(page(at + float2(-d.x, -d.y))) + luma(page(at + float2(d.x, -d.y)))
        + luma(page(at + float2(-d.x, d.y))) + luma(page(at + float2(d.x, d.y)))) * 0.25;
}

half3 settle(half3 c) {
    float l = ground();
    if (dark > 0.5) {
        float pull = legibility.x * smoothstep(0.55, 0.95, l);
        return c * half(gain * (1.0 - clamp(legibility.y + pull, 0.0, 0.92)));
    }
    float lift = clamp(legibility.y + legibility.x * (1.0 - smoothstep(0.25, 0.9, l)), 0.0, 0.92);
    return mix(c, half3(0.985), half(lift));
}

// Blur spreads a button until it is hardly brighter than the page. What stands out gets its light back.
half3 shine(half3 c, float2 at) {
    float around = (luma(page(at + float2(glow.y, glow.y))) + luma(page(at + float2(-glow.y, glow.y)))
        + luma(page(at + float2(glow.y, -glow.y))) + luma(page(at - float2(glow.y, glow.y)))) * 0.25;
    return c + half3(half(max(luma(c) - around, 0.0) * glow.x));
}

half4 main(float2 coord) {
    if (drawn < 0.5) return half4(0.0);
    float2 p = coord - float2(inset);
    float sd = field(p);
    float cover = clamp(0.5 - sd, 0.0, 1.0);
    float cast = 0.0;
    if (cover < 1.0 && shadow.y > 0.0) {
        float fall = max(field(p - float2(0.0, shadow.x * 0.35)) / shadow.x, 0.0);
        cast = shadow.y * exp(-fall * fall * 2.5);
    }
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, half(cast));
    float2 e = float2(1.0, 0.0);
    float2 slope = float2(field(p + e.xy) - field(p - e.xy), field(p + e.yx) - field(p - e.yx));
    float2 normal = slope / max(length(slope), 0.0001);

    float depth = max(-sd, 0.0);
    float edge = clamp(1.0 - depth / lens.x, 0.0, 1.0);
    float bend = (1.0 - sqrt(1.0 - edge * edge)) * lens.y;
    float2 towards = p - panelCenter;
    float2 pull = body.y > 0.5 ? normalize(normal + towards / max(length(towards), 1.0)) : normal;
    float2 at = coord - pull * bend;
    half3 c;
    if (edge > 0.0 && dispersion > 0.0) {
        float2 split = pull * bend * dispersion;
        c = half3(page(at + split).r, page(at).g, page(at - split).b);
    } else {
        c = page(at);
    }
    c = settle(c);
    if (glow.x > 0.0) c = min(shine(c, at), half3(1.0));

    // Light from the top left, caught as a hairline: in the two corners along it, less along the top and
    // bottom, next to none down the upright sides. Inside it the pane only ever darkens.
    float facing = dot(normal, float2(-0.7071, -0.7071));
    float lit = max(pow(abs(facing), 4.0) * (facing > 0.0 ? 1.0 : 0.8), 0.45 * normal.y * normal.y * normal.y * normal.y);
    float line = (depth - rim.x * 0.6) / (rim.x * 0.6);
    float glint = exp(-line * line) * mix(0.14, 1.0, lit);
    c *= half(1.0 - body.x * exp(-depth / (rim.x * 8.0)) * (1.0 - lit));
    c = min(c + half3(half(rim.y * glint)), half3(1.0));

    return half4(c * half(cover), half(cover + (1.0 - cover) * cast));
}
"""
