/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.ozyern.exhale.desktop.ui.AppShortcuts
import com.ozyern.exhale.desktop.ui.UiMotion
import com.ozyern.exhale.designsystem.glass.ExhaleGlassTokens
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

private val Menu = ExhaleGlassTokens.MoreMenu

/** The panel's corner for a pointer: the phone's 40 dp pane at a desktop row height. */
internal val MenuCorner = 30.dp

/**
 * The floating glass panel behind every ⋯, right-click and output button. It springs out of the button,
 * readable from its first frame; closing, it gathers into a bead and runs back into the button. It is drawn
 * in the app's own window over [backdrop], the live page and player.
 *
 * [trigger] is the point it pours out of. [onGone] is called once it has melted back.
 */
@Composable
internal fun GlassPopover(
    backdrop: LayerBackdrop,
    visible: Boolean,
    trigger: Offset,
    width: Dp,
    corner: Dp,
    topInset: Dp,
    onDismiss: () -> Unit,
    onGone: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val solid = LocalGlassHost.current?.solid == true || glassOff()
    val density = LocalDensity.current
    val motion = remember { DropletMotion() }
    val place = remember { PanelPlace() }
    val dismiss by rememberUpdatedState(onDismiss)

    LaunchedEffect(visible) {
        UiMotion.poke(700)
        if (visible) {
            snapshotFlow { place.panel }.first { !it.isEmpty }
            motion.open()
        } else {
            motion.close()
            onGone()
        }
    }
    DisposableEffect(visible) {
        if (visible) {
            AppShortcuts.modal = { event ->
                if (event.key == Key.Escape) {
                    if (event.type == KeyEventType.KeyDown) dismiss()
                    true
                } else {
                    false
                }
            }
        }
        onDispose { if (visible) AppShortcuts.modal = null }
    }

    // A row that opens its control in place makes the panel taller: the glass stretches to it.
    LaunchedEffect(Unit) {
        snapshotFlow { place.from }.collectLatest { from ->
            if (from == null) return@collectLatest
            animate(0f, 1f, animationSpec = spring(0.86f, 600f)) { value, _ -> place.stretch = value }
            place.from = null
        }
    }

    val margin = with(density) { 10.dp.toPx() }
    val reach = with(density) { 17.dp.toPx() }
    val room = with(density) { 34.dp.toPx() }
    val tallest = with(density) { 640.dp.toPx() }
    val top = with(density) { topInset.toPx() } + margin
    val cornerPx = with(density) { corner.toPx() }
    val bead = with(density) { Menu.BeadDp.dp.toPx() }
    val neck = with(density) { Menu.NeckDp.dp.toPx() }
    val shape = RoundedCornerShape(corner)

    // Measured and placed in one pass, so the whole panel is in the first frame after the click: finding its
    // size in one frame and building its glass in the next showed nothing at all for two.
    Layout(
        modifier = Modifier
            .fillMaxSize()
            .then(if (visible) Modifier.pointerInput(Unit) { detectTapGestures(onPress = { dismiss() }) } else Modifier),
        content = {
            Column(
                Modifier
                    .graphicsLayer {
                        val rest = place.shown
                        val g = motion.geometry(rest, trigger, Offset.Zero, cornerPx, bead, reach, neck)
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                        scaleX = if (rest.width > 0f) (g.panelSize.width / rest.width).coerceAtLeast(0.01f) else 0.01f
                        scaleY = if (rest.height > 0f) (g.panelSize.height / rest.height).coerceAtLeast(0.01f) else 0.01f
                        translationX = g.panelCenter.x - rest.center.x
                        translationY = g.panelCenter.y - rest.center.y
                        alpha = motion.rows
                        // In whole pixels: every width of blur is a shader of its own the first time it is drawn.
                        val soften = (motion.soften * Menu.CloseContentBlurDp.dp.toPx()).roundToInt().toFloat()
                        renderEffect = if (soften > 0.5f) BlurEffect(soften, soften, TileMode.Decal) else null
                    }
                    .then(if (solid) Modifier.shadow(24.dp, shape).background(Color(0xF21C1C1E), shape) else Modifier)
                    .pointerGlow(shape)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .clip(shape)
                    .verticalScroll(remember { ScrollState(0) })
                    .padding(vertical = 10.dp),
                content = content,
            )
            if (!solid) {
                Box(
                    Modifier.liquidDroplet(backdrop, { menuOptics() }) {
                        motion.geometry(place.shown, trigger, place.pane.topLeft, cornerPx, bead, reach, neck)
                    },
                )
            }
        },
    ) { parts, constraints ->
        val screen = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val wide = width.roundToPx()
        val column = parts[0].measure(
            Constraints(minWidth = wide, maxWidth = wide, maxHeight = (screen.height - top - margin).coerceIn(1f, tallest).roundToInt()),
        )
        // Away from the nearer edge: rightwards from a click on the left, leftwards from a ⋯ on the right.
        val w = column.width.toFloat()
        val h = column.height.toFloat()
        val fromLeft = trigger.x + w + margin <= screen.width && trigger.x < screen.width * 0.5f
        val left = (if (fromLeft) trigger.x - reach else trigger.x + reach - w).coerceIn(margin, (screen.width - w - margin).coerceAtLeast(margin))
        val below = trigger.y - reach + h <= screen.height - margin
        val y = (if (below) trigger.y - reach else trigger.y + reach - h).coerceIn(top, (screen.height - h - margin).coerceAtLeast(top))
        val panel = Rect(left, y, left + w, y + h)
        val pane = Snapshot.withoutReadObservation {
            if (place.panel != panel) {
                if (motion.isOpen && !place.panel.isEmpty) {
                    place.from = place.shown
                    place.stretch = 0f
                }
                place.panel = panel
            }
            val span = place.from?.let { Rect(minOf(it.left, panel.left), minOf(it.top, panel.top), maxOf(it.right, panel.right), maxOf(it.bottom, panel.bottom)) } ?: panel
            Rect(
                minOf(span.left, trigger.x - reach) - room,
                minOf(span.top, trigger.y - reach) - room,
                maxOf(span.right, trigger.x + reach) + room,
                maxOf(span.bottom, trigger.y + reach) + room,
            ).intersect(Rect(Offset.Zero, screen)).also { if (place.pane != it) place.pane = it }
        }
        val glass = parts.getOrNull(1)?.measure(Constraints.fixed(pane.width.roundToInt().coerceAtLeast(0), pane.height.roundToInt().coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) {
            glass?.place(pane.left.roundToInt(), pane.top.roundToInt())
            column.place(panel.left.roundToInt(), panel.top.roundToInt(), zIndex = 1f)
        }
    }
}

/** Where the panel rests, worked out while it is laid out and read while it is drawn. */
@Stable
private class PanelPlace {
    var panel by mutableStateOf(Rect.Zero)
    var pane by mutableStateOf(Rect.Zero)

    /** While its size changes: where it was, and how far along it is. */
    var from by mutableStateOf<Rect?>(null)
    var stretch by mutableFloatStateOf(1f)
    val shown: Rect get() = from?.let { lerp(it, panel, stretch) } ?: panel
}

/** The menu's optics as the Clear ↔ Tinted slider sets them. Read while drawing. */
private fun menuOptics(): DropletOptics {
    val curve = GlassDial.curve
    return DropletOptics(
        blurDp = (Menu.BlurDp * curve.blurScale).coerceIn(Menu.MinBlurDp, ExhaleGlassTokens.MaxBlurDp),
        saturation = Menu.Saturation,
        lensHeightDp = Menu.LensHeightDp,
        lensAmountDp = Menu.LensAmountDp * curve.refractionScale,
        dispersion = Menu.Dispersion,
        rimAlpha = (Menu.RimAlpha * curve.rimScale).coerceIn(0f, 1f),
        rimWidthDp = Menu.RimWidthDp,
        innerShade = Menu.InnerShade,
        legibility = Menu.Legibility,
        gain = Menu.Gain,
        glow = Menu.Glow,
        shade = (Menu.Shade * curve.tintScale).coerceIn(0f, 0.6f),
        shadowAlpha = 0.36f,
        dark = true,
    )
}

/**
 * Where on its spring the panel is first drawn: out of the button, its frost and rows all there. The pour
 * before this point held the labels back for a tenth of a second and more after the click.
 */
private const val OpensAt = 0.66f

/** One spring from the button (0) to the open panel (1); turning back half way keeps its speed. */
@Stable
private class DropletMotion {
    private val progress = Animatable(OpensAt)
    private var closing by mutableStateOf(false)

    val isOpen: Boolean get() = !closing && progress.value > 0.9f

    private val swell: Float get() = (progress.value / Menu.SwellBy).coerceIn(0f, 1f)
    private val travel: Float get() = (progress.value / Menu.LandBy).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    private val growth: Float get() = ((progress.value - Menu.SpreadFrom) / (1f - Menu.SpreadFrom)).coerceAtLeast(0f)

    val rows: Float get() = if (closing) ((growth - 0.30f) / 0.40f).coerceIn(0f, 1f) else 1f
    val soften: Float get() = if (closing) ((1f - growth) * 2.2f).coerceIn(0f, 1f) else 0f

    suspend fun open() {
        closing = false
        progress.animateTo(1f, spring(Menu.OpenDamping, Menu.OpenStiffness, 0.0005f))
    }

    suspend fun close() {
        closing = true
        progress.animateTo(0f, spring(Menu.CloseDamping, Menu.CloseStiffness, 0.004f))
    }

    fun geometry(full: Rect, trigger: Offset, origin: Offset, corner: Float, bead: Float, reach: Float, neck: Float): DropletGeometry {
        val t = travel
        val g = growth
        val start = minOf(bead, reach * 2f) * swell
        val w = start + (full.width - start) * g
        val h = start + (full.height - start) * g
        val drained = ((t - 0.25f) / 0.60f).coerceIn(0f, 1f)
        return DropletGeometry(
            panelCenter = trigger + (full.center - trigger) * t - origin,
            panelSize = Size(w, h),
            cornerRadius = minOf(corner + (minOf(w, h) / 2f - corner) * (1f - g).coerceIn(0f, 1f), minOf(w, h) / 2f),
            dropCenter = trigger - origin,
            dropRadius = reach * swell * (1f - drained),
            neck = neck * (1f - drained * 0.6f),
            presence = (swell * (0.35f + 0.65f * g)).coerceIn(0f, 1f),
            frost = 1f,
        )
    }
}
