/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.home

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.AccountSession
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.ContentLanguageFilter
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.HomeSnapshot
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.data.PreferredArtist
import com.ozyern.exhale.desktop.data.RecentAnswers
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.BenchList
import com.ozyern.exhale.desktop.ui.CardShelf
import com.ozyern.exhale.desktop.ui.ItemCard
import com.ozyern.exhale.desktop.ui.LocalNavigator
import com.ozyern.exhale.desktop.ui.Motion
import com.ozyern.exhale.desktop.ui.ShelfHeader
import com.ozyern.exhale.desktop.ui.StationCard
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.feedIntro
import com.ozyern.exhale.desktop.ui.glass.glassPlate
import com.ozyern.exhale.desktop.ui.playNow
import com.ozyern.exhale.desktop.ui.rememberItemOpener
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem
import com.ozyern.exhale.innertube.models.filterExplicit
import com.ozyern.exhale.innertube.models.filterVideo
import com.ozyern.exhale.innertube.pages.HomePage
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Content settings: hide explicit items and music videos. */
private fun <T : YTItem> List<T>.clean(): List<T> =
    filterExplicit(DesktopPrefs.hideExplicit).filterVideo(DesktopPrefs.hideVideos)

/** Where the floating chrome sits, so content can clear it. */
data class ChromeInsets(val start: Dp, val bottom: Dp)

/** A station built around one of the listener's artists. */
data class TopPick(val eyebrow: String, val title: String, val image: String?, val item: YTItem)

/** A song for the big cards at the top of Home, and why it's there. */
data class Recommendation(val song: SongItem, val reason: String)

data class Shelf(
    val key: String,
    val label: String?,
    val title: String,
    val items: List<YTItem>,
    val thumbnail: String? = null,
    val roundThumbnail: Boolean = false,
)

/** Last time's Home, read while the window comes up and handed to the first [HomeFeed] made. */
object HomeSnapshots {
    private val read = java.util.concurrent.CompletableFuture<HomeSnapshot?>()

    /** Once the language and the account are set, off the UI thread. */
    fun load() {
        read.complete(HomeSnapshot.read())
    }

    internal fun take(): HomeSnapshot? = read.getNow(null)
}

/** Alternates two lists — a personal pick, then one of YouTube's, and so on. */
private fun <T> interleave(a: List<T>, b: List<T>): List<T> = buildList {
    for (i in 0 until maxOf(a.size, b.size)) {
        a.getOrNull(i)?.let(::add)
        b.getOrNull(i)?.let(::add)
    }
}

/**
 * Home, built around the listener's own picks first — their artists, artists like them, new
 * releases — and YouTube Music's feed after that.
 */
class HomeFeed(private val scope: CoroutineScope) {
    var recommended by mutableStateOf<List<Recommendation>>(emptyList())
        private set
    var topPicks by mutableStateOf<List<TopPick>>(emptyList())
        private set
    var tasteShelves by mutableStateOf<List<Shelf>>(emptyList())
        private set
    var similarArtists by mutableStateOf<List<ArtistItem>>(emptyList())
        private set
    var releases by mutableStateOf<List<AlbumItem>>(emptyList())
        private set
    var page by mutableStateOf<HomePage?>(null)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var isLoadingMore by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** The mood Home is turned to, and its shelves in place of everything else; null for Home itself. */
    var mood by mutableStateOf<HomePage.Chip?>(null)
        private set
    var moodPage by mutableStateOf<HomePage?>(null)
        private set
    private var moodJob: Job? = null
    private val moodPages = RecentAnswers<HomePage>(12)

    /** Turns Home to [chip], or back when it is the one already on. */
    fun choose(chip: HomePage.Chip) {
        moodJob?.cancel()
        if (mood?.title == chip.title) {
            mood = null
            return
        }
        mood = chip
        moodPage = moodPages[chip.title]
        if (moodPage != null) return
        moodJob = scope.launch {
            val found = withContext(Dispatchers.IO) { YouTube.home(params = chip.endpoint?.params) }.getOrNull()
            val sections = found?.sections.orEmpty().map { it.copy(items = it.items.clean()) }.filter { it.items.isNotEmpty() }
            moodPage = HomePage(null, sections, null).also { if (sections.isNotEmpty()) moodPages[chip.title] = it }
        }
    }

    private var loadJob: Job? = null

    /** Showing last time's Home; the fresh one takes its place in one step, once it is all here. */
    private var restored = false

    init {
        HomeSnapshots.take()?.let { saved ->
            recommended = saved.recommended.mapNotNull { pick -> (pick.item.toYTItem() as? SongItem)?.let { Recommendation(it, pick.reason) } }
            topPicks = saved.topPicks.map { TopPick(it.eyebrow, it.title, it.image, it.item.toYTItem()) }
            tasteShelves = saved.shelves.map { Shelf(it.key, it.label, it.title, it.items.map(HomeSnapshot.Item::toYTItem), it.thumbnail, it.round) }
            similarArtists = saved.similarArtists.mapNotNull { it.toYTItem() as? ArtistItem }
            releases = saved.releases.mapNotNull { it.toYTItem() as? AlbumItem }
            page = HomePage(null, saved.sections.map { HomePage.Section(it.title, it.label, it.thumbnail, it.endpoint, it.items.map(HomeSnapshot.Item::toYTItem)) })
            restored = !isEmpty
        }
    }

    private fun snapshot() = HomeSnapshot(
        signature = HomeSnapshot.signature(),
        recommended = recommended.map { HomeSnapshot.Song(HomeSnapshot.of(it.song), it.reason) },
        topPicks = topPicks.map { HomeSnapshot.Pick(it.eyebrow, it.title, it.image, HomeSnapshot.of(it.item)) },
        shelves = tasteShelves.map { HomeSnapshot.Row(it.key, it.label, it.title, it.items.map(HomeSnapshot::of), it.thumbnail, it.roundThumbnail) },
        similarArtists = similarArtists.map(HomeSnapshot::of),
        releases = releases.take(24).map(HomeSnapshot::of),
        sections = page?.sections.orEmpty().take(8).map { HomeSnapshot.Row("", it.label, it.title, it.items.map(HomeSnapshot::of), it.thumbnail, endpoint = it.endpoint) },
    )

    val isEmpty: Boolean
        get() = recommended.isEmpty() && topPicks.isEmpty() && tasteShelves.isEmpty() && releases.isEmpty() && page?.sections.isNullOrEmpty()

    fun load(artists: List<PreferredArtist>, force: Boolean = false) {
        if (isLoading && !force) return
        loadJob?.cancel()
        isLoading = true
        error = null
        loadJob = scope.launch {
            try {
                val (pages, home, newReleases) = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val artistPages = artists.take(6).map { artist -> async { artist to YouTube.artist(artist.id).getOrNull() } }
                        val homePage = async { YouTube.home().getOrNull() }
                        val albums = async { YouTube.newReleaseAlbums().getOrNull().orEmpty() }
                        Triple(artistPages.awaitAll(), homePage.await(), albums.await())
                    }
                }

                val freshPicks = pages.mapNotNull { (artist, artistPage) ->
                    val station = artistPage?.artist ?: return@mapNotNull null
                    TopPick("Featuring ${artist.name}", "${artist.name} Radio", station.thumbnail ?: artist.thumbnail, station)
                }

                val artistShelves = pages.take(4).mapNotNull { (artist, artistPage) ->
                    val items = artistPage?.sections.orEmpty().flatMap { it.items }
                        .filter { it is SongItem || it is AlbumItem || it is ArtistItem }
                        .distinctBy { it.id }
                        .clean()
                        .take(18)
                    if (items.isEmpty()) null
                    else Shelf("artist_${artist.id}", "Similar to", artist.name, items, artist.thumbnail, roundThumbnail = true)
                }
                // Shown now: everything the first round of requests gave. Home used to wait for the
                // mix's radios below as well, a second round of requests one after the first, before
                // it drew anything at all, which was seconds of an empty page at every launch.
                if (!restored) {
                    topPicks = freshPicks
                    tasteShelves = artistShelves
                }

                val languages = DesktopPrefs.languages.toSet()
                val pickedIds = artists.mapTo(HashSet()) { it.id }
                val freshSimilar = ContentLanguageFilter.filterItems(
                    pages.flatMap { (_, artistPage) -> artistPage?.sections.orEmpty().flatMap { it.items }.filterIsInstance<ArtistItem>() }
                        .filterNot { it.id in pickedIds }.distinctBy { it.id },
                    languages,
                ).shuffled().take(18)

                val freshReleases = ContentLanguageFilter.filterItems(newReleases.clean(), languages)
                val freshPage = home?.let { homePage ->
                    val cleaned = homePage.sections.map { it.copy(items = it.items.clean()) }.filter { it.items.isNotEmpty() }
                    homePage.copy(sections = ContentLanguageFilter.filterHomeSections(cleaned, languages))
                }

                if (!restored) {
                    similarArtists = freshSimilar
                    releases = freshReleases
                    page = freshPage
                }

                val homeSongs = freshPage?.sections.orEmpty().flatMap { section ->
                    section.items.filterIsInstance<SongItem>().map { Recommendation(it, section.title) }
                }
                // Drawn from here: every section shows as soon as it has something. The big cards,
                // built from the mix, keep their placeholder (isLoading is still on) until it arrives,
                // rather than showing one set of songs and swapping it a second later.

                // A mix from the listener's artists' own radios. Radio follows the seed, not the IP.
                val mix = withContext(Dispatchers.IO) {
                    coroutineScope {
                        pages.take(3).mapNotNull { it.second?.artist?.radioEndpoint }
                            .map { endpoint -> async { YouTube.next(endpoint).getOrNull()?.items.orEmpty() } }
                            .awaitAll()
                            .flatten()
                    }
                }.distinctBy { it.id }.clean().shuffled().take(30)
                // Nothing came back, offline most likely: last time's Home is better than an empty one.
                if (restored && freshPicks.isEmpty() && freshPage == null) return@launch
                if (restored) {
                    restored = false
                    topPicks = freshPicks
                    similarArtists = freshSimilar
                    releases = freshReleases
                    page = freshPage
                }
                // The first songs of the mix become the big cards, so the shelf starts where they end.
                tasteShelves = listOfNotNull(mix.drop(6).takeIf { it.isNotEmpty() }?.let { Shelf("made_for_you", "Made for you", "Your Mix", it) }) + artistShelves
                recommended = interleave(mix.take(6).map { Recommendation(it, "From your mix") }, homeSongs)
                    .distinctBy { it.song.id }
                    .take(10)

                if (freshPage != null && !isEmpty) snapshot().let { saved -> scope.launch(Dispatchers.IO) { HomeSnapshot.write(saved) } }
                if (isEmpty) error = "Couldn't reach YouTube Music. Check your connection and try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Couldn't load Home"
            } finally {
                isLoading = false
            }
        }
    }

    fun loadMore() {
        val current = page ?: return
        val continuation = current.continuation ?: return
        if (isLoadingMore) return
        isLoadingMore = true
        scope.launch {
            withContext(Dispatchers.IO) { YouTube.home(continuation = continuation) }
                .onSuccess { more ->
                    val kept = ContentLanguageFilter.filterHomeSections(
                        more.sections.map { it.copy(items = it.items.clean()) }.filter { it.items.isNotEmpty() },
                        DesktopPrefs.languages.toSet(),
                    )
                    page = current.copy(sections = current.sections + kept, continuation = more.continuation)
                }
            isLoadingMore = false
        }
    }
}

private fun greetingFor(hour: Int): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    in 17..21 -> "Good evening"
    else -> "Good night"
}

/**
 * Home: a greeting by the time of day (and your name, signed in), the moods it can be turned to, what you
 * were last playing, the picks made for you, then shelf after shelf, arriving one by one on one clock.
 */
@Composable
fun HomeScreen(
    feed: HomeFeed,
    player: DesktopPlayer,
    state: PlayerState,
    insets: ChromeInsets,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onSignIn: () -> Unit,
    /** Beside the sidebar, which has the account and Settings already. */
    sidebar: Boolean = false,
) {
    val history by DesktopPrefs.history.collectAsState()
    val artists by DesktopPrefs.artists.collectAsState()
    val account by AccountSession.account.collectAsState()
    val expired by AccountSession.expired.collectAsState()
    val listState = rememberLazyListState()
    BenchList(listState, home = true)
    // Opened at the top, the shelves are built one a frame, under the page's own fade: a window full of them
    // at once held a single frame for a tenth of a second on every return to Home. Scrolled further down,
    // the whole list has to be there for the page to come back to where it was.
    var built by remember { mutableIntStateOf(if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) 1 else Int.MAX_VALUE) }
    LaunchedEffect(Unit) {
        while (built < HomeSection.entries.size) {
            withFrameNanos { }
            built++
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index to listState.layoutInfo.totalItemsCount }
            .collect { (last, total) -> if (last != null && last >= total - 3) feed.loadMore() }
    }

    val intro = remember { Animatable(0f) }
    LaunchedEffect(feed.isEmpty) {
        if (!feed.isEmpty) androidx.compose.runtime.withFrameNanos {
            com.ozyern.exhale.desktop.StartupTrace.mark(com.ozyern.exhale.desktop.StartupTrace.READY)
            com.ozyern.exhale.desktop.EarlyStart.ready()
        }
        if (!feed.isEmpty && intro.value == 0f) {
            if (AppSettings.current.reducedMotion) intro.snapTo(1f)
            else intro.animateTo(1f, tween(Motion.FeedIntroDurationMs + 280, easing = LinearOutSlowInEasing))
        }
    }
    val introProgress: () -> Float = { intro.value }

    // The greeting doesn't wait for the feed: it's the first thing to arrive.
    val hello = remember { Animatable(if (AppSettings.current.reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) { hello.animateTo(1f, tween(760, easing = LinearOutSlowInEasing)) }

    val ytSections = feed.page?.sections.orEmpty()
    val ytKeys = remember(ytSections) {
        val seen = HashMap<String, Int>()
        ytSections.mapIndexed { index, section ->
            val base = section.endpoint?.browseId ?: "title_${section.title}_$index"
            val occurrence = (seen[base] ?: 0) + 1
            seen[base] = occurrence
            if (occurrence == 1) base else "${base}__$occurrence"
        }
    }
    val start = insets.start + 20.dp
    val rowPadding = PaddingValues(start = start, end = PageEnd)
    val isActive: (YTItem) -> Boolean = { item -> item.id == state.current?.id || (item is AlbumItem && item.id == state.current?.album?.id) }
    val open = rememberItemOpener(player)
    val navigator = LocalNavigator.current
    val playNow: (YTItem) -> Unit = { player.playNow(it) }
    val resumes = remember(history, artists) { resumes(history, artists, player, navigator) }
    val least = if (LocalSettings.current.gridSize == "SMALL") 132.dp else 160.dp

    val layout = remember(LocalSettings.current.homeLayout) { homeLayout(AppSettings.current.homeLayout) }
    val again by rememberListenAgain(history)
    val playAll: (List<YTItem>) -> (() -> Unit)? = { items ->
        val songs = items.filterIsInstance<SongItem>()
        if (songs.size >= 4) ({ player.play(songs, 0) }) else null
    }
    fun openAll(section: HomePage.Section) {
        val endpoint = section.endpoint ?: return
        if (endpoint.browseId.startsWith("UC")) navigator?.openArtist?.invoke(endpoint.browseId, section.title, section.thumbnail)
        else navigator?.openBrowse?.invoke(endpoint.browseId, endpoint.params, section.title)
    }
    val more: (HomePage.Section) -> (() -> Unit)? = { section -> if (section.endpoint != null) ({ openAll(section) }) else null }

    val greeting = remember { greetingFor(LocalTime.now().hour) }
    val firstName = account?.name?.substringBefore(' ')?.takeIf { it.isNotBlank() }
    val today = remember { DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()).format(LocalDate.now()) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 20.dp, bottom = insets.bottom + 30.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            var order = 2f
            fun nextIntro(): Modifier = Modifier.feedIntro(order.also { order += 1f }, introProgress)

            // The sidebar carries the account and Settings; the header would only repeat them.
            if (!sidebar) {
                item(key = "header") {
                    HomeHeader(onOpenSettings, onSignIn, Modifier.padding(start = start, end = PageEnd, bottom = 20.dp))
                }
            }
            item(key = "large_title") {
                LargeTitle(
                    if (firstName != null) "$greeting, $firstName" else greeting,
                    eyebrow = if (sidebar) null else today,
                    modifier = Modifier
                        .padding(start = start, end = PageEnd, bottom = 4.dp)
                        .graphicsLayer {
                            // Rises in on arrival; then drifts slower than the list, dissolves, and
                            // shrinks toward its bottom-left corner as you scroll away.
                            val height = size.height.coerceAtLeast(1f)
                            val scrolled = if (listState.firstVisibleItemIndex <= 1) {
                                if (listState.firstVisibleItemIndex == 1) listState.firstVisibleItemScrollOffset.toFloat() else 0f
                            } else {
                                height
                            }
                            val t = (scrolled / height).coerceIn(0f, 1f)
                            val arrive = FastOutSlowInEasing.transform(hello.value)
                            alpha = (1f - t) * arrive
                            translationY = scrolled * 0.35f + (1f - arrive) * 22.dp.toPx()
                            val shrink = 1f - 0.16f * t
                            scaleX = shrink
                            scaleY = shrink
                            transformOrigin = TransformOrigin(0f, 1f)
                        },
                )
            }
            if (expired) item(key = "sign_in_expired") {
                SignInExpiredNotice(onSignIn, Modifier.padding(start = start, end = PageEnd, top = 12.dp, bottom = 8.dp))
            }
            if (!sidebar) item(key = "subtitle") {
                Text(
                    if (state.current != null) "Pick up where you left off, or try something new." else "Here's something to exhale to.",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = start, end = PageEnd, bottom = 22.dp)
                        .graphicsLayer {
                            val arrive = FastOutSlowInEasing.transform(((hello.value - 0.25f) / 0.75f).coerceIn(0f, 1f))
                            alpha = arrive
                            translationY = (1f - arrive) * 14.dp.toPx()
                        },
                )
            }

            fun shelf(key: String, title: String, label: String?, items: List<YTItem>, onMore: (() -> Unit)? = null) {
                val intro = nextIntro()
                val songs = items.filterIsInstance<SongItem>()
                item(key = key, contentType = "shelf") {
                    // Songs on their own read best as a list; everything else is known by its cover.
                    if (songs.size >= 4 && songs.size == items.size) {
                        Column(intro.padding(top = ShelfGap)) {
                            ShelfHeader(shelfTitle(title, label), Modifier.padding(start = start, end = PageEnd, bottom = 8.dp), onMore, playAll(items))
                            SongListGrid(songs, state, player, start, end = PageEnd)
                        }
                    } else {
                        CardShelf(shelfTitle(title, label), items, { i, item -> "$i:${item.id}" }, intro.padding(top = ShelfGap), start, PageEnd, least, onMore = onMore, onPlayAll = playAll(items)) { item, width ->
                            ItemCard(item, isActive(item), onClick = { open(item) }, artSize = width, onPlay = { playNow(item) }, titleLines = 2)
                        }
                    }
                }
            }

            val slots = layout.filter { it.shown }
            val mood = feed.mood
            // Turned to a mood, Home is that mood's shelves under the same row of them.
            if (mood != null) {
                if (slots.any { it.section == HomeSection.Moods }) item(key = "moods") {
                    MoodChips(feed.page?.chips.orEmpty().filter { it.endpoint != null }, mood, start, feed::choose, Modifier.padding(top = 12.dp))
                }
                val sections = feed.moodPage?.sections
                if (sections == null) {
                    items(count = 2, key = { "mood_skeleton_$it" }) { ShelfPlaceholder(rowPadding, start) }
                } else if (sections.isEmpty()) {
                    item(key = "mood_empty") {
                        Text("Nothing came back for ${mood.title}. Pick it again to go back to Home.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = start, top = 40.dp))
                    }
                } else {
                    sections.forEachIndexed { index, section -> shelf("mood_${mood.title}_$index", section.title, section.label, section.items, more(section)) }
                }
            } else slots.take(built).forEach { slot ->
                when (slot.section) {
                    HomeSection.Moods -> feed.page?.chips?.filter { it.endpoint != null }?.takeIf { it.isNotEmpty() }?.let { chips ->
                        item(key = "moods") { MoodChips(chips, null, start, feed::choose, Modifier.padding(top = 12.dp).feedIntro(0f, introProgress)) }
                    }
                    HomeSection.JumpBackIn -> if (resumes.size >= 3) {
                        item(key = "jump_back_in") {
                            Column(Modifier.padding(top = 22.dp).feedIntro(0f, introProgress)) {
                                ShelfHeader("Jump Back In", Modifier.padding(start = start, end = PageEnd, bottom = 8.dp))
                                ResumeStrip(resumes, state, start)
                            }
                        }
                    }
                    HomeSection.TopPicks -> {
                        if (feed.recommended.isNotEmpty()) item(key = "recommended") {
                            TopPicks(feed.recommended, state, player, start, Modifier.padding(top = ShelfGap).feedIntro(0.4f, introProgress))
                        } else if (feed.isLoading) {
                            item(key = "recommended_placeholder") { TopPicksPlaceholder(start) }
                        }
                    }
                    HomeSection.ListenAgain -> if (again.size >= 4) {
                        item(key = "listen_again") {
                            ListenAgain(again, state, player, start, Modifier.padding(top = ShelfGap).feedIntro(0.8f, introProgress))
                        }
                    }
                    HomeSection.RecentlyPlayed -> if (history.isNotEmpty()) {
                        item(key = "recent_songs") {
                            val songs = remember(history) { history.distinctBy { it.id } }
                            Column(Modifier.padding(top = ShelfGap).feedIntro(1f, introProgress)) {
                                ShelfHeader("Recently Played", Modifier.padding(start = start, end = PageEnd, bottom = 8.dp), onPlayAll = { player.play(songs, 0) })
                                SongListGrid(songs.take(24), state, player, start, end = PageEnd)
                            }
                        }
                    }
                    HomeSection.Mixes -> feed.tasteShelves.forEach { shelf(it.key, it.title, it.label, it.items) }
                    HomeSection.Stations -> if (feed.topPicks.isNotEmpty()) {
                        val sectionIntro = nextIntro()
                        item(key = "stations", contentType = "shelf") {
                            CardShelf("Stations for You", feed.topPicks, { i, pick -> "$i:${pick.item.id}" }, sectionIntro.padding(top = ShelfGap), start, PageEnd, least) { pick, width ->
                                StationCard(pick.title, pick.eyebrow, pick.image, item = pick.item, artSize = width, onClick = { player.playItem(pick.item) })
                            }
                        }
                    }
                    HomeSection.Artists -> if (feed.similarArtists.isNotEmpty()) shelf("similar", "Artists You Might Like", null, feed.similarArtists)
                    HomeSection.Releases -> if (feed.releases.isNotEmpty()) shelf("releases", "New Releases", null, feed.releases.take(24))
                    HomeSection.Feed -> ytSections.forEachIndexed { index, section -> shelf("yt_${ytKeys[index]}", section.title, section.label, section.items, more(section)) }
                }
            }

            if (feed.isLoading && feed.isEmpty) {
                items(count = 2, key = { "skeleton_$it" }) { ShelfPlaceholder(rowPadding, start) }
            }
            if (!feed.isLoading && feed.isEmpty && feed.error != null) {
                item(key = "empty") { EmptyState(feed.error!!, onRetry, Modifier.padding(start = start)) }
            }

            if (feed.isLoadingMore) item(key = "loading_more") { ShelfPlaceholder(rowPadding, start) }
        }

        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(listState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(top = 16.dp, bottom = insets.bottom, end = 6.dp),
        )
    }
}

/** What leads into a title ("Similar to", "More by") belongs on its line; any other label only muddles it. */
private fun shelfTitle(title: String, label: String?): String =
    if (label != null && (label.endsWith(" to", ignoreCase = true) || label.endsWith(" by", ignoreCase = true))) "$label $title" else title

/** A large display title, tracked in tight, with an optional quiet eyebrow above it. */
@Composable
fun LargeTitle(title: String, modifier: Modifier = Modifier, eyebrow: String? = null) {
    Column(modifier.fillMaxWidth()) {
        if (eyebrow != null) {
            Text(eyebrow, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Bold and large, but a window's title rather than a phone's.
        Text(title, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Android's NavigationTitle: a small label over a bold title with the chevron hard against its
 * last letter, so "Similar to Sabrina Carpenter ›" reads as one phrase.
 */
@Composable
fun SectionHeader(label: String?, title: String, thumbnail: String? = null, roundThumbnail: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        thumbnail?.let { url ->
            AsyncImage(
                model = url.resizedThumbnail(120),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 56.dp, height = 40.dp).clip(if (roundThumbnail) RoundedCornerShape(10.dp) else RoundedCornerShape(8.dp)),
            )
            Spacer(Modifier.width(12.dp))
        }
        Column {
            label?.let { Text(it, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = (-0.02).em),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    TransportIcons.Collapse,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 2.dp).size(20.dp).graphicsLayer { rotationZ = -90f },
                )
            }
        }
    }
}

@Composable
fun ShelfPlaceholder(rowPadding: PaddingValues, start: Dp) {
    Column(Modifier.padding(top = 30.dp).shimmer()) {
        Box(Modifier.padding(start = start, bottom = 14.dp).width(220.dp).height(26.dp).glassPlate(RoundedCornerShape(10.dp)))
        LazyRow(contentPadding = rowPadding, horizontalArrangement = Arrangement.spacedBy(12.dp), userScrollEnabled = false) {
            items(count = 8) {
                Column {
                    Box(Modifier.size(168.dp).glassPlate(RoundedCornerShape(18.dp)))
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.width(120.dp).height(14.dp).glassPlate(RoundedCornerShape(6.dp)))
                }
            }
        }
    }
}

/** Shown once YouTube has turned the saved session away, so signing out on its own isn't a surprise. */
@Composable
private fun SignInExpiredNotice(onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Your YouTube sign-in expired, so Exhale is playing signed out.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        FilledTonalButton(onClick = onSignIn) { Text("Sign in again") }
    }
}

@Composable
private fun EmptyState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 48.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Home didn't load", style = MaterialTheme.typography.titleLarge)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        FilledTonalButton(onClick = onRetry) { Text("Try again") }
    }
}
