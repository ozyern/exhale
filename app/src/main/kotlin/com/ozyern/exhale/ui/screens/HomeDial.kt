/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens

import com.ozyern.exhale.ui.utils.bleedStart
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.db.entities.Song
import com.ozyern.exhale.extensions.toMediaItem
import com.ozyern.exhale.playback.queues.ListQueue
import com.ozyern.exhale.ui.component.NavigationTitle
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.theme.AppPage
import com.ozyern.exhale.ui.utils.combinedBounceClick
import com.ozyern.exhale.ui.utils.plusStart
import com.music.innertube.models.YTItem

private const val DialColumns = 3
private const val DialRows = 3
private const val DialPageSize = DialColumns * DialRows
private const val DialPages = 3
/** Fewer than two full rows is a shelf, not a dial. */
internal const val DialMinimum = 6
private val DialGap = 8.dp

/** What the dial shows: pinned items, then what YouTube Music says to play again, then this phone's history. */
internal fun dialEntries(
    deps: HomeSectionDeps,
    title: String,
    pinned: List<YTItem>,
    listenAgain: List<YTItem>,
    recent: List<Song>,
): List<ShelfEntry> {
    val online = (pinned + listenAgain).distinctBy { it.id }
    val known = online.mapTo(HashSet()) { it.id }
    val songs = recent.distinctBy { it.id }.filter { it.id !in known }
    return (online.map { it.toShelfEntry(deps) } + songs.mapIndexed { index, song ->
        ShelfEntry(
            id = song.id,
            thumbnailUrl = song.song.thumbnailUrl,
            title = song.song.title,
            subtitle = song.artists.joinToString { it.name },
            onClick = {
                deps.playerConnection.playQueue(
                    ListQueue(title = title, items = songs.map { it.toMediaItem() }, startIndex = index),
                )
            },
            pop = HomePop.Local(song),
        )
    }).take(DialPageSize * DialPages)
        // Whole rows only: a gap in the last one reads as something that failed to load.
        .let { it.take(it.size - it.size % DialColumns) }
}

/** Listen Again at the top of Home: three by three covers, a page at a time. */
internal fun LazyListScope.homeDial(
    deps: HomeSectionDeps,
    title: String,
    entries: List<ShelfEntry>,
    recent: List<Song>,
) {
    if (entries.size < DialMinimum) return
    item(key = "home_dial_title", contentType = "section_title") {
        NavigationTitle(
            title = title,
            modifier = Modifier.animateItem(),
            onPlayAllClick = recent.takeIf { it.isNotEmpty() }?.let { songs ->
                { deps.playerConnection.playQueue(ListQueue(title = title, items = songs.map { it.toMediaItem() })) }
            },
        )
    }
    item(key = "home_dial", contentType = "home_dial") {
        val pages = entries.chunked(DialPageSize)
        val pager = rememberPagerState { pages.size }
        // Runs under the side bar's glass like the other shelves, its first tiles padded back in line.
        BoxWithConstraints(Modifier.fillMaxWidth().animateItem().bleedStart(deps.sideInset)) {
            val tile = (maxWidth - deps.sideInset - AppPage.Gutter * 2 - DialGap * (DialColumns - 1)) / DialColumns
            // A lone short page is as tall as its rows; paged ones share the full height.
            val rows = if (pages.size > 1) DialRows else (entries.size + DialColumns - 1) / DialColumns
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                HorizontalPager(
                    state = pager,
                    contentPadding = PaddingValues(horizontal = AppPage.Gutter).plusStart(deps.sideInset),
                    pageSpacing = DialGap,
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.height(tile * rows + DialGap * (rows - 1)),
                ) { page ->
                    // When the entries shrink (two pages to one), the pager can still compose the old
                    // last page for a frame before it reads the new count: that page is simply gone.
                    val items = pages.getOrNull(page) ?: return@HorizontalPager
                    Column(verticalArrangement = Arrangement.spacedBy(DialGap)) {
                        items.chunked(DialColumns).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(DialGap)) {
                                row.forEach { entry -> DialTile(entry, deps, tile) }
                            }
                        }
                    }
                }
                if (pages.size > 1) DialDots(pager, pages.size)
            }
        }
    }
}

@Composable
private fun DialTile(entry: ShelfEntry, deps: HomeSectionDeps, size: Dp) {
    val pop = entry.pop
    if (pop == null) DialTileBody(entry, size, Modifier.combinedBounceClick(onClick = entry.onClick))
    else HomePopMenu(pop, deps, entry.thumbnailUrl, entry.title, entry.subtitle, entry.onClick) { DialTileBody(entry, size) }
}

@Composable
private fun DialTileBody(entry: ShelfEntry, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(ContinuousRoundedRectangle(14.dp))
            .background(AppTheme.colorScheme.surfaceContainer),
    ) {
        AsyncImage(
            model = entry.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size),
        )
        Text(
            text = entry.title,
            color = Color.White,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.1).sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                .padding(start = 9.dp, end = 9.dp, top = 22.dp, bottom = 8.dp),
        )
    }
}

@Composable
private fun DialDots(pager: PagerState, count: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(top = 12.dp),
    ) {
        repeat(count) { index ->
            val lit by animateFloatAsState(if (pager.currentPage == index) 1f else 0f, label = "dialDot")
            Box(
                Modifier
                    .width(6.dp)
                    .height(6.dp)
                    .graphicsLayer { alpha = 0.28f + 0.6f * lit }
                    .clip(CircleShape)
                    .background(AppTheme.colorScheme.onSurface),
            )
        }
    }
}
