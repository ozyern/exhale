@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.desktop.data.CatalogueResults
import com.ozyern.exhale.desktop.data.CatalogueSearch
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.data.LyricSearch
import com.ozyern.exhale.desktop.data.MusicLinks
import com.ozyern.exhale.desktop.data.SearchSuggestion
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.JioSaavn
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.player.SaavnStreams
import com.ozyern.exhale.desktop.player.TrackMatch
import com.ozyern.exhale.desktop.ui.CardShelf
import com.ozyern.exhale.desktop.ui.ItemCard
import com.ozyern.exhale.desktop.ui.LocalNavigator
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.OptionsIcons
import com.ozyern.exhale.desktop.ui.OptionsMenu
import com.ozyern.exhale.desktop.ui.OptionsMenuRow
import com.ozyern.exhale.desktop.ui.PlayDisc
import com.ozyern.exhale.desktop.ui.SongRow
import com.ozyern.exhale.desktop.ui.feedIntro
import com.ozyern.exhale.desktop.ui.glass.FixedGlass
import com.ozyern.exhale.desktop.ui.glass.GlassChip
import com.ozyern.exhale.desktop.ui.glass.GlassChipRow
import com.ozyern.exhale.desktop.ui.glass.LocalPageBackdrop
import com.ozyern.exhale.desktop.ui.glass.glassPlate
import com.ozyern.exhale.desktop.ui.glass.liquidGlass
import com.ozyern.exhale.desktop.ui.glass.recordBackdrop
import com.ozyern.exhale.desktop.ui.glass.specularRim
import com.ozyern.exhale.desktop.ui.glass.topEdgeBlur
import com.ozyern.exhale.desktop.ui.home.ChromeInsets
import com.ozyern.exhale.desktop.ui.playNow
import com.ozyern.exhale.desktop.ui.pressScale
import com.ozyern.exhale.desktop.ui.rememberItemOpener
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.desktop.ui.shell.LocalTitleBarHeight
import com.ozyern.exhale.desktop.ui.subtitle
import com.ozyern.exhale.desktop.ui.typingField
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem
import com.ozyern.exhale.innertube.models.filterExplicit
import com.ozyern.exhale.innertube.models.filterVideo
import com.ozyern.exhale.innertube.pages.MoodAndGenres
import com.ozyern.exhale.search.SearchText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Whether what was typed is a song's title. Any three words look like a lyric, and Genius will always
 * find them in somebody's song, so "last one standing" came back as Bom Diggy Diggy and Dynamite.
 */
internal fun queryNamesASong(query: String, titles: List<String>): Boolean {
    val typed = TrackMatch.normalize(query)
    if (typed.isEmpty()) return false
    return titles.any { title -> " ${TrackMatch.normalize(title)} ".contains(" $typed ") }
}

/**
 * Whether a song's own title answers the query: every word typed is in the title. A match on the
 * artist's name alone (a band called Fruitcake for "fruitcake") doesn't count.
 */
internal fun songTitleAnswers(query: String, title: String): Boolean {
    val typed = TrackMatch.normalize(query).split(' ').filter { it.isNotEmpty() }
    if (typed.isEmpty()) return false
    val words = TrackMatch.normalize(title).split(' ').toSet()
    return typed.all { it in words }
}

/** YouTube Music's own result filters, plus All (its summary page). */
enum class SearchTab(val label: String, val filter: YouTube.SearchFilter?) {
    All("All", null),
    Songs("Songs", YouTube.SearchFilter.FILTER_SONG),
    Artists("Artists", YouTube.SearchFilter.FILTER_ARTIST),
    Albums("Albums", YouTube.SearchFilter.FILTER_ALBUM),
    Playlists("Playlists", YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST),
    Videos("Videos", YouTube.SearchFilter.FILTER_VIDEO),
}

/** Where a search looks: a catalogue or your own library. */
enum class SearchScope(val label: String, val placeholder: String) {
    // The field says what it can find; the buttons beside it say where it looks.
    Catalog("YouTube Music", "Artists, Songs, Lyrics, and More"),
    Saavn("JioSaavn", "Songs, Albums and Artists on JioSaavn"),
    Library("Library", "Search Your Library"),
}

/** State behind the Search tab: recent searches, live suggestions while typing, results per filter on Enter. */
class SearchModel(private val scope: CoroutineScope) {
    var query by mutableStateOf("")
        private set

    /** The catalogue, or your library (favourites and what you've played), searched as you type. */
    var where by mutableStateOf(SearchScope.Catalog)
    var suggestions by mutableStateOf<List<SearchSuggestion>>(emptyList())
        private set
    /** The query the results belong to; results are stale once the text moves on from it. */
    var searchedQuery by mutableStateOf<String?>(null)
        private set
    var tab by mutableStateOf(SearchTab.All)
        private set
    var results by mutableStateOf<CatalogueResults?>(null)
        private set
    var items by mutableStateOf<List<YTItem>>(emptyList())
        private set
    var searching by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var suggestJob: Job? = null
    private var searchJob: Job? = null
    private var aheadJob: Job? = null
    private val pages = CatalogueSearch.pages
    private val filtered = CatalogueSearch.filtered

    /** Results stay up while the field changes, until the next ones replace them. */
    val showingResults: Boolean
        get() = searchedQuery != null && query.isNotBlank()


    fun updateQuery(value: String) {
        query = value
        suggestJob?.cancel()
        val q = value.trim()
        // The library is searched locally and JioSaavn by its own results, with nothing to ask YouTube.
        if (q.isEmpty() || where != SearchScope.Catalog) {
            suggestions = emptyList()
            return
        }
        suggestJob = scope.launch {
            // One pause in the typing asks for both: the words it may become, and what it already finds.
            delay(TypingPauseMs)
            launch {
                withContext(Dispatchers.IO) { YouTube.searchSuggestions(q) }.onSuccess { suggestions = SearchSuggestion.from(q, it) }
            }
            if (q.length >= 2 && searchedQuery != q) {
                searchedQuery = q
                run(q)
            }
        }
    }

    fun search(text: String = query) {
        val q = text.trim()
        if (q.isEmpty()) return
        query = text
        if (where != SearchScope.Catalog) {
            DesktopPrefs.recordSearch(q)
            return
        }
        suggestJob?.cancel()
        suggestions = emptyList()
        searchedQuery = q
        DesktopPrefs.recordSearch(q)
        run(q)
    }

    fun selectWhere(value: SearchScope) {
        if (value == where) return
        where = value
        // Back to the catalogue with words already typed: look them up there.
        searchedQuery = null
        if (value == SearchScope.Catalog) updateQuery(query)
    }

    fun selectTab(value: SearchTab) {
        if (value == tab) return
        tab = value
        searchedQuery?.let(::run)
    }

    private fun run(q: String) {
        searchJob?.cancel()
        aheadJob?.cancel()
        error = null
        val filter = tab.filter
        val key = keyFor(q, tab)
        if (filter == null) {
            pages[key]?.let {
                results = it
                searching = false
                fetchAhead(q)
                return
            }
        } else {
            filtered[key]?.let {
                items = it
                searching = false
                return
            }
            // The last tab's list has nothing to do with this one.
            items = emptyList()
        }
        searching = true
        searchJob = scope.launch {
            when {
                filter != null ->
                    list(q, filter)
                        .onSuccess { items = it; filtered[key] = it }
                        .onFailure { if (it is CancellationException) throw it else error = it.message ?: "Search failed" }
                MusicLinks.isLink(q) -> {
                    // A Spotify, Apple Music, Deezer, Tidal, SoundCloud or YouTube link: the same song
                    // or album here on top, and the ordinary results for it underneath.
                    val found = MusicLinks.resolve(q)
                    if (found == null) {
                        error = "Couldn't find the music in that link here."
                    } else {
                        val by = when (found) {
                            is SongItem -> found.artists.joinToString(" ") { it.name }
                            is AlbumItem -> found.artists?.joinToString(" ") { it.name }.orEmpty()
                            else -> ""
                        }
                        collect("${found.title} $by".trim()) { show(key, it.ledBy(found)) }
                    }
                }
                else -> {
                    // A line of a song ("his palms are sweaty") is asked of Genius as well: the
                    // catalogue reads titles and turns up nothing much for it.
                    val lyrics = if (LyricSearch.looksLikeLyrics(q)) {
                        async { runCatching { LyricSearch.search(q) }.getOrDefault(emptyList()).map { it.song } }
                    } else {
                        null
                    }
                    collect(q) { show(key, it) }
                    val matches = lyrics?.await().orEmpty()
                    val page = pages[key] ?: CatalogueResults()
                    // Words that are a song's own title are that song, however much they read like a lyric.
                    if (matches.isNotEmpty() && !queryNamesASong(q, (listOfNotNull(page.top) + page.songs).map { it.title })) {
                        error = null
                        show(key, page.ledBy(matches.first()).copy(fromLyrics = matches.drop(1)))
                    }
                }
            }
            searching = false
            if (filter == null && error == null) fetchAhead(q)
        }
    }

    private fun keyFor(q: String, tab: SearchTab) = "${CatalogueSearch.keyFor(q)}|${tab.name}"

    private suspend fun list(q: String, filter: YouTube.SearchFilter): Result<List<YTItem>> = withContext(Dispatchers.IO) {
        YouTube.search(q, filter).map { result ->
            CatalogueSearch.fold(q, result.items.filterExplicit(DesktopPrefs.hideExplicit).filterVideo(DesktopPrefs.hideVideos))
        }
    }

    /** The other tabs, one after another once the page has been looked at for a moment, so opening one is instant. */
    private fun fetchAhead(q: String) {
        aheadJob = scope.launch {
            delay(FetchAheadMs)
            for (next in SearchTab.entries) {
                val filter = next.filter ?: continue
                val key = keyFor(q, next)
                if (filtered[key] == null) list(q, filter).onSuccess { filtered[key] = it }
            }
        }
    }

    private suspend fun collect(q: String, onPage: (CatalogueResults) -> Unit) {
        CatalogueSearch.search(q)
            .catch { if (it is CancellationException) throw it else error = it.message ?: "Search failed" }
            .collect { onPage(it) }
    }

    private fun show(key: String, page: CatalogueResults) {
        pages[key] = page
        results = page
        searching = false
    }

    /** [lead] on top, and what was there first among its own kind. */
    private fun CatalogueResults.ledBy(lead: YTItem): CatalogueResults {
        val displaced = top?.takeIf { it.id != lead.id }
        return copy(
            top = lead,
            songs = (listOfNotNull(displaced as? SongItem) + songs).filter { it.id != lead.id }.distinctBy { it.id },
            artists = if (displaced is ArtistItem) listOf(displaced) + artists else artists,
            albums = if (displaced is AlbumItem) listOf(displaced) + albums else albums,
        )
    }

    fun clear() {
        suggestJob?.cancel()
        searchJob?.cancel()
        aheadJob?.cancel()
        query = ""
        suggestions = emptyList()
        searchedQuery = null
        results = null
        items = emptyList()
        searching = false
        error = null
    }
}

private const val TypingPauseMs = 240L
private const val FetchAheadMs = 900L

private enum class SearchMode { Recent, Suggest, Results, Library, Saavn }

/**
 * The Search tab, laid out across the whole width: recent searches as pills, suggestions in columns,
 * and results the way the reference design sets them — a big top result beside the best songs, then a shelf for
 * each kind of thing found — with YouTube Music's filters along the top.
 */
@Composable
fun SearchScreen(model: SearchModel, player: DesktopPlayer, state: PlayerState, insets: ChromeInsets, showField: Boolean = true) {
    val history by DesktopPrefs.searchHistory.collectAsState()
    val focus = remember { FocusRequester() }
    var fieldFocused by remember { mutableStateOf(false) }
    // The field takes the keyboard on arrival, so you can type straight away.
    LaunchedEffect(showField) { if (showField) runCatching { focus.requestFocus() } }
    val start = insets.start + 20.dp
    val library = model.where == SearchScope.Library
    val saavn = model.where == SearchScope.Saavn

    val mode = when {
        library -> SearchMode.Library
        saavn -> SearchMode.Saavn
        model.showingResults -> SearchMode.Results
        model.query.isNotBlank() -> SearchMode.Suggest
        else -> SearchMode.Recent
    }
    // What scrolls, for the toolbar over it to blur.
    val rows = rememberLayerBackdrop()
    val density = LocalDensity.current
    var toolbar by remember { mutableStateOf(ToolbarHeight + ChipsHeight + 28.dp) }

    // How far what is on the page has gone under the toolbar.
    val scrolled = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(mode, model.tab, model.searchedQuery) { scrolled.value = 0f }
    val watch = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                scrolled.value = if (available.y > 0f) 0f else (scrolled.value - consumed.y).coerceAtLeast(0f)
                return Offset.Zero
            }
        }
    }

    Box(Modifier.fillMaxSize().nestedScroll(watch)) {
        val padding = PaddingValues(start = start, end = 36.dp, top = toolbar + 6.dp, bottom = insets.bottom + 16.dp)
        AnimatedContent(
            targetState = if (mode == SearchMode.Results) "results:${model.tab.name}" else mode.name,
            transitionSpec = { (fadeIn(tween(200)) + slideInVertically(spring(dampingRatio = 1f, stiffness = 500f)) { it / 40 }) togetherWith fadeOut(tween(110)) },
            modifier = Modifier.fillMaxSize().recordBackdrop(rows),
            label = "search_mode",
        ) { target ->
            when {
                target == SearchMode.Library.name -> LibraryResults(model.query, player, state, padding)
                target == SearchMode.Saavn.name -> SaavnResults(model.query, player, state, padding)
                target == SearchMode.Recent.name -> BrowseCategories(padding)
                target == SearchMode.Suggest.name -> Suggestions(model.suggestions, model.query, padding, onPick = { model.search(it.query) })
                // Live results keep the last ones up while the next arrive; a spinner only when there are none.
                model.searching && (if (model.tab == SearchTab.All) model.results == null else model.items.isEmpty()) ->
                    Box(Modifier.fillMaxSize().padding(padding).padding(top = 40.dp), contentAlignment = Alignment.TopCenter) { CircularProgressIndicator() }
                model.error != null -> Hint(model.error!!, Modifier.padding(padding))
                model.tab == SearchTab.All -> AllResults(model.results, model.searchedQuery.orEmpty(), player, state, padding, onScope = model::selectTab)
                else -> FilteredResults(model.tab, model.items, model.searchedQuery.orEmpty(), player, state, padding)
            }
        }

        FixedGlass {
        Box(Modifier.fillMaxWidth().onSizeChanged { toolbar = with(density) { it.height.toDp() } }) {
        ToolbarGround(rows, { (scrolled.value / with(density) { 28.dp.toPx() }).coerceIn(0f, 1f) }, Modifier.matchParentSize())
        Column(Modifier.fillMaxWidth().padding(start = start, end = 36.dp, top = 6.dp, bottom = 12.dp)) {
        if (showField) {
            SearchHead(model, history, focus, onFocus = { fieldFocused = it })
        }
        if (mode == SearchMode.Results) {
            Spacer(Modifier.height(12.dp))
            GlassChipRow {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchTab.entries.forEach { tab -> GlassChip(tab.label, selected = tab == model.tab) { model.selectTab(tab) } }
                    GlassChip("Library", selected = false) { model.selectWhere(SearchScope.Library) }
                }
            }
            // Gone once a search is chosen; while typing they say what the words may become.
            if (fieldFocused && model.suggestions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                SuggestionPills(model.suggestions) { model.search(it.query) }
            }
        }
        }
        }
        }
    }
}

/**
 * The toolbar, and your recent searches poured out of its field while it is empty: only once you click into it,
 * rather than covering the categories every time Search opens.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SearchHead(model: SearchModel, history: List<String>, focus: FocusRequester, onFocus: (Boolean) -> Unit, onPick: (String) -> Unit = model::search) {
    var focused by remember { mutableStateOf(false) }
    var clickedIn by remember { mutableStateOf(false) }
    Box(Modifier.onPointerEvent(PointerEventType.Press) { clickedIn = true }) {
        SearchToolbar(
            model,
            focus,
            onFocus = {
                focused = it
                if (!it) clickedIn = false
                onFocus(it)
            },
        )
        Box(Modifier.align(Alignment.CenterStart).size(FieldWidth, ToolbarHeight)) {
            OptionsMenu(
                expanded = focused && clickedIn && model.query.isEmpty() && history.isNotEmpty(),
                onDismiss = { clickedIn = false },
                width = FieldWidth,
                below = true,
            ) {
                RecentSearches(
                    history,
                    onPick = {
                        clickedIn = false
                        onPick(it)
                    },
                )
            }
        }
    }
}

private val ToolbarHeight = 36.dp
private val ChipsHeight = 32.dp
private val FieldWidth = 420.dp

/** Under the toolbar: results that pass beneath are blurred and sink into the page's own ground, up to the top of the window. */
@Composable
private fun ToolbarGround(rows: LayerBackdrop, shown: () -> Float, modifier: Modifier) {
    val ground = MaterialTheme.colorScheme.background
    val caption = LocalTitleBarHeight.current
    val visible by remember { derivedStateOf { shown() > 0f } }
    if (!visible) return
    Box(modifier.graphicsLayer { alpha = shown() }) {
        Box(Modifier.matchParentSize().topEdgeBlur(rows, blurRadius = 14.dp))
        Box(
            Modifier.matchParentSize().drawBehind {
                val above = caption.toPx()
                drawRect(
                    Brush.verticalGradient(0f to ground.copy(alpha = 0.90f), 0.75f to ground.copy(alpha = 0.66f), 1f to Color.Transparent, startY = -above, endY = size.height),
                    Offset(0f, -above),
                    Size(size.width, size.height + above),
                )
            },
        )
    }
}

/**
 * The toolbar over Search: the field over the first column, a capsule of glass with the scope as its
 * placeholder, ringed in red while you type; and at the far edge the buttons that pick where it looks.
 */
@Composable
private fun SearchToolbar(model: SearchModel, focus: FocusRequester, onFocus: (Boolean) -> Unit) {
    Box(Modifier.fillMaxWidth().height(ToolbarHeight)) {
        SearchField(
            query = model.query,
            placeholder = model.where.placeholder,
            onChange = model::updateQuery,
            onSearch = { model.search() },
            onClear = model::clear,
            focus = focus,
            onFocus = onFocus,
            modifier = Modifier.align(Alignment.CenterStart).width(FieldWidth),
        )
        ScopeButtons(model.where, onSelect = model::selectWhere, modifier = Modifier.align(Alignment.CenterEnd))
    }
}

/** The scope buttons: small capsules, the chosen one on a grey plate, the rest plain text. */
@Composable
private fun ScopeButtons(selected: SearchScope, onSelect: (SearchScope) -> Unit, modifier: Modifier = Modifier) {
    val ink = Color.White
    Row(
        modifier
            .height(ToolbarHeight - 2.dp)
            .clip(CircleShape)
            .background(ink.copy(alpha = 0.06f))
            .border(0.75.dp, ink.copy(alpha = 0.08f), CircleShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchScope.entries.forEach { scope ->
            val on = scope == selected
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            val fill by animateFloatAsState(if (on) 0.16f else if (hovered) 0.07f else 0f, tween(120), label = "scope_fill")
            Text(
                scope.label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = ink.copy(alpha = if (on) 1f else 0.72f),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(ink.copy(alpha = fill))
                    .hoverable(interaction)
                    .clickable(interactionSource = interaction, indication = null) { onSelect(scope) }
                    .padding(horizontal = 11.dp, vertical = 5.dp),
            )
        }
    }
}

/**
 * Leaves the keyboard with the field when this is pressed. A row that took it closed the panel it is on, which
 * was gone before the button came up again.
 */
internal fun Modifier.keepsTyping(): Modifier = focusProperties { canFocus = false }

/** Recent searches, newest first, each with its own way out, and Clear at the foot. */
@Composable
private fun RecentSearches(history: List<String>, onPick: (String) -> Unit) {
    Column(Modifier.padding(horizontal = 8.dp)) {
        Text(
            "Recently Searched",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp),
        )
        history.take(8).forEach { q -> RecentRow(q, onClick = { onPick(q) }, onRemove = { DesktopPrefs.removeSearch(q) }) }
        Text(
            "Clear Recent Searches",
            fontSize = 12.5.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .clip(RoundedCornerShape(8.dp))
                .keepsTyping()
                .clickable { DesktopPrefs.clearSearchHistory() }
                .padding(horizontal = 10.dp, vertical = 7.dp),
        )
    }
}

/**
 * Searching your library: favourites and what you've played, matched on title, artist and album as
 * you type. Nothing leaves the PC.
 */
@Composable
private fun LibraryResults(query: String, player: DesktopPlayer, state: PlayerState, padding: PaddingValues) {
    val favorites by DesktopPrefs.favorites.collectAsState()
    val history by DesktopPrefs.history.collectAsState()
    val q = query.trim()
    val found by produceState<List<SongItem>?>(null, q, favorites, history) {
        value = withContext(Dispatchers.Default) { if (q.isEmpty()) (favorites + history).distinctBy { it.id } else CatalogueSearch.library(q, limit = 200) }
    }
    val songs = found ?: return
    if (songs.isEmpty()) {
        Hint(if (q.isEmpty()) "Songs you favourite or play show up here." else "Nothing in your library matches “$q”.", Modifier.padding(padding))
        return
    }
    LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
        item(key = "library-h") { ResultsHeader(if (q.isEmpty()) "Your Library" else "Songs") }
        itemsIndexed(songs, key = { _, song -> "library:${song.id}" }) { i, song ->
            SongRow(song, isActive = song.id == state.current?.id, onClick = { player.play(songs, i) }, player = player)
        }
    }
}

/**
 * Searching JioSaavn: its songs play from JioSaavn itself (`saavn:` ids), and an album, playlist or
 * artist plays its songs from the top. Asked once typing pauses; a failed search says so and keeps the
 * last results.
 */
@Composable
private fun SaavnResults(query: String, player: DesktopPlayer, state: PlayerState, padding: PaddingValues) {
    val q = query.trim()
    var results by remember { mutableStateOf<JioSaavn.SearchResults?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(q) {
        if (q.length < 2) {
            results = null
            return@LaunchedEffect
        }
        delay(300)
        loading = true
        runCatching { JioSaavn.search(q) }
            .onSuccess { results = it; failed = null }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; failed = "JioSaavn didn't answer. Check your connection and try again." }
        loading = false
    }
    val found = results
    when {
        q.length < 2 -> { Hint("Search JioSaavn's catalogue. Its songs stream at up to 320 kbps AAC.", Modifier.padding(padding)); return }
        found == null && loading -> { Box(Modifier.fillMaxSize().padding(padding).padding(top = 40.dp), contentAlignment = Alignment.TopCenter) { CircularProgressIndicator() }; return }
        found == null -> { Hint(failed ?: "Nothing on JioSaavn matches “$q”.", Modifier.padding(padding)); return }
    }
    val songs = remember(found) { found.songs.filter { !(DesktopPrefs.hideExplicit && it.explicit) }.map(SaavnStreams::songFor).let { CatalogueSearch.fold(q, it).filterIsInstance<SongItem>() } }
    fun withSongs(load: suspend () -> List<JioSaavn.Song>, use: (List<SongItem>) -> Unit) {
        scope.launch {
            runCatching { load() }
                .onSuccess { list -> list.map(SaavnStreams::songFor).takeIf { it.isNotEmpty() }?.let(use) }
                .onFailure { println("Exhale saavn: couldn't open that (${it.message})") }
        }
    }
    val intro = rememberIntro(found)
    fun act(load: suspend () -> List<JioSaavn.Song>, use: (List<SongItem>) -> Unit): () -> Unit = { withSongs(load, use) }
    val albumSongs: (JioSaavn.Album) -> suspend () -> List<JioSaavn.Song> = { album -> { JioSaavn.album(album.id)?.songs.orEmpty() } }
    // Typing a record's name means the record; anything else means its best song.
    val album = found.albums.firstOrNull { SearchText.coreTitle(it.title) == SearchText.normalize(q) }
    val best = songs.firstOrNull()
    LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
        failed?.let { item(key = "saavn-error") { Hint(it) } }
        item(key = "saavn-top") {
            val lead: Found? = when {
                album != null -> Found(
                    "Album", album.title, listOfNotNull(album.artists, album.year).joinToString(" · "), album.image, round = false, playing = false,
                    open = act(albumSongs(album)) { player.play(it, 0) }, play = act(albumSongs(album)) { player.play(it, 0) },
                    shuffle = act(albumSongs(album)) { player.play(it.shuffled(), 0) }, queue = act(albumSongs(album)) { player.addToQueue(it) },
                )
                best != null -> Found(
                    "Song", best.title, best.artists.joinToString { it.name }, best.thumbnail, round = false, playing = best.id == state.current?.id && state.isPlaying,
                    open = { player.play(songs, 0) }, play = { if (best.id == state.current?.id) player.togglePlayPause() else player.play(songs, 0) },
                    shuffle = { player.play(songs.shuffled(), 0) }, queue = { player.addToQueue(best) },
                )
                else -> null
            }
            val beside = if (album == null) songs.drop(1) else songs
            BesideOrBelow(
                Modifier.feedIntro(0f, intro),
                lead = lead?.let { { TopResult(it) { shown, dismiss -> SaavnMenu(shown, dismiss, it) } } },
                songs = beside,
                onMore = null,
                onPlayAll = { player.play(songs, 0) },
            ) { song -> ResultRow(song, state, player) { player.play(songs, songs.indexOf(song)) } }
        }
        fun <T> shelf(title: String, items: List<T>, order: Float, card: @Composable (T, Dp) -> Unit) {
            if (items.isEmpty()) return
            item(key = "saavn:$title") {
                CardShelf(title, items, key = { i, _ -> i }, modifier = Modifier.padding(top = 26.dp).feedIntro(order, intro), content = card)
            }
        }
        shelf("Albums", found.albums, 1f) { it, width ->
            SaavnCard(it.title, listOfNotNull(it.artists, it.year).joinToString(" · "), it.image, width, player) { use -> withSongs(albumSongs(it), use) }
        }
        shelf("Artists", found.artists, 2f) { it, width ->
            SaavnCard(it.name, "Top songs", it.image, width, player, round = true) { use -> withSongs({ JioSaavn.artistTopSongs(it.id) }, use) }
        }
        shelf("Playlists", found.playlists, 3f) { it, width ->
            SaavnCard(it.title, it.subtitle, it.image, width, player) { use -> withSongs({ JioSaavn.playlist(it.id)?.songs.orEmpty() }, use) }
        }
    }
}

@Composable
private fun SaavnMenu(expanded: Boolean, onDismiss: () -> Unit, found: Found) {
    OptionsMenu(expanded = expanded, onDismiss = onDismiss) {
        OptionsMenuRow("Play", OptionsIcons.Play) { found.play(); onDismiss() }
        OptionsMenuRow("Shuffle", OptionsIcons.Shuffle) { found.shuffle(); onDismiss() }
        OptionsMenuRow("Add to queue", OptionsIcons.Queue) { found.queue(); onDismiss() }
    }
}

/** An album, playlist or artist on JioSaavn. [withSongs] loads what is in it and hands the songs over. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SaavnCard(title: String, subtitle: String, image: String?, width: Dp, player: DesktopPlayer, round: Boolean = false, withSongs: ((List<SongItem>) -> Unit) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, hovered, pressedScale = 0.96f, hoverScale = 1.02f)
    val shape = if (round) CircleShape else RoundedCornerShape(LocalSettings.current.artworkCorner.dp)
    val align = if (round) TextAlign.Center else TextAlign.Start
    Column(
        Modifier
            .width(width)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .hoverable(interaction)
            .onPointerEvent(PointerEventType.Press) { if (it.buttons.isSecondaryPressed) menu = true }
            .clickable(interactionSource = interaction, indication = null) { withSongs { player.play(it, 0) } },
    ) {
        Box(Modifier.size(width).clip(shape).background(Color.White.copy(alpha = 0.06f)).specularRim(shape, if (hovered) 0.95f else 0.42f)) {
            AsyncImage(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (hovered) PlayDisc(playing = false, modifier = Modifier.align(if (round) Alignment.Center else Alignment.BottomEnd).padding(10.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(title, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
        Text(subtitle, fontSize = 13.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
        OptionsMenu(expanded = menu, onDismiss = { menu = false }) {
            fun act(use: (List<SongItem>) -> Unit): () -> Unit = {
                withSongs(use)
                menu = false
            }
            OptionsMenuRow("Play", OptionsIcons.Play, onClick = act { player.play(it, 0) })
            OptionsMenuRow("Shuffle", OptionsIcons.Shuffle, onClick = act { player.play(it.shuffled(), 0) })
            OptionsMenuRow("Play next", OptionsIcons.PlayNext, onClick = act { player.playNext(it) })
            OptionsMenuRow("Add to queue", OptionsIcons.Queue, onClick = act { player.addToQueue(it) })
        }
    }
}

/**
 * Search before anything is typed: Browse Categories — every
 * mood and genre as a wide tile of a photo washed in its colour, five across, FLAC first.
 */
@Composable
private fun BrowseCategories(padding: PaddingValues) {
    val navigator = LocalNavigator.current
    val groups by produceState(CategoryArt.groups) {
        if (value == null) value = withContext(Dispatchers.IO) { YouTube.moodAndGenres().getOrNull() }.orEmpty().also { CategoryArt.groups = it }
    }
    val categories = remember(groups) { groups.orEmpty().flatMap { it.items }.distinctBy { it.title } }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(176.dp),
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Browse Categories", fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 2.dp))
        }
        item(key = "category:flac") {
            CategoryTile("FLAC", Color(0xFF2F6FE0), art = null) { navigator?.openFlac?.invoke() }
        }
        if (groups == null) {
            items(14) { Box(Modifier.fillMaxWidth().aspectRatio(CategoryAspect).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.06f))) }
        } else {
            items(categories, key = { "category:${it.title}:${it.endpoint.browseId}:${it.endpoint.params}" }) { category ->
                val art by produceState(CategoryArt.cached(category)) { if (value == null) value = CategoryArt.load(category) }
                CategoryTile(category.title, Color(category.stripeColor), art) {
                    navigator?.openBrowse?.invoke(category.endpoint.browseId, category.endpoint.params, category.title)
                }
            }
        }
    }
}

private const val CategoryAspect = 1.62f

/**
 * A photo for each category tile: the cover of the first playlist on the category's own page, asked
 * for only when its tile comes on screen, a few at a time, and kept for the session.
 */
private object CategoryArt {
    @Volatile var groups: List<MoodAndGenres>? = null
    private val art = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val gate = kotlinx.coroutines.sync.Semaphore(4)

    private fun key(item: MoodAndGenres.Item) = "${item.endpoint.browseId}|${item.endpoint.params}"

    fun cached(item: MoodAndGenres.Item): String? = art[key(item)]

    suspend fun load(item: MoodAndGenres.Item): String? {
        cached(item)?.let { return it }
        return gate.withPermit {
            withContext(Dispatchers.IO) { YouTube.browse(item.endpoint.browseId, item.endpoint.params).getOrNull() }
                ?.items?.flatMap { it.items }?.firstNotNullOfOrNull { it.thumbnail }
                ?.resizedThumbnail(360)
                ?.also { art[key(item)] = it }
        }
    }
}

/**
 * A duotone: the photo's light and shade remapped onto two tones of one colour, so a
 * tile reads as its colour first and its picture second. Black lands on [shade], white on [light].
 */
private fun duotone(shade: Color, light: Color): androidx.compose.ui.graphics.ColorFilter {
    fun row(s: Float, l: Float) = floatArrayOf(0.299f * (l - s), 0.587f * (l - s), 0.114f * (l - s), 0f, s * 255f)
    val r = row(shade.red, light.red)
    val g = row(shade.green, light.green)
    val b = row(shade.blue, light.blue)
    return androidx.compose.ui.graphics.ColorFilter.colorMatrix(
        androidx.compose.ui.graphics.ColorMatrix(r + g + b + floatArrayOf(0f, 0f, 0f, 1f, 0f)),
    )
}

/** [color]'s hue at a saturation and brightness white text reads on; greys stay grey. */
private fun richer(color: Color): Color {
    val hsb = java.awt.Color.RGBtoHSB((color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt(), null)
    val grey = hsb[1] < 0.08f
    val saturation = if (grey) hsb[1] else hsb[1].coerceAtLeast(0.62f)
    // A grey has no colour to carry white text, so it goes darker than the rest.
    val rgb = java.awt.Color.HSBtoRGB(hsb[0], saturation, hsb[2].coerceIn(0.36f, if (grey) 0.5f else 0.72f))
    return Color(rgb or (0xFF shl 24))
}

/** A past search: magnifier, the words, and an ✕ that shows under the pointer. */
@Composable
private fun RecentRow(text: String, onClick: () -> Unit, onRemove: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (hovered) 0.06f else 0f))
            .hoverable(interaction)
            .keepsTyping()
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NavIcons.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (hovered) {
            Box(Modifier.size(28.dp).clip(CircleShape).keepsTyping().clickable(onClick = onRemove), contentAlignment = Alignment.Center) {
                Text("✕", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * A category: a wide tile of a photo washed in the category's colour, the
 * name in white at its foot over a soft shade. The pointer brightens it a touch; nothing jumps.
 */
@Composable
private fun CategoryTile(title: String, color: Color, art: String?, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, false, pressedScale = 0.97f)
    // YouTube's category colours are pastels, too pale for white lettering: deepen them into the
    // rich, saturated ones, keeping each one's hue.
    val rich = remember(color) { richer(color) }
    val filter = remember(rich) { duotone(lerp(rich, Color.Black, 0.58f), lerp(rich, Color.White, 0.16f)) }
    val glow by animateFloatAsState(if (hovered) 0.08f else 0f, tween(140), label = "category_hover")
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(CategoryAspect)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(rich)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.BottomStart,
    ) {
        if (art != null) {
            AsyncImage(art, contentDescription = null, contentScale = ContentScale.Crop, colorFilter = filter, modifier = Modifier.matchParentSize())
        } else {
            Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(lerp(rich, Color.White, 0.14f), rich, lerp(rich, Color.Black, 0.3f)), start = Offset.Zero, end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY))))
        }
        // Enough shade under the name to read it on any photo, and no more.
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.32f))))
        Box(Modifier.matchParentSize().background(Color.White.copy(alpha = glow)))
        Text(
            title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp,
            modifier = Modifier.padding(start = 11.dp, end = 11.dp, bottom = 10.dp),
        )
    }
}

/** What YouTube thinks you're typing, as a quiet row over the results; click one to search it. */
@Composable
private fun SuggestionPills(suggestions: List<SearchSuggestion>, onPick: (SearchSuggestion) -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        suggestions.forEach { suggestion ->
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(ink.copy(alpha = 0.07f))
                    .clickable { onPick(suggestion) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(NavIcons.Search, null, tint = ink.copy(alpha = 0.5f), modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(6.dp))
                Text(suggested(suggestion), fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

/** The words, and quieter after them whose they are. */
@Composable
private fun suggested(suggestion: SearchSuggestion) = buildAnnotatedString {
    append(suggestion.text)
    suggestion.by?.let { withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(" — $it") } }
}

@Composable
private fun Suggestions(suggestions: List<SearchSuggestion>, query: String, padding: PaddingValues, onPick: (SearchSuggestion) -> Unit) {
    if (suggestions.isEmpty()) {
        Hint("Press Enter to search for “${query.trim()}”.", Modifier.padding(padding))
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(360.dp),
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(suggestions, key = { "suggest:${it.query}" }) { suggestion ->
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (hovered) Color.White.copy(alpha = 0.07f) else Color.Transparent)
                    .hoverable(interaction)
                    .clickable(interactionSource = interaction, indication = null) { onPick(suggestion) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(NavIcons.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(12.dp))
                Text(suggested(suggestion), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun rememberIntro(key: Any?): () -> Float {
    val intro = remember(key) { Animatable(0f) }
    LaunchedEffect(intro) { intro.animateTo(1f, tween(520, easing = LinearOutSlowInEasing)) }
    return { intro.value }
}

@Composable
private fun FilteredResults(tab: SearchTab, items: List<YTItem>, query: String, player: DesktopPlayer, state: PlayerState, padding: PaddingValues) {
    val intro = rememberIntro("$query|$tab")
    val open = rememberItemOpener(player)
    if (items.isEmpty()) {
        Hint("No ${tab.label.lowercase()} found for “$query”.", Modifier.padding(padding))
        return
    }
    if (tab == SearchTab.Songs || tab == SearchTab.Videos) {
        val songs = items.filterIsInstance<SongItem>()
        LazyVerticalGrid(
            columns = GridCells.Adaptive(520.dp),
            contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { ResultsHeader("${songs.size} ${tab.label.lowercase()}") }
            itemsIndexed(songs, key = { i, song -> "$i:${song.id}" }) { i, song ->
                Box(Modifier.feedIntro(i.coerceAtMost(14) * 0.5f, intro)) {
                    SongRow(song, isActive = song.id == state.current?.id, onClick = { player.playItem(song) }, player = player)
                }
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(190.dp),
            contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { ResultsHeader("${items.size} ${tab.label.lowercase()}") }
            itemsIndexed(items, key = { i, item -> "$i:${item.id}" }) { i, item ->
                Box(Modifier.feedIntro(i.coerceAtMost(18) * 0.4f, intro)) {
                    ItemCard(item, isActive = item.id == state.current?.id, onClick = { open(item) }, artSize = 176.dp, onPlay = { player.playNow(item) })
                }
            }
        }
    }
}

@Composable
private fun ResultsHeader(text: String, onMore: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    // One height whether or not there's an action beside it, so headers side by side line up.
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp).height(28.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clip(RoundedCornerShape(6.dp)).then(if (onMore != null) Modifier.clickable(onClick = onMore) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (onMore != null) Text(" ›", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
        actions()
    }
}

/**
 * The field as a capsule of the same glass as the dock and the player, not a form box: a magnifier,
 * the words at body size, and a round clear button. Focus brightens the rim and lifts the capsule a
 * hair instead of drawing a coloured ring; until something is typed, Ctrl K sits where the clear
 * button goes.
 */
@Composable
private fun SearchField(
    query: String,
    placeholder: String,
    onChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    focus: FocusRequester,
    onFocus: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val ink = Color.White
    val shape = CircleShape
    // The focus ring: the accent around the field while it has the keyboard, nothing otherwise.
    val ring by animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "search_ring")
    val rim by animateFloatAsState(if (hovered) 0.16f else 0.1f, tween(160), label = "search_rim")
    val backdrop = LocalPageBackdrop.current
    Row(
        modifier
            .height(ToolbarHeight - 4.dp)
            .then(if (ring > 0.01f) Modifier.border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f * ring), shape) else Modifier)
            .padding(if (ring > 0.01f) 2.dp else 0.dp)
            .then(if (backdrop != null) Modifier.liquidGlass(shape, backdrop, tintAlpha = 0.3f, blurRadius = 32.dp) else Modifier.glassPlate(shape))
            .border(0.75.dp, ink.copy(alpha = rim), shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null) { runCatching { focus.requestFocus() } }
            .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NavIcons.Search, contentDescription = null, tint = ink.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(7.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(placeholder, fontSize = 13.sp, color = ink.copy(alpha = 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, color = ink),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onFocusChanged {
                        focused = it.isFocused
                        onFocus(it.isFocused)
                    }
                    .typingField()
                    .onPreviewKeyEvent {
                        when {
                            it.type != KeyEventType.KeyDown -> false
                            it.key == Key.Enter || it.key == Key.NumPadEnter -> {
                                onSearch()
                                true
                            }
                            it.key == Key.Escape && query.isNotEmpty() -> {
                                onClear()
                                true
                            }
                            else -> false
                        }
                    },
            )
        }
        AnimatedContent(
            targetState = query.isNotEmpty(),
            transitionSpec = { (fadeIn(tween(160)) + scaleIn(spring(0.6f, 600f), initialScale = 0.6f)) togetherWith (fadeOut(tween(100)) + scaleOut(tween(120), targetScale = 0.6f)) },
            label = "search_trailing",
        ) { typed ->
            if (typed) {
                // Drawn rather than typed, so the cross sits dead centre in its disc.
                val clear = remember { MutableInteractionSource() }
                val clearPressed by clear.collectIsPressedAsState()
                val clearScale by pressScale(clearPressed, pressedScale = 0.85f)
                Box(
                    Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            scaleX = clearScale
                            scaleY = clearScale
                        }
                        .clip(CircleShape)
                        .clickable(interactionSource = clear, indication = null, onClick = onClear),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(15.dp)) {
                        drawCircle(ink.copy(alpha = 0.28f))
                        val arm = size.minDimension * 0.18f
                        val c = center
                        val stroke = 1.6.dp.toPx()
                        drawLine(Color.Black.copy(alpha = 0.75f), Offset(c.x - arm, c.y - arm), Offset(c.x + arm, c.y + arm), stroke, StrokeCap.Round)
                        drawLine(Color.Black.copy(alpha = 0.75f), Offset(c.x + arm, c.y - arm), Offset(c.x - arm, c.y + arm), stroke, StrokeCap.Round)
                    }
                }
            } else if (!focused) {
                Text(
                    "Ctrl F",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = ink.copy(alpha = 0.5f),
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, ink.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                )
            } else {
                Spacer(Modifier.size(22.dp))
            }
        }
    }
}

@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(vertical = 24.dp, horizontal = 4.dp))
}
