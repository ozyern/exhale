/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.ozyern.exhale.R
import com.ozyern.exhale.utils.rememberAppIcon

/**
 * The software update page's artwork, edge to edge, recorded into [backdrop] so the cards laid
 * over it can be frosted glass: the picture behind each one really blurred, as ColorOS's update
 * and notes pages do it, rather than a dark film that only hides it.
 */
@Composable
fun UpdateArtwork(backdrop: LayerBackdrop, modifier: Modifier = Modifier, dim: Float = 0f) {
    Box(modifier.fillMaxSize().background(Color.Black).layerBackdrop(backdrop)) {
        Image(
            painter = painterResource(rememberAppIcon().updateArtRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.35f + dim),
                        0.4f to Color.Black.copy(alpha = dim),
                        1f to Color.Black.copy(alpha = 0.25f + dim),
                    ),
                ),
        )
    }
}

/**
 * Glass over [backdrop], on the shared material's numbers ([GlassMaterial], header role): what is
 * behind blurred and saturated, the material's light tint (white over the near-black pages these
 * cards sit on, never a dark film), its bright rim and inner top highlight. Kept on the backdrop
 * library these screens record their own page with; the old [tint], [blur] and [rim] arguments are
 * ignored.
 *
 * Where the phone cannot run the shader, the same tint at the material's flat-tier body.
 */
@Composable
fun Modifier.frostedGlass(
    backdrop: LayerBackdrop?,
    shape: Shape,
    @Suppress("UNUSED_PARAMETER") tint: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") blur: Dp = 0.dp,
    @Suppress("UNUSED_PARAMETER") rim: Float = 0f,
): Modifier {
    val look = com.ozyern.exhale.ui.component.glass.rememberGlassLook(com.ozyern.exhale.designsystem.glass.GlassRole.Header)
    val spec = look.spec
    val light = com.ozyern.exhale.ui.component.glass.LocalGlassLight.current
    val live = backdrop != null && remember { com.kyant.backdrop.isRuntimeShaderSupported() }
    val pane = if (live) {
        drawBackdrop(
            backdrop = backdrop!!,
            shape = { shape },
            effects = {
                vibrancy()
                blur(spec.blurDp.dp.toPx())
            },
            highlight = { Highlight.Default.copy(alpha = spec.rimAlpha, style = com.kyant.backdrop.highlight.HighlightStyle.Default(angle = light())) },
            shadow = { Shadow(alpha = spec.shadowAlpha) },
            onDrawSurface = {
                drawRect(look.tint)
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = spec.innerGlowAlpha),
                        0.45f to Color.White.copy(alpha = spec.innerGlowAlpha * 0.25f),
                        1f to Color.Transparent,
                    ),
                )
            },
        )
    } else {
        clip(shape).background(look.tint.copy(alpha = maxOf(look.tint.alpha, com.ozyern.exhale.designsystem.glass.GlassMaterial.FlatTintAlpha)))
    }
    return pane.border(0.8.dp, Color.White.copy(alpha = spec.rimAlpha * 0.5f), shape)
}
