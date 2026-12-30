/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.ozyern.exhale.ui.component.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.compat.IconButton
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.screens.library.apple.SfStyle
import com.ozyern.exhale.ui.utils.combinedBounceClick
import com.ozyern.exhale.ui.utils.resize
import com.ozyern.exhale.utils.joinByBullet

/** The one best answer to a search, large: the artwork, what it is, and play for a song. */
@Composable
fun SearchTopResult(
    item: YTItem,
    playing: Boolean,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ink = IosTheme.colors.label
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .combinedBounceClick(onClick = onOpen, onLongClick = onMenu)
            .clip(ContinuousRoundedRectangle(20.dp))
            .background(ink.copy(alpha = 0.08f))
            .padding(12.dp),
    ) {
        val artShape = if (item is ArtistItem) CircleShape else ContinuousRoundedRectangle(12.dp)
        Box {
            AsyncImage(
                model = item.thumbnail?.resize(400, 400),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(96.dp)
                    .shadow(10.dp, artShape, ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.35f))
                    .clip(artShape),
            )
            if (item is SongItem) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(34.dp)
                        .shadow(6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(IosTheme.tint),
                ) {
                    SymbolIcon(
                        symbol = sf(if (playing) "pause.fill" else "play.fill"),
                        contentDescription = stringResource(R.string.play),
                        size = 14.dp,
                        tint = Color.White,
                    )
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = item.title,
                style = SfStyle(21.sp, 25.sp, FontWeight.Bold, (-0.5).sp),
                color = ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            describe(item).filterNot { it.isNullOrBlank() }.forEach { line ->
                Text(
                    text = line.orEmpty(),
                    style = SfStyle(15.sp, 20.sp, FontWeight.Normal, (-0.23).sp),
                    color = ink.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onMenu, modifier = Modifier.size(32.dp)) {
            SymbolIcon(symbol = sf("ellipsis"), contentDescription = stringResource(R.string.more_options), size = 18.dp, tint = ink.copy(alpha = 0.6f))
        }
    }
}

/** Who made it, then what it is. */
@Composable
private fun describe(item: YTItem): List<String?> = when (item) {
    is SongItem -> listOf(
        item.artists.joinToString { it.name },
        stringResource(if (item.isVideoSong) R.string.search_kind_video else R.string.search_kind_song),
    )
    is AlbumItem -> listOf(
        item.artists?.joinToString { it.name },
        joinByBullet(stringResource(R.string.search_kind_album), item.year?.toString()),
    )
    is ArtistItem -> listOf(stringResource(R.string.search_kind_artist))
    is PlaylistItem -> listOf(item.author?.name, stringResource(R.string.search_kind_playlist))
}
