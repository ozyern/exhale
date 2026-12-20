@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.search

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.rememberCoroutineScope
import com.ozyern.exhale.desktop.player.SaavnStreams
import com.ozyern.exhale.desktop.player.JioSaavn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.Canvas
import com.ozyern.exhale.desktop.ui.itemMenu
import com.ozyern.exhale.desktop.ui.pressScale

import com.ozyern.exhale.desktop.ui.library.isAudioTrack
import com.ozyern.exhale.desktop.ui.OptionsIcons
import com.ozyern.exhale.desktop.ui.OptionsMenu
import com.ozyern.exhale.desktop.ui.OptionsMenuRow
import com.ozyern.exhale.desktop.ui.SongActionsMenu
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.ExperimentalComposeUiApi
import com.ozyern.exhale.innertube.pages.MoodAndGenres
import com.ozyern.exhale.desktop.ui.LocalNavigator
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.LyricSearch
import com.ozyern.exhale.desktop.data.MusicLinks
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.ui.typingField
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.player.TrackMatch
import com.ozyern.exhale.desktop.ui.EqualizerBars
import com.ozyern.exhale.desktop.ui.ItemCard
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.SongRow
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.feedIntro
import com.ozyern.exhale.desktop.ui.formatTime
import com.ozyern.exhale.desktop.ui.playNow
import com.ozyern.exhale.desktop.ui.rememberItemOpener
import com.ozyern.exhale.desktop.ui.glass.LocalPageBackdrop
import com.ozyern.exhale.desktop.ui.glass.glassPlate
import com.ozyern.exhale.desktop.ui.glass.GlassChip
import com.ozyern.exhale.desktop.ui.glass.GlassChipRow
import com.ozyern.exhale.desktop.ui.glass.liquidGlass
import com.ozyern.exhale.desktop.ui.glass.pointerGlow
import com.ozyern.exhale.desktop.ui.glass.specularRim
import com.ozyern.exhale.desktop.data.CatalogueResults
import com.ozyern.exhale.desktop.data.CatalogueSearch
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import kotlinx.coroutines.flow.catch
import com.ozyern.exhale.desktop.ui.home.ChromeInsets
import com.ozyern.exhale.desktop.ui.home.LargeTitle
import com.ozyern.exhale.desktop.ui.rememberArtworkColors
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.desktop.ui.subtitle
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.PlaylistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem
import com.ozyern.exhale.innertube.models.filterExplicit
import com.ozyern.exhale.innertube.models.isMusicVideo
import com.ozyern.exhale.innertube.models.filterVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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

/** Where a search looks, as the Music app's scope buttons beside its field: the catalogue or your own library. */
enum class SearchScope(val label: String, val placeholder: String) {
    // The Music app's field says what it can find, not where it looks; the scope buttons say that.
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
    var suggestions by mutableStateOf<List<String>>(emptyList())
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
    private val pages = HashMap<String, CatalogueResults>()
    private val filtered = HashMap<String, List<YTItem>>()

    /** Results stay up while the field changes, until the next ones replace them. */
    val showingResults: Boolean
        get() = searchedQuery != null && query.isNotBlank()

    /** Still typing past what the results show: suggestions ride above them. */
    val typingAhead: Boolean
        get() = query.isNotBlank() && searchedQuery != query.trim()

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
                withContext(Dispatchers.IO) { YouTube.searchSuggestions(q) }.onSuccess { suggestions = it.queries.take(12) }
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
        error = null
        val filter = tab.filter
        val key = "$q|${tab.name}"
        if (key in pages || key in filtered) {
            pages[key]?.let { results = it }
            filtered[key]?.let { items = it }
            searching = false
            return
        }
        searching = true
        searchJob = scope.launch {
            when {
                filter != null ->
                    withContext(Dispatchers.IO) { YouTube.search(q, filter) }
                        .onSuccess { result ->
                            val allowed = result.items.filterExplicit(DesktopPrefs.hideExplicit).filterVideo(DesktopPrefs.hideVideos)
                            items = CatalogueSearch.fold(q, allowed).also { filtered[key] = it }
                        }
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
    // The field takes the keyboard on arrival, so you can type straight away; recent searches drop
    // only once you click into it, rather than covering the categories every time Search opens.
    var clickedIn by remember { mutableStateOf(false) }
    LaunchedEffect(showField) { if (showField) runCatching { focus.requestFocus() } }
    val start = insets.start + 20.dp
    val library = model.where == SearchScope.Library
    val saavn = model.where == SearchScope.Saavn

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(start = start, end = 28.dp, top = 6.dp)) {
        // The Music app's toolbar: the field in the middle of the page, its scope buttons beside it.
        if (showField) {
            Box(
                Modifier.onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press) { clickedIn = true },
            ) {
                SearchToolbar(model, focus, onFocus = { fieldFocused = it; if (!it) clickedIn = false })
                // Clicking into the empty field pours your recent searches out of it.
                Box(Modifier.align(Alignment.Center).size(FieldWidth, ToolbarHeight)) {
                    OptionsMenu(
                        expanded = fieldFocused && clickedIn && model.query.isEmpty() && history.isNotEmpty(),
                        onDismiss = { clickedIn = false },
                        width = FieldWidth,
                        below = true,
                    ) { RecentSearches(history, onPick = { clickedIn = false; model.search(it) }) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        val mode = when {
            library -> SearchMode.Library
            saavn -> SearchMode.Saavn
            model.showingResults -> SearchMode.Results
            model.query.isNotBlank() -> SearchMode.Suggest
            else -> SearchMode.Recent
        }
        if (mode == SearchMode.Results) {
            GlassChipRow {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchTab.entries.forEach { tab -> GlassChip(tab.label, selected = tab == model.tab) { model.selectTab(tab) } }
                    GlassChip("Library", selected = false) { model.selectWhere(SearchScope.Library) }
                }
            }
            if (model.typingAhead && model.suggestions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                SuggestionPills(model.suggestions.take(6)) { model.search(it) }
            }
        }
        Spacer(Modifier.height(4.dp))

        AnimatedContent(
            targetState = if (mode == SearchMode.Results) "results:${model.tab.name}" else mode.name,
            transitionSpec = { (fadeIn(tween(200)) + slideInVertically(spring(dampingRatio = 1f, stiffness = 500f)) { it / 40 }) togetherWith fadeOut(tween(110)) },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "search_mode",
        ) { target ->
            val bottom = PaddingValues(bottom = insets.bottom + 16.dp)
            when {
                target == SearchMode.Library.name -> LibraryResults(model.query, player, state, bottom)
                target == SearchMode.Saavn.name -> SaavnResults(model.query, player, state, bottom)
                target == SearchMode.Recent.name -> BrowseCategories(bottom)
                target == SearchMode.Suggest.name -> Suggestions(model.suggestions, model.query, bottom, onPick = { model.search(it) })
                // Live results keep the last ones up while the next arrive; a spinner only when there are none.
                model.searching && (if (model.tab == SearchTab.All) model.results == null else model.items.isEmpty()) -> Box(Modifier.fillMaxSize().padding(top = 60.dp), contentAlignment = Alignment.TopCenter) { CircularProgressIndicator() }
                model.error != null -> Hint(model.error!!)
                model.tab == SearchTab.All -> AllResults(model.results, model.searchedQuery.orEmpty(), player, state, bottom, onScope = model::selectTab)
                else -> FilteredResults(model.tab, model.items, model.searchedQuery.orEmpty(), player, state, bottom)
            }
        }
    }

    }
}

private val ToolbarHeight = 36.dp
private val FieldWidth = 340.dp

/**
 * The toolbar over Search: the field centred on the page, a capsule of glass with the scope as its
 * placeholder, ringed in red while you type; and to its right the scope buttons that pick where it looks.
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
            modifier = Modifier.align(Alignment.Center).width(FieldWidth),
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
            .clip(CircleShape)
            .background(ink.copy(alpha = 0.06f))
            .border(0.75.dp, ink.copy(alpha = 0.08f), CircleShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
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
        value = if (q.isEmpty()) (favorites + history).distinctBy { it.id } else withContext(Dispatchers.IO) { CatalogueSearch.library(q, limit = 200) }
    }
    val songs = found ?: return
    if (songs.isEmpty()) {
        Hint(if (q.isEmpty()) "Songs you favourite or play show up here." else "Nothing in your library matches “$q”.")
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
        q.length < 2 -> { Hint("Search JioSaavn's catalogue. Its songs stream at up to 320 kbps AAC."); return }
        found == null && loading -> { Box(Modifier.fillMaxSize().padding(top = 60.dp), contentAlignment = Alignment.TopCenter) { CircularProgressIndicator() }; return }
        found == null -> { Hint(failed ?: "Nothing on JioSaavn matches “$q”."); return }
    }
    val songs = remember(found) { found!!.songs.filter { !(DesktopPrefs.hideExplicit && it.explicit) }.map(SaavnStreams::songFor).let { CatalogueSearch.fold(q, it).filterIsInstance<SongItem>() } }
    fun withSongs(load: suspend () -> List<JioSaavn.Song>, use: (List<SongItem>) -> Unit) {
        scope.launch {
            runCatching { load() }
                .onSuccess { list -> list.map(SaavnStreams::songFor).takeIf { it.isNotEmpty() }?.let(use) }
                .onFailure { println("Exhale saavn: couldn't open that (${it.message})") }
        }
    }
    LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
        failed?.let { item(key = "saavn-error") { Hint(it) } }
        if (songs.isNotEmpty()) {
            item(key = "saavn-songs-h") { ResultsHeader("Songs") }
            itemsIndexed(songs, key = { _, song -> "saavn:${song.id}" }) { i, song ->
                SongRow(song, isActive = song.id == state.current?.id, onClick = { player.play(songs, i) }, player = player)
            }
        }
        val albums = found!!.albums
        if (albums.isNotEmpty()) {
            item(key = "saavn-albums-h") { ResultsHeader("Albums") }
            items(albums, key = { "saavn-album:${it.id}" }) { album ->
                SaavnRow(album.title, listOfNotNull(album.artists, album.year).joinToString(" · "), album.image, player) { use ->
                    withSongs({ JioSaavn.album(album.id)?.songs.orEmpty() }, use)
                }
            }
        }
        if (found.playlists.isNotEmpty()) {
            item(key = "saavn-playlists-h") { ResultsHeader("Playlists") }
            items(found.playlists, key = { "saavn-playlist:${it.id}" }) { list ->
                SaavnRow(list.title, list.subtitle, list.image, player) { use -> withSongs({ JioSaavn.playlist(list.id)?.songs.orEmpty() }, use) }
            }
        }
        if (found.artists.isNotEmpty()) {
            item(key = "saavn-artists-h") { ResultsHeader("Artists") }
            items(found.artists, key = { "saavn-artist:${it.id}" }) { artist ->
                SaavnRow(artist.name, "Top songs", artist.image, player, round = true) { use -> withSongs({ JioSaavn.artistTopSongs(artist.id) }, use) }
            }
        }
    }
}

/** An album, playlist or artist on JioSaavn. [withSongs] loads what is in it and hands the songs over. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SaavnRow(title: String, subtitle: String, image: String?, player: DesktopPlayer, round: Boolean = false, withSongs: ((List<SongItem>) -> Unit) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val onClick = { withSongs { player.play(it, 0) } }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = if (hovered) 0.06f else 0f))
            .hoverable(interaction)
            .onPointerEvent(PointerEventType.Press) { if (it.buttons.isSecondaryPressed) menu = true }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(if (round) CircleShape else RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.06f)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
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
 * Search before anything is typed, as the Music app on the Mac lays it out: Browse Categories — every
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
 * The Music app's duotone: the photo's light and shade remapped onto two tones of one colour, so a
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
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NavIcons.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (hovered) {
            Box(Modifier.size(28.dp).clip(CircleShape).clickable(onClick = onRemove), contentAlignment = Alignment.Center) {
                Text("✕", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * A category as the Music app draws one: a wide tile of a photo washed in the category's colour, the
 * name in white at its foot over a soft shade. The pointer brightens it a touch; nothing jumps.
 */
@Composable
private fun CategoryTile(title: String, color: Color, art: String?, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, false, pressedScale = 0.97f)
    // YouTube's category colours are pastels, too pale for white lettering: deepen them into the
    // rich, saturated colours the Music app's tiles have, keeping each one's hue.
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
private fun SuggestionPills(suggestions: List<String>, onPick: (String) -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                Text(suggestion, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Suggestions(suggestions: List<String>, query: String, padding: PaddingValues, onPick: (String) -> Unit) {
    if (suggestions.isEmpty()) {
        Hint("Press Enter to search for “${query.trim()}”.")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(360.dp),
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(suggestions, key = { "suggest:$it" }) { suggestion ->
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
                Text(suggestion, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun rememberIntro(key: Any?): () -> Float {
    val intro = remember(key) { Animatable(0f) }
    LaunchedEffect(intro) { intro.animateTo(1f, tween(520, easing = LinearOutSlowInEasing)) }
    return { intro.value }
}

@Composable
private fun AllResults(page: CatalogueResults?, query: String, player: DesktopPlayer, state: PlayerState, padding: PaddingValues, onScope: (SearchTab) -> Unit) {
    page ?: return
    val intro = rememberIntro(query)
    val open = rememberItemOpener(player)
    if (page.isEmpty) {
        Hint("Nothing found for “$query”.")
        return
    }
    val shelves = listOf(
        Triple("From the Lyrics", page.fromLyrics, null),
        Triple("Artists", page.artists, SearchTab.Artists),
        Triple("Albums", page.albums, SearchTab.Albums),
        Triple("Videos", page.videos, SearchTab.Videos),
        Triple("Playlists", page.playlists, SearchTab.Playlists),
    ).filter { it.second.isNotEmpty() }

    LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
        item(key = "top") {
            BoxWithConstraints(Modifier.fillMaxWidth().feedIntro(0f, intro)) {
                if (maxWidth >= 760.dp && page.songs.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        TopResult(page, player, state, open, Modifier.weight(0.9f))
                        LeadingSongs(page, player, state, onScope, Modifier.weight(1.1f))
                    }
                } else {
                    Column {
                        TopResult(page, player, state, open)
                        LeadingSongs(page, player, state, onScope)
                    }
                }
            }
        }
        if (page.library.isNotEmpty()) {
            item(key = "library-h") { ResultsHeader("In Your Library") }
            item(key = "library") {
                ResultGrid(page.library, rows = 2, modifier = Modifier.feedIntro(0.6f, intro)) { song, divider -> SongResult(song, player, state, divider) }
            }
        }
        val more = page.songs.drop(BesideTop)
        if (more.isNotEmpty()) {
            item(key = "songs-h") { ResultsHeader("More Songs", onMore = { onScope(SearchTab.Songs) }) }
            item(key = "songs") {
                ResultGrid(more, rows = 4, modifier = Modifier.feedIntro(1f, intro)) { song, divider -> SongResult(song, player, state, divider) }
            }
        }
        shelves.forEachIndexed { index, (title, items, scope) ->
            item(key = "shelf-h:$title") { ResultsHeader(title, onMore = scope?.let { { onScope(it) } }) }
            item(key = "shelf:$title") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.feedIntro(index + 2f, intro)) {
                    items(items, key = { it.id }) { item ->
                        ItemCard(item, isActive = item.id == state.current?.id, onClick = { open(item) }, artSize = 150.dp, onPlay = { player.playNow(item) })
                    }
                }
            }
        }
    }
}

/** How many songs stand beside the top result's card, filling its height. */
private const val BesideTop = 4

/** A found song plays its own radio, as everywhere else in search; "Play all" queues the results themselves. */
@Composable
private fun SongResult(song: SongItem, player: DesktopPlayer, state: PlayerState, divider: Boolean) =
    ResultRow(song, active = song.id == state.current?.id, playing = state.isPlaying, player = player, divider = divider) { player.playItem(song) }

@Composable
private fun LeadingSongs(page: CatalogueResults, player: DesktopPlayer, state: PlayerState, onScope: (SearchTab) -> Unit, modifier: Modifier = Modifier) {
    if (page.songs.isEmpty()) return
    Column(modifier) {
        ResultsHeader("Songs", onMore = { onScope(SearchTab.Songs) }) {
            HeaderAction("Play all") { player.play(listOfNotNull(page.top as? SongItem) + page.songs, 0) }
        }
        val shown = page.songs.take(BesideTop)
        shown.forEachIndexed { i, song -> SongResult(song, player, state, divider = i < shown.lastIndex) }
    }
}

/** The best answer, large: lit by its own artwork, with what it is and play. */
@Composable
private fun TopResult(page: CatalogueResults, player: DesktopPlayer, state: PlayerState, open: (YTItem) -> Unit, modifier: Modifier = Modifier) {
    val item = page.top ?: return
    val active = item.id == state.current?.id
    val shape = RoundedCornerShape(24.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, pressedScale = 0.98f)
    val colors by rememberArtworkColors(item.thumbnail)
    var menuOpen by remember { mutableStateOf(false) }
    Column(modifier) {
        ResultsHeader("Top Result")
        Row(
            Modifier
                .fillMaxWidth()
                .height(216.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .background(Brush.linearGradient(listOf((colors.firstOrNull() ?: Color(0xFF2A2A2E)).copy(alpha = 0.55f), Color.White.copy(alpha = 0.05f))))
                .specularRim(shape, 0.5f)
                .pointerGlow(shape, radius = 180.dp)
                .itemMenu(item)
                .clickable(interaction, indication = null) { if (item is SongItem) player.playNow(item) else open(item) }
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                item.thumbnail?.resizedThumbnail(480),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(160.dp)
                    .clip(if (item is ArtistItem) CircleShape else RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
            )
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(5.dp))
                Text(
                    listOf(typeLabel(item), item.subtitle().orEmpty()).filter { it.isNotBlank() }.distinct().joinToString(" · "),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = Color.White.copy(alpha = 0.68f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val playing = active && state.isPlaying
                    GlassChip(if (playing) "Pause" else "Play", selected = true, icon = if (playing) TransportIcons.Pause else TransportIcons.Play) {
                        if (active) player.togglePlayPause() else player.playNow(item)
                    }
                    if (item is SongItem) {
                        GlassChip("Queue", selected = false, icon = TransportIcons.Queue) { player.addToQueue(item) }
                        Box {
                            GlassChip(null, selected = false, icon = NavIcons.More) { menuOpen = true }
                            SongActionsMenu(item, player, expanded = menuOpen, onDismiss = { menuOpen = false })
                        }
                    }
                }
            }
        }
    }
}

/**
 * Results laid out as the Music app lays its lists across a wide page: columns of rows, as many
 * columns as fit (three on a full window), [rows] deep, a hairline under every row but each column's last.
 */
@Composable
private fun <T : YTItem> ResultGrid(items: List<T>, rows: Int, modifier: Modifier = Modifier, row: @Composable (T, Boolean) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= 900.dp -> 3
            maxWidth >= 560.dp -> 2
            else -> 1
        }
        val shown = items.take(columns * rows)
        val perColumn = (shown.size + columns - 1) / columns
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            for (column in 0 until columns) {
                val slice = shown.drop(column * perColumn).take(perColumn)
                Column(Modifier.weight(1f)) {
                    slice.forEachIndexed { i, item -> row(item, i < slice.lastIndex) }
                }
            }
        }
    }
}

/**
 * One result as a compact row: the artwork (round for an artist), the name over what it is and who
 * it's by — "Album · Sabrina Carpenter" — and a ⋯ for a song. Playing, the cover shows its bars.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ResultRow(item: YTItem, active: Boolean, playing: Boolean, player: DesktopPlayer, divider: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var menuOpen by remember { mutableStateOf(false) }
    val ink = MaterialTheme.colorScheme.onSurface
    val song = item as? SongItem
    val artShape = if (item is ArtistItem) CircleShape else RoundedCornerShape(5.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(ink.copy(alpha = if (hovered) 0.05f else 0f))
            .hoverable(interaction)
            .itemMenu(item)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(artShape).background(ink.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                AsyncImage(item.thumbnail?.resizedThumbnail(120), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (active && song != null) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)), contentAlignment = Alignment.Center) {
                        if (playing) EqualizerBars(Color.White, Modifier.size(16.dp)) else Icon(TransportIcons.Play, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title,
                        fontSize = 13.sp,
                        color = if (active) MaterialTheme.colorScheme.primary else ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.explicit) {
                        Spacer(Modifier.width(5.dp))
                        Icon(NavIcons.Explicit, contentDescription = "Explicit", tint = ink.copy(alpha = 0.5f), modifier = Modifier.size(12.dp))
                    }
                }
                val byline = listOf(typeLabel(item), item.subtitle().orEmpty()).filter { it.isNotBlank() }.distinct().joinToString(" · ")
                Text(byline, fontSize = 12.sp, color = ink.copy(alpha = 0.55f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (song != null) {
                Box {
                    Box(
                        Modifier.size(30.dp).clip(CircleShape).clickable { menuOpen = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(NavIcons.More, "More", tint = ink.copy(alpha = if (hovered || menuOpen) 0.85f else 0.45f), modifier = Modifier.size(17.dp))
                    }
                    SongActionsMenu(song, player, expanded = menuOpen, onDismiss = { menuOpen = false })
                }
            }
        }
        // The hairline starts where the text does, as Apple's list rows do.
        if (divider) Box(Modifier.align(Alignment.BottomStart).padding(start = 58.dp).fillMaxWidth().height(0.5.dp).background(ink.copy(alpha = 0.1f)))
    }
}

@Composable
private fun FilteredResults(tab: SearchTab, items: List<YTItem>, query: String, player: DesktopPlayer, state: PlayerState, padding: PaddingValues) {
    val intro = rememberIntro("$query|$tab")
    val open = rememberItemOpener(player)
    if (items.isEmpty()) {
        Hint("No ${tab.label.lowercase()} found for “$query”.")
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

/** A quiet word beside a section heading: play the lot, or put the lot in the queue. */
@Composable
private fun HeaderAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 3.dp),
    )
}

private fun typeLabel(item: YTItem): String = when (item) {
    is SongItem -> if (item.isMusicVideo) "Music Video" else "Song"
    is ArtistItem -> "Artist"
    is AlbumItem -> "Album"
    is PlaylistItem -> "Playlist"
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
    // macOS's focus ring: the accent around the field while it has the keyboard, nothing otherwise.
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
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp, horizontal = 4.dp))
}
