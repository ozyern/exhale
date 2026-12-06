/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.component.glass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.designsystem.glass.GlassMaterial
import com.ozyern.exhale.designsystem.glass.GlassRole
import com.ozyern.exhale.designsystem.glass.GlassSpec
import com.ozyern.exhale.designsystem.glass.GlassTier
import com.ozyern.exhale.ui.component.backdrop.Backdrop
import com.ozyern.exhale.ui.component.backdrop.drawBackdrop
import com.ozyern.exhale.ui.component.backdrop.effects.blur
import com.ozyern.exhale.ui.component.backdrop.effects.colorControls
import com.ozyern.exhale.ui.component.backdrop.effects.lens
import com.ozyern.exhale.ui.component.backdrop.isRenderEffectSupported
import com.ozyern.exhale.ui.component.backdrop.isRuntimeShaderSupported
import com.ozyern.exhale.ui.component.backdrop.shadow.Shadow
import com.ozyern.exhale.ui.ios.foundation.currentIosBackdrop

/**
 * The artwork's colours, for glass tint and contrast. [tint] is the colour the glass takes on;
 * [brightest] and [darkest] are the extremes it may sit over, used as the worst case for label
 * contrast (white labels against [brightest], dark labels against [darkest]).
 */
@Immutable
data class GlassPalette(
    val tint: Color = Color.Unspecified,
    val brightest: Color = Color(0xFF808080),
    val darkest: Color = Color(0xFF202020),
) {
    companion object {
        val Neutral = GlassPalette()

        /** From the two ends of a cover's gradient (Now Playing's referenceGradient). */
        fun fromGradient(top: Color, bottom: Color): GlassPalette {
            val (bright, dark) = if (top.luminance() >= bottom.luminance()) top to bottom else bottom to top
            return GlassPalette(tint = top, brightest = bright, darkest = dark)
        }
    }
}

/** The palette glass under this point tints with; the player provides its cover's. */
val LocalGlassPalette = staticCompositionLocalOf { GlassPalette.Neutral }

/**
 * Forces [GlassTier.Flat] for everything below (the app's glass-off switch, Transparent glass
 * style). Provided once at the root.
 */
val LocalReduceTransparency = staticCompositionLocalOf { false }

/**
 * Which tier this device draws glass at, now: API level, battery saver (tracked live), reduce
 * transparency and low-RAM devices.
 */
@Composable
fun rememberGlassTier(): GlassTier {
    val batterySaver = rememberBatterySaver()
    val reduce = LocalReduceTransparency.current
    val lowRam = com.ozyern.exhale.ui.component.isLowRamDevice()
    return GlassMaterial.tier(
        blur = isRenderEffectSupported(),
        refraction = isRuntimeShaderSupported(),
        batterySaver = batterySaver,
        reduceTransparency = reduce,
        lowRam = lowRam,
    )
}

/** Battery saver, updated when it is switched on or off. */
@Composable
fun rememberBatterySaver(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var saver by remember { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context, power) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                saver = power?.isPowerSaveMode == true
            }
        }
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return saver
}

/**
 * The resting tint for [palette] with the contrast raise applied for [label]. Pure; call from
 * composition through [rememberGlassTint].
 */
fun glassTintFor(palette: GlassPalette, label: Color, spec: GlassSpec): Color {
    val lightLabel = label.luminance() > 0.5f
    val behind = if (lightLabel) palette.brightest else palette.darkest
    // Dark labels (light theme) need light glass: the palette hue, washed towards white.
    val hue = if (lightLabel || palette.tint == Color.Unspecified) palette.tint
        else androidx.compose.ui.graphics.lerp(palette.tint, Color.White, 0.75f)
    val resting = if (lightLabel) {
        GlassMaterial.adaptiveTint(hue, behind.luminance())
    } else {
        GlassMaterial.adaptiveTint(hue, 0f).let { if (hue == Color.Unspecified) Color.White.copy(alpha = it.alpha) else it }
    }
    val scaled = resting.copy(alpha = resting.alpha * spec.tintAlphaScale)
    return GlassMaterial.glassContrast(behind, scaled, label).tint
}

@Composable
fun rememberGlassTint(palette: GlassPalette, label: Color, role: GlassRole): Color =
    remember(palette, label, role) { glassTintFor(palette, label, GlassMaterial.spec(role)) }

/**
 * Liquid glass: every glass surface in the app draws through this.
 *
 * Over [backdrop] (which must record only what is NOT glass, so glass never blurs other
 * glass), by tier:
 *  - [GlassTier.Full]: saturation 1.3, moderate blur, palette tint, an AGSL lens that bends
 *    light in a band along the rounded edge with a touch of colour split at the rim, a top-lit
 *    specular rim, a soft inner glow and a soft shadow.
 *  - [GlassTier.Blur]: the same without the lens (API 31–32).
 *  - [GlassTier.Flat]: a translucent palette plate and the rim (API < 31, battery saver,
 *    reduce transparency).
 *
 * Nothing opaque is painted under the sample: where it is empty (the first frame before the
 * source has recorded, the lens's padding) the glass is just clear tint, never a grey slab.
 * Animated values must be read in [layerBlock] or draw lambdas, never in composition, so an
 * opening menu does not recompose per frame. [frozen] holds the last capture (a menu captures
 * once at its final size and reuses it while it scales).
 */
@Composable
fun Modifier.exhaleGlass(
    shape: Shape,
    role: GlassRole,
    backdrop: Backdrop = currentIosBackdrop(),
    palette: GlassPalette = LocalGlassPalette.current,
    label: Color = Color.White,
    tier: GlassTier = rememberGlassTier(),
    frozen: () -> Boolean = NotFrozen,
    /** While true, keep the existing capture even as the surface moves or scales. */
    held: () -> Boolean = LocalGlassCaptureHeld.current,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    /** Extra brightness over the tint, e.g. a lit (selected) chip. */
    lit: Float = 0f,
    shadow: Boolean = true,
): Modifier {
    val spec = GlassMaterial.spec(role)
    val tint = rememberGlassTint(palette, label, role)
    val rimAlpha = spec.rimAlpha
    val glow = spec.innerGlowAlpha + lit

    if (tier == GlassTier.Flat) {
        val plate = tint.copy(alpha = maxOf(tint.alpha, GlassMaterial.FlatTintAlpha * spec.tintAlphaScale.coerceAtLeast(0.5f)))
        return this
            .then(if (layerBlock != null) Modifier.graphicsLayer(layerBlock) else Modifier)
            .then(
                if (shadow) Modifier.shadow(
                    spec.shadowRadiusDp.dp / 2,
                    shape,
                    ambientColor = Color.Black.copy(alpha = spec.shadowAlpha),
                    spotColor = Color.Black.copy(alpha = spec.shadowAlpha),
                ) else Modifier
            )
            .clip(shape)
            .background(plate)
            .drawWithContent {
                drawGlassGlow(glow)
                drawContent()
                drawGlassRim(shape, rimAlpha)
            }
    }

    val refract = tier == GlassTier.Full && spec.refractionHeightDp > 0f
    val scale = spec.backdropScale
    val magnification = spec.magnification
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            colorControls(saturation = spec.saturation)
            if (spec.blurDp > 0f) blur(spec.blurDp.dp.toPx() * scale)
            if (refract) {
                lens(
                    refractionHeight = spec.refractionHeightDp.dp.toPx() * scale,
                    refractionAmount = spec.refractionAmountDp.dp.toPx() * scale,
                    depthEffect = magnification > 1f,
                    chromaticAberrationAmount = spec.chromaticAberration,
                )
            }
        },
        highlight = null,
        shadow = if (shadow) {
            {
                Shadow(
                    radius = spec.shadowRadiusDp.dp,
                    offset = DpOffset(0.dp, spec.shadowOffsetDp.dp),
                    color = Color.Black.copy(alpha = spec.shadowAlpha),
                )
            }
        } else null,
        layerBlock = layerBlock,
        onDrawBackdrop = if (magnification != 1f) {
            { drawSample -> scale(magnification, magnification, pivot = center) { drawSample() } }
        } else DefaultDrawSample,
        onDrawSurface = {
            drawRect(tint)
            drawGlassGlow(glow)
        },
        onDrawFront = { drawGlassRim(shape, rimAlpha) },
        backdropScale = scale,
        frozen = frozen,
        held = held,
    )
}

/**
 * Provided by a host that animates its glass in (V2's floating menus): true once the glass has
 * been captured at its final size, so the spring-open scale reuses that capture instead of
 * re-recording a misregistered one every frame.
 */
val LocalGlassCaptureHeld = staticCompositionLocalOf<() -> Boolean> { NotFrozen }

private val NotFrozen: () -> Boolean = { false }
private val DefaultDrawSample: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = { it() }

/** The soft glow inside the top of the glass, where light enters it. */
private fun DrawScope.drawGlassGlow(alpha: Float) {
    if (alpha <= 0f) return
    drawRect(
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = alpha.coerceAtMost(1f)),
            0.45f to Color.White.copy(alpha = alpha * 0.25f),
            1f to Color.Transparent,
        ),
    )
}

/**
 * The specular rim: a hairline, brightest along the top edge, fading round the sides to a faint
 * line at the bottom, with a softer second line just inside it for thickness.
 */
private fun DrawScope.drawGlassRim(shape: Shape, alpha: Float) {
    if (alpha <= 0f) return
    val outline = shape.createOutline(size, layoutDirection, this)
    val width = 1.dp.toPx()
    val brush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = alpha),
        0.18f to Color.White.copy(alpha = alpha * 0.55f),
        0.55f to Color.White.copy(alpha = alpha * 0.18f),
        1f to Color.White.copy(alpha = alpha * 0.32f),
        startY = 0f,
        endY = size.height,
    )
    val path = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }
    clipPath(path) {
        // Drawn inside the clip at twice the width: a crisp inner hairline, never a halo outside.
        drawOutline(outline, brush, style = Stroke(width * 2f))
        drawOutline(
            outline,
            Brush.verticalGradient(0f to Color.White.copy(alpha = alpha * 0.25f), 0.3f to Color.Transparent),
            style = Stroke(width * 5f),
        )
    }
}

/** True when this device can draw the lens at all (for callers that size a lens-only band). */
fun glassCanRefract(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
