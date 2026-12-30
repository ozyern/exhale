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
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import com.ozyern.exhale.ui.component.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.isSpecified
import com.ozyern.exhale.ui.component.GlassEffectConfig
import com.ozyern.exhale.ui.component.GlassMetal
import com.ozyern.exhale.ui.component.GlassStyle
import com.ozyern.exhale.ui.component.LocalGlassEffectConfig
import com.ozyern.exhale.ui.component.backdrop.highlight.Highlight
import com.ozyern.exhale.ui.component.backdrop.highlight.HighlightStyle
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.BuildConfig
import androidx.compose.ui.graphics.compositeOver
import com.ozyern.exhale.designsystem.glass.ExhaleGlassTokens
import com.ozyern.exhale.designsystem.glass.GlassContrast
import com.ozyern.exhale.designsystem.glass.GlassIntensity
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
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.foundation.currentIosBackdrop
import com.ozyern.exhale.ui.theme.isHueless

/**
 * The artwork's colours, for glass tint and label contrast. [tint] is the colour the glass takes
 * on; [brightest] and [darkest] are the extremes it may sit over. [Neutral] means "no artwork":
 * the glass then estimates what is behind it from the page (see [rememberGlassBehind]).
 */
@Immutable
data class GlassPalette(
    val tint: Color = Color.Unspecified,
    val brightest: Color = Color(0xFF808080),
    val darkest: Color = Color(0xFF202020),
) {
    /** The colour the glass most likely sits over: halfway between the extremes. */
    val behind: Color get() = androidx.compose.ui.graphics.lerp(darkest, brightest, 0.5f)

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

/** Which tier this device draws glass at, now, and the condition that decided it. */
@Composable
fun rememberGlassTierDecision(): Pair<GlassTier, String> {
    val batterySaver = rememberBatterySaver()
    val reduce = LocalReduceTransparency.current
    val lowRam = com.ozyern.exhale.ui.component.isLowRamDevice()
    val blur = isRenderEffectSupported()
    val refraction = isRuntimeShaderSupported()
    return remember(batterySaver, reduce, lowRam, blur, refraction) {
        GlassMaterial.tierWithReason(
            blur = blur,
            refraction = refraction,
            batterySaver = batterySaver,
            reduceTransparency = reduce,
            lowRam = lowRam,
        )
    }
}

/**
 * Which tier this device draws glass at, now: API level, battery saver (tracked live), reduce
 * transparency and low-RAM devices.
 */
@Composable
fun rememberGlassTier(): GlassTier = rememberGlassTierDecision().first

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
 * The estimated colour behind glass here. An artwork palette wins (the player, artwork pages);
 * otherwise the page's ambient colour when it has a hue, otherwise the theme's surface: near-black
 * in dark mode, near-white in light. Deliberately not sampled per frame: a sampled estimate flips
 * as rows scroll under the glass, and the tint and labels flickered with it.
 */
@Composable
fun rememberGlassBehind(palette: GlassPalette = LocalGlassPalette.current): Color {
    if (palette.tint != Color.Unspecified) return palette.behind
    val ambient = com.ozyern.exhale.LocalAmbientBackgroundColor.current.value
    if (ambient != Color.Unspecified && !ambient.isHueless()) return ambient.copy(alpha = 1f)
    return AppTheme.colorScheme.surface.copy(alpha = 1f)
}

/**
 * Everything one glass surface needs, resolved once: its [spec] for what it sits on, its [tint],
 * and the [contrast] its labels should follow (colour and glow).
 */
@Immutable
data class GlassLook(
    val role: GlassRole,
    val spec: GlassSpec,
    val tint: Color,
    val behind: Color,
    val contrast: GlassContrast,
    /** Specular rim colour (Settings › Liquid glass › Highlight colour; white by default). */
    val rimColor: Color = Color.White,
    /** The theme's forged edge, which the rim then follows; see [GlassMetal]. */
    val metal: GlassMetal? = null,
    /** False for the Blur style: blur and saturation, no lens. */
    val refracts: Boolean = true,
    /** Settings' depth effect, or a magnifying role. */
    val depth: Boolean = false,
) {
    /** The label colour for text and icons on this glass. */
    val label: Color get() = contrast.label
}

/**
 * Pure: the look of [role] glass with [palette] over [behind], as Settings › Liquid glass ([config])
 * tunes it. Every setting is read around its default, so the defaults give the material's own look
 * and each slider still moves every glass surface: see [tunedBy].
 */
fun glassLookFor(
    role: GlassRole,
    palette: GlassPalette,
    behind: Color,
    config: GlassEffectConfig = DefaultGlassEffectConfig,
): GlassLook {
    val l = behind.luminance()
    if (role == GlassRole.Dock) return dockGlassLook(behind, config)
    val spec = GlassMaterial.spec(role, l).tunedBy(config)
    val intensity = config.intensityCurve
    val tint = if (config.customTint && config.surfaceTintColor.isSpecified) {
        // A tint the user picked is theirs, at the opacity they set: the automatic cap is not applied.
        config.surfaceTintColor.copy(alpha = (config.surfaceOpacity * spec.tintAlphaScale * intensity.tintScale).coerceIn(0f, 1f))
    } else {
        val resting = config.metal.film(GlassMaterial.surfaceTint(palette.tint, l))
        val opacity = config.surfaceOpacity / DefaultGlassEffectConfig.surfaceOpacity
        resting.copy(alpha = (resting.alpha * spec.tintAlphaScale * opacity).coerceIn(0f, 1f)).intensified(intensity, behind)
    }
    val rimMetal = config.metal?.takeIf { !config.customHighlight }
    val rimColor = when {
        config.customHighlight && config.highlightColor.isSpecified -> config.highlightColor.copy(alpha = 1f)
        rimMetal != null -> rimMetal.lit
        else -> Color.White
    }
    val refracts = config.style != GlassStyle.BLUR
    val depth = config.depthEffect || spec.magnification > 1f
    // A text colour the user picked is kept; the glow behind it is sized for it.
    if (config.textColor.isSpecified) {
        val forced = GlassMaterial.glassContrast(behind, tint, config.textColor.copy(alpha = 1f))
        return GlassLook(role, spec, tint, behind, forced, rimColor, rimMetal, refracts, depth)
    }
    // The worst case for a label is the far extreme of an artwork palette; a page estimate is one colour.
    val contrast = GlassMaterial.glassContrast(behind, tint)
    val worst = when {
        palette.tint != Color.Unspecified -> {
            val extreme = if (contrast.label.luminance() > 0.5f) palette.brightest else palette.darkest
            GlassMaterial.glassContrast(extreme, tint, contrast.label).let { if (it.glowAlpha > contrast.glowAlpha) it else contrast }
        }
        // The dock floats over whatever scrolls under it, artwork included, and its labels keep a
        // stable colour (a sampled one flickered as rows passed). So its glow is sized for the
        // brightest (or, for dark labels, darkest) content it may cross: invisible over the page it
        // matches, it keeps the labels readable over a bright cover. Never a darker bar.
        role == GlassRole.Dock -> {
            val extreme = if (contrast.label.luminance() > 0.5f) Color.White else Color.Black
            GlassMaterial.glassContrast(extreme, GlassMaterial.surfaceTint(palette.tint, extreme.luminance()), contrast.label)
                .let { contrast.copy(glowAlpha = it.glowAlpha, glowColor = it.glowColor, glowRatio = it.glowRatio) }
        }
        else -> contrast
    }
    return GlassLook(role, spec, tint, behind, worst, rimColor, rimMetal, refracts, depth)
}

private val DefaultGlassEffectConfig = com.ozyern.exhale.ui.component.GlassSettingsDefaults

/**
 * The dock's and mini player's material: BitChord's liquidGlass (kushagrasinghx/BitChord,
 * GPL-3.0, itself Echo-Music's GlassEffectConfig defaults): saturation 1.5, a light 2dp frost, a 24dp lens band bending 24dp with depth (no chromatic aberration),
 * the backdrop's default 0.5dp highlight and shadow, and a smoky theme tint, #121212 on
 * dark and #FAFAFA on light. Labels are plain white or black with no glow.
 * Settings › Liquid glass tunes it around those values like every other surface.
 */
internal val DockGlassSpec = GlassSpec(
    blurDp = 2f, saturation = 1.5f, refractionHeightDp = 24f, refractionAmountDp = 24f,
    // No colour split (the original has one): it fringed the mini player's ends in rainbow. The
    // settings' chromatic aberration switch turns it on.
    chromaticAberration = 0f, rimAlpha = 1f, innerGlowAlpha = 0f,
    shadowRadiusDp = 24f, shadowOffsetDp = 4f, shadowAlpha = 0.1f, backdropScale = 0.6f,
)
private const val DockTintAlpha = 0.28f

/** The theme's film in place of [plain], never thinner than it. */
private fun GlassMetal?.film(plain: Color): Color =
    if (this == null) plain else film.copy(alpha = maxOf(filmAlpha, plain.alpha))

internal fun dockGlassLook(behind: Color, config: GlassEffectConfig): GlassLook {
    val dark = behind.luminance() < 0.5f
    val spec = DockGlassSpec.tunedBy(config)
    val opacity = config.surfaceOpacity / DefaultGlassEffectConfig.surfaceOpacity
    val intensity = config.intensityCurve
    val tint = if (config.customTint && config.surfaceTintColor.isSpecified) {
        config.surfaceTintColor.copy(alpha = (config.surfaceOpacity * intensity.tintScale).coerceIn(0f, 1f))
    } else {
        val film = config.metal.film((if (dark) Color(0xFF121212) else Color(0xFFFAFAFA)).copy(alpha = DockTintAlpha))
        film.copy(alpha = (film.alpha * opacity).coerceIn(0f, 1f))
            .intensified(intensity, behind)
    }
    val label = if (config.textColor.isSpecified) config.textColor.copy(alpha = 1f) else if (dark) Color.White else Color.Black
    val contrast = GlassContrast(
        tint = tint, label = label, ratio = GlassMaterial.contrastRatio(label, tint.compositeOver(behind)),
        glowAlpha = 0f, glowColor = Color.Transparent, glowRatio = 0f,
    )
    val rimMetal = config.metal?.takeIf { !config.customHighlight }
    val rimColor = when {
        config.customHighlight && config.highlightColor.isSpecified -> config.highlightColor.copy(alpha = 1f)
        rimMetal != null -> rimMetal.lit
        else -> Color.White
    }
    return GlassLook(
        role = GlassRole.Dock, spec = spec, tint = tint, behind = behind, contrast = contrast,
        rimColor = rimColor, metal = rimMetal, refracts = config.style != GlassStyle.BLUR, depth = true,
    )
}

/**
 * Settings › Liquid glass on a [GlassSpec], each control read relative to its default so the
 * defaults leave the spec as it is:
 * - Blur: below its default it scales the blur down to none; above, it adds the extra dp.
 * - Vibrancy (0..2): the spec's saturation at the default, none at 1, greyscale towards 0.
 * - Lens height / amount: scale the refraction band and how far it bends.
 * - Chromatic aberration: off is none, on a visible split at the rim.
 * - Highlight opacity: scales the specular rim.
 */
fun GlassSpec.tunedBy(config: GlassEffectConfig): GlassSpec {
    val d = DefaultGlassEffectConfig
    fun ratio(value: Float, default: Float) = if (default > 0f) (value / default).coerceAtLeast(0f) else 1f
    val blur = if (config.blurRadius <= d.blurRadius) blurDp * ratio(config.blurRadius, d.blurRadius)
        else blurDp + (config.blurRadius - d.blurRadius)
    val vibrancy = config.vibrancy
    val sat = if (vibrancy >= 1f) 1f + (saturation - 1f) * ((vibrancy - 1f) / (d.vibrancy - 1f))
        else vibrancy.coerceAtLeast(0f)
    val intensity = config.intensityCurve
    return copy(
        blurDp = (blur * intensity.blurScale).coerceAtMost(ExhaleGlassTokens.MaxBlurDp),
        saturation = sat,
        refractionHeightDp = refractionHeightDp * ratio(config.lensHeight, d.lensHeight),
        refractionAmountDp = refractionAmountDp * ratio(config.lensAmount, d.lensAmount) * intensity.refractionScale,
        chromaticAberration = if (config.chromaticAberration == d.chromaticAberration) chromaticAberration
            else if (config.chromaticAberration) maxOf(chromaticAberration, 0.6f) else 0f,
        rimAlpha = (rimAlpha * ratio(config.highlightOpacity, d.highlightOpacity) * intensity.rimScale).coerceIn(0f, 1f),
    )
}

/**
 * A resting tint moved along the Clear ↔ Tinted curve: thinner towards clear, thicker towards
 * tinted, where it also turns to a darkened tone of [behind] (capped so labels never sit on a slab).
 */
internal fun Color.intensified(intensity: GlassIntensity, behind: Color): Color {
    val alpha = (alpha * intensity.tintScale).coerceIn(0f, ExhaleGlassTokens.MaxTintAlpha)
    if (intensity.tintDepth <= 0f) return copy(alpha = alpha)
    val tone = androidx.compose.ui.graphics.lerp(behind.copy(alpha = 1f), Color.Black, ExhaleGlassTokens.TintedDarken)
    return androidx.compose.ui.graphics.lerp(copy(alpha = 1f), tone, intensity.tintDepth).copy(alpha = alpha)
}

@Composable
fun rememberGlassLook(
    role: GlassRole,
    palette: GlassPalette = LocalGlassPalette.current,
    behind: Color = rememberGlassBehind(palette),
    config: GlassEffectConfig = LocalGlassEffectConfig.current,
): GlassLook = remember(role, palette, behind, config) { glassLookFor(role, palette, behind, config) }

/**
 * A soft, tight glow behind the label only (text or icon), when [contrast] says the label alone
 * falls short of AA on the glass: the glyphs blurred and filled with the glow colour, drawn under
 * them. Never a panel. A no-op when no glow is needed, and below API 31 (no blur to make it soft).
 */
@Composable
fun Modifier.glassLabelGlow(contrast: GlassContrast): Modifier {
    if (contrast.glowAlpha <= 0f || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    val layer = rememberGraphicsLayer()
    return this.drawWithContent {
        val radius = GlowRadius.toPx()
        layer.renderEffect = BlurEffect(radius, radius, TileMode.Decal)
        layer.colorFilter = ColorFilter.tint(contrast.glowColor, BlendMode.SrcIn)
        // A blurred glyph is fainter than the halo the contrast maths assumes: lift it to match.
        layer.alpha = (contrast.glowAlpha * GlowGain).coerceAtMost(1f)
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
        drawContent()
    }
}

private val GlowRadius = 4.dp
private const val GlowGain = 1.8f

/**
 * Content on glass: provides the look's label colour as the content colour and puts the glow
 * behind the labels where the glass needs it.
 */
@Composable
fun GlassContent(look: GlassLook, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides look.label,
    ) {
        Box(modifier.glassLabelGlow(look.contrast)) { content() }
    }
}

/**
 * Liquid glass: every glass surface in the app draws through this.
 *
 * Over [backdrop] (which must record only what is NOT glass, so glass never blurs other
 * glass), by tier:
 *  - [GlassTier.Full]: saturation, moderate blur, a light tint (white over near-black pages, the
 *    palette over colourful content, never thicker than 30%), an AGSL lens that bends light in a
 *    band along the rounded edge with a touch of colour split at the rim, a hairline specular rim
 *    lit at two opposite corners, and a soft shadow. No painted gloss or bevel. Over dark pages the
 *    rim, lens and magnification strengthen, so the glass reads by its light, not by darkening.
 *  - [GlassTier.Blur]: the same without the lens (API 31–32).
 *  - [GlassTier.Flat]: the tint with a little more body, and the rim (API < 31, battery saver,
 *    reduce transparency).
 *
 * The glass never darkens for contrast: labels on it follow [GlassLook.label] and
 * [glassLabelGlow] (see [GlassContent], [rememberGlassLook]).
 *
 * Nothing opaque is painted under the sample: where it is empty (the first frame before the
 * source has recorded, the lens's padding) the glass is just clear tint, never a grey slab.
 * Animated values must be read in [layerBlock] or draw lambdas, never in composition, so an
 * opening menu does not recompose per frame. [frozen] holds the last capture (a menu captures
 * once at its final size and reuses it while it scales). [name] labels the surface in the debug
 * tier log.
 */
@Composable
fun Modifier.exhaleGlass(
    shape: Shape,
    role: GlassRole,
    backdrop: Backdrop = currentIosBackdrop(),
    palette: GlassPalette = LocalGlassPalette.current,
    look: GlassLook = rememberGlassLook(role, palette),
    tierDecision: Pair<GlassTier, String> = rememberGlassTierDecision(),
    frozen: () -> Boolean = NotFrozen,
    /** While true, keep the existing capture even as the surface moves or scales. */
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    /** Extra brightness over the tint, e.g. a lit (selected) chip. */
    lit: Float = 0f,
    shadow: Boolean = true,
    /** The specular rim's width; the floating menu draws a fuller line than bars do. */
    rimWidth: androidx.compose.ui.unit.Dp = RimWidth,
    name: String = role.name,
): Modifier {
    val tier = tierDecision.first
    LogGlassTier(name, tierDecision, look)
    val spec = look.spec
    val tint = look.tint
    val rimAlpha = spec.rimAlpha
    val light = LocalGlassLight.current
    val overLight = look.behind.luminance() > 0.5f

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
                drawGlassGlow(lit)
                drawContent()
                drawGlassRim(shape, rimAlpha, look.rimColor, rimWidth)
                drawGlassEdgeLine(shape, rimAlpha, overLight)
            }
    }

    val refract = tier == GlassTier.Full && look.refracts && spec.refractionHeightDp > 0f
    // Full tier: the angle-lit specular (light catching two opposite corners of the rim, as the design system
    // glass does) from the backdrop's highlight shader; otherwise the drawn gradient rim.
    val shaderRim = tier == GlassTier.Full
    val rimColor = look.rimColor
    val dockGlass = role == GlassRole.Dock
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
                    depthEffect = look.depth,
                    chromaticAberrationAmount = spec.chromaticAberration,
                )
            }
        },
        highlight = when {
            dockGlass -> {
                { dockRim(rimAlpha, rimColor, light(), look.metal) }
            }
            shaderRim -> {
                { specularRim(rimAlpha, rimColor, light(), rimWidth, look.metal) }
            }
            else -> null
        },
        shadow = if (dockGlass && shadow) {
            { Shadow.Default }
        } else if (shadow) {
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
            // Only a lit (selected) surface brightens; resting glass has no painted gloss.
            drawGlassGlow(lit)
        },
        onDrawFront = {
            // The full tier's edge is the highlight shader alone: a hairline catching the light at two
            // corners, as the dock BitChord's glass came from draws it. No painted bevel or gloss band:
            // those read as plastic. Without the shader, the same hairline drawn as a gradient.
            if (!shaderRim && !dockGlass) drawGlassRim(shape, rimAlpha, rimColor, rimWidth)
            drawGlassEdgeLine(shape, rimAlpha, overLight)
        },
        backdropScale = scale,
        frozen = frozen,
    )
}

/**
 * The dock's selection lens on the shared material: clear (no blur, no dark fill), brighter than
 * the bar, magnifying what is under it by the [GlassRole.Lens] spec's ~1.1x. [progress] is how much
 * of it is glass (0 at rest, 1 while held or travelling), read in draw. At rest it is a faint light
 * selection fill, as liquid_glass_easy's rest pill (white at 15%); the glass takes over as it lifts.
 */
@Composable
fun Modifier.exhaleLens(
    shape: Shape,
    backdrop: Backdrop,
    progress: () -> Float,
    restFill: Color,
    tierDecision: Pair<GlassTier, String> = rememberGlassTierDecision(),
    name: String = "dock-lens",
): Modifier {
    val look = rememberGlassLook(GlassRole.Lens)
    LogGlassTier(name, tierDecision, look)
    val light = LocalGlassLight.current
    val spec = look.spec
    val refract = tierDecision.first == GlassTier.Full && look.refracts
    val shaderRim = tierDecision.first == GlassTier.Full
    val rimColor = look.rimColor
    val restFill = rememberPuckFill(restFill)
    if (tierDecision.first == GlassTier.Flat) {
        return this.drawWithContent {
            val p = progress().coerceIn(0f, 1f)
            val outline = shape.createOutline(size, layoutDirection, this)
            drawOutline(outline, restFill, alpha = 1f - p)
            drawOutline(outline, Color.White.copy(alpha = LensSheenAlpha * 2f), alpha = p)
            drawContent()
            drawGlassRim(shape, spec.rimAlpha * p, rimColor)
        }
    }
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            val p = progress().coerceIn(0f, 1f)
            colorControls(saturation = 1f + (spec.saturation - 1f) * p)
            if (refract && p > 0f) {
                lens(
                    refractionHeight = spec.refractionHeightDp.dp.toPx() * p,
                    refractionAmount = spec.refractionAmountDp.dp.toPx() * p,
                    depthEffect = true,
                    chromaticAberrationAmount = spec.chromaticAberration,
                )
            }
        },
        highlight = if (shaderRim) {
            { progress().coerceIn(0f, 1f).let { p -> if (p > 0.01f) specularRim(spec.rimAlpha * p, rimColor, light(), metal = look.metal) else null } }
        } else null,
        shadow = {
            Shadow(
                radius = spec.shadowRadiusDp.dp,
                offset = DpOffset(0.dp, spec.shadowOffsetDp.dp),
                color = Color.Black.copy(alpha = spec.shadowAlpha * progress().coerceIn(0f, 1f)),
            )
        },
        onDrawBackdrop = { drawSample ->
            // The sample is the lens itself, fading in as it lifts. At rest there is none: the
            // resting pill is the bar's own glass under the rest fill, never a sharp, unblurred
            // window through the bar onto the page.
            val p = progress().coerceIn(0f, 1f)
            if (p > 0.01f) {
                val m = 1f + (spec.magnification - 1f) * p
                if (p < 0.99f) {
                    drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { alpha = p })
                    scale(m, m, pivot = center) { drawSample() }
                    drawContext.canvas.restore()
                } else {
                    scale(m, m, pivot = center) { drawSample() }
                }
            }
        },
        onDrawSurface = {
            val p = progress().coerceIn(0f, 1f)
            if (p < 1f) drawRect(restFill, alpha = 1f - p)
            // Clear glass, a touch lighter than the bar: a white sheen, never a dark fill.
            if (p > 0f) drawRect(Color.White.copy(alpha = LensSheenAlpha), alpha = p)
        },
        onDrawFront = {
            val p = progress().coerceIn(0f, 1f)
            if (p > 0f && !shaderRim) drawGlassRim(shape, spec.rimAlpha * p, rimColor)
        },
        backdropScale = 1f,
    )
}

/**
 * The dock's resting selection fill as Settings › Liquid glass › Puck colour / opacity set it: the
 * picked colour at the picked opacity, or [base] with its alpha scaled by the opacity slider.
 */
@Composable
fun rememberPuckFill(base: Color): Color {
    val config = LocalGlassEffectConfig.current
    return remember(base, config.customPuck, config.puckColor, config.puckOpacity) {
        val opacity = config.puckOpacity / DefaultGlassEffectConfig.puckOpacity.coerceAtLeast(0.01f)
        if (config.customPuck && config.puckColor.isSpecified) config.puckColor.copy(alpha = config.puckOpacity.coerceIn(0f, 1f))
        else base.copy(alpha = (base.alpha * opacity).coerceIn(0f, 1f))
    }
}

/** liquid_glass_easy's moving pill colour, 0x1C white (11%). */
private const val LensSheenAlpha = 0x1C / 255f

/**
 * One log line per surface whenever its tier (or its reason) changes: always in debug builds, and in
 * any build after `adb shell setprop log.tag.GlassTier INFO`.
 */
@Composable
private fun LogGlassTier(name: String, decision: Pair<GlassTier, String>, look: GlassLook) {
    if (!BuildConfig.DEBUG && !Log.isLoggable("GlassTier", Log.INFO)) return
    LaunchedEffect(name, decision) {
        // Info, not debug: the R8 rules strip Log.d from release-style builds (preview included).
        Log.i(
            "GlassTier",
            "$name tier=${decision.first} reason=${decision.second} " +
                "behindL=${"%.3f".format(look.behind.luminance())} tintA=${"%.2f".format(look.tint.alpha)} " +
                "label=${if (look.label == Color.White) "white" else "dark"} glow=${"%.2f".format(look.contrast.glowAlpha)}",
        )
    }
}

private val NotFrozen: () -> Boolean = { false }
private val DefaultDrawSample: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = { it() }

/** The soft glow inside the top of the glass, where light enters it. */
internal fun DrawScope.drawGlassGlow(alpha: Float) {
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
 * The rim without the highlight shader (API 31-32, flat glass): a hairline, brightest along the top
 * edge and fading round the sides to a faint line at the bottom.
 */
internal fun DrawScope.drawGlassRim(
    shape: Shape,
    alpha: Float,
    color: Color = Color.White,
    width: androidx.compose.ui.unit.Dp = RimWidth,
) {
    if (alpha <= 0f) return
    val outline = shape.createOutline(size, layoutDirection, this)
    val brush = Brush.verticalGradient(
        0f to color.copy(alpha = alpha * 0.7f),
        0.25f to color.copy(alpha = alpha * 0.3f),
        0.6f to color.copy(alpha = alpha * 0.12f),
        1f to color.copy(alpha = alpha * 0.25f),
        startY = 0f,
        endY = size.height,
    )
    val path = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }
    clipPath(path) {
        // Stroked on the edge and clipped: a crisp hairline inside it, never a halo outside.
        drawOutline(outline, brush, style = Stroke(width.toPx() * 2f))
    }
}

/**
 * The full tier's specular edge: the backdrop's angle-lit highlight shader, light from the top left
 * catching that corner and, fainter, the opposite one, the sides between them nearly dark, as the design system
 * glass does: a fine hairline, as the backdrop's own default highlight is.
 */
private fun specularRim(
    alpha: Float,
    color: Color,
    angle: Float = GlassLightRestAngle,
    width: androidx.compose.ui.unit.Dp = RimWidth,
    metal: GlassMetal? = null,
): Highlight = Highlight(
    width = width,
    blurRadius = width / 2f,
    alpha = alpha.coerceIn(0f, 1f),
    style = HighlightStyle.Default(
        color = color.copy(alpha = 0.75f), angle = angle, falloff = metal?.taper ?: 1f, shade = metal?.shade,
    ),
)

/** Every glass edge: the backdrop's own 0.5dp highlight hairline, with a touch more body. */
private val RimWidth = 0.6.dp

/**
 * The dock's rim: the backdrop's default highlight (white at 50%, 0.5dp), scaled by the highlight
 * slider and lit from [angle].
 */
private fun dockRim(alpha: Float, color: Color, angle: Float = GlassLightRestAngle, metal: GlassMetal? = null): Highlight =
    Highlight.Default.copy(
        width = DockRimWidth,
        blurRadius = DockRimWidth / 2f,
        alpha = alpha.coerceIn(0f, 1f),
        style = HighlightStyle.Default(
            color = color.copy(alpha = if (metal == null) 0.5f else 0.75f),
            angle = angle, falloff = metal?.taper ?: 1f, shade = metal?.shade,
        ),
    )

private val DockRimWidth = 0.5.dp

/**
 * Over a light page ([overLight]) a faint dark hairline keeps the edge defined, where a white rim
 * alone vanishes into white. Scales with [alpha], the rim's opacity, so the highlight slider moves it.
 * Nothing over dark pages: there the rim alone draws the edge.
 */
internal fun DrawScope.drawGlassEdgeLine(shape: Shape, alpha: Float, overLight: Boolean) {
    if (alpha <= 0f || !overLight) return
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }
    clipPath(path) {
        // Stroked on the edge and clipped: a half-width hairline inside it.
        drawOutline(outline, Color.Black.copy(alpha = EdgeLineAlpha * alpha.coerceIn(0f, 1f)), style = Stroke(1.dp.toPx()))
    }
}

private const val EdgeLineAlpha = 0.10f

/** True when this device can draw the lens at all (for callers that size a lens-only band). */
fun glassCanRefract(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
