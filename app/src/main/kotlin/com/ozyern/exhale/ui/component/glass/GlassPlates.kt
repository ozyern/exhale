/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.component.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Constraints
import com.ozyern.exhale.designsystem.glass.GlassRole
import com.ozyern.exhale.ui.component.backdrop.Backdrop
import kotlin.math.roundToInt

/**
 * The layer rule: what glass samples is recorded from everything that is NOT glass (background,
 * artwork, title and artist, lyric line, seek bar, timestamps); glass surfaces are drawn above
 * that recording and never in it, so glass never blurs other glass.
 *
 * A glass control sits where it is laid out (so layout, touches and composition locals stay
 * exactly as they were) but draws nothing there: [glassPlate] records its content into a
 * [GraphicsLayer], and [GlassPlatesHost], composed above the recorded layer, draws the glass at
 * the control's place and then that recorded content on top. Positions and fades are read in
 * layout and draw only, so a control that moves or fades never recomposes the host.
 */
@Stable
class GlassPlates {
    internal val plates = mutableStateListOf<Plate>()

    /** The artwork palette the plates and menus tint with; published by the player. */
    var palette by mutableStateOf(GlassPalette.Neutral)

    /** The host's coordinates: plates are positioned against it. */
    internal var origin: LayoutCoordinates? = null

    @Stable
    internal class Plate(
        val content: GraphicsLayer,
    ) {
        var rect by mutableStateOf(Rect.Zero)
        var shape: Shape by mutableStateOf(androidx.compose.ui.graphics.RectangleShape)
        var role by mutableStateOf(GlassRole.Pill)
        var alpha: () -> Float by mutableStateOf({ 1f })
        var lit: () -> Float by mutableStateOf({ 0f })
        var palette by mutableStateOf(GlassPalette.Neutral)
    }
}

/** The plates layer controls below register with; null where glass is drawn in place. */
val LocalGlassPlates = staticCompositionLocalOf<GlassPlates?> { null }

/**
 * Fades applied above a control (a page change, the controls hiding) that its plate must follow:
 * the plate is drawn outside those ancestors, so it cannot inherit their alpha. Multiply into it
 * with [withGlassFade].
 */
val LocalGlassFade = staticCompositionLocalOf<() -> Float> { { 1f } }

/** [LocalGlassFade] times [fade], for providing to a subtree that fades as a whole. */
@Composable
fun withGlassFade(fade: () -> Float): () -> Float {
    val parent = LocalGlassFade.current
    val latest by rememberUpdatedState(fade)
    return remember(parent) { { parent() * latest() } }
}

/**
 * Makes this control glass. Under a [GlassPlatesHost] the plate (and this control's own drawing)
 * is drawn by the host, above the recorded layer; elsewhere the glass is drawn in place over
 * [LocalGlassPlates]-less backdrops, the way every other screen samples its page.
 *
 * [lit] brightens the plate (a selected chip); read in draw.
 */
fun Modifier.glassPlate(
    shape: Shape,
    role: GlassRole,
    lit: () -> Float = { 0f },
): Modifier = composed {
    val plates = LocalGlassPlates.current
    if (plates == null) {
        return@composed this.exhaleGlass(shape = shape, role = role, lit = lit())
    }
    val content = rememberGraphicsLayer()
    val fade = LocalGlassFade.current
    val palette = LocalGlassPalette.current
    val plate = remember(content) { GlassPlates.Plate(content) }
    androidx.compose.runtime.SideEffect {
        plate.shape = shape
        plate.role = role
        plate.alpha = fade
        plate.lit = lit
        plate.palette = palette
    }
    DisposableEffect(plates, plate) {
        plates.plates.add(plate)
        onDispose { plates.plates.remove(plate) }
    }
    this
        .onGloballyPositioned { coordinates ->
            val origin = plates.origin?.takeIf { it.isAttached } ?: return@onGloballyPositioned
            if (!coordinates.isAttached) return@onGloballyPositioned
            plate.rect = origin.localBoundingBoxOf(coordinates, clipBounds = false)
        }
        .drawWithContent {
            // Recorded for the host to draw over the glass; nothing is drawn here, so the
            // recorded layer under the glass holds no glass.
            content.record { this@drawWithContent.drawContent() }
        }
}

/**
 * Draws every registered plate: the glass sampled from [backdrop] (which must not contain the
 * plates: the page recorded without them), then the control's content over it. Compose it
 * above the recorded layer, filling the same area as the [GlassPlates.origin].
 */
@Composable
fun GlassPlatesHost(plates: GlassPlates, backdrop: Backdrop, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().onPlaced { plates.origin = it }) {
        for (plate in plates.plates) {
            key(plate) {
                androidx.compose.runtime.CompositionLocalProvider(LocalGlassPalette provides plate.palette) {
                    Box(
                        Modifier
                            .layout { measurable, constraints ->
                                val r = plate.rect
                                val w = r.width.roundToInt().coerceAtLeast(0)
                                val h = r.height.roundToInt().coerceAtLeast(0)
                                val placeable = measurable.measure(Constraints.fixed(w, h))
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    placeable.place(r.left.roundToInt(), r.top.roundToInt())
                                }
                            }
                            .graphicsLayer {
                                val a = plate.alpha().coerceIn(0f, 1f)
                                alpha = a
                                // Nothing to draw until the control has been placed once.
                                if (plate.rect.isEmpty) alpha = 0f
                            }
                            .exhaleGlass(
                                shape = plate.shape,
                                role = plate.role,
                                backdrop = backdrop,
                                lit = 0f,
                            )
                            .drawWithContent {
                                drawContent()
                                val lit = plate.lit()
                                if (lit > 0f) drawRect(Color.White.copy(alpha = lit.coerceAtMost(0.5f)))
                                drawLayer(plate.content)
                            },
                    )
                }
            }
        }
    }
}
