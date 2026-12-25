/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.YouTubeAccount
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.Pin
import com.ozyern.exhale.desktop.data.SidebarPrefs
import com.ozyern.exhale.desktop.ui.AppleColors
import com.ozyern.exhale.desktop.ui.glass.fadeOutBottom
import com.ozyern.exhale.desktop.ui.isPlaceholderArtwork
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.innertube.models.PlaylistItem

private val Header = 12.dp
private val Footer = 50.dp
private val Tile = 36.dp
private val TileShape = RoundedCornerShape(12.dp)
private val CoverShape = RoundedCornerShape(8.dp)

/** A rule between groups, with the space above and below it. */
private val RuleSpan = 13.dp
private val GapMin = 3.dp
private val GapMax = 9.dp

/**
 * The sidebar minimised: the same places in the same order as symbols alone, pins and playlists as
 * their covers, a hairline where each group ends, and your picture at the foot. The place you're on
 * sits on a tile of the accent, which slides from one to the next. Names show on hover.
 */
@Composable
internal fun SidebarRail(
    selected: SidebarItem?,
    selectedPage: String?,
    prefs: SidebarPrefs,
    pins: List<Pin>,
    playlists: List<PlaylistItem>,
    account: YouTubeAccount?,
    onSelect: (SidebarItem) -> Unit,
    onPin: (Pin) -> Unit,
    onPlaylist: (PlaylistItem) -> Unit,
    onSignIn: () -> Unit,
    paneMenu: @Composable ColumnScope.(() -> Unit) -> Unit,
    pinMenu: @Composable ColumnScope.(Pin, () -> Unit) -> Unit,
    playlistMenu: @Composable ColumnScope.(PlaylistItem, () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val groups = remember(prefs.off, prefs.folded) {
        fun shown(heading: String?, vararg places: Pair<ImageVector, SidebarItem>) =
            if (heading in prefs.folded) emptyList() else places.filter { it.second.name !in prefs.off }
        listOf(
            shown(
                null,
                SidebarIcons.Search to SidebarItem.Search,
                SidebarIcons.Home to SidebarItem.Home,
                SidebarIcons.Grid to SidebarItem.New,
                SidebarIcons.Radio to SidebarItem.Radio,
            ),
            shown(
                "Library",
                SidebarIcons.Clock to SidebarItem.RecentlyAdded,
                SidebarIcons.Mic to SidebarItem.Artists,
                SidebarIcons.Stack to SidebarItem.Albums,
                SidebarIcons.Note to SidebarItem.Songs,
                SidebarIcons.Video to SidebarItem.MusicVideos,
                SidebarIcons.Download to SidebarItem.Downloads,
            ),
            shown("Store", SidebarIcons.Bag to SidebarItem.Flac),
            shown(
                "Playlists",
                SidebarIcons.Playlists to SidebarItem.AllPlaylists,
                SidebarIcons.StarSquare to SidebarItem.Favorites,
            ),
        )
    }
    val pinsRow = "Library" !in prefs.folded && PinsKey !in prefs.off
    val shownPins = if (pinsRow && prefs.pinsOpen) pins else emptyList()
    val shownPlaylists = if ("Playlists" in prefs.folded) emptyList() else playlists

    BoxWithConstraints(modifier) {
        val tiles = groups.sumOf { it.size } + (if (pinsRow) 1 else 0) + shownPins.size + shownPlaylists.size
        val gap = ((maxHeight - Header - Footer - 14.dp - RuleSpan * 3 - Tile * tiles) / tiles.coerceAtLeast(1)).coerceIn(GapMin, GapMax)
        val plate = remember { SidebarPlate() }
        CompositionLocalProvider(LocalSidebarPlate provides plate) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(top = Header)
                    .clipToBounds()
                    .fadeOutBottom(fadeLength = 28.dp, fadeEnd = Footer - 6.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(start = (SidebarRailWidth - Tile) / 2, end = (SidebarRailWidth - Tile) / 2, bottom = Footer + 14.dp)
                    .slidingPlate(plate, MaterialTheme.colorScheme.primary, strength = 1f, corner = 12.dp),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                var ruled = false
                groups.forEachIndexed { index, places ->
                    val library = index == 1 && pinsRow
                    val covers = index == 3 && shownPlaylists.isNotEmpty()
                    if (places.isEmpty() && !library && !covers) return@forEachIndexed
                    if (ruled) Box(Modifier.padding(vertical = (RuleSpan - 1.dp) / 2 - gap / 2).width(Tile).height(1.dp).padding(horizontal = 4.dp).background(AppleColors.Label.copy(alpha = 0.16f)))
                    ruled = true
                    if (library) {
                        RailTile("Pins", SidebarIcons.Pin, menu = paneMenu) { DesktopPrefs.updateSidebar { it.copy(pinsOpen = !it.pinsOpen) } }
                        shownPins.forEach { pin ->
                            RailTile(
                                pin.title,
                                SidebarIcons.Note.takeIf { pin.thumbnail == null },
                                on = selectedPage == pin.id,
                                cover = pin.thumbnail,
                                round = pin.kind == Pin.Kind.Artist,
                                menu = { dismiss -> pinMenu(pin, dismiss) },
                            ) { onPin(pin) }
                        }
                    }
                    places.forEach { (icon, item) ->
                        RailTile(item.label, icon, on = selected == item, menu = paneMenu) { onSelect(item) }
                    }
                    if (covers) shownPlaylists.forEach { playlist ->
                        RailTile(
                            playlist.title,
                            null,
                            on = selectedPage == playlist.id,
                            cover = playlist.thumbnail,
                            menu = { dismiss -> playlistMenu(playlist, dismiss) },
                        ) { onPlaylist(playlist) }
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(Footer).padding(horizontal = 8.dp, vertical = 5.dp)) {
            AccountRow(
                name = account?.name,
                avatar = account?.avatar,
                on = selected == SidebarItem.Settings,
                onSettings = { onSelect(SidebarItem.Settings) },
                onSignIn = onSignIn,
                paneMenu = paneMenu,
                compact = true,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun RailTile(
    label: String,
    icon: ImageVector?,
    on: Boolean = false,
    cover: String? = null,
    round: Boolean = false,
    menu: @Composable ColumnScope.(() -> Unit) -> Unit,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var menuOpen by remember { mutableStateOf(false) }
    val ink = AppleColors.Label
    val fill by animateFloatAsState(if (!on && (hovered || menuOpen)) 0.09f else 0f, tween(110), label = "rail_tile")
    val glyph by animateColorAsState(if (on) MaterialTheme.colorScheme.onPrimary else ink.copy(alpha = if (hovered) 1f else 0.82f), tween(140), label = "rail_glyph")
    TooltipArea(
        tooltip = { DockTooltip(label) },
        delayMillis = 350,
        tooltipPlacement = TooltipPlacement.ComponentRect(anchor = Alignment.CenterEnd, alignment = Alignment.CenterEnd, offset = DpOffset(12.dp, 0.dp)),
    ) {
        Box(
            Modifier
                .size(Tile)
                .marksPlate(LocalSidebarPlate.current, on)
                .clip(TileShape)
                .background(ink.copy(alpha = fill))
                .hoverable(interaction)
                .onPointerEvent(PointerEventType.Press) { if (it.buttons.isSecondaryPressed) menuOpen = true }
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .semantics(mergeDescendants = true) { role = Role.Tab; selected = on; contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = glyph, modifier = Modifier.size(20.dp))
            } else {
                Box(
                    Modifier.size(28.dp).clip(if (round) CircleShape else CoverShape).background(ink.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    val art = cover?.takeUnless { it.isPlaceholderArtwork() }
                    if (art != null) {
                        AsyncImage(art.resizedThumbnail(112), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(28.dp))
                    } else {
                        Icon(SidebarIcons.Note, null, tint = ink.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
                    }
                }
            }
            SidebarMenu(menuOpen, onDismiss = { menuOpen = false }) { menu { menuOpen = false } }
        }
    }
}
