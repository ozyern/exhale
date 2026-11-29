/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.player

import com.ozyern.exhale.ui.ios.foundation.iosMenuSurface
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.sfsymbols.SfSymbols
import com.composables.sfsymbols.SfSymbol
import com.composables.sfsymbols.monochrome.SFDotRadiowavesLeftAndRight
import com.composables.sfsymbols.monochrome.SFInfoCircle
import com.composables.sfsymbols.monochrome.SFMusicMicrophone
import com.composables.sfsymbols.monochrome.SFPlusCircle
import com.composables.sfsymbols.monochrome.SFQuoteBubble
import com.composables.sfsymbols.monochrome.SFSquareAndArrowUp
import com.composables.sfsymbols.monochrome.SFSquareStack
import com.composables.sfsymbols.monochrome.SFStar
import com.composables.sfsymbols.monochrome.SFStarFill
import com.composables.sfsymbols.monochrome.SFTextBadgePlus
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.ios.compat.Icon
import com.ozyern.exhale.ui.ios.component.IosMenu
import com.ozyern.exhale.ui.ios.component.IosMenuItem
import com.ozyern.exhale.ui.ios.component.IosMenuSection
import com.ozyern.exhale.ui.ios.foundation.IosMenuMaterial
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.ios.foundation.LocalIosContentColor
import com.ozyern.exhale.ui.ios.foundation.LocalIosTextStyle
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle

/** Panel, no sheet (a sheet ducked the player), drawn in-window over the player -- see [V2Floating]. */
@Composable
private fun V2MenuPopup(
    onDismiss: () -> Unit,
    sections: List<IosMenuSection>,
    quickActions: List<IosMenuItem> = emptyList(),
) {
    V2Floating(onDismiss = onDismiss, placement = AboveEnd) {
        // Liquid glass, like every other floating player control.
        CompositionLocalProvider(com.ozyern.exhale.ui.ios.foundation.LocalMenuLiquid provides true) {
            CompositionLocalProvider(
                LocalIosTextStyle provides IosTheme.typography.body,
                LocalIosContentColor provides IosMenuMaterial.colors.label,
            ) {
                IosMenu(sections = sections, quickActions = quickActions, onDismissRequest = onDismiss)
            }
        }
    }
}

private fun glyph(vector: ImageVector): @Composable (Color) -> Unit = { tint ->
    Icon(vector, null, tint = tint, modifier = Modifier.size(17.dp))
}

private fun symbolGlyph(symbol: SfSymbol): @Composable (Color) -> Unit = { tint ->
    com.ozyern.exhale.ui.component.SymbolIcon(symbol, null, size = 17.dp, tint = tint)
}

/**
 * The Now Playing ellipsis menu: Add / Favourite / Share quick actions,
 * then Add to a Playlist, Create Station, Go to (submenu), View Credits, Share Lyrics.
 * "More" keeps every other player action one tap away in the full sheet.
 */
@Composable
fun V2OptionsMenu(
    isLiked: Boolean,
    isInLibrary: Boolean,
    onDismiss: () -> Unit,
    onToggleLibrary: () -> Unit,
    onToggleLike: () -> Unit,
    /** Null hides the action, e.g. for a file on the device that has no YouTube link or station. */
    onShare: (() -> Unit)?,
    onAddToPlaylist: () -> Unit,
    onCreateStation: (() -> Unit)?,
    onGoTo: () -> Unit,
    onViewCredits: () -> Unit,
    onShareLyrics: () -> Unit,
    onMore: () -> Unit,
    sleepTimerLabel: () -> String?,
    onOpenSleepTimer: () -> Unit,
    onOpenAudioDevices: () -> Unit,
) {
    V2MenuPopup(
        onDismiss = onDismiss,
        quickActions = listOfNotNull(
            IosMenuItem(
                title = stringResource(if (isInLibrary) R.string.v2_menu_added else R.string.v2_menu_add),
                icon = glyph(SfSymbols.Monochrome.SFPlusCircle),
                onClick = onToggleLibrary,
            ),
            IosMenuItem(
                title = stringResource(R.string.v2_menu_favourite),
                icon = glyph(if (isLiked) SfSymbols.Monochrome.SFStarFill else SfSymbols.Monochrome.SFStar),
                onClick = onToggleLike,
            ),
            onShare?.let {
                IosMenuItem(
                    title = stringResource(R.string.share),
                    icon = glyph(SfSymbols.Monochrome.SFSquareAndArrowUp),
                    onClick = it,
                )
            },
        ),
        sections = listOf(
            IosMenuSection(listOf(
                IosMenuItem(stringResource(R.string.v2_menu_add_to_playlist), icon = glyph(SfSymbols.Monochrome.SFTextBadgePlus), onClick = onAddToPlaylist),
            )),
            IosMenuSection(listOfNotNull(
                onCreateStation?.let {
                    IosMenuItem(stringResource(R.string.v2_menu_create_station), icon = glyph(SfSymbols.Monochrome.SFDotRadiowavesLeftAndRight), onClick = it)
                },
            )),
            IosMenuSection(listOf(
                IosMenuItem(stringResource(R.string.v2_menu_go_to), icon = glyph(SfSymbols.Monochrome.SFSquareStack), onClick = onGoTo),
                IosMenuItem(stringResource(R.string.v2_menu_view_credits), icon = glyph(SfSymbols.Monochrome.SFInfoCircle), onClick = onViewCredits),
                IosMenuItem(stringResource(R.string.v2_menu_share_lyrics), icon = glyph(SfSymbols.Monochrome.SFQuoteBubble), onClick = onShareLyrics),
            )),
            IosMenuSection(listOf(
                IosMenuItem(stringResource(R.string.sleep_timer), description = sleepTimerLabel(), icon = symbolGlyph(com.ozyern.exhale.ui.component.sf("moon.zzz.fill")), onClick = { onDismiss(); onOpenSleepTimer() }),
                IosMenuItem(stringResource(R.string.audio_devices), icon = symbolGlyph(com.ozyern.exhale.ui.component.sf("airplayaudio")), onClick = { onDismiss(); onOpenAudioDevices() }),
            )),
            IosMenuSection(listOf(
                IosMenuItem(stringResource(R.string.v2_menu_more), onClick = onMore),
            )),
        ).filter { it.items.isNotEmpty() },
    )
}

/** Offers album and artist destinations for the current track. */
@Composable
fun V2GoToMenu(
    albumTitle: String?,
    artistName: String?,
    onDismiss: () -> Unit,
    onGoToAlbum: (() -> Unit)?,
    onGoToArtist: (() -> Unit)?,
) {
    V2MenuPopup(
        onDismiss = onDismiss,
        sections = listOf(
            IosMenuSection(buildList {
                if (onGoToAlbum != null) add(IosMenuItem(
                    title = stringResource(R.string.v2_menu_go_to_album),
                    description = albumTitle,
                    icon = glyph(SfSymbols.Monochrome.SFSquareStack),
                    onClick = onGoToAlbum,
                ))
                if (onGoToArtist != null) add(IosMenuItem(
                    title = stringResource(R.string.v2_menu_go_to_artist),
                    description = artistName,
                    icon = glyph(SfSymbols.Monochrome.SFMusicMicrophone),
                    onClick = onGoToArtist,
                ))
            }),
        ),
    )
}

/**
 * Everything behind V2's ellipsis: the options panel, its Go to submenu and the
 * add-to-playlist dialog. Owns its own state so each call site is one line plus an
 * `expanded` flag. Place it inside the ellipsis button's content: the popup anchors to
 * that button's bounds.
 */
@Composable
fun V2OptionsMenuHost(
    expanded: Boolean,
    onDismiss: () -> Unit,
    mediaMetadata: com.ozyern.exhale.models.MediaMetadata,
    isLiked: Boolean,
    playerConnection: com.ozyern.exhale.playback.PlayerConnection,
    navController: androidx.navigation.NavController,
    playerBottomSheetState: com.ozyern.exhale.ui.component.BottomSheetState,
    onViewCredits: () -> Unit,
    onShareLyrics: () -> Unit,
    onMore: () -> Unit,
    sleepTimerLabel: () -> String?,
    onOpenSleepTimer: () -> Unit,
    onOpenAudioDevices: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val database = com.ozyern.exhale.LocalDatabase.current.get()
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    val librarySong by database.song(mediaMetadata.id).collectAsState(initial = null)
    var showGoTo by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }

    if (expanded) {
        V2OptionsMenu(
            isLiked = isLiked,
            isInLibrary = librarySong?.song?.inLibrary != null,
            onDismiss = onDismiss,
            onToggleLibrary = playerConnection::toggleLibrary,
            onToggleLike = playerConnection::toggleLike,
            onShare = if (mediaMetadata.isLocalFile) null else {
                {
                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, com.ozyern.exhale.utils.ShareUtils.songUrl(mediaMetadata.id))
                    }
                    context.startActivity(android.content.Intent.createChooser(intent, null))
                }
            },
            onAddToPlaylist = { showAddToPlaylist = true },
            onCreateStation = if (mediaMetadata.isLocalFile) null else playerConnection::startRadioSeamlessly,
            onGoTo = { showGoTo = true },
            onViewCredits = onViewCredits,
            onShareLyrics = onShareLyrics,
            onMore = onMore,
            sleepTimerLabel = sleepTimerLabel,
            onOpenSleepTimer = onOpenSleepTimer,
            onOpenAudioDevices = onOpenAudioDevices,
        )
    }
    if (showGoTo) {
        V2GoToMenu(
            albumTitle = mediaMetadata.album?.title,
            artistName = mediaMetadata.artists.firstOrNull()?.name,
            onDismiss = { showGoTo = false },
            onGoToAlbum = mediaMetadata.album?.let { album ->
                {
                    navController.navigate("album/${album.id}")
                    playerBottomSheetState.collapseSoft()
                }
            },
            onGoToArtist = mediaMetadata.artists.firstOrNull()?.id?.let { id ->
                {
                    navController.navigate("artist/$id")
                    playerBottomSheetState.collapseSoft()
                }
            },
        )
    }
    com.ozyern.exhale.ui.menu.AddToPlaylistDialog(
        isVisible = showAddToPlaylist,
        onGetSong = { playlist ->
            database.transaction { insert(mediaMetadata) }
            coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                playlist.playlist.browseId?.let { com.music.innertube.YouTube.addToPlaylist(it, mediaMetadata.id) }
            }
            listOf(mediaMetadata.id)
        },
        onDismiss = { showAddToPlaylist = false },
    )
}

/**
 * Output picker: a dark glass panel over the route button, with a now-playing header and
 * one capsule per output. The active output shows the current volume and a check mark.
 */
@Composable
fun V2RoutePopover(
    onDismiss: () -> Unit,
    title: String,
    artist: String,
    artworkUrl: String?,
    onMore: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val service = com.ozyern.exhale.LocalPlayerConnection.current?.service
    val deviceIcons = com.ozyern.exhale.core.rememberAudioDeviceIcons()
    val deviceNames = com.ozyern.exhale.core.rememberAudioDeviceNames()
    val audioManager = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
    var devices by remember { mutableStateOf<List<com.ozyern.exhale.core.AudioDevice>>(emptyList()) }
    fun reload() = com.ozyern.exhale.core.loadDevices(context, service?.preferredDeviceId, onSuccess = { devices = it }, onError = {})
    androidx.compose.runtime.LaunchedEffect(Unit) { reload() }
    val maxSystemVolume = remember { audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var routeVolume by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat())
    }
    val menuStretch = androidx.compose.runtime.rememberCoroutineScope().let { scope ->
        remember(scope) { com.ozyern.exhale.ui.component.backdrop.catalog.utils.InteractiveHighlight(animationScope = scope, radiusScale = 0.6f, sheenAlpha = 0.06f, spotAlpha = 0.32f, releasePulse = true) }
    }
    V2Floating(onDismiss = onDismiss, placement = AboveCenter) {
        CompositionLocalProvider(com.ozyern.exhale.ui.ios.foundation.LocalMenuLiquid provides true) {
        androidx.compose.foundation.layout.Column(
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .width(300.dp)
                .iosMenuSurface(ContinuousRoundedRectangle(34.dp), menuStretch)
                .padding(14.dp),
        ) {
            androidx.compose.foundation.layout.Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 6.dp),
            ) {
                coil3.compose.AsyncImage(
                    model = artworkUrl,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(ContinuousRoundedRectangle(7.dp)),
                )
                androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                androidx.compose.foundation.layout.Column {
                    com.ozyern.exhale.ui.ios.compat.Text(title, color = Color.White, fontSize = 17.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1)
                    com.ozyern.exhale.ui.ios.compat.Text(artist, color = Color.White, fontSize = 17.sp, maxLines = 1)
                }
            }
            val automatic = service?.preferredDeviceId == null
            androidx.compose.foundation.layout.Box(
                contentAlignment = androidx.compose.ui.Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(ContinuousRoundedRectangle(percent = 50))
                    .background(Color.White.copy(alpha = if (automatic) 0.35f else 0.12f))
                    .clickable {
                        service?.setPreferredAudioDevice(null)
                        reload()
                        onDismiss()
                    },
            ) {
                if (automatic) {
                    androidx.compose.foundation.layout.Box(
                        Modifier.fillMaxWidth((routeVolume / maxSystemVolume).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(Color.White),
                    )
                }
                androidx.compose.foundation.layout.Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                ) {
                    com.ozyern.exhale.ui.component.SymbolIcon(
                        symbol = com.ozyern.exhale.ui.component.sf("speaker.wave.2.fill"),
                        contentDescription = null,
                        size = 20.dp,
                        tint = if (automatic) Color.Black else Color.White.copy(alpha = 0.82f),
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                    com.ozyern.exhale.ui.ios.compat.Text(
                        "Automatic",
                        color = if (automatic) Color.Black else Color.White,
                        fontSize = 17.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (automatic) com.ozyern.exhale.ui.ios.component.IosCheckmark(color = Color.Black)
                }
            }
            devices.forEach { device ->
                val active = device.isActive
                val selected = active && !automatic
                androidx.compose.foundation.layout.Box(
                    contentAlignment = androidx.compose.ui.Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(ContinuousRoundedRectangle(percent = 50))
                        .background(Color.White.copy(alpha = if (selected) 0.35f else 0.12f))
                        .clickable {
                            service?.setPreferredAudioDevice(device.deviceId)
                            onDismiss()
                        },
                ) {
                    if (selected) {
                        androidx.compose.foundation.layout.Box(
                            Modifier.fillMaxWidth((routeVolume / maxSystemVolume).coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(Color.White)
                        )
                    }
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    ) {
                        com.ozyern.exhale.ui.component.SymbolIcon(
                            symbol = com.ozyern.exhale.ui.component.sf(deviceIcons.symbol(device.name, device.type)),
                            contentDescription = null,
                            size = 20.dp,
                            tint = if (selected) Color.Black else Color.White.copy(alpha = 0.82f),
                        )
                        androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                        com.ozyern.exhale.ui.ios.compat.Text(
                            deviceNames.displayName(device.name),
                            color = if (selected) Color.Black else Color.White,
                            fontSize = 17.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) com.ozyern.exhale.ui.ios.component.IosCheckmark(color = Color.Black)
                    }
                }
            }
            // Exhale Connect: the paired PC is one more place to play, while it is connected.
            val connectStatus by com.ozyern.exhale.phoneconnect.PhoneConnect.status.collectAsState()
            // While the PC plays in this player, the row brings the song here instead.
            val mirroredFrom by com.ozyern.exhale.phoneconnect.PcMirror.device.collectAsState()
            (connectStatus as? com.ozyern.exhale.connect.ConnectStatus.Connected)?.let { connected ->
                HandoffRow(
                    symbols = listOf("desktopcomputer", "laptopcomputer", "display", "speaker.wave.2.fill"),
                    label = if (mirroredFrom != null) "Play on this phone" else "Continue on ${connected.peer.name}",
                    onClick = {
                        if (mirroredFrom != null) {
                            com.ozyern.exhale.phoneconnect.PhoneConnect.takeOverFromPc()
                        } else {
                            com.ozyern.exhale.phoneconnect.PhoneConnect.handOffToPc()
                        }
                        onDismiss()
                    },
                )
            }
            // A paired watch running Exhale is one more speaker: it plays this queue from here on.
            // Not while the PC's song is in this player: that song is the PC's to play.
            LaunchedEffect(Unit) { com.ozyern.exhale.wear.WatchHandoff.refresh() }
            val watchName by com.ozyern.exhale.wear.WatchHandoff.watchName.collectAsState()
            val onWatch by com.ozyern.exhale.wear.WatchHandoff.onWatch.collectAsState()
            val watch = watchName
            if (watch != null && (onWatch || mirroredFrom == null)) {
                HandoffRow(
                    symbols = listOf("applewatch", "applewatch.radiowaves.left.and.right", "speaker.wave.2.fill"),
                    label = if (onWatch) "Play on this phone" else "Continue on $watch",
                    onClick = {
                        if (onWatch) com.ozyern.exhale.wear.WatchHandoff.playOnPhone()
                        else com.ozyern.exhale.wear.WatchHandoff.continueOnWatch()
                        onDismiss()
                    },
                )
            }
            com.ozyern.exhale.core.VolumeControlRow(
                label = stringResource(R.string.volume),
                icon = androidx.compose.material.icons.Icons.Filled.VolumeUp,
                volume = routeVolume,
                maxVolume = maxSystemVolume,
                onVolumeChange = { newVolume ->
                    routeVolume = newVolume
                    audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, newVolume.toInt(), 0)
                },
            )
            com.ozyern.exhale.ui.ios.compat.Text(
                stringResource(R.string.v2_route_more),
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 15.sp,
                modifier = Modifier
                    .clickable { onDismiss(); onMore() }
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        }
    }
}

/** A "Continue on <device>" row in the output sheet: hands the music to another device. */
@Composable
private fun HandoffRow(symbols: List<String>, label: String, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Box(
        contentAlignment = androidx.compose.ui.Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(ContinuousRoundedRectangle(percent = 50))
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick),
    ) {
        androidx.compose.foundation.layout.Row(
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            com.ozyern.exhale.ui.component.SymbolIcon(
                // sf() throws on a name the bundled set lacks; fall back rather than crash.
                symbol = com.ozyern.exhale.ui.component.sf(
                    symbols.firstOrNull { SfSymbol.named(it) != null } ?: "speaker.wave.2.fill",
                ),
                contentDescription = null,
                size = 20.dp,
                tint = Color.White.copy(alpha = 0.82f),
            )
            androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
            com.ozyern.exhale.ui.ios.compat.Text(
                label,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * The output button's glyph while another device plays this player's music: a computer for the
 * paired PC, a watch while the watch is the speaker. Null while the sound is on this phone.
 */
@Composable
internal fun rememberRemoteOutputSymbol(): String? {
    val pc by com.ozyern.exhale.phoneconnect.PcMirror.device.collectAsState()
    val onWatch by com.ozyern.exhale.wear.WatchHandoff.onWatch.collectAsState()
    // sf() throws on a name the bundled set lacks, so each falls back along its list.
    return when {
        pc != null -> listOf("desktopcomputer", "laptopcomputer", "display").firstOrNull { SfSymbol.named(it) != null }
        onWatch -> listOf("applewatch", "applewatch.radiowaves.left.and.right").firstOrNull { SfSymbol.named(it) != null }
        else -> null
    }
}
