/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.CatalogueResults
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.ui.Keycap
import com.ozyern.exhale.desktop.ui.LoadingRing
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.OptionsMenuStyle
import com.ozyern.exhale.desktop.ui.glass.GlassSheet
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.desktop.ui.typingField
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.PlaylistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem

/** Somewhere to go or something to do by name, offered beside the music. */
class QuickAction(val title: String, val icon: ImageVector, val keys: List<String> = emptyList(), val run: () -> Unit)

private sealed interface Hit {
    class Music(val item: YTItem) : Hit
    class Words(val text: String, val recent: Boolean) : Hit
    class Do(val action: QuickAction) : Hit
}

/**
 * Ctrl+K: one field over whatever is open, its answers under it, all from the keyboard. Enter plays a
 * song or opens a page, Shift+Enter lines a song up next, and the last row takes the words to the
 * Search page.
 */
@Composable
fun QuickSearch(
    open: Boolean,
    player: DesktopPlayer,
    actions: List<QuickAction>,
    onOpen: (YTItem) -> Unit,
    onSearchPage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val model = remember { SearchModel(scope) }
    var at by remember { mutableIntStateOf(0) }
    val history by DesktopPrefs.searchHistory.collectAsState()
    val query = model.query.trim()
    val hits = remember(query, model.results, model.searchedQuery, actions, history) {
        if (query.isEmpty()) {
            history.take(4).map { Hit.Words(it, recent = true) } + actions.map { Hit.Do(it) }
        } else {
            val found = model.results?.takeIf { model.showingResults }?.best(query).orEmpty()
            actions.filter { it.title.contains(query, ignoreCase = true) }.take(2).map { Hit.Do(it) } +
                found.map { Hit.Music(it) } +
                Hit.Words(query, recent = false)
        }
    }
    LaunchedEffect(query, model.searchedQuery) { at = 0 }
    LaunchedEffect(open) { if (open) model.clear() }

    fun pick(hit: Hit, next: Boolean = false) {
        when (hit) {
            is Hit.Music -> {
                DesktopPrefs.recordSearch(query)
                val song = hit.item as? SongItem
                if (next && song != null) player.playNext(song) else onOpen(hit.item)
                onDismiss()
            }
            is Hit.Words -> if (hit.recent) {
                model.updateQuery(hit.text)
            } else {
                onSearchPage(hit.text)
                onDismiss()
            }
            is Hit.Do -> {
                onDismiss()
                hit.action.run()
            }
        }
    }

    fun onKey(event: KeyEvent): Boolean {
        val step = when (event.key) {
            Key.DirectionDown -> 1
            Key.DirectionUp -> -1
            Key.Tab -> if (event.isShiftPressed) -1 else 1
            else -> 0
        }
        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
        val again = event.isCtrlPressed && event.key == Key.K
        if (event.type == KeyEventType.KeyDown) {
            when {
                step != 0 && hits.isNotEmpty() -> at = (at + step).mod(hits.size)
                enter -> hits.getOrNull(at)?.let { pick(it, next = event.isShiftPressed) }
                again -> onDismiss()
            }
        }
        return step != 0 || enter || again
    }

    GlassSheet(open, width = 620.dp, onDismiss = onDismiss, onKey = ::onKey) {
        Field(model)
        Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(0.75.dp).background(OptionsMenuStyle.Separator))
        Hits(hits, at, onAim = { at = it }, onPick = { pick(it) })
        Hints(hits.getOrNull(at))
    }
}

@Composable
private fun Field(model: SearchModel) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(NavIcons.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (model.query.isEmpty()) Text("Songs, artists, lyrics, or a page", fontSize = 18.sp, color = Color.White.copy(alpha = 0.45f), maxLines = 1)
            BasicTextField(
                value = model.query,
                onValueChange = model::updateQuery,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, color = Color.White),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).typingField(),
            )
        }
        if (model.searching) LoadingRing(Modifier.size(16.dp), color = Color.White.copy(alpha = 0.8f), stroke = 2.dp)
    }
}

@Composable
private fun ColumnScope.Hits(hits: List<Hit>, at: Int, onAim: (Int) -> Unit, onPick: (Hit) -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(at) {
        val seen = list.layoutInfo.visibleItemsInfo
        if (seen.isNotEmpty() && (at <= seen.first().index || at >= seen.last().index)) list.animateScrollToItem((at - 2).coerceAtLeast(0))
    }
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(8.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
        modifier = Modifier.weight(1f, fill = false),
    ) {
        itemsIndexed(hits) { index, hit -> HitRow(hit, index == at, onAim = { onAim(index) }, onClick = { onPick(hit) }) }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HitRow(hit: Hit, aimed: Boolean, onAim: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (aimed) OptionsMenuStyle.Highlight else Color.Transparent)
            // A list moving under a still pointer isn't the pointer choosing a row.
            .onPointerEvent(PointerEventType.Move) { onAim() }
            .keepsTyping()
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .height(if (hit is Hit.Music) 52.dp else 40.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (hit) {
            is Hit.Music -> {
                val item = hit.item
                AsyncImage(
                    item.thumbnail?.resizedThumbnail(120),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(38.dp).clip(if (item is ArtistItem) CircleShape else RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = 0.08f)),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = LocalTextStyle.current.merge(OptionsMenuStyle.RowText), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.about(), fontSize = 12.sp, lineHeight = 16.sp, color = OptionsMenuStyle.SecondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            is Hit.Words -> {
                Icon(if (hit.recent) NavIcons.Recent else NavIcons.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(horizontal = 10.dp).size(18.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    if (hit.recent) hit.text else "Everything for “${hit.text}”",
                    style = LocalTextStyle.current.merge(OptionsMenuStyle.RowText),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            is Hit.Do -> {
                Icon(hit.action.icon, contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(horizontal = 10.dp).size(18.dp))
                Spacer(Modifier.width(12.dp))
                Text(hit.action.title, style = LocalTextStyle.current.merge(OptionsMenuStyle.RowText), maxLines = 1, modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { hit.action.keys.forEach { Keycap(it) } }
            }
        }
    }
}

@Composable
private fun Hints(hit: Hit?) {
    val song = (hit as? Hit.Music)?.item is SongItem
    Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 14.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Hint("↵", if (song) "Play" else "Open")
        if (song) Hint("⇧ ↵", "Play next")
        Hint("↑ ↓", "Move")
        Hint("Esc", "Close")
    }
}

@Composable
private fun Hint(key: String, does: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(key, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.8f))
    Text(does, fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.5f))
}

/** A handful, the surest first: an artist called by name, then the best match, then the rest. */
private fun CatalogueResults.best(query: String): List<YTItem> =
    (artists.filter { it.title.bare() == query.bare() }.take(1) + listOfNotNull(top) + library.take(2) + songs.take(4) + artists.take(1) + albums.take(2) + playlists.take(1)).distinctBy { it.id }.take(9)

private fun YTItem.about(): String = when (this) {
    is SongItem -> artists.joinToString { it.name }
    is AlbumItem -> listOfNotNull("Album", artists?.joinToString { it.name }, year?.toString()).joinToString(" · ")
    is ArtistItem -> "Artist"
    is PlaylistItem -> listOfNotNull("Playlist", author?.name).joinToString(" · ")
}

private fun String.bare() = trim().lowercase().removePrefix("the ")
