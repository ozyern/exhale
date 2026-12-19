package com.ozyern.exhale.ui.menu

import com.ozyern.exhale.ui.component.popupStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.AddToPlaylistSortDescendingKey
import com.ozyern.exhale.constants.AddToPlaylistSortTypeKey
import com.ozyern.exhale.constants.PlaylistSortType
import com.ozyern.exhale.library.PlaylistSummary
import com.ozyern.exhale.ui.component.PageSheet
import com.ozyern.exhale.ui.component.PlaylistListItem
import com.ozyern.exhale.ui.component.SheetButton
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference

/** The sheet a song goes into a playlist from: make a new one up top, or pick one below. */
@Composable
internal fun PlaylistPickerSheet(
    playlists: List<PlaylistSummary>,
    onCreate: () -> Unit,
    onPick: (PlaylistSummary) -> Unit,
    onDismiss: () -> Unit,
    footer: LazyListScope.() -> Unit = {},
) {
    val colors = IosTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(playlists, query) {
        if (query.isBlank()) playlists else playlists.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    PageSheet(
        onDismissRequest = onDismiss,
        header = { close ->
            Row(
                Modifier
                    .align(Alignment.CenterStart)
                    .height(44.dp)
                    .clip(ContinuousRoundedRectangle(percent = 50))
                    .background(colors.tertiarySystemFill)
                    .clickable(role = Role.Button, onClick = onCreate)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SymbolIcon(symbol = sf("plus"), contentDescription = null, size = 16.dp, tint = colors.label)
                Text(
                    stringResource(R.string.create_new_playlist),
                    style = popupStyle(TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp)),
                    color = colors.label,
                )
            }
            SheetButton(close, Modifier.align(Alignment.CenterEnd)) {
                SymbolIcon(symbol = sf("xmark"), contentDescription = stringResource(R.string.close), size = 18.dp, tint = colors.label)
            }
        },
    ) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (playlists.isNotEmpty()) {
                item(key = "search") { SearchField(query) { query = it } }
                item(key = "sort") { SortRow() }
            }
            if (shown.isEmpty() && query.isNotEmpty()) {
                item(key = "none") {
                    Text(
                        stringResource(R.string.no_results_found),
                        style = popupStyle(TextStyle(fontSize = 15.sp, textAlign = TextAlign.Center)),
                        color = colors.secondaryLabel,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    )
                }
            }
            items(shown, key = { it.id }) { playlist ->
                PlaylistListItem(playlist = playlist, modifier = Modifier.animateItem().clickable { onPick(playlist) })
            }
            footer()
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val colors = IosTheme.colors
    val style = popupStyle(TextStyle(fontSize = 16.sp, letterSpacing = (-0.3).sp, color = colors.label))
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(40.dp)
            .background(colors.tertiarySystemFill, ContinuousRoundedRectangle(12.dp))
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SymbolIcon(symbol = sf("magnifyingglass"), contentDescription = null, size = 16.dp, tint = colors.secondaryLabel)
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(IosTheme.tint),
            modifier = Modifier.weight(1f),
            decorationBox = { field ->
                Box {
                    if (query.isEmpty()) Text(stringResource(R.string.search), style = style, color = colors.secondaryLabel)
                    field()
                }
            },
        )
        if (query.isNotEmpty()) {
            SymbolIcon(
                symbol = sf("xmark.circle.fill"),
                contentDescription = stringResource(R.string.clear),
                size = 17.dp,
                tint = colors.secondaryLabel,
                modifier = Modifier.clickable { onChange("") },
            )
        }
    }
}

/** Steps through the sort orders in place: a menu can't open over the menu this sheet came from. */
@Composable
private fun SortRow() {
    val (type, setType) = rememberEnumPreference(AddToPlaylistSortTypeKey, PlaylistSortType.NAME)
    val (descending, setDescending) = rememberPreference(AddToPlaylistSortDescendingKey, false)
    val label = when (type) {
        PlaylistSortType.CREATE_DATE -> R.string.sort_by_create_date
        PlaylistSortType.NAME -> R.string.sort_by_name
        PlaylistSortType.SONG_COUNT -> R.string.sort_by_song_count
        PlaylistSortType.LAST_UPDATED -> R.string.sort_by_last_updated
    }
    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(label),
            style = popupStyle(TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium)),
            color = IosTheme.tint,
            modifier = Modifier
                .clickable(role = Role.Button) { setType(PlaylistSortType.entries[(type.ordinal + 1) % PlaylistSortType.entries.size]) }
                .padding(horizontal = 10.dp, vertical = 12.dp),
        )
        SymbolIcon(
            symbol = sf("arrow.up"),
            contentDescription = null,
            size = 14.dp,
            tint = IosTheme.tint,
            modifier = Modifier
                .clickable(role = Role.Button) { setDescending(!descending) }
                .padding(12.dp)
                .rotate(if (descending) 180f else 0f),
        )
    }
}
