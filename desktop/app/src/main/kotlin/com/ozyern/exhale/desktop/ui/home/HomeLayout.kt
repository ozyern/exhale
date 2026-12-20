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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.ListeningLog
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.EqualizerBars
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.glass.GlassChip
import com.ozyern.exhale.desktop.ui.glass.GlassChipRow
import com.ozyern.exhale.desktop.ui.glass.glassPlate
import com.ozyern.exhale.desktop.ui.glass.specularRim
import com.ozyern.exhale.desktop.ui.itemMenu
import com.ozyern.exhale.desktop.ui.pressScale
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.pages.HomePage
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The parts of Home that Settings can reorder or hide, in the order they come by default. */
enum class HomeSection(val title: String, val glyph: String) {
    Moods("Moods", "spark"),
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

/** The moods YouTube Music offers over its home page. */
@Composable
internal fun MoodChips(chips: List<HomePage.Chip>, start: Dp, onOpen: (HomePage.Chip) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier) {
        GlassChipRow {
            LazyRow(contentPadding = PaddingValues(start = start, end = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(chips, key = { it.title }) { chip -> GlassChip(chip.title, selected = false) { onOpen(chip) } }
            }
        }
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

/** The songs played most, as a grid of covers two rows deep. */
@Composable
internal fun ListenAgainGrid(songs: List<SongItem>, state: PlayerState, player: DesktopPlayer, start: Dp) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = start, end = 40.dp)) {
        val columns = (maxWidth / 148.dp).toInt().coerceIn(3, ListenAgainCount / 2)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            songs.take(columns * 2).chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { song -> ListenAgainTile(song, state, player, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ListenAgainTile(song: SongItem, state: PlayerState, player: DesktopPlayer, modifier: Modifier) {
    val active = song.id == state.current?.id
    val shape = RoundedCornerShape((LocalSettings.current.artworkCorner + 4).dp)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, hovered, pressedScale = 0.95f, hoverScale = 1.02f)
    Column(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .hoverable(interaction)
            .itemMenu(song)
            .clickable(interaction, indication = null) { if (active) player.togglePlayPause() else player.playItem(song) },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(Color.White.copy(alpha = 0.06f)).specularRim(shape, 0.4f)) {
            AsyncImage(song.thumbnail.resizedThumbnail(360), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (active || hovered) {
                Box(Modifier.align(Alignment.BottomEnd).padding(9.dp).size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                    if (active && state.isPlaying) EqualizerBars(Color.White, Modifier.size(13.dp)) else Icon(TransportIcons.Play, "Play", tint = Color.White, modifier = Modifier.size(15.dp))
                }
            }
        }
        Text(
            song.title,
            fontSize = 12.5.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.92f),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 7.dp, start = 2.dp, end = 2.dp),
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

/** Covers where the feature cards will be. */
@Composable
internal fun FeaturePlaceholder(start: Dp) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        val width = featureWidth(maxWidth - start - 40.dp)
        Row(Modifier.padding(start = start).shimmer(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(3) { Box(Modifier.size(width, width / 1.5f + 54.dp).glassPlate(RoundedCornerShape(16.dp))) }
        }
    }
}

private const val ListenAgainCount = 16
private const val HalfLifeDays = 14.0
