/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.ios.foundation

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import com.ozyern.exhale.ui.utils.additiveChrome
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.ui.component.backdrop.Backdrop
import com.ozyern.exhale.ui.component.backdrop.catalog.utils.InteractiveHighlight
import com.ozyern.exhale.ui.component.backdrop.drawBackdrop
import com.ozyern.exhale.ui.component.backdrop.effects.blur
import com.ozyern.exhale.ui.component.backdrop.effects.colorControls
import com.ozyern.exhale.ui.component.backdrop.effects.lens
import com.ozyern.exhale.ui.component.backdrop.isRenderEffectSupported
import com.ozyern.exhale.ui.component.backdrop.shadow.Shadow
import com.ozyern.exhale.ui.component.backdrop.highlight.Highlight
import com.ozyern.exhale.ui.component.backdrop.highlight.HighlightStyle
import androidx.compose.ui.graphics.isSpecified
import com.ozyern.exhale.ui.theme.isHueless
import com.ozyern.exhale.ui.component.elasticStretchLayerBlock
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.component.glass.exhaleGlass

/**
 * Colors for the iOS-style menu panel. Burn and dodge blends flatten to solid colors
 * when composited over the panel's uniform frost.
 */
@Immutable
data class IosMenuColors(
    /** Laid over the blurred backdrop. */
    val fill: Color,
    val label: Color,
    val secondaryLabel: Color,
    val separator: Color,
    /** The rounded fill under the entry the finger is on (iOS 27). */
    val highlight: Color,
)

object IosMenuMaterial {
    /** Opaque charcoal used when a menu surface cannot show the page through it. */
    val DarkPanelFill = Color(0xFF1C1C1E)

    /** Menu panel corner radius. */
    val CornerRadius = 32.dp

    /** Smoothed panel silhouette. */
    val PanelShape = ContinuousRoundedRectangle(
        CornerRadius,
        continuity = com.ozyern.exhale.ui.component.shapes.continuities.G2Continuity(
            profile = com.ozyern.exhale.ui.component.shapes.continuities.G2ContinuityProfile.figmaSmoothing(0.6),
        ),
    )
    val Width = 238.dp

    /** Separator hairline inset from the panel edges (iOS 27 clip: ~16pt). */
    val SeparatorInset = 16.dp

    /** Frost only — no lens, no rim: a haze-style blur, not refracting liquid glass. */
    val BlurRadius = 8.dp
    /** iOS 27 menus carry the page's hue through, noticeably more saturated than it. */
    const val Saturation = 1.8f

    /** Shadow below the menu panel. */
    val PanelShadow = Shadow(radius = 40.dp, offset = DpOffset(0.dp, 8.dp), color = Color.Black.copy(alpha = 0.12f))

    // Flat equivalents of the light theme's burn and dodge blends over the frost.
    private val Light = IosMenuColors(
        fill = Color(0xFFF5F5F5).copy(alpha = 0.72f),
        label = Color(0xFF1A1A1A),
        secondaryLabel = Color(0xFF1A1A1A).copy(alpha = 0.5f),
        separator = Color.Black.copy(alpha = 0.10f),
        highlight = Color.Black.copy(alpha = 0.07f),
    )

    // Dim gray labels are composited by menuVibrancy, letting the blurred background
    // tint them while keeping the text bright enough to read.
    private val Dark = IosMenuColors(
        fill = DarkPanelFill.copy(alpha = 0.82f),
        label = Color(0xFFF8F8FA),
        secondaryLabel = Color.White.copy(alpha = 0.68f),
        separator = Color.White.copy(alpha = 0.06f),
        highlight = Color.White.copy(alpha = 0.09f),
    )

    /**
     * Long-press menus ([LocalMenuLongPress]): their own glass settings, independent of the app's
     * glass config. A clear graphite tint rather than near-black: at 80% charcoal the page behind
     * barely showed and the panel read as black glass. The wider blur is what keeps labels legible
     * over bright artwork now that less fill sits over it.
     */
    val LongPressBlurRadius = 16.dp
    val LongPressLensHeight = 14.dp
    val LongPressLensAmount = 16.dp
    const val LongPressFillAlphaDark = 0.34f
    const val LongPressFillAlphaLight = 0.62f

    /**
     * The dark glass tint: a light graphite. At a darker tint and 82% the menu and the output
     * sheet read as near-black slabs over the player; lighter and thinner, the artwork's colour
     * comes through and the blur under it keeps the white labels readable.
     */
    private val GlassGraphite = Color(0xFF3A3A40)

    /** Liquid variant: lens and blur under a translucent fill. */
    val LiquidBlurRadius = 8.dp
    val LiquidLensHeight = 8.dp
    val LiquidLensAmount = 12.dp

    // Keep the blurred artwork visible through the dark fill; plain labels stay readable.
    private val LiquidDark = IosMenuColors(
        fill = GlassGraphite.copy(alpha = 0.55f),
        label = Color.White,
        secondaryLabel = Color.White.copy(alpha = 0.70f),
        separator = Color.White.copy(alpha = 0.12f),
        highlight = Color.White.copy(alpha = 0.13f),
    )
    private val LiquidLight = IosMenuColors(
        fill = Color.White.copy(alpha = 0.55f),
        label = Color(0xFF1A1A1A),
        secondaryLabel = Color(0xFF1A1A1A).copy(alpha = 0.5f),
        separator = Color.Black.copy(alpha = 0.10f),
        highlight = Color.Black.copy(alpha = 0.07f),
    )

    val colors: IosMenuColors
        @Composable get() {
            val dark = IosTheme.colors.isDark
            return if (LocalMenuLiquid.current) {
                val base = if (dark) LiquidDark else LiquidLight
                val withFill = if (LocalMenuLongPress.current) {
                    base.copy(fill = base.fill.copy(alpha = if (dark) LongPressFillAlphaDark else LongPressFillAlphaLight))
                } else base
                // The glass no longer darkens for contrast: its labels follow it (dark on light
                // glass, white on dark), the way the material picks them.
                val label = com.ozyern.exhale.ui.component.glass.rememberGlassLook(
                    com.ozyern.exhale.designsystem.glass.GlassRole.Menu,
                ).label
                if (label == withFill.label) withFill else if (label == Color.White) {
                    withFill.copy(
                        label = Color.White,
                        secondaryLabel = Color.White.copy(alpha = 0.70f),
                        separator = Color.White.copy(alpha = 0.12f),
                        highlight = Color.White.copy(alpha = 0.13f),
                    )
                } else {
                    withFill.copy(
                        label = label,
                        secondaryLabel = label.copy(alpha = 0.55f),
                        separator = Color.Black.copy(alpha = 0.10f),
                        highlight = Color.Black.copy(alpha = 0.07f),
                    )
                }
            } else {
                if (dark) Dark else Light
            }
        }

    /** The glass edge: brighter along the top-leading side, fading round to the bottom. */
    fun rimBrush(size: Size, dark: Boolean): Brush {
        val a = if (dark) 0.18f else 0.30f
        return Brush.linearGradient(
            0f to Color.White.copy(alpha = a),
            0.45f to Color.White.copy(alpha = a * 0.15f),
            1f to Color.White.copy(alpha = a * 0.55f),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
    }
}

/** How far a menu leans toward the finger, relative to a glass button's lean. */
private const val MenuStretch = 2.6f

/** True for menus drawn with the liquid material instead of the frost; every menu is liquid glass by default. */
val LocalMenuLiquid = compositionLocalOf { true }

/** True for the player-menu glass (nav-bar glass, own settings); the default for every menu. */
val LocalMenuLongPress = compositionLocalOf { true }

/**
 * In dark mode, menu labels and highlights blend into the panel so its hue shows through.
 * Light mode keeps plain dark labels.
 */
@Composable
fun Modifier.menuVibrancy(): Modifier = additiveChrome(IosTheme.colors.isDark && !LocalMenuLiquid.current)

/**
 * Menu material: a blurred, saturated [backdrop], theme fill, and panel shadow.
 * [stretch] optionally adds elastic pull and glow without a liquid-glass lens.
 *
 * Works inside popups and sheets: the backdrop is the app root's recorded layer, not a
 * same-window haze source.
 */
@Composable
fun Modifier.iosMenuSurface(
    shape: Shape,
    stretch: InteractiveHighlight? = null,
    backdrop: Backdrop = currentIosBackdrop(),
    /**
     * False on a surface that is itself opaque (a menu sheet): sampling the page behind
     * would punch a window through the sheet, so the fill is laid on flat instead.
     */
    frosted: Boolean = true,
): Modifier {
    val fill = IosMenuMaterial.colors.fill
    // A menu is ~5x a button's size: the button-tuned lean would barely move it.
    val withStretch = if (stretch != null) graphicsLayer(elasticStretchLayerBlock(stretch, magnitude = MenuStretch)) else this
    val surface = if (!frosted) {
        withStretch.shadow(20.dp, shape, ambientColor = Color.Black.copy(alpha = 0.12f), spotColor = Color.Black.copy(alpha = 0.12f))
            .clip(shape)
            .background(fill)
    } else {
        // Every glass menu is the one material (exhaleGlass): palette-tinted clear glass with
        // refraction at the rim, its own specular rim, glow and shadow. The tier (full, blur
        // only, flat plate) follows the device, battery saver and reduce transparency. No opaque
        // underlay: where the sample is empty the glass is clear tint, not a grey slab.
        withStretch.exhaleGlass(
            shape = shape,
            role = com.ozyern.exhale.designsystem.glass.GlassRole.Menu,
            backdrop = backdrop,
            name = "menu",
        )
    }
    val rimmed = surface
    return if (stretch != null) rimmed.then(stretch.modifier).then(stretch.gestureModifier) else rimmed
}
