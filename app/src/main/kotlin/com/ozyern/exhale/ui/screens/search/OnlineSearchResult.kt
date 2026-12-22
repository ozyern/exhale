/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.screens.search

import com.ozyern.exhale.ui.component.SignatureGround
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Alignment
import com.ozyern.exhale.db.entities.Song
import com.ozyern.exhale.extensions.toMediaItem
import com.ozyern.exhale.playback.queues.ListQueue
import com.ozyern.exhale.ui.component.SongListItem
import com.ozyern.exhale.ui.ios.compat.TextButton
import com.ozyern.exhale.ui.menu.SongMenu
import com.ozyern.exhale.viewmodels.SearchScope
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.utils.appTopBarWindowInsets
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import com.ozyern.exhale.ui.ios.compat.IconButton
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import org.koin.androidx.compose.koinViewModel
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.ozyern.exhale.ui.utils.combinedBounceClick
import com.ozyern.exhale.ui.utils.albumRoute
import com.ozyern.exhale.ui.utils.artistRoute
import com.ozyern.exhale.ui.utils.onlinePlaylistRoute
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.MiniPlayerBottomSpacing
import com.ozyern.exhale.constants.MiniPlayerHeight
import com.ozyern.exhale.constants.NavigationBarHeight
import com.ozyern.exhale.playback.queues.searchResultQueue
import com.ozyern.exhale.playback.queues.SearchQueueMode
import com.ozyern.exhale.constants.SearchQueueModeKey
import com.ozyern.exhale.ui.component.EmptyPlaceholder
import com.ozyern.exhale.ui.component.LocalMenuState
import com.ozyern.exhale.ui.component.LocalNavSearchState
import com.ozyern.exhale.ui.component.NavigationTitle
import com.ozyern.exhale.ui.component.YouTubeListItem
import com.ozyern.exhale.ui.component.HomeImageBackground
import com.ozyern.exhale.ui.component.hasCustomHomeBackground
import com.ozyern.exhale.ui.component.rememberAppBackgroundColor
import com.ozyern.exhale.ui.component.rememberHeroTint
import com.ozyern.exhale.ui.theme.AppleTokens
import com.ozyern.exhale.ui.theme.HeroTintedContent
import com.ozyern.exhale.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.ui.component.shimmer.ListItemPlaceHolder
import com.ozyern.exhale.ui.component.shimmer.ShimmerHost
import com.ozyern.exhale.ui.menu.YouTubeAlbumMenu
import com.ozyern.exhale.ui.menu.YouTubeArtistMenu
import com.ozyern.exhale.ui.menu.YouTubePlaylistMenu
import com.ozyern.exhale.ui.menu.YouTubeSongMenu
import com.ozyern.exhale.utils.listItemShape
import com.ozyern.exhale.viewmodels.OnlineSearchViewModel
import kotlinx.coroutines.launch
import java.net.URLDecoder
import com.ozyern.exhale.ui.utils.heroPullZoom
import com.ozyern.exhale.ui.utils.listOverscroll
import com.ozyern.exhale.ui.utils.rememberHeroZoom
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OnlineSearchResult(
    navController: NavController,
    viewModel: OnlineSearchViewModel = koinViewModel(),
    pureBlack: Boolean = false
) {
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val haptic = LocalHapticFeedback.current
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val coroutineScope = rememberCoroutineScope()
    val lazyListState = rememberLazyListState()

    // Pull-to-refresh only: no hero artwork here, so heroZoom.scale goes unread
    // and the modifier contributes just the rubber-band stretch.
    val heroZoom = rememberHeroZoom()

    // The nav bar owns the actual search text field/keyboard now (see
    // NavBarSearchInputBar in FloatingNavBar.kt) — this screen just reads the
    // live query to filter/display results.
    val navSearch = LocalNavSearchState.current

    // Deep-link safety net: if this screen was reached without going through
    // the nav bar's own field first (e.g. a direct navigate to search/{query}
    // from search history elsewhere), seed the shared query from the nav arg.
    val encodedQuery = navController.currentBackStackEntry?.arguments?.getString("query") ?: ""
    val decodedQuery = remember(encodedQuery) {
        try {
            URLDecoder.decode(encodedQuery, "UTF-8")
        } catch (e: Exception) {
            encodedQuery
        }
    }
    LaunchedEffect(decodedQuery) {
        if (navSearch.query.text != decodedQuery) {
            navSearch.onQueryChange(TextFieldValue(decodedQuery, TextRange(decodedQuery.length)))
        }
    }

    val scope by viewModel.scope.collectAsStateWithLifecycle()
    val results = viewModel.results
    val page = viewModel.pages[scope]
    val failed = viewModel.failed[scope] == true
    val isLoadingResults = !failed && when (scope) {
        SearchScope.ALL -> results == null
        SearchScope.LIBRARY -> false
        else -> page == null
    }

    LaunchedEffect(lazyListState) {
        snapshotFlow {
            lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }
        }.collect { shouldLoadMore ->
            if (!shouldLoadMore) return@collect
            viewModel.loadMore()
        }
    }

    // Sibling results let a song tap queue this result set instead of starting one-song radio.
    val searchedSongsTitle = stringResource(R.string.queue_searched_songs)
    val searchQueueMode by com.ozyern.exhale.utils.rememberEnumPreference(SearchQueueModeKey, SearchQueueMode.SONG_MIX)
    val showMenu: (YTItem) -> Unit = { item ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            menuState.show {
                when (item) {
                    is SongItem ->
                        YouTubeSongMenu(
                            song = item,
                            navController = navController,
                            onDismiss = menuState::dismiss,
                        )

                    is AlbumItem ->
                        YouTubeAlbumMenu(
                            albumItem = item,
                            navController = navController,
                            onDismiss = menuState::dismiss,
                        )

                    is ArtistItem ->
                        YouTubeArtistMenu(
                            artist = item,
                            onDismiss = menuState::dismiss,
                        )

                    is PlaylistItem ->
                        YouTubePlaylistMenu(
                            playlist = item,
                            coroutineScope = coroutineScope,
                            onDismiss = menuState::dismiss,
                        )
                }
            }
    }
    val open: (YTItem, List<YTItem>) -> Unit = { item, siblings ->
        when (item) {
            is SongItem -> {
                if (item.id == mediaMetadata?.id) {
                    playerConnection.togglePlayPause()
                } else {
                    playerConnection.playQueue(searchResultQueue(item, siblings, searchedSongsTitle, searchQueueMode))
                }
            }

            is AlbumItem -> navController.navigate(albumRoute(item.id, item.thumbnail))
            is ArtistItem -> navController.navigate(artistRoute(item.id, item.thumbnail))
            is PlaylistItem -> navController.navigate(onlinePlaylistRoute(item.id, item.title, item.thumbnail))
        }
    }
    val ytItemContent: @Composable LazyItemScope.(YTItem, Int, List<YTItem>) -> Unit = { item: YTItem, index: Int, siblings: List<YTItem> ->
        YouTubeListItem(
            item = item,
            isActive = when (item) {
                is SongItem -> mediaMetadata?.id == item.id
                is AlbumItem -> mediaMetadata?.album?.id == item.id
                else -> false
            },
            isPlaying = isPlaying,
            flat = true,
            shape = listItemShape(index, siblings.size),
            trailingContent = {
                IconButton(
                    onClick = { showMenu(item) },
                ) {
                    SymbolIcon(symbol = sf("ellipsis"), contentDescription = null)
                }
            },
            modifier =
            Modifier
                .combinedBounceClick(
                    onClick = { open(item, siblings) },
                    onLongClick = { showMenu(item) },
                )
                .animateItem(),
        )
    }

    // A scope still loading, or one without artwork, keeps the page the colour it was.
    val lead = if (scope == SearchScope.ALL) results?.top?.thumbnail else page?.items?.firstOrNull()?.thumbnail
    var heroUrl by remember { mutableStateOf(lead) }
    LaunchedEffect(lead) { if (lead != null) heroUrl = lead }
    // The colour the page really has behind its text, not the cover's own: a bright cover under the shade,
    // or one Doomsday's ground hides altogether, would ask for black type on a dark page.
    val heroTint = rememberHeroTint(heroUrl)
    val pageColor = rememberAppBackgroundColor(AppTheme.colorScheme.background)
    val tint = if (hasCustomHomeBackground() || (com.ozyern.exhale.ui.theme.LocalSignature.current != null) || heroUrl == null) pageColor else shadedHero(heroTint, pageColor)

    // The suggestions/"hint" overlay below (shown while re-typing on this results
    // page) tints from the app's home background image, not this page's own
    // search-result hero — matching the initial SearchScreen's header tint.
    val hintTint = rememberAppBackgroundColor(AppTheme.colorScheme.background)
    val hintOnTint = AppleTokens.onColor(hintTint)

    val heroBackdrop = rememberLayerBackdrop()

    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppTheme.colorScheme.background)
    ) {
        if (hasCustomHomeBackground()) {
            // Matches Home/Library: the user's own picture, not this screen's
            // auto-generated hero blur, once a custom background is set.
            HomeImageBackground(withGradient = true)
        } else {
            // Blurred hero artwork background with smooth unified tone, or Doomsday's own ground
            if ((com.ozyern.exhale.ui.theme.LocalSignature.current != null)) {
                SignatureGround(AppTheme.colorScheme.background)
            } else if (heroUrl != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(heroUrl)
                        .size(544, 544)
                        .allowHardware(false)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        // Bake the blur once: HWUI re-runs a RenderEffect whenever the clip
                        // it is drawn under changes, and with glass on this backdrop is
                        // drawn under two (screen + glass capture) every frame.
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .blur(120.dp)
                        .graphicsLayer { alpha = HeroStrength }
                )
            }
            // Smooth uniform dark overlay for clean contrast across entire screen
            if (!(com.ozyern.exhale.ui.theme.LocalSignature.current != null)) Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = HeroShade))
            )
        }

      HeroTintedContent(tint = tint, backdrop = heroBackdrop) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(appTopBarWindowInsets())
        ) {
            // Search input is owned by the persistent floating nav bar.

            Box(modifier = Modifier.weight(1f)) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // No opaque wrapper, no Material chip fills — just the row over
                    // the screen's own blurred hero backdrop, tinted to match.
                    AppleScopePills(
                        pills = listOf(
                            SearchScope.ALL to stringResource(R.string.filter_all),
                            SearchScope.SONGS to stringResource(R.string.filter_songs),
                            SearchScope.ALBUMS to stringResource(R.string.filter_albums),
                            SearchScope.ARTISTS to stringResource(R.string.filter_artists),
                            SearchScope.PLAYLISTS to stringResource(R.string.filter_playlists),
                            SearchScope.LIBRARY to stringResource(R.string.filter_library),
                            SearchScope.VIDEOS to stringResource(R.string.filter_videos),
                        ),
                        selected = scope,
                        onSelect = {
                            viewModel.scope.value = it
                            coroutineScope.launch {
                                lazyListState.animateScrollToItem(0)
                            }
                        },
                    )

                    if (scope == SearchScope.LIBRARY) {
                        LocalSearchScreen(
                            query = viewModel.query,
                            navController = navController,
                            onDismiss = {},
                            pureBlack = pureBlack,
                            embedded = true,
                        )
                    } else LazyColumn(
                        state = lazyListState,
                        overscrollEffect = heroZoom.listOverscroll(),
                        contentPadding = WindowInsets.systemBars.only(WindowInsetsSides.Bottom).asPaddingValues(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heroPullZoom(heroZoom)
                    ) {
                        if (scope == SearchScope.ALL) {
                            results?.let { found ->
                                found.top?.let { top ->
                                    item(key = "top_result", contentType = "top_result") {
                                        Column(Modifier.animateItem()) {
                                            NavigationTitle(title = stringResource(R.string.top_result))
                                            SearchTopResult(
                                                item = top,
                                                playing = isPlaying && top.id == mediaMetadata?.id,
                                                onOpen = { open(top, listOf(top) + found.songs) },
                                                onMenu = { showMenu(top) },
                                            )
                                        }
                                    }
                                }
                                librarySongs(found.library, navController, isPlaying, mediaMetadata?.id)
                                listOf(
                                    R.string.filter_songs to found.songs,
                                    R.string.filter_artists to found.artists,
                                    R.string.filter_albums to found.albums,
                                    R.string.filter_playlists to found.playlists,
                                    R.string.filter_videos to found.videos,
                                ).forEach { (title, items) ->
                                    if (items.isEmpty()) return@forEach
                                    item(key = "title_$title", contentType = "title") {
                                        NavigationTitle(title = stringResource(title), modifier = Modifier.animateItem())
                                    }
                                    itemsIndexed(
                                        items = items,
                                        key = { _, item -> "${title}_${item.id}" },
                                        contentType = { _, _ -> "yt_item_row" },
                                    ) { index, item ->
                                        ytItemContent(item, index, items)
                                    }
                                }
                            }
                        } else {
                            val items = page?.items.orEmpty()
                            itemsIndexed(
                                items = items,
                                key = { _, it -> "filtered_${it.id}" },
                                contentType = { _, _ -> "yt_item_row" },
                            ) { index, item ->
                                ytItemContent(item, index, items)
                            }

                            if (page?.continuation != null) {
                                item(key = "loading") {
                                    ShimmerHost {
                                        repeat(3) {
                                            ListItemPlaceHolder()
                                        }
                                    }
                                }
                            }
                        }

                        val nothing = if (scope == SearchScope.ALL) results?.isEmpty == true else page?.items?.isEmpty() == true
                        if (failed || nothing) {
                            item(key = "empty") {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.fillMaxWidth().padding(top = 100.dp),
                                ) {
                                    EmptyPlaceholder(
                                        icon = R.drawable.search,
                                        text = stringResource(if (failed) R.string.search_unreachable else R.string.no_results_found),
                                    )
                                    if (failed) {
                                        TextButton(onClick = viewModel::refresh) { Text(stringResource(R.string.retry)) }
                                    }
                                }
                            }
                        }

                        if (isLoadingResults) {
                            item {
                                ShimmerHost {
                                    repeat(8) {
                                        ListItemPlaceHolder()
                                    }
                                }
                            }
                        }

                        item(key = "bottom_spacer") {
                            Spacer(modifier = Modifier.height(MiniPlayerHeight + MiniPlayerBottomSpacing + NavigationBarHeight + 50.dp))
                        }
                    }
                }
                if (navSearch.keyboardActive) {
                    // This search overlay covers the results list, so give it an opaque background.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(hintTint)
                    ) {
                        HomeImageBackground()
                        OnlineSearchScreen(
                            query = navSearch.query.text,
                            onQueryChange = navSearch.onQueryChange,
                            navController = navController,
                            onSearch = navSearch.onSubmit,
                            onDismiss = navSearch.onCloseKeyboard,
                            pureBlack = pureBlack,
                            contentColor = hintOnTint,
                        )
                    }
                }
            }
        }
      }
    }
}


/** The user's own copies of what was searched for. */
private fun LazyListScope.librarySongs(
    songs: List<Song>,
    navController: NavController,
    isPlaying: Boolean,
    playingId: String?,
) {
    if (songs.isEmpty()) return
    item(key = "title_library", contentType = "title") {
        NavigationTitle(title = stringResource(R.string.from_your_library), modifier = Modifier.animateItem())
    }
    itemsIndexed(songs, key = { _, song -> "library_${song.id}" }, contentType = { _, _ -> "library_row" }) { index, song ->
        val menuState = LocalMenuState.current
        val playerConnection = LocalPlayerConnection.current
        val queueTitle = stringResource(R.string.from_your_library)
        val showMenu = {
            menuState.show { SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss) }
        }
        SongListItem(
            song = song,
            isActive = song.id == playingId,
            isPlaying = isPlaying,
            flat = true,
            shape = listItemShape(index, songs.size),
            trailingContent = {
                IconButton(onClick = showMenu) { SymbolIcon(symbol = sf("ellipsis"), contentDescription = stringResource(R.string.more_options)) }
            },
            modifier = Modifier
                .combinedBounceClick(
                    onClick = {
                        if (song.id == playingId) {
                            playerConnection?.togglePlayPause()
                        } else {
                            playerConnection?.playQueue(ListQueue(title = queueTitle, items = songs.map { it.toMediaItem() }, startIndex = index))
                        }
                    },
                    onLongClick = showMenu,
                )
                .animateItem(),
        )
    }
}

private const val HeroStrength = 0.55f
private const val HeroShade = 0.45f

/** What is left of a cover's colour on this page: part of it over [page], under the shade. */
internal fun shadedHero(hero: Color, page: Color): Color =
    Color.Black.copy(alpha = HeroShade).compositeOver(hero.copy(alpha = HeroStrength).compositeOver(page))
