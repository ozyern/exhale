/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.PreferredArtist
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.AppNavigator
import com.ozyern.exhale.desktop.ui.CardShelf
import com.ozyern.exhale.desktop.ui.EqualizerBars
import com.ozyern.exhale.desktop.ui.PlayDisc
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.WithRoom
import com.ozyern.exhale.desktop.ui.fitCards
import com.ozyern.exhale.desktop.ui.glass.glassPlate
import com.ozyern.exhale.desktop.ui.glass.specularRim
import com.ozyern.exhale.desktop.ui.itemMenu
import com.ozyern.exhale.desktop.ui.pressScale
import com.ozyern.exhale.desktop.ui.rememberArtworkColors
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.desktop.ui.thumbnailSizeFor
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.YTItem

/** Something to go straight back to: a song to play again, or an artist to open. */
internal class Resume(val key: String, val title: String, val detail: String, val image: String?, val item: YTItem, val open: () -> Unit, val play: () -> Unit)

/** The last songs played, and the listener's artists where those run out. */
internal fun resumes(history: List<SongItem>, artists: List<PreferredArtist>, player: DesktopPlayer, navigator: AppNavigator?): List<Resume> {
    val songs = history.distinctBy { it.id }.take(ResumeMost).map { song ->
        Resume("s:${song.id}", song.title, song.artists.joinToString { it.name }, song.thumbnail, song, { player.playItem(song) }, { player.playItem(song) })
    }
    val faces = artists.take(ResumeMost - songs.size).map { artist ->
        val item = ArtistItem(artist.id, artist.name, artist.thumbnail, shuffleEndpoint = null, radioEndpoint = null)
        Resume(
            "a:${artist.id}", artist.name, "Artist", artist.thumbnail, item,
            open = { navigator?.openArtist?.invoke(artist.id, artist.name, artist.thumbnail) ?: player.playArtist(artist.id) },
            play = { player.playArtist(artist.id) },
        )
    }
    return songs + faces
}

/** [resumes] in one row, as many as fit the page from end to end. */
@Composable
internal fun ResumeStrip(resumes: List<Resume>, state: PlayerState, start: Dp) {
    WithRoom(start, PageEnd) { room ->
        val fit = fitCards(room, ResumeLeast, ResumeGap, ResumeMost)
        val shown = resumes.take(fit.count)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ResumeGap)) {
            // Shared out to the last pixel, so the row ends exactly where the ones below it do.
            shown.forEach { ResumePill(it, state, Modifier.weight(1f)) }
            repeat(fit.count - shown.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun ResumePill(resume: Resume, state: PlayerState, modifier: Modifier) {
    val active = resume.item is SongItem && resume.item.id == state.current?.id
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, pressedScale = 0.97f)
    val lit = animateFloatAsState(if (hovered || active) 1f else 0f, tween(220), label = "resume_lit")
    // Only looked for once the pointer has been there.
    val colors by rememberArtworkColors(if (hovered || active) resume.image?.resizedThumbnail(120) else null)
    val tint by animateColorAsState(colors.firstOrNull() ?: Color.White.copy(alpha = 0.25f), tween(260), label = "resume_tint")
    Row(
        modifier
            .height(ResumeHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(ResumeShape)
            .drawBehind {
                drawRect(ResumeGlass)
                // The cover's own light, spilling out from under it.
                if (lit.value > 0f) {
                    val reach = size.width * 0.85f
                    drawRect(Brush.horizontalGradient(0f to tint.copy(alpha = tint.alpha * 0.42f), 0.5f to tint.copy(alpha = tint.alpha * 0.14f), 1f to Color.Transparent, startX = size.height * 0.8f, endX = size.height * 0.8f + reach), alpha = lit.value)
                }
            }
            .border(1.dp, ResumeEdge, ResumeShape)
            .itemMenu(resume.item)
            .hoverable(interaction)
            .clickable(interaction, indication = null, onClick = resume.open),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            resume.image?.resizedThumbnail(thumbnailSizeFor(ResumeHeight.value * LocalDensity.current.density)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(ResumeHeight).background(Color.White.copy(alpha = 0.05f)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(resume.title, fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(resume.detail, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // Its place is always kept, so nothing moves when it comes in.
        Box(Modifier.width(46.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            if (active && state.isPlaying && !hovered) {
                EqualizerBars(MaterialTheme.colorScheme.primary, Modifier.size(15.dp))
            } else {
                Box(
                    Modifier
                        .graphicsLayer {
                            alpha = lit.value
                            scaleX = 0.82f + 0.18f * lit.value
                            scaleY = scaleX
                        }
                        .size(30.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .clip(CircleShape)
                        .clickable(onClick = resume.play),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(TransportIcons.Play, "Play ${resume.title}", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

/** The songs picked for the listener, each a wide cover with everything about it set over its foot. */
@Composable
internal fun TopPicks(picks: List<Recommendation>, state: PlayerState, player: DesktopPlayer, start: Dp, modifier: Modifier = Modifier) {
    CardShelf("Top Picks for You", picks, { _, pick -> pick.song.id }, modifier, start, PageEnd, PickLeast, most = 4) { pick, width ->
        val active = pick.song.id == state.current?.id
        PickCard(pick, active, active && state.isPlaying, width) { if (active) player.togglePlayPause() else player.playItem(pick.song) }
    }
}

@Composable
private fun PickCard(pick: Recommendation, active: Boolean, playing: Boolean, width: Dp, onPlay: () -> Unit) {
    val song = pick.song
    val shape = RoundedCornerShape(20.dp)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by pressScale(pressed, pressedScale = 0.975f)
    val lift by animateFloatAsState(if (hovered) 1f else 0f, spring(0.75f, 320f), label = "pick_lift")
    Box(
        Modifier
            .size(width, width * PickShape)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = -4.dp.toPx() * lift
            }
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f))
            .specularRim(shape, if (hovered) 1f else 0.55f, 1.dp)
            .itemMenu(song)
            .hoverable(interaction)
            .clickable(interaction, indication = null, onClick = onPlay),
    ) {
        AsyncImage(
            song.thumbnail.resizedThumbnail(thumbnailSizeFor(width.value * LocalDensity.current.density)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = 1f + 0.03f * lift
                scaleY = scaleX
            },
        )
        Spacer(Modifier.fillMaxSize().background(PickShade))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 18.dp, end = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(pick.reason, fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.84f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.title, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artists.joinToString { it.name }, fontSize = 13.sp, lineHeight = 17.sp, color = Color.White.copy(alpha = 0.88f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(40.dp)) { if (hovered || active) PlayDisc(playing) }
        }
    }
}

/** Plates where the picks will be. */
@Composable
internal fun TopPicksPlaceholder(start: Dp) {
    WithRoom(start, PageEnd, Modifier.padding(top = ShelfGap + 44.dp)) { room ->
        val fit = fitCards(room, PickLeast, 18.dp, 4)
        Row(Modifier.shimmer(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(fit.count) { Box(Modifier.size(fit.width, fit.width * PickShape).glassPlate(RoundedCornerShape(20.dp))) }
        }
    }
}

private const val ResumeMost = 5
private val ResumeHeight = 60.dp
private val ResumeLeast = 222.dp
private val ResumeGap = 12.dp
private val ResumeShape = RoundedCornerShape(16.dp)
private val ResumeGlass = Color.White.copy(alpha = 0.045f)

/** Light along the top of a pill, and next to none below. */
private val ResumeEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.11f), Color.White.copy(alpha = 0.045f)))
private val PickLeast = 290.dp
private const val PickShape = 0.66f

/** Dark enough at the foot for white words over a white cover. */
private val PickShade = Brush.verticalGradient(0f to Color.Transparent, 0.30f to Color.Black.copy(alpha = 0.15f), 0.55f to Color.Black.copy(alpha = 0.42f), 0.76f to Color.Black.copy(alpha = 0.68f), 1f to Color.Black.copy(alpha = 0.86f))
