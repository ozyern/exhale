/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.ozyern.exhale.ui.component

import com.ozyern.exhale.ui.theme.holdTouches
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.ozyern.exhale.R
import com.ozyern.exhale.designsystem.glass.ExhaleGlassTokens
import com.ozyern.exhale.designsystem.glass.GlassTier
import com.ozyern.exhale.ui.component.backdrop.Backdrop
import com.ozyern.exhale.ui.component.glass.DropletGeometry
import com.ozyern.exhale.ui.component.glass.DropletOptics
import com.ozyern.exhale.ui.component.glass.liquidDroplet
import com.ozyern.exhale.ui.component.glass.rememberGlassTier
import com.ozyern.exhale.ui.component.glass.touchGlow
import com.ozyern.exhale.ui.ios.compat.LocalMenuRows
import com.ozyern.exhale.ui.ios.compat.MenuRowHandle
import com.ozyern.exhale.ui.ios.compat.MenuRows
import com.ozyern.exhale.ui.ios.compat.MenuSlideEffect
import com.ozyern.exhale.ui.ios.component.IosButtonRole
import com.ozyern.exhale.ui.ios.component.IosMenuItem
import com.ozyern.exhale.ui.ios.component.IosMenuSection
import com.ozyern.exhale.ui.ios.foundation.IosMenuMaterial
import com.ozyern.exhale.ui.utils.ExhaleMotion
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

private val Menu = ExhaleGlassTokens.MoreMenu

/**
 * The floating "more" menu behind every "…" and long press in the app. It is drawn in the app's own
 * window over [backdrop], the live page and player, so what sits under it keeps moving and bends
 * through it.
 *
 * Opening, the button swells into a droplet, a bead pours out of it towards the panel's centre,
 * pinches off and spreads into the panel. Closing runs the other way and the bead melts back into
 * the button.
 */
@Composable
fun ExhaleGlassMoreMenu(
    state: MenuState,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val motion = remember { DropletMotion() }
    var composed by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(Offset.Unspecified) }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(state.isVisible) {
        if (state.isVisible) {
            if (!composed) {
                anchor = MenuAnchor.lastDown
                panelSize = IntSize.Zero
                composed = true
            }
            snapshotFlow { panelSize }.first { it != IntSize.Zero }
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            motion.open()
        } else if (composed) {
            motion.close()
            composed = false
        }
    }
    if (!composed) return

    fun dismiss() {
        focusManager.clearFocus()
        state.dismiss()
    }

    // A dialog opened from one of the rows takes the menu's place, but the row is still its owner.
    val beneathDialog by animateFloatAsState(if (state.dialogs.isShowing && !state.aboveDialogs) 0f else 1f, spring(1f, 900f), label = "menuBeneathDialog")
    BoxWithConstraints(
        modifier
            .zIndex(if (state.aboveDialogs) 1f else 0f)
            .graphicsLayer { alpha = beneathDialog }
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = state.isVisible,
                onClick = ::dismiss,
            ),
    ) {
        BackHandler(enabled = state.isVisible, onBack = ::dismiss)

        val screen = with(density) { Size(maxWidth.toPx(), maxHeight.toPx()) }
        val margin = with(density) { Menu.EdgeMarginDp.dp.toPx() }
        val reach = with(density) { Menu.DropletRadiusDp.dp.toPx() }
        val safeTop = WindowInsets.safeDrawing.getTop(density) + margin
        val safeBottom = screen.height - WindowInsets.safeDrawing.getBottom(density) - margin
        val touch = anchor.takeIf { it.isSpecified } ?: Offset(screen.width - margin, screen.height / 2f)
        val placement = remember(touch, panelSize, screen, safeTop, safeBottom) {
            moreMenuPlacement(touch, panelSize, screen.width, safeTop, safeBottom, margin, reach)
        }
        val maxPanelHeight = with(density) { (safeBottom - safeTop).toDp() }
            .coerceAtMost((if (state.compact) Menu.QuickMaxHeightDp else Menu.WideMaxHeightDp).dp)

        val dark = glassUsesDarkAppearance()
        val room = with(density) { PaneRoomDp.dp.toPx() }
        // A row can swap the menu for a longer one: the glass stretches to it instead of being replaced.
        val resize = remember { Animatable(0f) }
        var resizedFrom by remember { mutableStateOf<Rect?>(null) }
        var rested by remember { mutableStateOf<Rect?>(null) }
        if (panelSize != IntSize.Zero && rested != placement.panel) {
            resizedFrom = rested.takeIf { motion.isOpen }
            rested = placement.panel
        }
        LaunchedEffect(placement.panel) {
            if (resizedFrom == null) return@LaunchedEffect
            resize.snapTo(0f)
            resize.animateTo(1f, ExhaleMotion.settle(0.001f))
            resizedFrom = null
        }
        fun shownPanel(): Rect = resizedFrom?.let { lerp(it, placement.panel, resize.value) } ?: placement.panel
        val pane = remember(placement, room, screen, resizedFrom) {
            val span = resizedFrom?.let {
                Rect(minOf(it.left, placement.panel.left), minOf(it.top, placement.panel.top), maxOf(it.right, placement.panel.right), maxOf(it.bottom, placement.panel.bottom))
            } ?: placement.panel
            placement.copy(panel = span).pane(reach, room, screen)
        }
        val corner = with(density) { Menu.CornerRadiusDp.dp.toPx() }
        val bead = with(density) { Menu.BeadDp.dp.toPx() }
        val neck = with(density) { Menu.NeckDp.dp.toPx() }

        if (panelSize != IntSize.Zero) {
            Box(
                Modifier
                    .offset { IntOffset(pane.left.roundToInt(), pane.top.roundToInt()) }
                    .size(with(density) { pane.width.toDp() }, with(density) { pane.height.toDp() })
                    .menuPane(backdrop, dark) {
                        motion.geometry(placement.copy(panel = shownPanel()), pane.topLeft, corner, bead, reach, neck)
                    },
            )
        }

        val label = LocalGlassEffectConfig.current.textColor
            .let { if (it.isSpecified) it else if (dark) Color.White else Color(0xFF1A1A1A) }
        val rows = remember(state.content) { MenuRows() }
        MenuSlideEffect(rows)
        CompositionLocalProvider(
            LocalAppBackdrop provides backdrop,
            com.ozyern.exhale.ui.ios.foundation.LocalIosBackdrop provides backdrop,
            com.ozyern.exhale.ui.ios.foundation.LocalIosContentColor provides label,
            com.ozyern.exhale.ui.ios.compat.LocalContentColor provides label,
            LocalContentColor provides label,
            LocalInMenuPanel provides true,
            LocalMenuRows provides rows,
        ) {
            Column(
                Modifier
                    .offset { IntOffset(placement.panel.left.roundToInt(), placement.panel.top.roundToInt()) }
                    .graphicsLayer {
                        val shown = shownPanel()
                        val g = motion.geometry(placement.copy(panel = shown), Offset.Zero, corner, bead, reach, neck)
                        val local = shown.translate(-placement.panel.topLeft)
                        transformOrigin = TransformOrigin(
                            local.center.x / size.width.coerceAtLeast(1f),
                            local.center.y / size.height.coerceAtLeast(1f),
                        )
                        scaleX = panelScale(g.panelSize.width, shown.width)
                        scaleY = panelScale(g.panelSize.height, shown.height)
                        translationX = g.panelCenter.x - shown.center.x
                        translationY = g.panelCenter.y - shown.center.y
                        val resizing = resizedFrom != null
                        clip = resizing
                        if (resizing) shape = PanelWindow(local, corner)
                        // Rows measured this frame for a panel the glass has not heard of yet stay out of sight.
                        val ahead = motion.isOpen && kotlin.math.abs(size.height - placement.panel.height) > 1f
                        alpha = motion.rows * when {
                            ahead -> 0f
                            resizing -> resize.value.coerceIn(0f, 1f)
                            else -> 1f
                        }
                        val soften = motion.soften * Menu.CloseContentBlurDp.dp.toPx()
                        renderEffect = if (soften > 0.5f && android.os.Build.VERSION.SDK_INT >= 31) {
                            BlurEffect(soften, soften, TileMode.Decal)
                        } else null
                    }
                    .then(
                        if (state.compact) {
                            Modifier.width(IntrinsicSize.Max).widthIn(Menu.MinWidthDp.dp, Menu.MaxWidthDp.dp)
                        } else Modifier.widthIn(max = Menu.WideWidthDp.dp),
                    )
                    .heightIn(max = maxPanelHeight)
                    .onSizeChanged { panelSize = it }
                    .touchGlow(IosMenuMaterial.PanelShape, PanelGlowReach)
                    .holdTouches()
                    .then(
                        if (state.compact) {
                            Modifier
                                .verticalScroll(remember(state.content) { ScrollState(0) })
                                .padding(vertical = Menu.VerticalPaddingDp.dp)
                        } else Modifier,
                    ),
            ) { state.content(this) }
        }
    }
}

/** The part of the rows the glass already covers while it stretches. */
private class PanelWindow(private val window: Rect, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(window, CornerRadius(corner)))
}

/** The glow under a finger on a whole panel, as a share of its width: about a row and a half. */
internal const val PanelGlowReach = 0.36f

/** Room around the panel for its shadow and for the neck. */
private const val PaneRoomDp = 34f

@Composable
private fun Modifier.menuPane(backdrop: Backdrop, dark: Boolean, geometry: () -> DropletGeometry): Modifier {
    if (rememberGlassTier() != GlassTier.Full) {
        val fill = if (dark) IosMenuMaterial.DarkPanelFill else Color(0xFFF5F5F7)
        return this.graphicsLayer {
            val g = geometry()
            scaleX = g.panelSize.width / size.width.coerceAtLeast(1f)
            scaleY = g.panelSize.height / size.height.coerceAtLeast(1f)
            translationX = g.panelCenter.x - size.width / 2f
            translationY = g.panelCenter.y - size.height / 2f
        }.background(fill, IosMenuMaterial.PanelShape)
    }
    val config = LocalGlassEffectConfig.current
    val optics = remember(config, dark) { menuOptics(config, dark) }
    return this.liquidDroplet(backdrop, optics) { geometry() }
}

/** The menu's optics as Settings › Liquid glass tunes them, every dial read around its default. */
internal fun menuOptics(config: GlassEffectConfig, dark: Boolean): DropletOptics {
    val rest = GlassSettingsDefaults
    val curve = config.intensityCurve
    val refracts = config.style != GlassStyle.BLUR
    return DropletOptics(
        blurDp = (Menu.BlurDp * config.blurRadius / rest.blurRadius * curve.blurScale)
            .coerceIn(Menu.MinBlurDp, ExhaleGlassTokens.MaxBlurDp),
        saturation = 1f + (Menu.Saturation - 1f) * (config.vibrancy / rest.vibrancy),
        lensHeightDp = if (refracts) Menu.LensHeightDp * config.lensHeight / rest.lensHeight else 0f,
        lensAmountDp = if (refracts) Menu.LensAmountDp * config.lensAmount / rest.lensAmount * curve.refractionScale else 0f,
        dispersion = if (config.chromaticAberration) Menu.Dispersion * 3f else Menu.Dispersion,
        rimAlpha = (Menu.RimAlpha * config.highlightOpacity / rest.highlightOpacity * curve.rimScale).coerceIn(0f, 1f),
        rimWidthDp = Menu.RimWidthDp,
        innerShade = Menu.InnerShade,
        sealed = true,
        depth = config.depthEffect,
        legibility = Menu.Legibility,
        gain = Menu.Gain,
        glow = if (dark) Menu.Glow else 0f,
        shade = (Menu.Shade * config.surfaceOpacity / rest.surfaceOpacity * curve.tintScale).coerceIn(0f, 0.6f),
        shadowAlpha = Menu.ShadowAlpha,
        dark = dark,
    )
}

/**
 * One spring from the button (0) to the open panel (1). The button swells into a droplet, a bead leaves
 * it for the panel's centre and spreads on the way; frost, refraction and light follow the same value.
 * Turning back half way keeps the speed it had.
 */
@Stable
private class DropletMotion {
    private val progress = Animatable(0f)
    private var closing by mutableStateOf(false)

    val isOpen: Boolean get() = !closing && progress.value > 0.9f

    private val swell: Float get() = (progress.value / Menu.SwellBy).coerceIn(0f, 1f)
    private val travel: Float get() = (progress.value / Menu.LandBy).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    private val growth: Float get() = ((progress.value - Menu.SpreadFrom) / (1f - Menu.SpreadFrom)).coerceAtLeast(0f)

    /** The rows' opacity: they arrive once the panel is wide enough to hold them. */
    val rows: Float get() = ((growth - 0.30f) / 0.40f).coerceIn(0f, 1f)
    val soften: Float get() = if (closing) ((1f - growth) * 2.2f).coerceIn(0f, 1f) else 0f

    suspend fun open() {
        closing = false
        progress.animateTo(1f, spring(Menu.OpenDamping, Menu.OpenStiffness, 0.0005f))
    }

    suspend fun close() {
        closing = true
        progress.animateTo(0f, spring(Menu.CloseDamping, Menu.CloseStiffness, 0.004f))
    }

    fun geometry(
        placement: MoreMenuPlacement,
        origin: Offset,
        corner: Float,
        bead: Float,
        reach: Float,
        neck: Float,
    ): DropletGeometry {
        val t = travel
        val g = growth
        val full = placement.panel
        val start = minOf(bead, reach * 2f) * swell
        val width = start + (full.width - start) * g
        val height = start + (full.height - start) * g
        // The button gives up its glass as the bead gets away, and takes it back on the way home.
        val drained = ((t - 0.25f) / 0.60f).coerceIn(0f, 1f)
        return DropletGeometry(
            panelCenter = placement.trigger + (full.center - placement.trigger) * t - origin,
            panelSize = Size(width, height),
            cornerRadius = minOf(corner + (minOf(width, height) / 2f - corner) * (1f - g).coerceIn(0f, 1f), minOf(width, height) / 2f),
            dropCenter = placement.trigger - origin,
            dropRadius = reach * swell * (1f - drained),
            neck = neck * (1f - drained * 0.6f),
            presence = (swell * (0.35f + 0.65f * g)).coerceIn(0f, 1f),
        )
    }
}

/**
 * How far the rows are scaled to fit the glass. Before the panel is first measured both sides are 0, and
 * 0 / 0 is NaN: a slider among the rows then has no bounds on screen, which Compose treats as a crash.
 */
internal fun panelScale(glass: Float, rest: Float): Float = if (rest > 0f) (glass / rest).coerceAtLeast(0.01f) else 0.01f

/** Where the panel rests and the point it pours out of, in the host's pixels. */
internal data class MoreMenuPlacement(val panel: Rect, val trigger: Offset) {
    /** The area the glass may touch on its way: the button, the panel, and room for the shadow. */
    fun pane(reach: Float, room: Float, screen: Size): Rect = Rect(
        left = minOf(panel.left, trigger.x - reach) - room,
        top = minOf(panel.top, trigger.y - reach) - room,
        right = maxOf(panel.right, trigger.x + reach) + room,
        bottom = maxOf(panel.bottom, trigger.y + reach) + room,
    ).intersect(Rect(Offset.Zero, screen))
}

/**
 * The panel's top-right corner on the touched button's, growing down over it; pushed up only as far
 * as the safe area needs, and always [margin] inside the edges.
 */
internal fun moreMenuPlacement(
    touch: Offset,
    panel: IntSize,
    screenWidth: Float,
    safeTop: Float,
    safeBottom: Float,
    margin: Float,
    reach: Float,
): MoreMenuPlacement {
    val w = panel.width.toFloat()
    val h = panel.height.toFloat()
    val left = (touch.x + reach - w).coerceIn(margin, (screenWidth - w - margin).coerceAtLeast(margin))
    val top = (touch.y - reach).coerceIn(safeTop, (safeBottom - h).coerceAtLeast(safeTop))
    return MoreMenuPlacement(Rect(left, top, left + w, top + h), touch)
}

/** One row: a thin monochrome glyph in its column, a medium label, no divider. */
@Composable
fun MoreMenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
) = MoreMenuRow(
    label = label,
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    destructive = destructive,
    icon = { tint -> Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(Menu.IconSizeDp.dp)) },
)

/** [MoreMenuItem] with a named symbol, at the menu's own weight and ink. */
@Composable
fun MoreMenuItem(symbol: String, label: String, onClick: () -> Unit) = MoreMenuRow(
    label = label,
    onClick = onClick,
    icon = { SymbolIcon(sf(symbol), contentDescription = null) },
)

@Composable
internal fun MoreMenuRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    selected: Boolean = false,
    place: MenuPlace? = null,
    icon: (@Composable (Color) -> Unit)? = null,
) {
    val ink = if (destructive) Color(0xFFFF453A) else LocalContentColor.current
    MoreMenuRow(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        ink = ink,
        place = place,
        icon = icon?.let { glyph -> { glyph(LocalContentColor.current) } },
        trailing = if (selected) ({ com.ozyern.exhale.ui.ios.component.IosCheckmark(color = LocalContentColor.current) }) else null,
        label = { Text(label, maxLines = 3, overflow = TextOverflow.Ellipsis) },
    )
}

/**
 * The row every menu in the app is made of, whatever its slots were written with: the text style,
 * ink and glyph weight are handed down, so a `Text` or `SymbolIcon` inside follows the menu.
 */
@Composable
internal fun MoreMenuRow(
    onClick: (() -> Unit)?,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    ink: Color = LocalContentColor.current,
    icon: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    place: MenuPlace? = null,
) {
    val haptics = LocalHapticFeedback.current
    val color = if (enabled) ink else ink.copy(alpha = 0.38f)
    val act = {
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onClick?.invoke()
        Unit
    }
    val active = enabled && onClick != null
    val registry = LocalMenuRows.current
    val handle = remember { MenuRowHandle() }
    handle.onClick = act
    handle.enabled = active
    DisposableEffect(registry) {
        registry?.rows?.add(handle)
        onDispose { registry?.rows?.remove(handle) }
    }
    val hovered = active && registry?.hovered === handle
    CompositionLocalProvider(
        LocalContentColor provides color,
        com.ozyern.exhale.ui.ios.compat.LocalContentColor provides color,
        com.ozyern.exhale.ui.ios.foundation.LocalIosContentColor provides color,
        com.ozyern.exhale.ui.ios.foundation.LocalIosTextStyle provides RowTextStyle,
        LocalSymbolIconSize provides Menu.IconSizeDp.dp,
        LocalMenuGlyphInk provides color,
    ) {
        Row(
            modifier = modifier
                .menuPlace(place)
                .fillMaxWidth()
                .onGloballyPositioned { handle.coords = it }
                .background(if (hovered) color.copy(alpha = 0.12f) else Color.Transparent)
                .clickable(enabled = active, onClick = act)
                .heightIn(min = Menu.RowHeightDp.dp)
                .padding(start = Menu.IconStartDp.dp, end = Menu.LabelEndDp.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val symbol = place?.symbol
            val glyph = place?.glyph?.invoke()
            if (icon != null || symbol != null || glyph != null) {
                Box(Modifier.size(Menu.IconSizeDp.dp), contentAlignment = Alignment.Center) {
                    when {
                        glyph != null -> Icon(glyph, contentDescription = null, modifier = Modifier.size(Menu.ListGlyphSizeDp.dp))
                        symbol != null -> SymbolIcon(sf(symbol), contentDescription = null)
                        else -> icon?.invoke()
                    }
                }
                Spacer(Modifier.width((Menu.LabelStartDp - Menu.IconStartDp - Menu.IconSizeDp).dp))
            }
            Box(Modifier.weight(1f)) { ProvideTextStyle(RowTextStyle, label) }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
    }
}

private val RowTextStyle = androidx.compose.ui.text.TextStyle(
    fontSize = Menu.LabelSizeSp.sp,
    lineHeight = 20.sp,
    fontWeight = FontWeight.Normal,
    letterSpacing = (-0.3).sp,
)

/** The heart of a song, album or playlist menu. */
@Composable
fun LikeRow(liked: Boolean, onClick: () -> Unit) = MoreMenuRow(
    onClick = onClick,
    place = MenuPlace.Like,
    icon = { SymbolIcon(sf(if (liked) "heart.fill" else "heart"), contentDescription = null) },
    label = { Text(stringResource(if (liked) R.string.liked else R.string.action_like)) },
)

/** Context-menu [sections] as the menu's rows: one flat list, the quick actions first. */
@Composable
internal fun MoreMenuSections(
    sections: List<IosMenuSection>,
    quickActions: List<IosMenuItem>,
    onDismissRequest: () -> Unit,
) {
    val item: @Composable (IosMenuItem) -> Unit = { entry ->
        MoreMenuRow(
            label = entry.title,
            enabled = entry.enabled,
            destructive = entry.role == IosButtonRole.Destructive,
            selected = entry.selected,
            place = entry.place,
            icon = entry.icon,
            onClick = {
                entry.onClick()
                onDismissRequest()
            },
        )
    }
    if (sections.none { it.header != null }) {
        (quickActions + sections.flatMap { it.items })
            .sortedBy { it.place?.ordinal ?: Int.MAX_VALUE }
            .forEach { item(it) }
        return
    }
    quickActions.forEach { item(it) }
    sections.forEach { section ->
        section.header?.let {
            Text(
                text = it,
                color = LocalContentColor.current.copy(alpha = 0.6f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = Menu.IconStartDp.dp, end = Menu.LabelEndDp.dp, top = 8.dp, bottom = 4.dp),
            )
        }
        section.items.forEach { item(it) }
    }
}
