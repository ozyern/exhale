/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.ui.glass.GlassChip
import com.ozyern.exhale.desktop.ui.glass.stillGlass
import kotlinx.coroutines.launch

/** Cards that fill a row exactly: how many, and how wide each is. */
class CardFit(val count: Int, val width: Dp)

/** As many cards of at least [least] as [room] holds, widened to meet both ends of it. */
fun fitCards(room: Dp, least: Dp, gap: Dp, most: Int = 12): CardFit {
    val count = ((room + gap) / (least + gap)).toInt().coerceIn(1, most)
    return CardFit(count, (room - gap * (count - 1)) / count)
}

/** The room left between [start] and [end]. */
@Composable
fun WithRoom(start: Dp, end: Dp, modifier: Modifier = Modifier, content: @Composable (Dp) -> Unit) =
    BoxWithConstraints(modifier.fillMaxWidth().padding(start = start, end = end)) { content(maxWidth) }

/** A shelf's heading: its title, which opens the rest of it where there is more, and what can be done with it. */
@Composable
fun ShelfHeader(
    title: String,
    modifier: Modifier = Modifier,
    onMore: (() -> Unit)? = null,
    onPlayAll: (() -> Unit)? = null,
    row: LazyListState? = null,
) {
    Row(modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).then(if (onMore != null) Modifier.clickable(onClick = onMore) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (onMore != null) {
                Icon(NavIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp).size(17.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        if (onPlayAll != null) GlassChip("Play all", selected = false, icon = TransportIcons.Play, onClick = onPlayAll)
        if (row != null) RowArrows(row, Modifier.padding(start = 10.dp))
    }
}

/** Previous and next for a row that scrolls sideways; nothing where all of it already shows. */
@Composable
fun RowArrows(row: LazyListState, modifier: Modifier = Modifier) {
    if (!row.canScrollBackward && !row.canScrollForward) return
    val scope = rememberCoroutineScope()
    fun turn(way: Int) {
        val info = row.layoutInfo
        // A whole view of cards, so the ones left behind are never cut.
        val whole = info.visibleItemsInfo.filter { it.offset >= info.viewportStartOffset - 2 && it.offset + it.size <= info.viewportEndOffset + 2 }
        val step = whole.takeIf { it.isNotEmpty() }?.let { it.last().offset + it.last().size + info.mainAxisItemSpacing - it.first().offset }
            ?: (info.viewportEndOffset - info.viewportStartOffset)
        scope.launch { row.animateScrollBy(way * step.toFloat(), spring(dampingRatio = 1f, stiffness = 170f)) }
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Arrow("Previous", -1, row.canScrollBackward) { turn(-1) }
        Arrow("Next", 1, row.canScrollForward) { turn(1) }
    }
}

@Composable
private fun Arrow(description: String, way: Int, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val ink by animateFloatAsState(if (!enabled) 0.28f else if (hovered) 1f else 0.78f, tween(140), label = "arrow")
    Box(
        Modifier
            .size(30.dp)
            .stillGlass(CircleShape)
            .hoverable(interaction)
            .clickable(interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(NavIcons.ChevronRight, contentDescription = description, tint = Color.White.copy(alpha = ink), modifier = Modifier.size(17.dp).graphicsLayer { if (way < 0) rotationZ = 180f })
    }
}

/**
 * A titled row of cards that turns a view at a time. The cards are sized to fill it, so none is ever cut
 * at the edge; [least] is the narrowest one may be. [content] is given the width its card has.
 */
@Composable
fun <T> CardShelf(
    title: String,
    items: List<T>,
    key: (Int, T) -> Any,
    modifier: Modifier = Modifier,
    start: Dp = 0.dp,
    end: Dp = 0.dp,
    least: Dp = 158.dp,
    most: Int = 12,
    gap: Dp = 18.dp,
    onMore: (() -> Unit)? = null,
    onPlayAll: (() -> Unit)? = null,
    content: @Composable (T, Dp) -> Unit,
) {
    val row = rememberLazyListState()
    Column(modifier.fillMaxWidth()) {
        ShelfHeader(title, Modifier.padding(start = start, end = end), onMore, onPlayAll, row)
        Spacer(Modifier.height(10.dp))
        // Room for a card to grow under the pointer without being cut.
        val bleed = 8.dp
        WithRoom((start - bleed).coerceAtLeast(0.dp), (end - bleed).coerceAtLeast(0.dp)) { room ->
            val inset = if (start >= bleed) bleed else 0.dp
            val fit = fitCards(room - inset * 2, least, gap, most)
            // Whole pixels, those left over going to the first cards of each view, so every row ends in one line.
            val density = LocalDensity.current
            val spare = with(density) { (room - inset * 2).roundToPx() - gap.roundToPx() * (fit.count - 1) }
            fun width(at: Int) = with(density) { (spare / fit.count + if (at % fit.count < spare % fit.count) 1 else 0).toDp() }
            LazyRow(
                state = row,
                contentPadding = PaddingValues(horizontal = inset),
                horizontalArrangement = Arrangement.spacedBy(gap),
                modifier = Modifier.fillMaxWidth(),
            ) {
                itemsIndexed(items, key = key, contentType = { _, _ -> title }) { at, item ->
                    Box(Modifier.width(width(at))) { content(item, width(at)) }
                }
            }
        }
    }
}
