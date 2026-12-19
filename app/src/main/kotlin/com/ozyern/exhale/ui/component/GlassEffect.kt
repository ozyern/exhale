/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.component

import android.app.ActivityManager
import android.os.Build
import com.ozyern.exhale.LocalAmbientBackgroundColor
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.ozyern.exhale.ui.ios.compat.AppTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.isSpecified
import com.ozyern.exhale.ui.theme.isHueless
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.ozyern.exhale.ui.component.backdrop.Backdrop
import com.ozyern.exhale.ui.component.backdrop.BackdropEffectScope
import com.ozyern.exhale.ui.component.backdrop.backdrops.LayerBackdrop
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.ui.component.backdrop.drawBackdrop
import com.ozyern.exhale.ui.component.backdrop.isRenderEffectSupported
import com.ozyern.exhale.ui.component.backdrop.effects.blur
import com.ozyern.exhale.ui.component.backdrop.effects.colorControls
import com.ozyern.exhale.ui.component.backdrop.effects.lens
import com.ozyern.exhale.ui.component.backdrop.poolLens
import com.ozyern.exhale.ui.component.backdrop.highlight.Highlight
import com.ozyern.exhale.ui.component.backdrop.highlight.HighlightStyle
import com.ozyern.exhale.ui.component.backdrop.shadow.Shadow
import com.ozyern.exhale.designsystem.ExhaleDesignTokens
import com.ozyern.exhale.designsystem.glass.ExhaleGlassTokens
import com.ozyern.exhale.designsystem.glass.GlassIntensity

/**
 * User-configurable parameters of the liquid glass effect, sourced from DataStore
 * preferences in [com.ozyern.exhale.MainActivity] and distributed through
 * [LocalGlassEffectConfig].
 */
@Stable
data class GlassEffectConfig(
    val globalEnabled: Boolean = true,
    val vibrancy: Float = ExhaleDesignTokens.Glass.MiniPlayerSaturation,
    /** Blur in dp applied to glass pills. Nav spec = 3dp (Q16). */
    val blurRadius: Float = ExhaleDesignTokens.Glass.MiniPlayerBlurDp,
    /** 0..1, mapped to 0..[LENS_MAX_DP] dp of lens refraction height. Nav spec .60 (Q16). */
    val lensHeight: Float = ExhaleDesignTokens.Glass.MiniPlayerLensHeight,
    /** 0..1, mapped to 0..[LENS_MAX_DP] dp of lens refraction amount. Nav spec .69 (Q16). */
    val lensAmount: Float = ExhaleDesignTokens.Glass.MiniPlayerLensAmount,
    val chromaticAberration: Boolean = false,
    val depthEffect: Boolean = false,
    /** [Color.Unspecified] means adaptive: derived from the theme surface. */
    val surfaceTintColor: Color = Color.Unspecified,
    /** Specular rim ("pluck") colour. [Color.Unspecified] keeps the default white. */
    val highlightColor: Color = Color.Unspecified,
    /** Specular rim opacity, 0..1. */
    val highlightOpacity: Float = EdgeHighlightAlpha,
    /** Which rendering style every glass surface uses. */
    val style: GlassStyle = GlassStyle.LIQUID,
    /** Wash painted over the nav bar's selection puck. [Color.Unspecified] adapts
     *  to the theme: a dark wash on dark, a light one on light. */
    val puckColor: Color = Color.Unspecified,
    /** Puck wash opacity at rest. It eases toward clear while pressed. */
    val puckOpacity: Float = ExhaleDesignTokens.Glass.DarkSelectedPuckOpacity,
    val surfaceOpacity: Float = 0.5f,
    /** [Color.Unspecified] means adaptive monochromatic label (dark over light
     *  content, light over dark) — resolved by [resolvedTextColor]. */
    val textColor: Color = Color.Unspecified,
    val miniPlayerEnabled: Boolean = true,
    val navBarEnabled: Boolean = true,
    /** Tablet side panel — split from [navBarEnabled] so it can differ from the
     *  phone bottom bar's glass setting instead of always mirroring it. */
    val sidePanelEnabled: Boolean = true,
    /** Side panel gets its own effect tuning (unlike the other components,
     *  which all share [vibrancy]/[blurRadius]/[lensHeight]/[lensAmount]) —
     *  defaults match those shared values so it looks identical until
     *  explicitly customized. */
    val sidePanelVibrancy: Float = ExhaleDesignTokens.Glass.SidePanelSaturation,
    val sidePanelBlurRadius: Float = ExhaleDesignTokens.Glass.SidePanelBlurDp,
    val sidePanelLensHeight: Float = ExhaleDesignTokens.Glass.SidePanelLensHeight,
    val sidePanelLensAmount: Float = ExhaleDesignTokens.Glass.SidePanelLensAmount,
    val sidePanelColor: Color = Color.Unspecified,
    val sidePanelSurfaceOpacity: Float = ExhaleDesignTokens.Glass.SidePanelTintOpacity,
    val sidePanelTextColor: Color = Color.Unspecified,
    /** True when the user picked [surfaceTintColor] (otherwise it is the theme's resolved default). */
    val customTint: Boolean = false,
    /** True when the user picked [highlightColor]. */
    val customHighlight: Boolean = false,
    /** True when the user picked [puckColor]. */
    val customPuck: Boolean = false,
    /** The theme's own glass, when it has one; a colour the user picked still wins over it. */
    val metal: GlassMetal? = null,
    /** Settings › Liquid glass › Clear ↔ Tinted, 0..1. See [ExhaleGlassTokens.intensity]. */
    val intensity: Float = ExhaleGlassTokens.DefaultIntensity,
) {
    /** The multipliers [intensity] puts on every surface's frost, tint, lens and rim. */
    val intensityCurve: GlassIntensity get() = ExhaleGlassTokens.intensity(intensity)

    /** The frost of everything that floats over a page: enough to turn the text behind it into soft light. */
    val frostDp: Float
        get() = (blurRadius * BarFrost * intensityCurve.blurScale).coerceAtMost(ExhaleGlassTokens.MaxBlurDp)

    /** Copies the side panel's effect settings into the shared fields. */
    fun forSidePanel(isDark: Boolean? = null): GlassEffectConfig = copy(
        vibrancy = sidePanelVibrancy,
        blurRadius = sidePanelBlurRadius,
        lensHeight = sidePanelLensHeight,
        lensAmount = sidePanelLensAmount,
        surfaceTintColor = if (sidePanelColor.isSpecified || isDark == null) sidePanelColor
            else if (isDark) Color.Black else Color.White,
        surfaceOpacity = sidePanelSurfaceOpacity,
        textColor = sidePanelTextColor,
    )
    /** Uses the shared blur and lens settings for accessory glass. */
    fun forAccessory(): GlassEffectConfig = this
    /** Whether glass is enabled globally and for [component]. */
    fun isEnabledFor(component: GlassComponent): Boolean =
        globalEnabled && when (component) {
            GlassComponent.MINI_PLAYER -> miniPlayerEnabled
            GlassComponent.NAV_BAR -> navBarEnabled
            GlassComponent.SIDE_PANEL -> sidePanelEnabled
        }

    /** Whether any glass surface may use the captured app backdrop. */
    val anyComponentEnabled: Boolean
        get() = globalEnabled
}

/**
 * A theme's material for the shared glass: the [film] tinting it and an edge of two colours, [lit]
 * where the light lands and [shade] on the corner opposite. [taper] is how quickly the edge dies
 * along the sides. Blur, refraction and how strongly all of it shows stay with the settings.
 */
@androidx.compose.runtime.Immutable
data class GlassMetal(
    val film: Color,
    val lit: Color,
    val shade: Color,
    val filmAlpha: Float,
    val taper: Float,
    /** How much stronger the edge is than clear glass's, to show on a darker body. */
    val glint: Float,
    /** The share of the vibrancy slider's extra colour that gets through. */
    val vibrancy: Float,
)

/**
 * Settings › Liquid glass at its defaults: the preferences start here, and the shared material reads
 * every control relative to these values, so at the defaults each surface keeps its own look.
 */
val GlassSettingsDefaults = GlassEffectConfig(
    vibrancy = 2f,
    blurRadius = 2f,
    lensHeight = 0.60f,
    lensAmount = 0.69f,
    surfaceOpacity = 0.28f,
    highlightOpacity = 0.33f,
    puckOpacity = 0.8f,
)

/**
 * Rendering modes for glass surfaces, from refractive liquid to a translucent fill.
 */
enum class GlassStyle {
    /** Blur + saturation + lens refraction + specular rim. The default. */
    LIQUID,

    /** Blur and saturation without lens refraction or an edge rim. */
    BLUR,

    /** Translucent tint without backdrop capture or blur. */
    TRANSPARENT,
}

/** Uses a translucent tint when selected or when RenderEffect is unsupported. */
fun shouldUseTranslucentGlassFallback(style: GlassStyle, renderEffectSupported: Boolean): Boolean =
    style == GlassStyle.TRANSPARENT || !renderEffectSupported

enum class GlassComponent {
    MINI_PLAYER,
    NAV_BAR,
    SIDE_PANEL,
}

/** How far glare behind dark glass, or shade behind light glass, is pulled in for its labels. */
private const val PoolLegibility = 0.5f

/** Maximum lens height and amount at a preference value of 1. */
internal const val LENS_MAX_DP = ExhaleDesignTokens.Glass.MaxLensDp

/** Extra blur applied to the full-screen player's background. */
internal const val PLAYER_BLUR_MULTIPLIER = 4f

/** Minimum backdrop resolution used for heavily blurred surfaces. */
internal const val MIN_GLASS_RESOLUTION_SCALE = 0.30f

/** Blur radius at which the capture can use [MIN_GLASS_RESOLUTION_SCALE]. */
internal const val FULL_QUALITY_BLUR_DP = 2.5f

/** Scales capture resolution with blur; clear surfaces remain full resolution. */
fun glassResolutionScale(blurRadiusDp: Float): Float {
    val t = (blurRadiusDp / FULL_QUALITY_BLUR_DP).coerceIn(0f, 1f)
    return 1f - t * (1f - MIN_GLASS_RESOLUTION_SCALE)
}

/**
 * The backdrop blur pipeline requires [android.graphics.RenderEffect] on a
 * [android.graphics.RenderNode], which is available from Android 12 (API 31).
 */
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= Build.VERSION_CODES.S

/** Whether Android classifies this device as low-RAM. */
@Composable
fun isLowRamDevice(): Boolean {
    val context = LocalContext.current
    return remember {
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice ?: false
    }
}

/** Combines the API-level check with the low-RAM device check; use this to gate glass. */
@Composable
fun isGlassAllowed(): Boolean = isGlassSupported() && !isLowRamDevice()

/** Maps the 0..2 vibrancy preference to a saturation multiplier. */
fun glassSaturation(vibrancy: Float): Float = 1f + 0.5f * vibrancy.coerceIn(0f, 2f)

/** Picks readable content color from the glass tint composited over [behind]. */
fun glassContentColorFor(behind: Color, tint: Color, opacity: Float): Color {
    val effective = if (tint.isSpecified) {
        lerp(behind, tint, opacity.coerceIn(0f, 1f))
    } else {
        behind
    }
    // Match the app's standard on-surface text colors.
    return if (effective.luminance() > 0.5f) Color(0xFF1A1A1A) else Color.White
}

/** Width of the subtle top-edge highlight. */
internal val EdgeHighlightWidth = 0.8f.dp
private const val EdgeHighlightAlpha = 0.55f

/** Range and timing for the highlight's slow angle drift. */
private const val HighlightAngleMin = 25f
private const val HighlightAngleMax = 65f
private const val HighlightDriftMillis = 7000

/** Midpoint of the [HighlightAngleMin]..[HighlightAngleMax] sweep — see the use site. */
internal const val HighlightAngleFrozen = (HighlightAngleMin + HighlightAngleMax) / 2f

val LocalGlassEffectConfig = staticCompositionLocalOf { GlassEffectConfig() }

/**
 * Appearance follows the active artwork page as well as the app theme -- unless the
 * chrome has sampled what is actually behind it ([LocalSampledChromeDark]), which wins.
 */
@Composable
fun glassUsesDarkAppearance(): Boolean =
    LocalSampledChromeDark.current
        ?: (com.ozyern.exhale.LocalAmbientDarkChrome.current.value ||
            AppTheme.colorScheme.surface.luminance() <= 0.5f)

/** Forces glass on for fixed controls such as floating buttons. */
fun GlassEffectConfig.withFixedStyle(): GlassEffectConfig = copy(globalEnabled = true)

/** Resolves configured or adaptive monochromatic text color for glass chrome. */
@Composable
fun GlassEffectConfig.resolvedTextColor(
    activeTint: Color = Color.Unspecified,
    isSelected: Boolean = false,
    isTitle: Boolean = false,
    isUnselectedTabLabel: Boolean = false,
): Color {
    if (textColor.isSpecified) return textColor
    val isDark = glassUsesDarkAppearance()
    val ambient = if (activeTint.isSpecified) activeTint else LocalAmbientBackgroundColor.current.value
    // Use sampled backdrop appearance when available; otherwise account for artwork tint.
    val effectiveDark = LocalSampledChromeDark.current ?: (isDark || (ambient.isSpecified && !ambient.isHueless()))
    return com.ozyern.exhale.ui.theme.GlassTintTokens.glassContentColor(
        isDark = effectiveDark,
        activeTint = ambient,
        isSelected = isSelected,
        isTitle = isTitle,
        isUnselectedTabLabel = isUnselectedTabLabel,
    )
}

/** The backdrop content (app UI) that glass surfaces sample from. */
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> { error("No AppBackdrop provided") }

/** Processed backdrop shared by surfaces with matching blur and vibrancy settings. */
@Stable
class PooledGlass(
    val backdrop: LayerBackdrop,
    val blurRadiusDp: Float,
    val vibrancy: Float,
)

val LocalPooledGlass = staticCompositionLocalOf<PooledGlass?> { null }

/** True while app-level motion is active. Freeze nested captures too, since recording them each frame redraws their full subtree. */
val LocalAppBackdropFrozen = staticCompositionLocalOf<() -> Boolean> { { false } }

/** Reactive state mirror used to pause animations when backdrop capture is frozen. */
val LocalAppMotionFrozen = staticCompositionLocalOf<State<Boolean>> {
    object : State<Boolean> {
        override val value: Boolean get() = false
    }
}

/** Optional cache key for reusing glass output over looping video backdrops. */
val LocalBackdropLoopBucket = staticCompositionLocalOf<(() -> Int)?> { null }

/** Whether the Studio style is active, used to select its matching icons. */
val LocalStudioUi = staticCompositionLocalOf { false }

/**
 * Draws a glass surface from [LocalAppBackdrop], applying configured blur,
 * vibrancy, tint, and optional edge effects. On unsupported devices it paints
 * a readable tinted surface. [shape] must be a [CornerBasedShape] for lens effects.
 */
@Composable
fun Modifier.liquidGlass(
    config: GlassEffectConfig,
    shape: CornerBasedShape = RoundedCornerShape(0.dp),
    applyEdgeEffects: Boolean = true,
    blurRadiusDp: Float = config.blurRadius,
    // Component-specific specular rim opacity.
    highlightAlpha: Float = EdgeHighlightAlpha,
    // Capture resolution; use 1f for crisp, unblurred glass controls.
    backdropScale: Float = glassResolutionScale(blurRadiusDp),
    // Hold the last capture while frozen. Add any component-specific freeze at the call site.
    frozen: () -> Boolean = LocalAppBackdropFrozen.current,
    // Defaults to the current loop bucket for animated backdrops.
    loopBucket: (() -> Int)? = LocalBackdropLoopBucket.current,
    /** Optional artwork tint for the rim; [Color.Unspecified] uses the configured highlight. */
    rimTintColor: Color = Color.Unspecified,
    /** Disable for surfaces that draw their own elevation shadow. */
    outerShadow: Boolean = true,
    /** The shared material's role for this surface; see [GlassRole]. */
    role: com.ozyern.exhale.designsystem.glass.GlassRole = com.ozyern.exhale.designsystem.glass.GlassRole.Header,
    /** Names the surface in the debug glass-tier log. */
    name: String = "liquidGlass/${role.name}",
): Modifier {
    if (!isGlassAllowed()) {
        val dark = glassUsesDarkAppearance()
        val base = com.ozyern.exhale.ui.theme.GlassTintTokens.glassBaseColor(dark)
        val tint = config.surfaceTintColor.takeIf { it.isSpecified }
        return this.clip(shape)
            .background(base.copy(alpha = 0.85f))
            .then(if (tint != null) Modifier.background(tint.copy(alpha = config.surfaceOpacity.coerceIn(0f, 1f))) else Modifier)
    }
    val pool = LocalPooledGlass.current
    // Only when the pool holds this exact treatment; a caller that asked for its own
    // radius (the full player's heavier blur) still runs its own chain.
    // Dispersion needs the single-shape shader, so a surface asking for it keeps its own chain.
    val usePool = pool != null &&
        blurRadiusDp == pool.blurRadiusDp &&
        config.vibrancy == pool.vibrancy &&
        !config.chromaticAberration
    val backdrop = if (usePool) pool.backdrop else LocalAppBackdrop.current
    val density = LocalDensity.current
    // The pool is already blurred, so its sample is taken at full surface resolution --
    // there is nothing left for a reduced capture to save, and the lens reads sharper.
    val resolutionScale = if (usePool) 1f else backdropScale.coerceIn(0.05f, 1f)
    // Pixel-sized effect parameters operate on the backdrop layer at its recorded
    // resolution, so they are pre-multiplied by the resolution scale to keep the
    // same visual size.
    val intensity = config.intensityCurve
    val frost = if (blurRadiusDp == config.blurRadius) config.frostDp
        else (blurRadiusDp * intensity.blurScale).coerceAtMost(ExhaleGlassTokens.MaxBlurDp)
    val blurPx = with(density) { frost.dp.toPx() } * resolutionScale
    val saturation = glassSaturation(config.vibrancy)
    val lensHeightPx = with(density) { (config.lensHeight * LENS_MAX_DP).dp.toPx() } * resolutionScale
    val lensAmountPx = with(density) { (config.lensAmount * LENS_MAX_DP * intensity.refractionScale).dp.toPx() } * resolutionScale
    val ambientColor = LocalAmbientBackgroundColor.current.value
    val isDark = glassUsesDarkAppearance()
    val baseSurfaceColor = com.ozyern.exhale.ui.theme.GlassTintTokens.glassBaseColor(isDark)
    // A configured tint already carries the chosen opacity. Painting the base
    // beneath it made the transparency slider barely visible, especially when
    // the default tint and base were the same color.
    val baseSurfaceOpacity = if (config.surfaceTintColor.isSpecified) 0f else if (isDark) {
        com.ozyern.exhale.ui.theme.GlassTintTokens.BaseSurfaceOpacityDark
    } else {
        com.ozyern.exhale.ui.theme.GlassTintTokens.BaseSurfaceOpacityLight
    }

    val isHeroContext = ambientColor.isSpecified && !ambientColor.isHueless()
    val metal = config.metal
    val tintColor = when {
        metal != null && !config.customTint -> metal.film
        config.surfaceTintColor.isSpecified -> config.surfaceTintColor
        isHeroContext -> ambientColor
        else -> com.ozyern.exhale.ui.theme.GlassTintTokens.neutralTintColor(isDark)
    }
    val tintOpacity = when {
        metal != null && !config.customTint ->
            (metal.filmAlpha * config.surfaceOpacity / GlassSettingsDefaults.surfaceOpacity).coerceIn(0f, 1f)
        config.customTint -> config.surfaceOpacity.coerceIn(0f, 1f)
        config.surfaceTintColor.isSpecified -> (config.surfaceOpacity * ClearSurfaceShare).coerceIn(0f, 1f)
        isHeroContext -> com.ozyern.exhale.ui.theme.GlassTintTokens.heroTintOpacity(isDark)
        else -> 1f
    }
    // Neutral tints carry their own spec alpha (0.06/0.05); copy(alpha=1) would
    // make them opaque. Multiply so 1f means "use tint's own alpha".
    val effectiveTintAlpha = (tintColor.alpha * tintOpacity * intensity.tintScale)
        .coerceIn(0f, ExhaleGlassTokens.MaxTintAlpha)
    // Towards the tinted end the glass takes on a darkened tone of what it sits over.
    val intensityTint = if (intensity.tintDepth > 0f) {
        val behind = if (isHeroContext) ambientColor else baseSurfaceColor
        lerp(tintColor, lerp(behind.copy(alpha = 1f), Color.Black, ExhaleGlassTokens.TintedDarken), intensity.tintDepth)
    } else tintColor

    // Glass crossfades between its light and dark look instead of snapping, so entering a
    // dark-forced screen from a light one does not pop. Read in the draw phase, so animating
    // never recomposes or rebuilds the backdrop effects.
    val glassFade = androidx.compose.animation.core.tween<Color>(GlassThemeFadeMillis)
    val animBaseColor = androidx.compose.animation.animateColorAsState(baseSurfaceColor.copy(alpha = baseSurfaceOpacity), glassFade, label = "glassBase")
    val animTintColor = androidx.compose.animation.animateColorAsState(intensityTint.copy(alpha = effectiveTintAlpha), glassFade, label = "glassTint")

    if (shouldUseTranslucentGlassFallback(config.style, isRenderEffectSupported())) {
        return this
            .clip(shape)
            .background(baseSurfaceColor.copy(alpha = baseSurfaceOpacity))
            .background(tintColor.copy(alpha = effectiveTintAlpha))
    }

    // Keep this angle fixed during composition; animated state here would rebuild
    // the effects and recapture the full backdrop on every frame.
    val animatedHighlightAngle = HighlightAngleFrozen

    // Stable lambda identities keep recomposition from invalidating the backdrop.
    val shapeBlock: () -> Shape = remember(shape) { { shape } }

    // BLUR keeps the frosted capture but drops the refraction and the rim, which
    // are the parts that read as "liquid". Cheaper too: the lens is the most
    // expensive link in the effect chain.
    val plainBlur = config.style == GlassStyle.BLUR

    val effectsBlock: BackdropEffectScope.() -> Unit = remember(
        saturation,
        blurPx,
        applyEdgeEffects,
        plainBlur,
        lensHeightPx,
        lensAmountPx,
        config.depthEffect,
        config.chromaticAberration,
        usePool,
        isDark,
    ) {
        {
            if (!usePool && saturation != 1f) {
                colorControls(saturation = saturation)
            }
            if (!usePool && blurPx > 0f) {
                blur(blurPx)
            }
            if (!plainBlur &&
                applyEdgeEffects &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                (lensHeightPx > 0f || lensAmountPx > 0f)
            ) {
                if (usePool) {
                    // Refracted by the pool in its single pass for every bar surface: this
                    // layer then carries no effect, so it needs no offscreen buffer and no
                    // lens pass of its own. Same shader math, same region.
                    poolLens(
                        refractionHeight = lensHeightPx,
                        refractionAmount = lensAmountPx,
                        depthEffect = config.depthEffect,
                        legibility = if (isDark) PoolLegibility else -PoolLegibility,
                    )
                } else lens(
                    refractionHeight = lensHeightPx,
                    refractionAmount = lensAmountPx,
                    depthEffect = config.depthEffect,
                    chromaticAberration = config.chromaticAberration,
                )
            }
        }
    }

    // The rim color is separate from the surface tint; an explicit highlight wins.
    val isHeroContextForPluck = (ambientColor.isSpecified && !ambientColor.isHueless()) || rimTintColor.isSpecified
    val metalRim = metal?.takeIf { !config.customHighlight }
    val rimColor = when {
        metalRim != null -> metalRim.lit
        config.highlightColor.isSpecified -> config.highlightColor
        rimTintColor.isSpecified -> rimTintColor
        else -> com.ozyern.exhale.ui.theme.GlassTintTokens.pluckColor(isDark, ambientColor)
    }
    val baseHighlightAlpha = when {
        highlightAlpha != EdgeHighlightAlpha -> highlightAlpha
        else -> com.ozyern.exhale.ui.theme.GlassTintTokens.pluckOpacity(isDark, isHeroContextForPluck)
    }
    // Apply both component-specific and preference opacity.
    val rimAlpha = (baseHighlightAlpha * (config.highlightOpacity / EdgeHighlightAlpha) * intensity.rimScale * (metalRim?.glint ?: 1f) * RimGain).coerceIn(0f, 1f)

    val animRim = androidx.compose.animation.animateColorAsState(rimColor.copy(alpha = rimAlpha), glassFade, label = "glassRim")
    val highlightBlock: (() -> Highlight?)? = remember(applyEdgeEffects, plainBlur, rimTintColor, animatedHighlightAngle, metalRim) {
        if (applyEdgeEffects && !plainBlur) {
            {
                Highlight(
                    width = EdgeHighlightWidth,
                    blurRadius = EdgeHighlightWidth * 0.75f,
                    style = HighlightStyle.Default(
                        color = animRim.value,
                        angle = animatedHighlightAngle,
                        falloff = metalRim?.taper ?: RimTaper,
                        shade = metalRim?.shade,
                    ),
                )
            }
        } else {
            null
        }
    }

    // Pooled bar surfaces draw their own elevation shadow.
    val shadowBlock: (() -> Shadow?)? = remember(applyEdgeEffects, usePool, outerShadow) {
        if (applyEdgeEffects && !usePool && outerShadow) ({ Shadow.Default }) else null
    }


    // RenderEffect is guaranteed supported past this point — the unsupported
    // case already returned the translucent-tint fallback above.
    val surfaceBlock: DrawScope.() -> Unit = remember(usePool, shape) {
        {
            // A pooled surface clips to its bounds only (the pool masks its glass), so its
            // tint is filled to the exact outline instead of relying on a shape clip.
            val outline = if (usePool) shape.createOutline(size, layoutDirection, this) else null
            val base = animBaseColor.value
            if (base.alpha > 0f) {
                if (outline != null) drawOutline(outline, base) else drawRect(color = base, size = size)
            }
            val tint = animTintColor.value
            if (tint.alpha > 0f) {
                if (outline != null) drawOutline(outline, tint) else drawRect(color = tint, size = size)
            }
        }
    }

    return drawBackdrop(
        backdrop = backdrop,
        shape = shapeBlock,
        effects = effectsBlock,
        highlight = highlightBlock,
        shadow = shadowBlock,
        onDrawSurface = surfaceBlock,
        backdropScale = resolutionScale,
        frozen = frozen,
        loopBucket = loopBucket,
    )
}

/** Turns the blur dial into dp of frost: 9dp at the default. */
private const val BarFrost = 4.5f

/** Share of the surface-opacity dial the theme's own tint takes: 0.11 at the default, a film and not a fill. */
private const val ClearSurfaceShare = 0.4f

/** The same light gathered into less of the edge. */
private const val RimGain = 1.5f

/** How fast the rim's light dies away from the two lit corners. */
private const val RimTaper = 3f

/** Length of the light-to-dark glass crossfade. */
private const val GlassThemeFadeMillis = 280
