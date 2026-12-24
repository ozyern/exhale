/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.screens.moments

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.ozyern.exhale.LocalDatabase
import com.ozyern.exhale.LocalPlayerAwareWindowInsets
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.db.entities.LyricMoment
import com.ozyern.exhale.db.entities.LyricMomentStyle
import com.ozyern.exhale.extensions.toMediaItem
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.playback.queues.ListQueue
import com.ozyern.exhale.ui.component.LocalMenuState
import com.ozyern.exhale.ui.component.MoreMenuItem
import com.ozyern.exhale.ui.component.ScreenScaffold
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.component.share.LyricsShareLine
import com.ozyern.exhale.ui.component.share.LyricsShareRequest
import com.ozyern.exhale.ui.component.share.LyricsShareSheet
import com.ozyern.exhale.ui.component.share.LyricsShareSong
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.player.rememberArtworkMeshPalette
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.utils.backToMain
import com.ozyern.exhale.utils.rememberAppIcon
import com.ozyern.exhale.ui.component.topBarContentPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

const val LyricMomentsRoute = "lyric_moments"

@Composable
fun LyricMomentsScreen(navController: NavController) {
    val database = LocalDatabase.current.get()
    val playerConnection = LocalPlayerConnection.current
    val menuState = LocalMenuState.current
    val scope = rememberCoroutineScope()
    val appIcon = rememberAppIcon()
    val moments by remember(database) { database.lyricMoments() }.collectAsState(initial = null)
    var shareRequest by remember { mutableStateOf<LyricsShareRequest?>(null) }
    val listState = rememberLazyListState()

    fun play(moment: LyricMoment) {
        val connection = playerConnection ?: return
        scope.launch {
            val stored = withContext(Dispatchers.IO) { database.song(moment.songId).first() }
            val item = stored?.toMediaItem() ?: MediaMetadata(
                id = moment.songId,
                title = moment.title,
                artists = listOf(MediaMetadata.Artist(id = null, name = moment.artist)),
                duration = -1,
                thumbnailUrl = moment.artworkUrl,
            ).toMediaItem()
            connection.playQueue(ListQueue(title = moment.title, items = listOf(item), position = moment.startMs ?: 0L))
        }
    }

    fun share(moment: LyricMoment) {
        shareRequest = LyricsShareRequest(
            song = LyricsShareSong(id = moment.songId, title = moment.title, artist = moment.artist, album = moment.album),
            artworkUrl = moment.artworkUrl,
            lines = moment.lineList.map { if (it == LyricMoment.GAP) LyricsShareLine.Gap else LyricsShareLine(text = it) },
            markRes = appIcon.previewRes,
        )
    }

    fun showActions(moment: LyricMoment) {
        menuState.showQuick {
            MoreMenuItem(symbol = "play.fill", label = stringResource(R.string.lyric_moment_play)) {
                menuState.dismiss(); play(moment)
            }
            MoreMenuItem(symbol = "square.and.arrow.up", label = stringResource(R.string.share)) {
                menuState.dismiss(); share(moment)
            }
            MoreMenuItem(symbol = "paintpalette", label = stringResource(R.string.lyric_moment_change_style)) {
                menuState.dismiss()
                val next = LyricMomentStyle.entries[(LyricMomentStyle.of(moment.style).ordinal + 1) % LyricMomentStyle.entries.size]
                scope.launch(Dispatchers.IO) { database.query { updateLyricMomentStyle(moment.id, next.name) } }
            }
            MoreMenuItem(symbol = "trash", label = stringResource(R.string.delete)) {
                menuState.dismiss()
                scope.launch(Dispatchers.IO) { database.query { deleteLyricMoment(moment.id) } }
            }
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.lyric_moments),
        titleAlpha = 1f,
        onBack = { navController.navigateUp() },
        onBackLongClick = { navController.backToMain() },
    ) {
        val list = moments
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyMoments(Modifier.align(Alignment.Center))
            else -> {
                val insets = LocalPlayerAwareWindowInsets.current.asPaddingValues()
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = topBarContentPadding() + 8.dp,
                        bottom = insets.calculateBottomPadding() + 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(list, key = { it.id }, contentType = { "lyric_moment" }) { moment ->
                        LyricMomentCard(
                            moment = moment,
                            onClick = { play(moment) },
                            onLongClick = { showActions(moment) },
                            modifier = Modifier
                                .animateItem()
                                .tiltWithScroll(listState, moment.id),
                        )
                    }
                }
            }
        }
    }

    shareRequest?.let { request -> LyricsShareSheet(request = request, onDismiss = { shareRequest = null }) }
}

/**
 * Leans a card back as it travels away from the middle of the list: a few degrees about its own
 * horizontal axis, read in the layer so scrolling never recomposes the card.
 */
private fun Modifier.tiltWithScroll(state: LazyListState, key: Any): Modifier = graphicsLayer {
    val info = state.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@graphicsLayer
    val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
    val itemCenter = item.offset + item.size / 2f
    val distance = ((itemCenter - viewportCenter) / info.viewportSize.height.coerceAtLeast(1)).coerceIn(-1f, 1f)
    rotationX = -distance * MaxTiltDegrees
    val shrink = 1f - abs(distance) * 0.05f
    scaleX = shrink
    scaleY = shrink
    cameraDistance = 14f * density
}

private const val MaxTiltDegrees = 9f

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LyricMomentCard(
    moment: LyricMoment,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val style = LyricMomentStyle.of(moment.style)
    val palette = rememberArtworkMeshPalette(moment.artworkUrl.takeIf { style == LyricMomentStyle.Artwork })
    val look = remember(style, palette) { cardLook(style, palette.colors) }
    val shape = remember { ContinuousRoundedRectangle(28.dp) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 600f),
        label = "momentPress",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .background(look.background)
            .border(Dp.Hairline, look.hairline, shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    onClick()
                },
                onLongClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onLongClick()
                },
            )
            .padding(horizontal = 24.dp, vertical = 26.dp),
    ) {
        Text(
            text = "\u201C",
            color = look.accent,
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.height(30.dp),
        )
        Spacer(Modifier.height(6.dp))
        moment.lineList.forEach { line ->
            val gap = line == LyricMoment.GAP
            Text(
                text = line,
                color = if (gap) look.muted else look.text,
                fontSize = if (gap) 18.sp else 24.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = moment.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(ContinuousRoundedRectangle(9.dp))
                    .background(look.hairline),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = moment.title,
                    color = look.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = moment.artist,
                    color = look.muted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            moment.startMs?.let { start ->
                Spacer(Modifier.width(12.dp))
                Text(
                    text = formatTimestamp(start),
                    color = look.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(ContinuousRoundedRectangle(10.dp))
                        .background(look.accent.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyMoments(modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.padding(horizontal = 40.dp),
    ) {
        SymbolIcon(
            symbol = sf("bookmark"),
            contentDescription = null,
            tint = AppTheme.colorScheme.onSurfaceVariant,
            size = 40.dp,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.lyric_moments_empty_title),
            color = AppTheme.colorScheme.onSurface,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.lyric_moments_empty_body),
            color = AppTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

private class CardLook(
    val background: Brush,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val hairline: Color,
)

private fun cardLook(style: LyricMomentStyle, artwork: List<Color>): CardLook = when (style) {
    LyricMomentStyle.Obsidian -> CardLook(
        background = Brush.verticalGradient(listOf(Color.Black, Color.Black)),
        text = Color.White,
        muted = Color.White.copy(alpha = 0.5f),
        accent = Color.White.copy(alpha = 0.85f),
        hairline = Color.White.copy(alpha = 0.14f),
    )
    LyricMomentStyle.Gold -> CardLook(
        background = Brush.verticalGradient(listOf(Color(0xFF17130B), Color(0xFF050403))),
        text = Color(0xFFF6EBD2),
        muted = Color(0xFFF6EBD2).copy(alpha = 0.5f),
        accent = Color(0xFFD9B46A),
        hairline = Color(0xFFD9B46A).copy(alpha = 0.32f),
    )
    LyricMomentStyle.Emerald -> CardLook(
        background = Brush.verticalGradient(listOf(Color(0xFF0B2A20), Color(0xFF020B08))),
        text = Color(0xFFE6F7EF),
        muted = Color(0xFFE6F7EF).copy(alpha = 0.5f),
        accent = Color(0xFF4FD8A4),
        hairline = Color(0xFF4FD8A4).copy(alpha = 0.28f),
    )
    LyricMomentStyle.Artwork -> {
        val first = artwork.firstOrNull() ?: Color(0xFF2A2A2E)
        val second = artwork.getOrNull(1) ?: first
        CardLook(
            background = Brush.linearGradient(
                listOf(lerp(first, Color.Black, 0.45f), lerp(second, Color.Black, 0.78f)),
            ),
            text = Color.White,
            muted = Color.White.copy(alpha = 0.55f),
            accent = lerp(first, Color.White, 0.55f),
            hairline = Color.White.copy(alpha = 0.16f),
        )
    }
}

private fun formatTimestamp(ms: Long): String {
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}
