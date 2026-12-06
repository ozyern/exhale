/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.ui.component

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ozyern.exhale.designsystem.glass.GlassRole
import com.ozyern.exhale.ui.component.glass.exhaleGlass

/**
 * The glass of the controls that float over a page: the back circle and the action pill. The
 * shared liquid-glass material ([exhaleGlass]): the page's own colour behind, lightly blurred and
 * saturated, a palette tint, a bent, colour-split rim, a top-lit specular edge and a soft shadow;
 * its flat tier on older devices, battery saver, or with glass switched off.
 */
@Composable
fun Modifier.pageChromeGlass(
    shape: CornerBasedShape,
    role: GlassRole = GlassRole.Pill,
): Modifier = exhaleGlass(shape = shape, role = role, backdrop = LocalAppBackdrop.current)
