/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.AccountSession
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.ContentLocale
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.data.NetworkProxy
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.data.UpdateChecker
import com.ozyern.exhale.desktop.integrations.SoundChemCloud
import com.ozyern.exhale.desktop.ui.AppShortcuts
import com.ozyern.exhale.desktop.ui.Chord
import com.ozyern.exhale.desktop.ui.Command
import com.ozyern.exhale.desktop.ui.KeyMap
import com.ozyern.exhale.desktop.ui.LocalSharedScopes
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.SharedScopes
import com.ozyern.exhale.desktop.ui.feedIntro
import com.ozyern.exhale.desktop.ui.glass.glassPlate
import com.ozyern.exhale.desktop.ui.glass.pointerGlow
import com.ozyern.exhale.desktop.ui.home.ChromeInsets
import kotlinx.coroutines.delay

/** The pages gone through, for the arrows at the top of the pane and Alt with the arrow keys. */
@Stable
private class PaneHistory(start: String) {
    private val visited = mutableStateListOf(start)
    private var at by mutableIntStateOf(0)
    val current: String get() = visited[at]
    val canBack: Boolean get() = at > 0
    val canForward: Boolean get() = at < visited.lastIndex

    /** Which way the last move went, so the pages slide that way. */
    var forward by mutableStateOf(true)
        private set

    fun open(id: String) {
        if (id == current) return
        while (visited.lastIndex > at) visited.removeAt(visited.lastIndex)
        visited += id
        at++
        forward = true
    }

    fun back() {
        if (canBack) at--
        forward = false
    }

    fun forward() {
        if (canForward) at++
        forward = true
    }
}

/** A setting found by the search: where it is, so it can be gone to. */
private class Hit(val item: Item, val pane: Category)

/** The row somebody was just taken to, by its title, and that it was: it glows once and is done. */
@Stable
internal class RowTarget {
    var title by mutableStateOf<String?>(null)
    var scroll: ScrollState? = null
}

internal val LocalRowTarget = compositionLocalOf<RowTarget?> { null }

private val SidebarWidth = 248.dp
private val HeaderHeight = 56.dp
private const val SidebarKey = "settings_sidebar_hidden"

/**
 * Settings: a list of places in a pane of glass on the left, with one search over every setting, and the
 * place chosen on the right, under a header that keeps where you have been.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SettingsScreen(
    insets: ChromeInsets,
    onBack: (() -> Unit)?,
    onSignIn: () -> Unit,
    onEditTaste: () -> Unit,
    onHomeInputsChanged: () -> Unit,
    onDiscordLogin: () -> Unit,
    startPage: String? = null,
    startQuery: String = "",
) {
    val settings = LocalSettings.current
    // Recomposes with the account too, so signing in or out reshapes the General page.
    val account by AccountSession.account.collectAsState()
    val history = remember { PaneHistory(currentPane(startPage ?: "appearance")) }
    var query by remember { mutableStateOf(startQuery) }
    var chosen by remember(query) { mutableIntStateOf(0) }
    val target = remember { RowTarget() }
    val sections = remember(settings, account) { arrange(categories(settings, onSignIn, onEditTaste, onHomeInputsChanged, onDiscordLogin), settings) }
    val panes = remember(sections) { sections.flatMap { it.panes } }
    val listed = remember(sections) { sections.filter { it.title.isNotEmpty() } }
    val changed = remember(settings) { AppSettings.changedKeys(settings) }
    val hits = remember(query, panes) { find(query, panes) }
    val searchFocus = remember { FocusRequester() }
    var hidden by remember { mutableStateOf(DesktopPrefs.raw(SidebarKey) == "true") }

    val resetKey: (String) -> Unit = { key ->
        AppSettings.reset(key)
        when (key) {
            "content_language", "content_country" -> {
                ContentLocale.apply()
                onHomeInputsChanged()
            }
            "proxy_enabled", "proxy_type" -> {
                NetworkProxy.apply()
                onHomeInputsChanged()
            }
            "hide_explicit", "hide_videos" -> onHomeInputsChanged()
        }
    }

    fun open(id: String, row: String? = null) {
        query = ""
        history.open(currentPane(id))
        target.title = row
    }

    /** The sidebar's highlight, [by] places on. */
    fun step(by: Int) {
        if (query.isNotBlank()) {
            if (hits.isNotEmpty()) chosen = (chosen + by).coerceIn(0, minOf(hits.size, MostHits) - 1)
            return
        }
        val places = listed.flatMap { it.panes }
        val now = places.indexOfFirst { it.id == (PaneParents[history.current] ?: history.current) }
        places.getOrNull((now + by).coerceIn(0, places.lastIndex))?.let { open(it.id) }
    }

    val step by rememberUpdatedState(::step)
    DisposableEffect(Unit) {
        AppShortcuts.overlay = overlay@{ event ->
            if (event.type != KeyEventType.KeyDown) return@overlay false
            when {
                Chord.of(event) in KeyMap.keys(Command.Search) && (Chord.of(event).whileTyping || !AppShortcuts.typing) -> {
                    if (hidden) hidden = false
                    runCatching { searchFocus.requestFocus() }
                }
                event.isAltPressed && event.key == Key.DirectionLeft -> history.back()
                event.isAltPressed && event.key == Key.DirectionRight -> history.forward()
                else -> return@overlay false
            }
            true
        }
        onDispose { AppShortcuts.overlay = null }
    }

    val black = settings.pureBlack
    val ground = when {
        settings.doomsday -> Color.Transparent
        black -> Color.Black
        else -> SettingsStyle.PageFill
    }
    CompositionLocalProvider(LocalChangedKeys provides changed, LocalReset provides resetKey, LocalRowTarget provides target, LocalOpenPane provides { open(it) }) {
        Row(Modifier.fillMaxSize().background(ground).padding(start = insets.start)) {
            val width by animateDpAsState(if (hidden) 0.dp else SidebarWidth + 14.dp, spring(1f, 420f), label = "settings_sidebar")
            if (width > 0.5.dp) {
                Box(Modifier.width(width).fillMaxHeight().clipToBounds(), contentAlignment = Alignment.TopEnd) {
                    Sidebar(
                        listed, hits, query, chosen, history.current, changed, account, searchFocus,
                        onQuery = { query = it },
                        onStep = { step(it) },
                        onEnter = { hits.getOrNull(chosen)?.let { open(it.pane.id, it.item.title) } },
                        onHit = { open(it.pane.id, it.item.title) },
                        onOpen = { open(it) },
                        modifier = Modifier.requiredWidth(SidebarWidth).fillMaxHeight().padding(top = 14.dp, bottom = insets.bottom + 12.dp),
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                // One transition scope for the pages, so About's picture can grow into Software Update's.
                SharedTransitionLayout(Modifier.fillMaxSize()) {
                    val transition = this
                    AnimatedContent(
                        targetState = if (query.isBlank()) history.current else SearchPage,
                        transitionSpec = {
                            val way = if (history.forward) 1 else -1
                            (fadeIn(tween(200)) + slideInHorizontally(spring(0.92f, 420f)) { way * it / 14 }) togetherWith
                                (fadeOut(tween(120)) + slideOutHorizontally(tween(200)) { -way * it / 28 })
                        },
                        label = "settings_page",
                    ) { page ->
                        CompositionLocalProvider(LocalSharedScopes provides SharedScopes(transition, this)) {
                            Pane(page, panes, hits, query, changed, resetKey, insets, target, settings) { open(it) }
                        }
                    }
                }
                val pane = panes.firstOrNull { it.id == history.current }
                Header(
                    title = if (query.isNotBlank()) "Results" else pane?.label.orEmpty(),
                    history = history,
                    ground = if (settings.doomsday) Color(0xFF060908) else ground,
                    sidebarHidden = hidden,
                    onSidebar = {
                        hidden = !hidden
                        DesktopPrefs.putAll(mapOf(SidebarKey to hidden.toString()))
                    },
                )
            }
        }
    }
}

private const val SearchPage = "search:"
private const val MostHits = 40

/** Opens a page of Settings from a row on another. */
internal val LocalOpenPane = compositionLocalOf<(String) -> Unit> { {} }

/** Every setting with every word of [query] in it, those named by it before those that only mention it. */
private fun find(query: String, panes: List<Category>): List<Hit> {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    return panes.flatMap { pane -> pane.groups.flatMap { group -> group.items.filter { it !is LinkItem }.map { Triple(it, group, pane) } } }
        .mapNotNull { (item, group, pane) ->
            val title = item.title.lowercase()
            val about = listOfNotNull(item.subtitle, item.keywords, SearchAlso[item.key], group.title, pane.label).joinToString(" ").lowercase()
            when {
                words.all { it in title } -> 0
                words.all { it in title || it in about } -> 1
                else -> null
            }?.let { it to Hit(item, pane) }
        }
        .sortedBy { it.first }
        .map { it.second }
}

/** What people call a setting that its own words don't. */
private val SearchAlso = mapOf(
    "pure_black" to "oled amoled true dark",
    "liquid_glass" to "blur transparency refraction",
    "graphics" to "low spec performance lag gpu",
    "reduced_motion" to "animation accessibility",
    "exclusive_audio" to "bit-perfect wasapi",
    "crossfade_seconds" to "crossfade gapless",
    "prefer_integrated" to "igpu dgpu nvidia battery power",
    "shed_memory" to "ram",
)

@Composable
private fun Sidebar(
    sections: List<PaneSection>,
    hits: List<Hit>,
    query: String,
    chosen: Int,
    current: String,
    changed: Set<String>,
    account: com.ozyern.exhale.desktop.data.YouTubeAccount?,
    focus: FocusRequester,
    onQuery: (String) -> Unit,
    onStep: (Int) -> Unit,
    onEnter: () -> Unit,
    onHit: (Hit) -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val update by UpdateChecker.available.collectAsState()
    Column(modifier.glassPlate(shape, base = if (LocalSettings.current.pureBlack) Color.Black else Color(0x66101012)).pointerGlow(shape, radius = 160.dp, strength = 0.05f)) {
        Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) { SearchPill(query, focus, onStep, onEnter, onQuery) }
        // The page open is always in sight of its own row, wherever it was opened from.
        val rows = rememberLazyListState()
        LaunchedEffect(current) {
            val open = PaneParents[current] ?: current
            val section = sections.indexOfFirst { s -> s.panes.any { it.id == open } }
            if (section < 0) return@LaunchedEffect
            val index = sections.take(section).sumOf { it.panes.size + 1 } + 2 + sections[section].panes.indexOfFirst { it.id == open } + if (update != null) 1 else 0
            val shown = rows.layoutInfo.visibleItemsInfo.find { it.index == index }
            if (shown == null || shown.offset < 0 || shown.offset + shown.size > rows.layoutInfo.viewportEndOffset) rows.animateScrollToItem((index - 6).coerceAtLeast(0))
        }
        LazyColumn(
            state = rows,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 10.dp, end = 10.dp, bottom = 12.dp),
        ) {
            if (query.isNotBlank()) {
                if (hits.isEmpty()) item { Text("Nothing found", fontSize = 13.sp, color = SettingsStyle.SecondaryLabel, modifier = Modifier.padding(10.dp)) }
                hits.take(MostHits).forEachIndexed { index, hit -> item(key = "hit$index") { HitRow(hit, query, index == chosen) { onHit(hit) } } }
            } else {
                item(key = "account") { AccountRow(account, false) { onOpen("general") } }
                update?.let { item(key = "update") { MacUpdateRow(it.tag) { onOpen("updates") } } }
                val open = PaneParents[current] ?: current
                sections.forEach { section ->
                    item(key = section.title) {
                        Text(
                            section.title,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsStyle.SecondaryLabel.copy(alpha = 0.5f),
                            modifier = Modifier.padding(start = 10.dp, top = 14.dp, bottom = 4.dp),
                        )
                    }
                    section.panes.forEach { pane ->
                        item(key = pane.id) { PaneRow(pane, pane.id == open, pane.keys.count { it in changed }) { onOpen(pane.id) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountRow(account: com.ozyern.exhale.desktop.data.YouTubeAccount?, selected: Boolean, onClick: () -> Unit) {
    val sync by SoundChemCloud.status.collectAsState()
    SidebarRow(selected, onClick, Modifier.height(54.dp)) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.09f)), contentAlignment = Alignment.Center) {
            if (account?.avatar != null) {
                AsyncImage(account.avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(NavIcons.Artists, contentDescription = null, tint = SettingsStyle.SecondaryLabel, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(account?.name ?: if (AccountSession.isSignedIn) "Signed in" else "Sign in", fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = SettingsStyle.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (sync.signedIn) "Sound Chem is backed up" else "YouTube Music", fontSize = 12.sp, lineHeight = 15.sp, color = SettingsStyle.SecondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PaneRow(pane: Category, selected: Boolean, changed: Int, onClick: () -> Unit) = SidebarRow(selected, onClick, Modifier.height(34.dp)) {
    IconSquircle(pane.icon, categoryHue(pane.id) ?: MaterialTheme.colorScheme.primary, 22.dp)
    Spacer(Modifier.width(10.dp))
    Text(pane.label, fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = SettingsStyle.Label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    if (changed > 0) Box(Modifier.size(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)))
}

@Composable
private fun HitRow(hit: Hit, query: String, selected: Boolean, onClick: () -> Unit) = SidebarRow(selected, onClick, Modifier.height(46.dp)) {
    IconSquircle(hit.pane.icon, categoryHue(hit.pane.id) ?: MaterialTheme.colorScheme.primary, 22.dp)
    Spacer(Modifier.width(10.dp))
    Column(Modifier.weight(1f)) {
        CompositionLocalProvider(LocalSearchQuery provides query.trim().lowercase()) {
            Text(highlighted(hit.item.title), fontSize = 13.5.sp, lineHeight = 17.sp, color = SettingsStyle.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(hit.pane.label, fontSize = 11.5.sp, lineHeight = 14.sp, color = SettingsStyle.SecondaryLabel, maxLines = 1)
    }
}

/** A place in the list: the pointer lights the glass of the chosen one. */
@Composable
private fun SidebarRow(selected: Boolean, onClick: () -> Unit, modifier: Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val on by animateFloatAsState(if (selected) 1f else 0f, tween(160), label = "sidebar_row")
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .drawBehind {
                drawRect(accent.copy(alpha = 0.24f * on))
                if (hovered) drawRect(Color.White.copy(alpha = 0.05f))
            }
            .then(if (selected) Modifier.pointerGlow(shape, strength = 0.16f) else Modifier)
            .hoverable(interaction)
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Over the top of the pane: what scrolls under it goes dark toward the edge rather than meeting a line. */
@Composable
private fun Header(title: String, history: PaneHistory, ground: Color, sidebarHidden: Boolean, onSidebar: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(HeaderHeight + 18.dp).background(Brush.verticalGradient(0f to ground, 0.58f to ground.copy(alpha = 0.88f), 1f to ground.copy(alpha = 0f)))) {
        Row(Modifier.fillMaxWidth().height(HeaderHeight).padding(start = 20.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderButton(SidebarIcon, if (sidebarHidden) "Show the sidebar" else "Hide the sidebar", true, 18, onSidebar)
            Spacer(Modifier.width(8.dp))
            Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.06f))) {
                HeaderButton(NavIcons.ChevronRight, "Back", history.canBack, 20, history::back, turned = true)
                HeaderButton(NavIcons.ChevronRight, "Forward", history.canForward, 20, history::forward)
            }
            Spacer(Modifier.width(14.dp))
            Text(title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, color = SettingsStyle.Label, maxLines = 1)
        }
    }
}

@Composable
private fun HeaderButton(icon: ImageVector, description: String, enabled: Boolean, size: Int, onClick: () -> Unit, turned: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (hovered && enabled) 0.12f else 0f))
            .hoverable(interaction)
            .clickable(interaction, indication = null, enabled = enabled, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color.White.copy(alpha = if (enabled) 0.86f else 0.26f), modifier = Modifier.size(size.dp).graphicsLayer { rotationZ = if (turned) 180f else 0f })
    }
}

@Composable
private fun Pane(
    page: String,
    panes: List<Category>,
    hits: List<Hit>,
    query: String,
    changed: Set<String>,
    resetKey: (String) -> Unit,
    insets: ChromeInsets,
    target: RowTarget,
    settings: Settings,
    onOpen: (String) -> Unit,
) {
    val scroll = rememberScrollState()
    val intro = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (settings.reducedMotion) intro.snapTo(1f) else intro.animateTo(1f, tween(420, easing = LinearOutSlowInEasing))
    }
    val progress: () -> Float = { intro.value }
    // A page's groups are built one a frame rather than all in the first: a long one laid out every row and
    // switch at once, a 400 ms freeze on first open.
    var built by remember { mutableIntStateOf(2) }
    LaunchedEffect(Unit) {
        while (built < 64) {
            withFrameNanos { }
            built++
        }
    }
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(top = HeaderHeight + 6.dp, bottom = insets.bottom + 28.dp, start = 28.dp, end = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 700.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (page) {
                    SearchPage -> {
                        if (hits.isEmpty()) EmptySearch(query.trim())
                        CompositionLocalProvider(LocalSearchQuery provides query.trim().lowercase()) {
                            hits.take(MostHits).groupBy { it.pane }.entries.forEachIndexed { index, (pane, found) ->
                                if (index < built) GroupCard(pane.label, found.map { it.item }, scheme.primary, categoryHue(pane.id) ?: scheme.primary)
                            }
                        }
                    }
                    "about" -> AboutPage(onOpenUpdates = { onOpen("updates") }, onOpen = onOpen, progress = progress)
                    "updates" -> UpdatesPage(progress = progress)
                    else -> {
                        val pane = panes.firstOrNull { it.id == page } ?: panes.first()
                        val accent = scheme.primary
                        val here = pane.keys.filter { it in changed }
                        pane.groups.forEachIndexed { index, group ->
                            if (index < built) GroupCard(group.title, group.items, accent, categoryHue(pane.id) ?: accent, Modifier.feedIntro(index.toFloat(), progress))
                        }
                        if (here.isNotEmpty() && built > pane.groups.size) {
                            TextButton(onClick = { here.forEach(resetKey) }, modifier = Modifier.align(Alignment.End)) {
                                Text(if (here.size == 1) "Reset 1 change" else "Reset ${here.size} changes", fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(scroll),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(top = HeaderHeight, bottom = insets.bottom),
        )
    }
    LaunchedEffect(target.title) { target.scroll = scroll }
}

/** Brings a row to a third of the way down the pane when it is the one being gone to, and lights it once. */
@Composable
internal fun Modifier.arrival(title: String): Modifier {
    val target = LocalRowTarget.current ?: return this
    if (target.title != title) return this
    val light = remember { Animatable(0f) }
    var top by remember { mutableStateOf<Float?>(null) }
    val accent = MaterialTheme.colorScheme.primary
    LaunchedEffect(Unit) {
        // Until the page has come in and everything above the row is there to push it down.
        delay(260)
        top?.let { target.scroll?.animateScrollBy(it - 220f, tween(320)) }
        light.animateTo(1f, tween(160))
        delay(700)
        light.animateTo(0f, tween(600))
        target.title = null
    }
    return onGloballyPositioned { top = it.positionInRoot().y }.drawBehind { drawRect(accent.copy(alpha = 0.26f * light.value)) }
}
