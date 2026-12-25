/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.ui.glass.GlassPopover
import com.ozyern.exhale.desktop.ui.glass.LocalGlassHost
import com.ozyern.exhale.desktop.ui.glass.MenuCorner
import com.ozyern.exhale.desktop.ui.shell.LocalTitleBarHeight

/**
 * The ⋯ menu as the Android app has it: one flat list of glyph and label on a pane of live glass, no
 * cards, headings or captions. Phone → pointer: 42 → 35 dp rows, 40 → 30 dp corners, the same type.
 */
object OptionsMenuStyle {
    val Label = Color.White
    val SecondaryLabel = Color.White.copy(alpha = 0.62f)
    val Separator = Color.White.copy(alpha = 0.10f)
    val Highlight = Color.White.copy(alpha = 0.13f)
    val Destructive = Color(0xFFFF6259)
    val Width = 244.dp
    val RowHeight = 35.dp
    val RowInset = 8.dp
    val RowShape = RoundedCornerShape(13.dp)
    val RowText = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.2).sp)
}

/**
 * The panel. Place it inside the Box that holds the ⋯, or the surface that was right-clicked: it pours
 * out of the button, or out of the pointer, and stays inside the window. Escape or a click outside
 * closes it. The panel itself is drawn by the window's [com.ozyern.exhale.desktop.ui.glass.GlassHost].
 */
@Composable
fun OptionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    width: Dp = OptionsMenuStyle.Width,
    below: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = LocalGlassHost.current ?: return
    var anchor by remember { mutableStateOf<Rect?>(null) }
    Spacer(Modifier.onGloballyPositioned { anchor = it.parentLayoutCoordinates?.takeIf { p -> p.isAttached }?.boundsInRoot() })

    // Stays composed until the close has played, then drops out.
    var shown by remember { mutableStateOf(false) }
    if (expanded && !shown) shown = true
    if (!shown) return

    val locals = currentCompositionLocalContext
    val top = LocalTitleBarHeight.current
    val open by rememberUpdatedState(expanded)
    val dismiss by rememberUpdatedState(onDismiss)
    val rows by rememberUpdatedState(content)
    val small = with(LocalDensity.current) { 72.dp.toPx() }
    val drop = with(LocalDensity.current) { Offset(17.dp.toPx(), 25.dp.toPx()) }
    val trigger = remember {
        // Hung under what holds it, left edges in line: the recent searches under their field.
        anchor?.takeIf { below }?.let { return@remember it.bottomLeft + drop }
        val button = anchor?.takeIf { !host.pressWasSecondary && it.width in 1f..small && it.height in 1f..small }
        button?.center ?: host.press.takeIf { it.isSpecified } ?: anchor?.center ?: Offset.Zero
    }
    DisposableEffect(host) {
        val remove = host.show { backdrop ->
            CompositionLocalProvider(locals) {
                CompositionLocalProvider(LocalContentColor provides OptionsMenuStyle.Label) {
                    GlassPopover(
                        backdrop = backdrop,
                        visible = open,
                        trigger = trigger,
                        width = width,
                        corner = MenuCorner,
                        topInset = top,
                        onDismiss = { dismiss() },
                        onGone = { shown = false },
                        content = { rows() },
                    )
                }
            }
        }
        onDispose { remove() }
    }
}

/** The heart at the top of a song's, album's or playlist's menu. The panel carries no header of its own. */
@Composable
fun OptionsHeader(liked: Boolean, onLike: () -> Unit) = OptionsMenuRow(
    title = if (liked) "Liked" else "Like",
    icon = if (liked) OptionsIcons.HeartFill else OptionsIcons.Heart,
    onClick = onLike,
)

class OptionsAction(val icon: ImageVector, val label: String, val enabled: Boolean = true, val onClick: () -> Unit)

/** What a listener reaches for first, as ordinary rows. */
@Composable
fun OptionsQuickActions(actions: List<OptionsAction>) =
    actions.forEach { OptionsMenuRow(it.label, it.icon, enabled = it.enabled, onClick = it.onClick) }

class OptionsItem(
    val icon: ImageVector,
    val title: String,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
fun OptionsGroup(items: List<OptionsItem>) =
    items.forEach { OptionsMenuRow(it.title, it.icon, destructive = it.destructive, onClick = it.onClick) }

/**
 * The row every menu in the app is made of: an optional symbol, the title, an optional line under it,
 * and a tick or [trailing] on the right.
 */
@Composable
fun OptionsMenuRow(
    title: String,
    icon: ImageVector? = null,
    description: String? = null,
    enabled: Boolean = true,
    checked: Boolean = false,
    destructive: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val ink = if (destructive) OptionsMenuStyle.Destructive else OptionsMenuStyle.Label
    MenuRowSurface(enabled, onClick) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f).padding(vertical = if (description != null) 5.dp else 0.dp)) {
            Text(title, style = LocalTextStyle.current.merge(OptionsMenuStyle.RowText), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            description?.let {
                Text(it, fontSize = 11.sp, lineHeight = 14.sp, color = OptionsMenuStyle.SecondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        when {
            trailing != null -> Box(Modifier.padding(start = 8.dp)) { trailing() }
            checked -> Icon(OptionsIcons.Tick, contentDescription = "Selected", tint = ink, modifier = Modifier.padding(start = 8.dp).size(15.dp))
        }
    }
}

/** A row whose title is drawn by the caller (a font preview, say). */
@Composable
fun OptionsMenuCustomRow(checked: Boolean = false, onClick: () -> Unit, content: @Composable () -> Unit) = MenuRowSurface(true, onClick) {
    Box(Modifier.weight(1f).padding(vertical = 5.dp)) { content() }
    if (checked) Icon(OptionsIcons.Tick, contentDescription = "Selected", tint = OptionsMenuStyle.Label, modifier = Modifier.padding(start = 8.dp).size(15.dp))
}

/** A row that opens its control in place beneath it, with where the setting stands at the right. */
@Composable
fun OptionsMenuSetting(title: String, icon: ImageVector, value: String, expanded: Boolean, onToggle: () -> Unit, control: @Composable () -> Unit) {
    val turn by animateFloatAsState(if (expanded) 90f else 0f, spring(dampingRatio = 0.8f, stiffness = 600f), label = "menu_setting_turn")
    OptionsMenuRow(
        title = title,
        icon = icon,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(value, fontSize = 12.5.sp, color = OptionsMenuStyle.SecondaryLabel, maxLines = 1)
                Icon(
                    NavIcons.ChevronRight,
                    contentDescription = null,
                    tint = OptionsMenuStyle.SecondaryLabel,
                    modifier = Modifier.padding(start = 2.dp).size(16.dp).graphicsLayer { rotationZ = turn },
                )
            }
        },
        onClick = onToggle,
    )
    if (expanded) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp)) { control() }
    }
}

@Composable
private fun MenuRowSurface(enabled: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, pressedScale = 0.97f)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = OptionsMenuStyle.RowInset)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.38f
            }
            .clip(OptionsMenuStyle.RowShape)
            .background(if (hovered && enabled) OptionsMenuStyle.Highlight else Color.Transparent)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .heightIn(min = OptionsMenuStyle.RowHeight)
            .padding(start = 14.dp, end = 12.dp)
            .semantics(mergeDescendants = true) { role = Role.Button },
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** A small heading at the top of a menu ("Name style for …"). */
@Composable
fun OptionsMenuTitle(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = OptionsMenuStyle.SecondaryLabel,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
    )
}

/** The hairline between two kinds of row in a picker. */
@Composable
fun OptionsDivider() = Box(Modifier.padding(horizontal = 22.dp, vertical = 5.dp).fillMaxWidth().height(1.dp).background(OptionsMenuStyle.Separator))

/** The menu's own symbols, drawn to sit with the app's SF-style line icons. */
object OptionsIcons {
    private fun line(name: String, path: String, stroke: Float = 1.8f): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = stroke,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()

    private const val HeartPath =
        "M12,20.3C11.7,20.3 11.4,20.2 11.2,20C6.3,15.9 3,12.9 3,9.2C3,6.4 5.2,4.2 7.9,4.2C9.6,4.2 11.1,5 12,6.3C12.9,5 14.4,4.2 16.1,4.2C18.8,4.2 21,6.4 21,9.2C21,12.9 17.7,15.9 12.8,20C12.6,20.2 12.3,20.3 12,20.3Z"

    val Heart: ImageVector by lazy { line("Options.Heart", HeartPath) }
    val HeartFill: ImageVector by lazy {
        ImageVector.Builder(name = "Options.HeartFill", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(pathData = addPathNodes(HeartPath), fill = SolidColor(Color.Black))
            .build()
    }

    /** text.line.first.and.arrowtriangle.forward: Play Next. */
    val PlayNext: ImageVector by lazy { line("Options.PlayNext", "M9,6H20M9,12H20M9,18H20M3.5,4.5L6.5,6L3.5,7.5Z") }

    /** text.badge.plus: Add (to the end of the queue, desktop's stand-in for Add to playlist). */
    val Add: ImageVector by lazy { line("Options.Add", "M4,6H15M4,11H15M4,16H10M17.5,13V21M13.5,17H21.5") }

    /** square.and.arrow.up: Share. */
    val Share: ImageVector by lazy { line("Options.Share", "M12,3.5V14.5M8.2,7.2L12,3.5L15.8,7.2M8.5,10H6.5A1.5,1.5 0 0 0 5,11.5V19A1.5,1.5 0 0 0 6.5,20.5H17.5A1.5,1.5 0 0 0 19,19V11.5A1.5,1.5 0 0 0 17.5,10H15.5") }

    /** dot.radiowaves.left.and.right: Start radio. */
    val Radio: ImageVector by lazy { line("Options.Radio", "M12,11.2A0.8,0.8 0 1 1 12,12.8A0.8,0.8 0 1 1 12,11.2ZM8.5,8.5A5,5 0 0 0 8.5,15.5M15.5,8.5A5,5 0 0 1 15.5,15.5M5.6,5.6A9,9 0 0 0 5.6,18.4M18.4,5.6A9,9 0 0 1 18.4,18.4") }

    /** music.note.list: Add to queue. */
    val Queue: ImageVector by lazy { line("Options.Queue", "M3.5,6H13.5M3.5,11H13.5M3.5,16H9M17,17.5V5.5L21,4.5M17,17.5A2,2 0 1 1 13,17.5A2,2 0 1 1 17,17.5Z") }

    /** pin: Pin / Unpin. */
    val Pin: ImageVector by lazy { line("Options.Pin", "M9,4H15M10,4L9,12L6,15H18L15,12L14,4M12,15V21") }

    /** music.mic: View artist. */
    val Artist: ImageVector by lazy { line("Options.Artist", "M12,12A3.5,3.5 0 1 0 12,5A3.5,3.5 0 1 0 12,12ZM5,20C5.8,16.6 8.6,14.5 12,14.5C15.4,14.5 18.2,16.6 19,20") }

    /** square.stack: View album. */
    val Album: ImageVector by lazy { line("Options.Album", "M6,7.5H18A1.5,1.5 0 0 1 19.5,9V19A1.5,1.5 0 0 1 18,20.5H6A1.5,1.5 0 0 1 4.5,19V9A1.5,1.5 0 0 1 6,7.5ZM7,4.5H17M12,12V16.5M12,16.5A1.4,1.4 0 1 1 10.6,15.1") }

    /** link: Copy link. */
    val Link: ImageVector by lazy { line("Options.Link", "M10,14L14,10M8.5,11.5L6.5,13.5A3.5,3.5 0 0 0 11.5,18.5L13.5,16.5M15.5,12.5L17.5,10.5A3.5,3.5 0 0 0 12.5,5.5L10.5,7.5") }

    /** checkmark: the chosen row. */
    val Tick: ImageVector by lazy { line("Options.Tick", "M5,12.5L10,17.5L19,7", stroke = 2.2f) }

    /** sidebar.left: Edit / Minimize Sidebar. */
    val Sidebar: ImageVector by lazy { line("Options.Sidebar", "M5,4.5H19A1.5,1.5 0 0 1 20.5,6V18A1.5,1.5 0 0 1 19,19.5H5A1.5,1.5 0 0 1 3.5,18V6A1.5,1.5 0 0 1 5,4.5ZM9.5,4.5V19.5") }

    /** pencil: Edit. */
    val Edit: ImageVector by lazy { line("Options.Edit", "M4.5,19.5L5.3,15.6L15.8,5.1A1.9,1.9 0 0 1 18.9,8.2L8.4,18.7Z M14,6.9L17.1,10") }

    /** eye.slash: Hide. */
    val Hide: ImageVector by lazy { line("Options.Hide", "M3,12C5,8 8.2,6 12,6C15.8,6 19,8 21,12C19,16 15.8,18 12,18C8.2,18 5,16 3,12ZM12,9.5A2.5,2.5 0 1 1 12,14.5A2.5,2.5 0 1 1 12,9.5ZM4,4L20,20") }

    /** person.crop.circle: Sign in. */
    val Person: ImageVector by lazy { line("Options.Person", "M12,3.5A8.5,8.5 0 1 1 12,20.5A8.5,8.5 0 1 1 12,3.5ZM12,7.5A3,3 0 1 1 12,13.5A3,3 0 1 1 12,7.5ZM6.5,17.8C7.8,16 9.7,15 12,15C14.3,15 16.2,16 17.5,17.8") }

    /** speaker.wave.2: an audio output. */
    val Speaker: ImageVector by lazy { line("Options.Speaker", "M4,9.5H7L11.5,5.5V18.5L7,14.5H4ZM15,9A4,4 0 0 1 15,15M17.5,6.5A7.5,7.5 0 0 1 17.5,17.5") }

    /** iphone: the paired phone. */
    val Phone: ImageVector by lazy { line("Options.Phone", "M8.5,2.5H15.5A1.5,1.5 0 0 1 17,4V20A1.5,1.5 0 0 1 15.5,21.5H8.5A1.5,1.5 0 0 1 7,20V4A1.5,1.5 0 0 1 8.5,2.5ZM10.5,18.5H13.5") }

    /** textformat: a type style. */
    val TypeStyle: ImageVector by lazy { line("Options.TypeStyle", "M4,19L9,5L14,19M5.8,14H12.2M15.5,12.5H20.5M18,10V19") }

    /** arrow.uturn.backward: back to the default. */
    val Reset: ImageVector by lazy { line("Options.Reset", "M9,7L5,11L9,15M5,11H14.5A4.5,4.5 0 0 1 14.5,20H11") }

    /** play.fill. */
    val Play: ImageVector by lazy { line("Options.Play", "M8,5.5V18.5L18.5,12Z") }

    /** shuffle. */
    val Shuffle: ImageVector by lazy { line("Options.Shuffle", "M3.5,7H7C11,7 13,17 17,17H20.5M3.5,17H7C8.6,17 9.8,15.4 10.8,13.5M13.2,10.5C14.2,8.6 15.4,7 17,7H20.5M18.5,5L20.5,7L18.5,9M18.5,15L20.5,17L18.5,19") }
}
