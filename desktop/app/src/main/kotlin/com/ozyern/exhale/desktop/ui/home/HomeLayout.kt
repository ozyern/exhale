/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.ListeningLog
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.CardShelf
import com.ozyern.exhale.desktop.ui.PlayDisc
import com.ozyern.exhale.desktop.ui.RowArrows
import com.ozyern.exhale.desktop.ui.glass.GlassChip
import com.ozyern.exhale.desktop.ui.glass.specularRim
import com.ozyern.exhale.desktop.ui.itemMenu
import com.ozyern.exhale.desktop.ui.pressScale
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.desktop.ui.thumbnailSizeFor
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.pages.HomePage
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The parts of Home that Settings can reorder or hide, in the order they come by default. */
enum class HomeSection(val title: String, val glyph: String) {
    Moods("Moods", "spark"),
    JumpBackIn("Jump Back In", "history"),
    TopPicks("Top Picks for You", "star"),
    ListenAgain("Listen Again", "repeat"),
    RecentlyPlayed("Recently Played", "history_pause"),
    Mixes("Your Mix and Similar Artists", "shuffle"),
    Stations("Stations for You", "radio"),
    Artists("Artists You Might Like", "person"),
    Releases("New Releases", "album"),
    Feed("More from YouTube Music", "streams"),
}

/** One section and whether it shows. */
data class HomeSlot(val section: HomeSection, val shown: Boolean)

/** Read from a setting like `TopPicks,-Moods,Feed`: a dash hides one, and one it doesn't name keeps its usual place. */
fun homeLayout(saved: String): List<HomeSlot> {
    val named = saved.split(',').mapNotNull { entry ->
        val section = HomeSection.entries.firstOrNull { it.name == entry.trim().removePrefix("-") } ?: return@mapNotNull null
        HomeSlot(section, shown = !entry.trim().startsWith("-"))
    }.distinctBy { it.section }.toMutableList()
    HomeSection.entries.forEach { section ->
        if (named.none { it.section == section }) named.add(section.ordinal.coerceAtMost(named.size), HomeSlot(section, shown = true))
    }
    return named
}

fun List<HomeSlot>.saved(): String = joinToString(",") { if (it.shown) it.section.name else "-" + it.section.name }

/** The moods Home can be turned to; [chosen] is lit in the accent. */
@Composable
internal fun MoodChips(chips: List<HomePage.Chip>, chosen: HomePage.Chip?, start: Dp, onChoose: (HomePage.Chip) -> Unit, modifier: Modifier = Modifier) {
    val row = rememberLazyListState()
    Row(modifier.fillMaxWidth().padding(end = PageEnd), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), row, contentPadding = PaddingValues(start = start, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(chips, key = { it.title }) { chip -> GlassChip(chip.title, selected = chip.title == chosen?.title) { onChoose(chip) } }
        }
        RowArrows(row, Modifier.padding(start = 10.dp))
    }
}

/** What has been played most, with plays from a fortnight ago counting half as much as today's. */
@Composable
internal fun rememberListenAgain(history: List<SongItem>): State<List<SongItem>> = produceState(history.take(ListenAgainCount), history) {
    value = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val weights = HashMap<String, Double>()
        val songs = LinkedHashMap<String, SongItem>()
        ListeningLog.all().forEach { play ->
            val days = (now - play.at).coerceAtLeast(0) / 86_400_000.0
            weights.merge(play.song.id, 0.5.pow(days / HalfLifeDays), Double::plus)
            songs[play.song.id] = play.song
        }
        (songs.values.sortedByDescending { weights[it.id] } + history).distinctBy { it.id }.take(ListenAgainCount)
    }
}

/** The songs played most, two rows of covers deep, turning a view at a time. */
@Composable
internal fun ListenAgain(songs: List<SongItem>, state: PlayerState, player: DesktopPlayer, start: Dp, modifier: Modifier = Modifier) {
    val pairs = remember(songs) { songs.chunked(2) }
    val least = if (LocalSettings.current.gridSize == "SMALL") 142.dp else 172.dp
    CardShelf("Listen Again", pairs, { _, pair -> pair.first().id }, modifier, start, PageEnd, least, most = 6, onPlayAll = { player.play(songs, 0) }) { pair, width ->
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            pair.forEach { song -> ListenAgainTile(song, state, player, width) }
        }
    }
}

@Composable
private fun ListenAgainTile(song: SongItem, state: PlayerState, player: DesktopPlayer, width: Dp) {
    val active = song.id == state.current?.id
    val shape = RoundedCornerShape(LocalSettings.current.artworkCorner.dp)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, hovered, pressedScale = 0.96f, hoverScale = 1.02f)
    Column(
        Modifier
            .width(width)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .hoverable(interaction)
            .itemMenu(song)
            .clickable(interaction, indication = null) { if (active) player.togglePlayPause() else player.playItem(song) },
    ) {
        Box(Modifier.size(width).clip(shape).background(Color.White.copy(alpha = 0.06f)).specularRim(shape, if (hovered) 1f else 0.4f)) {
            AsyncImage(song.thumbnail.resizedThumbnail(thumbnailSizeFor(width.value * LocalDensity.current.density)), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (active || hovered) PlayDisc(playing = active && state.isPlaying, modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp))
        }
        Text(
            song.title,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            // Two lines' room whether it needs them or not, so the row beneath starts level.
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 2.dp, end = 2.dp),
        )
    }
}

/** A band of light passing over placeholders while a page loads. */
internal fun Modifier.shimmer(): Modifier = composed {
    val sweep by rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = -0.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(tween(1_500, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer_sweep",
    )
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val at = size.width * sweep
        val half = 220.dp.toPx()
        drawRect(
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.5f), Color.White, Color.White.copy(alpha = 0.5f)),
                start = Offset(at - half, 0f),
                end = Offset(at + half, half * 0.5f),
            ),
            blendMode = BlendMode.DstIn,
        )
    }
}

/** From the right edge of the page to what is on it. */
internal val PageEnd = 40.dp

/** From one shelf to the title of the next. */
internal val ShelfGap = 30.dp

private const val ListenAgainCount = 24
private const val HalfLifeDays = 14.0
