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
        val dampedDragAnimation = remember(animationScope, tabsCount) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).coerceAtLeast(0).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                // As Apple Music's: held, the slot becomes a wide, low capsule that rises just past
                // the bar's edges, not a near-round bubble towering over it (it was 78/56 both ways).
                // A gentle swell, not a bubble: held, the slot grows a little wider than its tab and
                // only just taller, so it stays inside the bar instead of spilling over its edges.
                // The lens: held, the slot becomes a round glass about the bar's own height,
                // standing just past its edges (the width is made round in slotGrowth below).
                pressedScale = 1f,
                pressedScaleY = 1.16f,
                // The dock moves slowly and lands softly: the slot glides to its tab with a
                // hint of overshoot. The lens, though, goes down at once on release, as the
                // reference's does (within a frame or two); on slow springs it sat swollen over the
                // new tab for most of a second after the finger had left.
                valueStiffness = DockSettleStiffness,
                valueDampingRatio = DockSettleDamping,
                pressStiffness = LensPressStiffness,
                scaleStiffness = LensShapeStiffness,
                dragFollowStiffness = DockFollowStiffness,
                onDragStarted = {},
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
                    updateValue(
                        (targetValue + dragAmount.x / tabWidth() * if (isLtr) 1f else -1f)
                            .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    )
                    animationScope.launch { offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x) }
                },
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
                    dampedDragAnimation.animateToValue(index.toFloat(), pressed = !fromDrag)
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
                    .then(interactiveHighlight.modifier)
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
            LocalLiquidBottomTabScale provides { lerp(1f, 1.12f, dampedDragAnimation.pressProgress) },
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
            val velocity = dampedDragAnimation.velocity / 10f
            // A hint of stretch with speed; more read as the slot wobbling like jelly.
            val scaleX = dampedDragAnimation.scaleX / (1f - (velocity * 0.35f).fastCoerceIn(-0.1f, 0.1f))
            val scaleY = dampedDragAnimation.scaleY * (1f - (velocity * 0.12f).fastCoerceIn(-0.06f, 0.06f))
            val width = constraints.maxWidth
            val slotHeight = constraints.maxHeight
            val grownHeight = (slotHeight * scaleY).roundToInt().coerceAtLeast(1)
            // Capsule at rest, a circle while held: the lens dragged across the tabs.
            val press = dampedDragAnimation.pressProgress.fastCoerceIn(0f, 1f)
            val grownWidth = lerp(width * scaleX, grownHeight.toFloat(), press).roundToInt().coerceAtLeast(1)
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
                .drawBackdrop(
                    backdrop = pressedBackdrop,
                    shape = { ContinuousCapsule },
                    effects = {
                        vibrancy()
                        blur(8.dp.toPx() * (1f - dampedDragAnimation.pressProgress.coerceIn(0f, 1f)))
                        slotLens()
                    },
                    highlight = { Highlight.Default.copy(alpha = dampedDragAnimation.pressProgress) },
                    shadow = { Shadow(alpha = dampedDragAnimation.pressProgress) },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(radius = 6.dp * progress, alpha = 0.45f * progress)
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(containerColor, alpha = 1f - progress)
                        drawRect(
                            if (isLightTheme) Color.Black.copy(0.1f) else Color.White.copy(0.1f),
                            alpha = 1f - progress,
                        )
                        // A faint clear sheen, the glass itself: lighter than the bar, never opaque.
                        drawRect(
                            if (isLightTheme) Color.White.copy(alpha = 0.22f * progress)
                            else Color.White.copy(alpha = 0.08f * progress),
                        )
                    },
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

/** The slot's glide to a tab: about two thirds of a second, landing with a slight overshoot. */
private const val DockSettleStiffness = 85f
/** How fast the lens swells on a press and goes down on release (the reference's is 1000). */
private const val LensPressStiffness = 600f
/** How fast the lens changes shape (the reference's is 250). */
private const val LensShapeStiffness = 250f
private const val DockSettleDamping = 0.8f

/** While dragged the slot trails the finger by a beat rather than sticking to it. */
private const val DockFollowStiffness = 140f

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
