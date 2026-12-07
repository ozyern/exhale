/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 *
 * Selector adapted from the Backdrop catalog's LiquidBottomTabs (Kyant0/AndroidLiquidGlass,
 * Apache-2.0). The group draws no shell: [FoldingTabBar] owns the surface.
 */

package com.ozyern.exhale.ui.component.floatingtabbar

import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.ozyern.exhale.ui.component.glass.glassLabelGlow
import com.ozyern.exhale.ui.component.glass.exhaleLens
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.ozyern.exhale.ui.component.backdrop.Backdrop
import com.ozyern.exhale.ui.component.backdrop.BackdropEffectScope
import com.ozyern.exhale.ui.component.backdrop.backdrops.layerBackdrop
import com.ozyern.exhale.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.ui.component.backdrop.catalog.components.LocalLiquidBottomTabScale
import com.ozyern.exhale.ui.component.backdrop.catalog.utils.DampedDragAnimation
import com.ozyern.exhale.ui.component.backdrop.catalog.utils.InteractiveHighlight
import com.ozyern.exhale.ui.component.backdrop.drawBackdrop
import com.ozyern.exhale.ui.component.backdrop.effects.blur
import com.ozyern.exhale.ui.component.backdrop.effects.lens
import com.ozyern.exhale.ui.component.backdrop.effects.vibrancy
import com.ozyern.exhale.ui.component.backdrop.highlight.Highlight
import com.ozyern.exhale.ui.component.backdrop.shadow.InnerShadow
import com.ozyern.exhale.ui.component.backdrop.shadow.Shadow
import com.ozyern.exhale.ui.component.shapes.ContinuousCapsule
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * The open bar's tabs with a draggable glass slot under the selected one. Press-and-drag
 * moves the slot; releasing selects the nearest tab, including the one already selected.
 */
@Composable
internal fun FoldingTabGroup(
    selectedTabIndex: () -> Int,
    onTabSelected: (Int) -> Unit,
    backdrop: Backdrop,
    surfaceBackdrop: Backdrop,
    tabsCount: Int,
    accentColor: Color,
    containerColor: Color,
    height: Dp,
    modifier: Modifier = Modifier,
    indicatorVisible: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val isLightTheme = !com.ozyern.exhale.ui.component.glassUsesDarkAppearance()
    // Labels on the dock glass: a soft glow behind the glyphs where the glass alone falls short.
    val labelGlow = Modifier.glassLabelGlow(
        com.ozyern.exhale.ui.component.glass.rememberGlassLook(com.ozyern.exhale.designsystem.glass.GlassRole.Dock).contrast,
    )
    val tabsBackdrop = rememberLayerBackdrop()
    val widthPx = remember { mutableFloatStateOf(0f) }
    val onSelected by rememberUpdatedState(onTabSelected)

    Box(
        modifier.onSizeChanged { widthPx.floatValue = it.width.toFloat() },
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val tabWidth: () -> Float = remember(density, tabsCount) {
            { with(density) { (widthPx.floatValue - 8.dp.toPx()) / tabsCount } }
        }

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density) {
            derivedStateOf {
                val width = widthPx.floatValue
                val fraction = if (width > 0f) (offsetAnimation.value / width).fastCoerceIn(-1f, 1f) else 0f
                with(density) { 4.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction)) }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        val haptics = com.ozyern.exhale.ui.theme.LocalOHaptics.current
        var currentIndex by remember { mutableIntStateOf(selectedTabIndex()) }
        var settleFromDrag by remember { mutableStateOf(false) }
        // When the last tab tap landed: a selection change right after it is the user's, and its
        // arrival plays SELECT. A change from elsewhere (back, a deep link) travels silently.
        var lastTapUptime by remember { mutableStateOf(0L) }
        val restHeightDp = (height - 8.dp).value
        // liquid_glass_easy's LiquidGlassAnimatedNavBar + LiquidGlassLensMotion, shared with the
        // classic dock (see LiquidPillMotion for the constants and the two deliberate departures).
        val dampedDragAnimation = remember(animationScope, tabsCount, isLtr) {
            com.ozyern.exhale.ui.component.classicdock.LiquidPillMotion(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).coerceAtLeast(0).toFloat(),
                cellWidthDp = { tabWidth() / density.density },
                // The package's pillGrowHeight: the lifted lens stands 12 taller, same aspect.
                liftedScale = (restHeightDp + LensLiftDp) / restHeightDp,
                onDragStarted = {},
                onDragStopped = {
                    // The nearest tab, or for a flick the tab it is heading for; the lens keeps the
                    // finger's velocity on its way there.
                    val targetIndex = landingIndex()
                    updateValue(targetIndex.toFloat())
                    // Releasing on the current tab still navigates: it is how a detail screen returns to its tab root.
                    if (targetIndex == currentIndex) onSelected(targetIndex)
                    settleFromDrag = targetIndex != currentIndex
                    currentIndex = targetIndex
                    animationScope.launch { offsetAnimation.animateTo(0f, spring(0.8f, 90f, 0.5f)) }
                },
                onDrag = { _, dragAmount ->
                    val step = tabWidth()
                    if (step > 0f) dragBy(dragAmount.x / step * if (isLtr) 1f else -1f)
                    animationScope.launch { offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x) }
                },
                onTabCrossed = { haptics.play(com.ozyern.exhale.ui.theme.OHaptic.Tick) },
                onLanded = { haptics.play(com.ozyern.exhale.ui.theme.OHaptic.Select) },
            )
        }
        LaunchedEffect(Unit) {
            snapshotFlow { selectedTabIndex() }.collectLatest { currentIndex = it }
        }
        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow { currentIndex }
                .drop(1)
                .collectLatest { index ->
                    val fromDrag = settleFromDrag
                    settleFromDrag = false
                    // A release is already travelling (with its velocity); a tap or a change from
                    // elsewhere lifts, travels and lands like the package's _animateTo.
                    if (!fromDrag) {
                        val tapped = android.os.SystemClock.uptimeMillis() - lastTapUptime < TapToSelectionMs
                        dampedDragAnimation.animateToValue(index.toFloat(), user = tapped)
                    }
                    if (index != selectedTabIndex()) onSelected(index)
                }
        }

        val interactiveHighlight = remember(animationScope) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    Offset(
                        if (isLtr) (dampedDragAnimation.value + 0.5f) * tabWidth() + panelOffset
                        else size.width - (dampedDragAnimation.value + 0.5f) * tabWidth() + panelOffset,
                        size.height / 2f,
                    )
                },
            )
        }

        // While the slot is held the tab it left lets go of its accent, so the lens is the only
        // coloured thing on the bar; before, the old tab stayed red beside the one being dragged to.
        CompositionLocalProvider(
            LocalTabSelectionEmphasis provides { 1f - dampedDragAnimation.pressProgress.fastCoerceIn(0f, 1f) },
        ) {
            Row(
                Modifier
                    .graphicsLayer { translationX = panelOffset }
                    .clip(ContinuousCapsule)
                    .pointerInput(Unit) {
                        // Observe taps on the tabs (never consumed): see lastTapUptime.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            lastTapUptime = android.os.SystemClock.uptimeMillis()
                        }
                    }
                    .then(interactiveHighlight.modifier)
                    .then(labelGlow)
                    .height(height)
                    .fillMaxWidth()
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }

        // The tabs again, tinted and invisible: what the slot shows the tabs through. At rest the
        // selected tab shows in the accent; held, the glyphs keep their plain ink and are gently
        // magnified, so the tab under the lens reads through the glass instead of vanishing.
        val lensGlyphColor = if (isLightTheme) Color.Black else Color.White
        CompositionLocalProvider(
            // The lens magnifies the tab under it by the material's lens magnification (~1.1x).
            LocalLiquidBottomTabScale provides { lerp(1f, LensMagnification, dampedDragAnimation.pressProgress.fastCoerceIn(0f, 1f)) },
        ) {
            Row(
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer { translationX = panelOffset }
                    .height(height - 8.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .graphicsLayer {
                        val press = dampedDragAnimation.pressProgress.fastCoerceIn(0f, 1f)
                        colorFilter = ColorFilter.tint(
                            androidx.compose.ui.graphics.lerp(accentColor, lensGlyphColor, press),
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }

        val indicatorAlpha by animateFloatAsState(
            targetValue = if (indicatorVisible) 1f else 0f,
            animationSpec = tween(220),
            label = "indicatorAlpha",
        )
        val slotPlacement = Modifier
            .padding(horizontal = 4.dp)
            .graphicsLayer {
                alpha = indicatorAlpha
                translationX =
                    if (isLtr) dampedDragAnimation.value * tabWidth() + panelOffset
                    else size.width - (dampedDragAnimation.value + 1f) * tabWidth() + panelOffset
            }
        val slotGrowth = Modifier.layout { measurable, constraints ->
            // The package's pill: the lift envelope (two per-axis springs) times the acceleration
            // squash, same aspect as at rest. No circle morph.
            val width = constraints.maxWidth
            val slotHeight = constraints.maxHeight
            val grownHeight = (slotHeight * dampedDragAnimation.scaleY).roundToInt().coerceAtLeast(1)
            val grownWidth = (width * dampedDragAnimation.scaleX).roundToInt().coerceAtLeast(1)
            val child = measurable.measure(Constraints.fixed(grownWidth, grownHeight))
            layout(width, slotHeight) {
                child.placeRelative((width - grownWidth) / 2, (slotHeight - grownHeight) / 2)
            }
        }
        val slotLens: BackdropEffectScope.() -> Unit = {
            val progress = dampedDragAnimation.pressProgress
            // Bent at the rim, clear across the middle, so the glyph under it stays legible.
            // No chromatic split: the rainbow fringe at the rim read as a cheap filter, not glass.
            lens(10.dp.toPx() * progress, 8.dp.toPx() * progress, chromaticAberration = false)
        }
        // While pressed the slot also refracts the bar's own surface, faded in so release doesn't pop.
        val pressedBackdrop = remember(backdrop, surfaceBackdrop, dampedDragAnimation) {
            object : Backdrop {
                private val surfacePaint = Paint()
                override val isCoordinatesDependent = true
                override fun DrawScope.drawBackdrop(
                    density: Density,
                    coordinates: LayoutCoordinates?,
                    layerBlock: (GraphicsLayerScope.() -> Unit)?,
                ) {
                    with(backdrop) { drawBackdrop(density, coordinates, layerBlock) }
                    // Clear glass over the bar, not a window through it: held, the lens refracts the
                    // bar's own surface (the page as the bar shows it, blurred and tinted). Without
                    // it the lens showed the page sharp and unblurred, a black or red hole with
                    // whatever sat behind the dock ("Liked", a header) magnified inside it.
                    val progress = dampedDragAnimation.pressProgress.fastCoerceIn(0f, 1f)
                    if (progress > 0f) {
                        surfacePaint.alpha = progress
                        val canvas = drawContext.canvas
                        canvas.saveLayer(Rect(0f, 0f, size.width, size.height), surfacePaint)
                        try {
                            with(surfaceBackdrop) { drawBackdrop(density, coordinates, layerBlock) }
                        } finally {
                            canvas.restore()
                        }
                    }
                }
            }
        }

        Box(
            slotPlacement
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDragAnimation.modifier)
                .height(height - 8.dp)
                .fillMaxWidth(1f / tabsCount)
                .then(slotGrowth)
                // The shared material's lens: clear, brighter than the bar, ~1.1x magnification, no
                // dark fill or inner shadow. At rest, the package's faint light selection fill.
                .exhaleLens(
                    shape = ContinuousCapsule,
                    backdrop = pressedBackdrop,
                    progress = { dampedDragAnimation.pressProgress },
                    restFill = if (isLightTheme) Color.Black.copy(alpha = 0.07f) else Color.White.copy(alpha = RestPillAlpha),
                )
        )
        Box(
            slotPlacement
                .height(height - 8.dp)
                .fillMaxWidth(1f / tabsCount)
                .then(slotGrowth)
                // The tabs inside the slot: accent-tinted at rest, plain ink and magnified while
                // held (see the tinted copy above), so the lens never hides the tab beneath it.
                .drawBackdrop(
                    backdrop = tabsBackdrop,
                    shape = { ContinuousCapsule },
                    effects = slotLens,
                    highlight = null,
                    shadow = null,
                )
        )
    }
}

/** liquid_glass_easy's pillGrowHeight (logical px there, dp here). */
private const val LensLiftDp = 12f

/** The lens magnification, GlassRole.Lens's (~1.1x). */
private val LensMagnification = com.ozyern.exhale.designsystem.glass.GlassMaterial.spec(
    com.ozyern.exhale.designsystem.glass.GlassRole.Lens,
).magnification

/** liquid_glass_easy's rest pill, white at 0x26 (15%). */
private const val RestPillAlpha = 0x26 / 255f

/** A selection change this soon after a tap on the tabs is that tap's. */
private const val TapToSelectionMs = 600L

/**
 * How strongly the selected tab shows its accent, 0..1: it fades while the glass slot is held, so
 * a tab's content can ease its selected colour toward the inactive one. Read it in composition.
 */
val LocalTabSelectionEmphasis = androidx.compose.runtime.compositionLocalOf<() -> Float> { { 1f } }

/** One cell of [FoldingTabGroup]: icon over title, scaled with the slot while pressed. */
@Composable
internal fun RowScope.FoldingTabCell(
    onClick: () -> Unit,
    onLongClick: ((Rect) -> Unit)?,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val scale = LocalLiquidBottomTabScale.current
    var bounds by remember { androidx.compose.runtime.mutableStateOf(Rect.Zero) }
    // Master's dock: a tapped icon squeezes and springs back.
    val bounce = remember { Animatable(1f) }
    val bounceScope = rememberCoroutineScope()
    androidx.compose.foundation.layout.Column(
        Modifier
            .clip(ContinuousCapsule)
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .combinedClickable(
                interactionSource = null,
                indication = null,
                role = Role.Tab,
                onClick = {
                    bounceScope.launch {
                        bounce.animateTo(0.80f, tween(90, easing = androidx.compose.animation.core.FastOutLinearInEasing))
                        bounce.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 520f))
                    }
                    onClick()
                },
                onLongClick = onLongClick?.let { { it(bounds) } },
            )
            .fillMaxHeight()
            .weight(1f)
            .graphicsLayer {
                val s = scale() * bounce.value
                scaleX = s
                scaleY = s
            },
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}
