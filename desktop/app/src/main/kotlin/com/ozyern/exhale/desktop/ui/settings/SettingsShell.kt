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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.desktop.data.AccountSession
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.ContentLocale
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.data.NetworkProxy
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.data.UpdateChecker
import com.ozyern.exhale.desktop.integrations.SoundChemCloud
import com.ozyern.exhale.desktop.ui.AppShortcuts
import com.ozyern.exhale.desktop.ui.Chord
import com.ozyern.exhale.desktop.ui.Command
import com.ozyern.exhale.desktop.ui.Doomsday
import com.ozyern.exhale.desktop.ui.FruitcakeSignature
import com.ozyern.exhale.desktop.ui.KeyMap
import com.ozyern.exhale.desktop.ui.KnitEdge
import com.ozyern.exhale.desktop.ui.LocalSharedScopes
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.SharedScopes
import com.ozyern.exhale.desktop.ui.feedIntro
import com.ozyern.exhale.desktop.ui.glass.pointerGlow
import com.ozyern.exhale.desktop.ui.glass.specularRim
import com.ozyern.exhale.desktop.ui.glass.topEdgeBlur
import com.ozyern.exhale.desktop.ui.home.ChromeInsets
import com.ozyern.exhale.desktop.ui.signature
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

private val SidebarWidth = 300.dp
private val PaneWidth = 740.dp
private val HeaderHeight = 60.dp

/**
 * Settings laid out for a wide screen: its title, one search over every setting, the
 * account and the places on cards down the left, and the place chosen in a column of its own beside them.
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
    val history = remember { PaneHistory(currentPane(startPage ?: System.getenv("EXHALE_SETTINGS") ?: "appearance")) }
    var query by remember { mutableStateOf(startQuery) }
    var chosen by remember(query) { mutableIntStateOf(0) }
    val target = remember { RowTarget() }
    val sections = remember(settings, account) { arrange(categories(settings, onSignIn, onEditTaste, onHomeInputsChanged, onDiscordLogin), settings) }
    val panes = remember(sections) { sections.flatMap { it.panes } }
    val listed = remember(sections) { sections.listed }
    val changed = remember(settings) { AppSettings.changedKeys(settings) }
    val hits = remember(query, panes) { find(query, panes) }
    val searchFocus = remember { FocusRequester() }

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
        val now = places.indexOfFirst { it.id == rootOf(history.current) }
        places.getOrNull((now + by).coerceIn(0, places.lastIndex))?.let { open(it.id) }
    }

    val step by rememberUpdatedState(::step)
    DisposableEffect(Unit) {
        AppShortcuts.overlay = overlay@{ event ->
            if (event.type != KeyEventType.KeyDown) return@overlay false
            when {
                Chord.of(event) in KeyMap.keys(Command.Search) && (Chord.of(event).whileTyping || !AppShortcuts.typing) -> {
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
        // Pure black means it, whatever theme is over it: nothing of its picture shows through. The knitted one is black itself.
        black && settings.signature !== FruitcakeSignature -> Color.Black
        settings.signature != null -> Color.Transparent
        else -> SettingsStyle.PageFill
    }
    CompositionLocalProvider(LocalChangedKeys provides changed, LocalReset provides resetKey, LocalRowTarget provides target, LocalOpenPane provides { open(it) }) {
        Row(Modifier.fillMaxSize().background(ground).padding(start = insets.start)) {
            Sidebar(
                listed, hits, query, chosen, rootOf(history.current), account, searchFocus,
                onQuery = { query = it },
                onStep = { step(it) },
                onEnter = { hits.getOrNull(chosen)?.let { open(it.pane.id, it.item.title) } },
                onHit = { open(it.pane.id, it.item.title) },
                onOpen = { open(it) },
                insets = insets,
                modifier = Modifier.width(SidebarWidth).fillMaxHeight(),
            )
            Box(Modifier.weight(1f).fillMaxHeight()) {
                // One transition scope for the pages, so About's picture can grow into Software Update's.
                val rows = rememberLayerBackdrop()
                SharedTransitionLayout(Modifier.fillMaxSize().layerBackdrop(rows)) {
                    val transition = this
                    AnimatedContent(
                        targetState = if (query.isBlank()) history.current else SearchPage,
                        transitionSpec = {
                            val way = if (history.forward) 1 else -1
                            (fadeIn(tween(220)) + slideInHorizontally(spring(0.86f, 380f)) { way * it / 12 } + scaleIn(spring(0.86f, 380f), 0.985f)) togetherWith
                                (fadeOut(tween(110)) + slideOutHorizontally(tween(220)) { -way * it / 26 } + scaleOut(tween(220), 0.985f))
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
                    title = if (query.isNotBlank()) "Search" else pane?.label.orEmpty(),
                    parent = PaneParents[history.current]?.takeIf { query.isBlank() }?.let { id -> panes.firstOrNull { it.id == id } },
                    canBack = query.isNotBlank() || history.canBack || history.current in PaneParents,
                    onBack = {
                        when {
                            query.isNotBlank() -> query = ""
                            history.canBack -> history.back()
                            else -> PaneParents[history.current]?.let { open(it) }
                        }
                    },
                    onParent = { open(it) },
                    ground = if (ground == Color.Transparent) Color(0xFF060908) else ground,
                    blends = ground == Color.Transparent,
                    rows = rows,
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
    "song_mix" to "automix auto mix crossfade gapless dj blend fade transition",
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
    account: com.ozyern.exhale.desktop.data.YouTubeAccount?,
    focus: FocusRequester,
    onQuery: (String) -> Unit,
    onStep: (Int) -> Unit,
    onEnter: () -> Unit,
    onHit: (Hit) -> Unit,
    onOpen: (String) -> Unit,
    insets: ChromeInsets,
    modifier: Modifier,
) {
    val update by UpdateChecker.available.collectAsState()
    Column(modifier.padding(start = 16.dp, end = 4.dp)) {
        Text(
            "Settings",
            fontSize = 31.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
            color = SettingsStyle.Label,
            modifier = Modifier.padding(start = 6.dp, top = 16.dp, bottom = 12.dp),
        )
        SearchPill(query, focus, onStep, onEnter, onQuery)
        LazyColumn(
            state = rememberLazyListState(),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = insets.bottom + 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (query.isNotBlank()) {
                item(key = "hits") {
                    Column(Modifier.fillMaxWidth().settingsGroup().padding(vertical = 5.dp)) {
                        if (hits.isEmpty()) Text("No settings found", fontSize = 14.sp, color = SettingsStyle.SecondaryLabel, modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp))
                        hits.take(SidebarHits).forEachIndexed { index, hit -> HitRow(hit, query, index == chosen) { onHit(hit) } }
                    }
                }
            } else {
                item(key = "account") { AccountCard(account, current == "account") { onOpen("account") } }
                sections.forEachIndexed { index, section ->
                    item(key = index) {
                        Column(Modifier.fillMaxWidth().settingsGroup().padding(vertical = 5.dp)) {
                            section.panes.forEach { pane ->
                                PaneRow(
                                    pane,
                                    selected = pane.id == current,
                                    note = update?.tag?.takeIf { pane.id == "about" },
                                ) { onOpen(pane.id) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val SidebarHits = 14

/** Who is signed in, and whether Your Sound Chem is safe in their Google Account. */
@Composable
private fun AccountCard(account: com.ozyern.exhale.desktop.data.YouTubeAccount?, selected: Boolean, onClick: () -> Unit) {
    val sync by SoundChemCloud.status.collectAsState()
    val scheme = MaterialTheme.colorScheme
    val tint = LocalSettings.current.signature?.accent ?: Color.White
    val shape = RoundedCornerShape(SettingsStyle.CardRadius)
    val interaction = remember { MutableInteractionSource() }
    val on = animateFloatAsState(if (selected) 1f else 0f, tween(180), label = "account_card")
    Row(
        Modifier
            .fillMaxWidth()
            .elasticPress(interaction)
            .settingsGroup(shape)
            .drawBehind { drawRect(tint.copy(alpha = 0.10f * on.value)) }
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(start = 14.dp, end = 12.dp, top = 13.dp, bottom = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.09f)), contentAlignment = Alignment.Center) {
            if (account?.avatar != null) {
                AsyncImage(account.avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                SettingsGlyph("person", 26.dp)
            }
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(account?.name ?: if (AccountSession.isSignedIn) "Signed in" else "Sign in", fontSize = 16.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, color = SettingsStyle.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(5.dp))
            when {
                sync.syncing -> StatusPill("Syncing", scheme.primary)
                sync.signedIn -> StatusPill("Sound Chem synced", LocalSettings.current.signature?.accent ?: Color(0xFF34C759))
                else -> StatusPill("Sound Chem on this PC only", SettingsStyle.SecondaryLabel)
            }
        }
        Icon(NavIcons.ChevronRight, contentDescription = null, tint = SettingsStyle.SecondaryLabel.copy(alpha = 0.5f), modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun PaneRow(pane: Category, selected: Boolean, note: String?, onClick: () -> Unit) = SidebarRow(selected, onClick, Modifier.height(54.dp)) {
    categoryGlyph(pane.id)?.let { SettingsGlyph(it) }
    Spacer(Modifier.width(SettingsStyle.IconGap))
    Text(pane.label, fontSize = 14.5.sp, lineHeight = 20.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = SettingsStyle.Label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    if (note != null) StatusPill("1", Color(0xFFFF5247))
}

@Composable
private fun HitRow(hit: Hit, query: String, selected: Boolean, onClick: () -> Unit) = SidebarRow(selected, onClick, Modifier.height(54.dp)) {
    SettingsGlyph(rowGlyph(hit.item.key, hit.item.title) ?: categoryGlyph(rootOf(hit.pane.id)) ?: "sliders")
    Spacer(Modifier.width(SettingsStyle.IconGap))
    Column(Modifier.weight(1f)) {
        CompositionLocalProvider(LocalSearchQuery provides query.trim().lowercase()) {
            Text(highlighted(hit.item.title), fontSize = 14.5.sp, lineHeight = 19.sp, color = SettingsStyle.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(hit.pane.label, fontSize = 12.sp, lineHeight = 15.sp, color = SettingsStyle.SecondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A place on a card: the one open wears a soft pill whose edge catches the pointer. */
@Composable
private fun SidebarRow(selected: Boolean, onClick: () -> Unit, modifier: Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val on = animateFloatAsState(if (selected) 1f else 0f, tween(180), label = "sidebar_row")
    val over = animateFloatAsState(if (hovered) 1f else 0f, tween(120), label = "sidebar_hover")
    val tint = LocalSettings.current.signature?.accent ?: Color.White
    val shape = RoundedCornerShape(17.dp)
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 5.dp)
            .elasticPress(interaction)
            .clip(shape)
            .drawBehind { drawRect(tint.copy(alpha = 0.115f * on.value + 0.035f * over.value)) }
            .then(if (selected) Modifier.pointerGlow(shape, strength = 0.14f).specularRim(shape, strength = 0.22f, width = 0.8.dp) else Modifier)
            .hoverable(interaction)
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Where you are, and the way back. What scrolls under it loses its edges before it reaches the top. */
@Composable
private fun Header(
    title: String,
    parent: Category?,
    canBack: Boolean,
    onBack: () -> Unit,
    onParent: (String) -> Unit,
    ground: Color,
    /** Over a picture rather than a plain ground: its shade comes in from the left instead of starting at a line. */
    blends: Boolean,
    rows: Backdrop,
) {
    Box(Modifier.fillMaxWidth().height(HeaderHeight + 18.dp)) {
        if (LocalSettings.current.signature === FruitcakeSignature) KnitEdge(LocalSettings.current.pureBlack, Modifier.fillMaxSize(), whole = 0.45f) else {
            Box(Modifier.fillMaxSize().topEdgeBlur(rows, blurRadius = 12.dp))
            val edge = if (blends) {
                Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                    drawContent()
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.12f to Color.Black, 0.9f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                }
            } else {
                Modifier
            }
            val strength = if (blends) 0.72f else 1f
            Box(Modifier.fillMaxSize().then(edge).background(Brush.verticalGradient(0f to ground.copy(alpha = strength), 0.5f to ground.copy(alpha = 0.84f * strength), 1f to ground.copy(alpha = 0f))))
        }
        Row(
            Modifier.align(Alignment.TopCenter).padding(horizontal = 28.dp).widthIn(max = PaneWidth).fillMaxWidth().height(HeaderHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canBack) {
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .size(36.dp)
                        .elasticPress(interaction)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.085f))
                        .pointerGlow(CircleShape, radius = 40.dp, strength = 0.2f)
                        .clickable(interaction, indication = null, onClickLabel = "Back", onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(NavIcons.ChevronRight, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(21.dp).graphicsLayer { rotationZ = 180f })
                }
                Spacer(Modifier.width(14.dp))
            }
            if (parent != null) {
                Text(
                    parent.label,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = SettingsStyle.SecondaryLabel,
                    maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onParent(parent.id) }.padding(horizontal = 4.dp, vertical = 2.dp),
                )
                Icon(NavIcons.ChevronRight, contentDescription = null, tint = SettingsStyle.SecondaryLabel.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 4.dp).size(17.dp))
            }
            Text(title, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, color = SettingsStyle.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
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
            Column(Modifier.widthIn(max = PaneWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (page) {
                    SearchPage -> {
                        if (hits.isEmpty()) EmptySearch(query.trim())
                        CompositionLocalProvider(LocalSearchQuery provides query.trim().lowercase()) {
                            hits.take(MostHits).groupBy { it.pane }.entries.forEachIndexed { index, (pane, found) ->
                                if (index < built) GroupCard(pane.label, found.map { it.item }, scheme.primary)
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
                            if (index < built) GroupCard(group.title, group.items, accent, Modifier.feedIntro(index.toFloat(), progress))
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
