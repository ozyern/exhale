package com.ozyern.exhale.ui.component

import com.ozyern.exhale.ui.theme.holdTouches
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.ozyern.exhale.designsystem.glass.ExhaleGlassTokens
import com.ozyern.exhale.designsystem.glass.GlassTier
import com.ozyern.exhale.ui.component.backdrop.Backdrop
import com.ozyern.exhale.ui.component.glass.DropletGeometry
import com.ozyern.exhale.ui.component.glass.liquidDroplet
import com.ozyern.exhale.ui.component.glass.rememberGlassTier
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.compat.LocalContentColor
import com.ozyern.exhale.ui.ios.compat.ProvideTextStyle
import com.ozyern.exhale.ui.ios.foundation.IosMenuMaterial
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.ios.foundation.LocalIosTextStyle

private val Tokens = ExhaleGlassTokens.Dialog

/** The dialogs open over the app, hosted in its own window; see [GlassDialog]. */
@Stable
class GlassDialogHostState {
    internal val entries = mutableStateListOf<GlassDialogEntry>()
    internal var attached by mutableStateOf(false)
    val isShowing: Boolean get() = entries.any { it.open }
}

@Stable
internal class GlassDialogEntry(val content: @Composable () -> Unit) {
    var open by mutableStateOf(true)
}

private val LocalGlassDialogEntry = compositionLocalOf<GlassDialogEntry?> { null }

/** Draws the dialogs. [backdrop] is everything beneath them, live. */
@Composable
fun GlassDialogHost(state: GlassDialogHostState, backdrop: Backdrop) {
    DisposableEffect(state) {
        state.attached = true
        onDispose { state.attached = false }
    }
    state.entries.forEach { entry ->
        key(entry) {
            CompositionLocalProvider(LocalGlassDialogEntry provides entry, LocalAppBackdrop provides backdrop) {
                entry.content()
            }
        }
    }
}

/**
 * A centred card of glass over the dimmed page. It is drawn in the app's own window, where the page
 * beneath is there to be frosted, and stays up for its own exit after the caller lets go of it.
 * Called from a separate window, which has no page to sample, it shows as a solid card instead.
 *
 * [actions] are the footer: equal cells split by a hairline, the last one written leading.
 */
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    width: Dp = Tokens.WidthDp.dp,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = glassUsesDarkAppearance()
    HostedOverlay(
        onDismissRequest = onDismissRequest,
        fallback = {
            Dialog(onDismissRequest, DialogProperties(properties.dismissOnBackPress, properties.dismissOnClickOutside, usePlatformDefaultWidth = false)) {
                Box(
                    Modifier
                        .width(width)
                        .clip(CardShape)
                        .background(if (dark) IosMenuMaterial.DarkPanelFill else Color(0xFFF5F5F7)),
                ) { DialogContent(modifier, dark, actions, content) }
            }
        },
    ) { open, onClosed, dismiss ->
        HostedCard(open, onClosed, dismiss, properties, LocalAppBackdrop.current, dark, width) {
            DialogContent(modifier, dark, actions, content)
        }
    }
}

/**
 * Shows [content] over the whole app in its own window, with the caller's composition locals. Once
 * the caller drops it, or [content]'s `dismiss` is called, `open` turns false and [content] plays its
 * exit, then calls `onClosed`. Where the app's window can't be reached, [fallback] shows instead.
 */
@Composable
internal fun HostedOverlay(
    onDismissRequest: () -> Unit,
    fallback: (@Composable () -> Unit)? = null,
    content: @Composable (open: Boolean, onClosed: () -> Unit, dismiss: () -> Unit) -> Unit,
) {
    val host = LocalMenuState.current.dialogs
    val dismiss by rememberUpdatedState(onDismissRequest)
    val latest by rememberUpdatedState(content)
    if (!host.attached || LocalView.current.parent is DialogWindowProvider) {
        if (fallback != null) {
            fallback()
        } else {
            Dialog(onDismissRequest, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
                content(true, {}, onDismissRequest)
            }
        }
        return
    }
    val locals by rememberUpdatedState(currentCompositionLocalContext)
    DisposableEffect(host) {
        val entry = GlassDialogEntry {
            val backdrop = LocalAppBackdrop.current
            val self = LocalGlassDialogEntry.current
            CompositionLocalProvider(locals) {
                CompositionLocalProvider(
                    LocalAppBackdrop provides backdrop,
                    LocalInMenuPanel provides false,
                    LocalMenuGlyphInk provides Color.Unspecified,
                    LocalDialogActions provides null,
                ) {
                    if (self != null) latest(self.open, { host.entries -= self }, { dismiss() })
                }
            }
        }
        host.entries += entry
        onDispose { entry.open = false }
    }
}

private val CardShape = ContinuousRoundedRectangle(Tokens.CornerRadiusDp.dp)

@Composable
private fun HostedCard(
    open: Boolean,
    onClosed: () -> Unit,
    onDismiss: () -> Unit,
    properties: DialogProperties,
    backdrop: Backdrop?,
    dark: Boolean,
    width: Dp,
    content: @Composable () -> Unit,
) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (open) {
            shown.animateTo(1f, spring(dampingRatio = Tokens.EnterDamping, stiffness = Tokens.EnterStiffness))
        } else {
            shown.animateTo(0f, spring(dampingRatio = 1f, stiffness = Tokens.ExitStiffness, visibilityThreshold = 0.02f))
            onClosed()
        }
    }
    BackHandler(enabled = open) { if (properties.dismissOnBackPress) onDismiss() }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = Tokens.ScrimAlpha * shown.value.coerceIn(0f, 1f)) }
            .pointerInput(open) {
                detectTapGestures { if (open && properties.dismissOnClickOutside) onDismiss() }
            }
            .safeDrawingPadding()
            .imePadding()
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    val p = shown.value
                    alpha = p.coerceIn(0f, 1f)
                    val scale = Tokens.EnterScale + (1f - Tokens.EnterScale) * p
                    scaleX = scale
                    scaleY = scale
                }
                .width(width)
                .holdTouches()
                .glassCard(backdrop, dark, Tokens.CornerRadiusDp.dp)
                .clip(CardShape),
        ) { content() }
    }
}

/** A large modal surface of the app's glass: heavier frost and shade than a menu, the same optics. */
@Composable
internal fun Modifier.glassCard(backdrop: Backdrop?, dark: Boolean, corner: Dp, shade: Float = Tokens.Shade, saturation: Float = 1f): Modifier {
    if (backdrop == null || rememberGlassTier() != GlassTier.Full) {
        return background(if (dark) IosMenuMaterial.DarkPanelFill else Color(0xFFF5F5F7), ContinuousRoundedRectangle(corner))
    }
    val config = LocalGlassEffectConfig.current
    val optics = remember(config, dark, shade, saturation) {
        val menu = menuOptics(config, dark)
        menu.copy(
            blurDp = (menu.blurDp * Tokens.BlurScale).coerceAtMost(ExhaleGlassTokens.MaxBlurDp),
            saturation = saturation,
            rimAlpha = menu.rimAlpha * Tokens.RimScale,
            shade = (menu.shade + shade).coerceAtMost(0.92f),
            shadowAlpha = 0f,
        )
    }
    return liquidDroplet(backdrop, optics) { size ->
        DropletGeometry(
            panelCenter = size.center,
            panelSize = size,
            cornerRadius = corner.toPx(),
            dropCenter = Offset.Zero,
            dropRadius = 0f,
            neck = 1f,
        )
    }
}

@Composable
private fun DialogContent(
    modifier: Modifier,
    dark: Boolean,
    actions: (@Composable RowScope.() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ink = if (dark) Color.White else Color(0xFF1A1A1A)
    CompositionLocalProvider(
        LocalContentColor provides ink,
        androidx.compose.material3.LocalContentColor provides ink,
        LocalIosTextStyle provides popupStyle(BodyStyle),
    ) {
        ProvideTextStyle(popupStyle(BodyStyle)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    modifier.weight(1f, fill = false).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    content = content,
                )
                if (actions != null) DialogActions(ink, actions)
            }
        }
    }
}

private val BodyStyle = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.2).sp)

/** A dialog's heading, as every dialog in the app sets it. */
@Composable
fun DialogTitle(content: @Composable () -> Unit) {
    ProvideTextStyle(
        popupStyle(TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, textAlign = TextAlign.Center)),
        content,
    )
}

/**
 * A footer's buttons, counted as they compose so the divisions between them can be drawn. A
 * `TextButton` written in a footer takes [cell] and shows as a plain label filling its share.
 */
@Stable
internal class DialogActionScope(val cell: Modifier, private val onCount: (Int) -> Unit) {
    private val buttons = mutableStateListOf<Any>()

    fun add(button: Any) {
        buttons += button
        onCount(buttons.size)
    }

    fun remove(button: Any) {
        buttons -= button
        onCount(buttons.size)
    }

    /** The button written last is the one the dialog is asking for. */
    fun isPrimary(button: Any): Boolean = buttons.lastOrNull() === button
}

internal val LocalDialogActions = compositionLocalOf<DialogActionScope?> { null }

@Composable
private fun DialogActions(ink: Color, actions: @Composable RowScope.() -> Unit) {
    var count by remember { mutableIntStateOf(0) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .drawBehind {
                val line = 0.75.dp.toPx()
                val color = ink.copy(alpha = Tokens.HairlineAlpha)
                drawRect(color, size = Size(size.width, line))
                for (i in 1 until count) {
                    drawRect(color, Offset(size.width * i / count - line / 2f, 0f), Size(line, size.height))
                }
            },
        horizontalArrangement = LastFirst,
    ) {
        val scope = remember {
            DialogActionScope(Modifier.weight(1f).fillMaxHeight().heightIn(min = Tokens.ActionHeightDp.dp)) { count = it }
        }
        CompositionLocalProvider(LocalDialogActions provides scope) { actions() }
    }
}

/** Sets a row out from its last child, so a footer written cancel-then-confirm reads confirm first. */
private object LastFirst : Arrangement.Horizontal {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) {
        var x = 0
        val order = if (layoutDirection == LayoutDirection.Ltr) sizes.indices.reversed() else sizes.indices
        for (i in order) {
            outPositions[i] = x
            x += sizes[i]
        }
    }
}

/** One of a dialog footer's buttons. */
@Composable
internal fun DialogActionButton(
    scope: DialogActionScope,
    onClick: () -> Unit,
    enabled: Boolean,
    color: Color,
    content: @Composable RowScope.() -> Unit,
) {
    val self = remember { Any() }
    DisposableEffect(scope) {
        scope.add(self)
        onDispose { scope.remove(self) }
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val ink = when {
        color.isSpecified -> color
        scope.isPrimary(self) -> LocalContentColor.current
        else -> IosTheme.colors.systemRed
    }
    Row(
        scope.cell
            .drawBehind { if (pressed) drawRect(Color.Gray, alpha = 0.22f) }
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides ink, androidx.compose.material3.LocalContentColor provides ink) {
            ProvideTextStyle(popupStyle(TextStyle(fontSize = 15.sp, letterSpacing = (-0.2).sp, textAlign = TextAlign.Center))) { content() }
        }
    }
}

/** The app's own typeface and metrics under [style], for text laid out to a popup's measurements. */
@Composable
@ReadOnlyComposable
internal fun popupStyle(style: TextStyle): TextStyle =
    IosTheme.typography.body.copy(lineHeight = TextUnit.Unspecified).merge(style)
