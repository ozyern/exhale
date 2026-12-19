/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 *
 * Selector adapted from the Backdrop catalog's LiquidBottomTabs (Kyant0/AndroidLiquidGlass,
 * Apache-2.0). The group draws no shell: [FoldingTabBar] owns the surface.
 */

package com.ozyern.exhale.ui.component.floatingtabbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import com.ozyern.exhale.ui.component.BackdropStillness
import com.ozyern.exhale.ui.component.backdrop.Backdrop
import com.ozyern.exhale.ui.component.backdrop.BackdropEffectScope
import com.ozyern.exhale.ui.component.backdrop.backdrops.layerBackdrop
import com.ozyern.exhale.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.ui.component.backdrop.catalog.components.LocalLiquidBottomTabScale
import com.ozyern.exhale.ui.component.backdrop.catalog.utils.DampedDragAnimation
import com.ozyern.exhale.ui.component.backdrop.drawBackdrop
import com.ozyern.exhale.ui.component.backdrop.effects.blur
import com.ozyern.exhale.ui.component.backdrop.effects.lens
import com.ozyern.exhale.ui.component.backdrop.effects.vibrancy
import com.ozyern.exhale.ui.component.backdrop.highlight.Highlight
import com.ozyern.exhale.ui.component.backdrop.shadow.InnerShadow
import com.ozyern.exhale.ui.component.backdrop.shadow.Shadow
import com.ozyern.exhale.ui.component.shapes.ContinuousCapsule
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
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
    /** Search lies over the bar: it takes the drop without ever becoming the selected tab. */
    covered: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val isLightTheme = !com.ozyern.exhale.ui.component.glassUsesDarkAppearance()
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
        var currentIndex by remember { mutableIntStateOf(selectedTabIndex()) }
        var settleFromDrag by remember { mutableStateOf(false) }
        var tickedIndex by remember { mutableIntStateOf(currentIndex) }
        val haptics = com.ozyern.exhale.ui.theme.rememberAppHaptics()
        val dampedDragAnimation = remember(animationScope, tabsCount) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).coerceAtLeast(0).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                // Held, the slot lifts off the bar as a drop of clear glass: wider than its tab and
                // taller than the bar, so it spills past both edges.
                pressedScale = LensWidthScale,
                pressedScaleY = LensHeightScale,
                valueStiffness = DockSettleStiffness,
                valueDampingRatio = DockSettleDamping,
                pressStiffness = LensPressStiffness,
                scaleStiffness = LensShapeStiffness,
                dragFollowStiffness = DockFollowStiffness,
                onDragStarted = { tickedIndex = currentIndex },
                onDragStopped = {
                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    // Releasing on the current tab still navigates: it is how a detail screen returns to its tab root.
                    if (targetIndex == currentIndex) onSelected(targetIndex)
                    // The drag's own release deflates the lens; the glide onto the tab must not
                    // press it again (that swelled it back up over the new tab).
                    settleFromDrag = targetIndex != currentIndex
                    currentIndex = targetIndex
                    animateToValue(targetIndex.toFloat(), pressed = false)
                    animationScope.launch { offsetAnimation.animateTo(0f, spring(0.8f, 90f, 0.5f)) }
                },
                onDrag = { _, dragAmount ->
                    val next = (targetValue + dragAmount.x / tabWidth() * if (isLtr) 1f else -1f)
                        .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    updateValue(next)
                    val over = next.fastRoundToInt()
                    if (over != tickedIndex) {
                        tickedIndex = over
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                    animationScope.launch { offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x) }
                },
            )
        }
        LaunchedEffect(Unit) {
            snapshotFlow { selectedTabIndex() }.collectLatest { currentIndex = it }
        }
        // Dropped on Search, the slot goes back to the page's own tab as the bar folds away.
        LaunchedEffect(covered) {
            val index = selectedTabIndex()
            if (index != currentIndex) {
                settleFromDrag = true
                currentIndex = index
            }
        }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { BackdropStillness.held = false } }
        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow { dampedDragAnimation.pressProgress > 0.001f }.collect { BackdropStillness.held = it }
        }
        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow { currentIndex }
                .collectLatest { index ->
                    val fromDrag = settleFromDrag
                    settleFromDrag = false
                    // Judged by where the slot is, not by this being the first value.
                    if (index == selectedTabIndex() && dampedDragAnimation.targetValue == index.toFloat()) {
                        return@collectLatest
                    }
                    dampedDragAnimation.animateToValue(index.toFloat(), pressed = !fromDrag)
                    if (index != selectedTabIndex()) {
                        // The new page composes on this same thread, so it is asked for as the drop
                        // lands; asked for any sooner it froze the glide half way.
                        snapshotFlow { dampedDragAnimation.value }.first { abs(it - index) < LandedWithin }
                        onSelected(index)
                    }
                }
        }
        val pickTab: (Int) -> Unit = remember {
            { index -> if (index == currentIndex) onSelected(index) else currentIndex = index }
        }

        // While the slot is held the tab it left lets go of its accent, so the lens is the only
        // coloured thing on the bar; before, the old tab stayed red beside the one being dragged to.
        CompositionLocalProvider(
            LocalTabPicker provides pickTab,
            LocalTabSelectionEmphasis provides { 1f - dampedDragAnimation.pressProgress.fastCoerceIn(0f, 1f) },
        ) {
            Row(
                Modifier
                    .graphicsLayer { translationX = panelOffset }
                    .clip(ContinuousCapsule)
                    .height(height)
                    .fillMaxWidth()
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }

        // At rest the slot is a plain tint on the bar's glass. The lens and the accent copy of the tabs
        // it magnifies are three offscreen passes, so they only exist while the drop is off the bar.
        val lifted = { dampedDragAnimation.pressProgress > 0.001f }

        // The tabs again, in the accent and invisible: what the slot shows its tab through. Held, they
        // grow with the lens, so whatever the drop passes over is lit and magnified.
        CompositionLocalProvider(
            LocalLiquidBottomTabScale provides { lerp(1f, LensMagnification, dampedDragAnimation.pressProgress) },
            // It lies over the real tabs, and transparent or not it would take their touches.
            LocalTabInert provides true,
        ) {
            Row(
                Modifier
                    .clearAndSetSemantics {}
                    .drawWithContent { if (lifted()) drawContent() }
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer { translationX = panelOffset }
                    .height(height - 8.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .graphicsLayer { colorFilter = ColorFilter.tint(accentColor) },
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
        // Laid out once at the lens's full size and scaled from there: resizing it instead gave every
        // frame of a drag a new offscreen buffer and a new set of shaders.
        val lensBounds = Modifier.layout { measurable, constraints ->
            val width = constraints.maxWidth
            val slotHeight = constraints.maxHeight
            val lensWidth = (width * LensWidthScale).roundToInt()
            val lensHeight = (slotHeight * LensHeightScale).roundToInt()
            val child = measurable.measure(Constraints.fixed(lensWidth, lensHeight))
            layout(width, slotHeight) {
                child.placeRelative((width - lensWidth) / 2, (slotHeight - lensHeight) / 2)
            }
        }
        val lensScale: GraphicsLayerScope.() -> Unit = {
            // Pulled along, the drop stretches and thins by about the same volume.
            val stretch = (abs(dampedDragAnimation.velocity / 10f) * 0.5f).fastCoerceIn(0f, 0.16f)
            scaleX = dampedDragAnimation.scaleX / LensWidthScale * (1f + stretch)
            scaleY = dampedDragAnimation.scaleY / LensHeightScale * (1f - stretch * 0.6f)
        }
        val glass = com.ozyern.exhale.ui.component.LocalGlassEffectConfig.current
        val lensDepth = glass.lensHeight / com.ozyern.exhale.ui.component.GlassSettingsDefaults.lensHeight
        val lensPull = glass.lensAmount / com.ozyern.exhale.ui.component.GlassSettingsDefaults.lensAmount *
            glass.intensityCurve.refractionScale
        val lensRim = LensRimAlpha * glass.intensityCurve.rimScale *
            glass.highlightOpacity / com.ozyern.exhale.ui.component.GlassSettingsDefaults.highlightOpacity
        // The tabs bend less than the glass around them: enough to curve at the rim, never enough to
        // fold a label back on itself.
        val glyphLens: BackdropEffectScope.() -> Unit = {
            val progress = dampedDragAnimation.pressProgress
            lens(LensEdge.toPx() * lensDepth * progress, GlyphBend.toPx() * lensPull * progress)
        }
        val slotLens: BackdropEffectScope.() -> Unit = {
            val progress = dampedDragAnimation.pressProgress
            lens(
                refractionHeight = LensEdge.toPx() * lensDepth * progress,
                refractionAmount = LensBend.toPx() * lensPull * progress,
                chromaticAberrationAmount = if (glass.chromaticAberration) 0.8f else 0.25f,
            )
        }
        // Clear glass over the bar, not a window through it: the lens refracts the page as the bar
        // shows it, blurred and tinted, and the sharp page only where it spills past the edge.
        val pressedBackdrop = remember(backdrop, surfaceBackdrop) {
            object : Backdrop {
                override val isCoordinatesDependent = true
                override fun DrawScope.drawBackdrop(
                    density: Density,
                    coordinates: LayoutCoordinates?,
                    layerBlock: (GraphicsLayerScope.() -> Unit)?,
                ) {
                    with(backdrop) { drawBackdrop(density, coordinates, layerBlock) }
                    with(surfaceBackdrop) { drawBackdrop(density, coordinates, layerBlock) }
                }
            }
        }
        val restTint = if (isLightTheme) Color.Black.copy(0.1f) else Color.White.copy(0.1f)

        Box(
            slotPlacement
                .then(dampedDragAnimation.modifier)
                .height(height - 8.dp)
                .fillMaxWidth(1f / tabsCount)
                .drawWithContent {
                    if (lifted()) {
                        drawContent()
                    } else {
                        val ends = CornerRadius(size.minDimension / 2f)
                        drawRoundRect(containerColor, cornerRadius = ends)
                        drawRoundRect(restTint, cornerRadius = ends)
                    }
                }
                .then(lensBounds)
                .drawBackdrop(
                    backdrop = pressedBackdrop,
                    shape = { ContinuousCapsule },
                    layerBlock = lensScale,
                    effects = {
                        vibrancy()
                        blur(8.dp.toPx() * (1f - dampedDragAnimation.pressProgress.coerceIn(0f, 1f)))
                        slotLens()
                    },
                    highlight = { Highlight(width = 0.75.dp, alpha = (lensRim * dampedDragAnimation.pressProgress).fastCoerceIn(0f, 1f)) },
                    shadow = { Shadow(alpha = 0.6f * dampedDragAnimation.pressProgress) },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(radius = 8.dp * progress, alpha = 0.18f * progress)
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(containerColor, alpha = 1f - progress)
                        drawRect(restTint, alpha = 1f - progress)
                        drawRect(Color.White, alpha = (if (isLightTheme) 0.10f else 0.04f) * progress)
                    },
                )
        )
        Box(
            slotPlacement
                .height(height - 8.dp)
                .fillMaxWidth(1f / tabsCount)
                .drawWithContent { if (lifted()) drawContent() }
                .then(lensBounds)
                .drawBackdrop(
                    backdrop = tabsBackdrop,
                    shape = { ContinuousCapsule },
                    layerBlock = lensScale,
                    effects = glyphLens,
                    highlight = null,
                    shadow = null,
                )
        )
    }
}

/** The slot's glide to a tab: a quarter of a second, with the faintest overshoot. */
private const val DockSettleStiffness = 420f
private const val DockSettleDamping = 0.86f

/** How fast the lens fills on a press and drains on release, and how fast it changes shape. */
private const val LensPressStiffness = 800f
private const val LensShapeStiffness = 420f

/** While dragged the drop trails the finger by a few milliseconds rather than sticking to it. */
private const val DockFollowStiffness = 1100f

/** How near its tab, in tabs, the drop counts as landed. */
private const val LandedWithin = 0.05f

private const val LensWidthScale = 1.45f
private const val LensHeightScale = 1.27f
private const val LensMagnification = 1.18f
private val LensEdge = 16.dp
private val LensBend = 18.dp
private val GlyphBend = 5.dp
private const val LensRimAlpha = 0.7f

/**
 * How strongly the selected tab shows its accent, 0..1: it fades while the glass slot is held, so
 * a tab's content can ease its selected colour toward the inactive one. Read it in composition.
 */
val LocalTabSelectionEmphasis = androidx.compose.runtime.compositionLocalOf<() -> Float> { { 1f } }

/** Sends the drop to a tab, which opens it on landing; null outside a [FoldingTabGroup]. */
internal val LocalTabPicker = androidx.compose.runtime.compositionLocalOf<((Int) -> Unit)?> { null }

/** True in the copy of the tabs the lens looks through, which is only ever drawn. */
private val LocalTabInert = androidx.compose.runtime.staticCompositionLocalOf { false }

/** One cell of [FoldingTabGroup]: icon over title, scaled with the slot while pressed. */
@Composable
internal fun RowScope.FoldingTabCell(
    onClick: () -> Unit,
    onLongClick: ((Rect) -> Unit)?,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val scale = LocalLiquidBottomTabScale.current
    val inert = LocalTabInert.current
    var bounds by remember { androidx.compose.runtime.mutableStateOf(Rect.Zero) }
    // Master's dock: a tapped icon squeezes and springs back.
    val bounce = remember { Animatable(1f) }
    val bounceScope = rememberCoroutineScope()
    androidx.compose.foundation.layout.Column(
        Modifier
            .clip(ContinuousCapsule)
            .then(
                if (inert) {
                    Modifier
                } else {
                    Modifier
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
                },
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
