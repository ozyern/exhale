/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import com.ozyern.exhale.ui.component.glass.specularRim
import com.ozyern.exhale.ui.component.glass.touchGlow
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import com.ozyern.exhale.ui.component.glass.DropletGeometry
import com.ozyern.exhale.ui.component.glass.DropletOptics
import com.ozyern.exhale.ui.component.glass.liquidDroplet

/**
 * The glass of the controls that float over a page: the back circle, the action pill, the account
 * button. The same body as the More menu that pours out of them, clearer because it holds a glyph
 * or two rather than a list, so colour on the page carries straight through.
 */
@Composable
fun Modifier.pageChromeGlass(shape: CornerBasedShape, glow: Boolean = true): Modifier {
    val dark = glassUsesDarkAppearance()
    if (!isGlassAllowed()) {
        val film = if (dark) Color(0xFF121212) else Color.White
        return background(film.copy(alpha = 0.6f), shape).specularRim(shape)
    }
    val config = LocalGlassEffectConfig.current
    val optics = remember(config, dark) { controlOptics(config, dark) }
    return liquidDroplet(LocalAppBackdrop.current, optics) { size ->
        DropletGeometry(
            panelCenter = size.center,
            panelSize = size,
            cornerRadius = shape.topStart.toPx(size, this).coerceAtMost(size.minDimension / 2f),
            dropCenter = size.center,
            dropRadius = 0f,
            neck = 0f,
        )
    }.then(if (glow) Modifier.touchGlow(shape) else Modifier)
}

/** [menuOptics] for something the size of a fingertip: less frost, a shallower lens, no shadow of its own. */
private fun controlOptics(config: GlassEffectConfig, dark: Boolean): DropletOptics {
    val menu = menuOptics(config, dark)
    return menu.copy(
        blurDp = menu.blurDp * 0.4f,
        lensHeightDp = menu.lensHeightDp * 0.6f,
        lensAmountDp = menu.lensAmountDp * 0.6f,
        rimAlpha = (menu.rimAlpha * 1.3f).coerceAtMost(1f),
        shadowAlpha = 0f,
        glow = 0f,
        sealed = false,
    )
}
