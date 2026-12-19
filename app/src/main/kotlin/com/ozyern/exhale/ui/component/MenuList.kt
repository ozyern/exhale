package com.ozyern.exhale.ui.component

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.designsystem.glass.ExhaleGlassTokens

/**
 * Where a familiar action sits in a song, album, artist or playlist menu. Declared in display order,
 * and the same in every menu, so "Add to playlist" is always found in the same place; an action
 * without a place follows these, in the order it was written.
 */
enum class MenuPlace(internal val symbol: String? = null, internal val glyph: () -> ImageVector? = { null }) {
    Play("play.fill"),
    Shuffle("shuffle"),
    PlayNext(glyph = { MenuGlyphs.PlayNext }),
    Queue(glyph = { MenuGlyphs.Queue }),
    Playlist(glyph = { MenuGlyphs.Playlist }),
    Library,
    Like,
    Album("opticaldisc.fill"),
    Artist("person.fill"),
    Share("square.and.arrow.up"),
}

@DslMarker
private annotation class MenuListDsl

@MenuListDsl
class MenuListScope internal constructor() {
    internal val items = mutableListOf<@Composable () -> Unit>()

    /** Emits one or more rows; a row may carry a [MenuPlace] that moves it up the list. */
    fun item(content: @Composable () -> Unit) {
        items += content
    }
}

/**
 * The rows of a full menu: one flat list, the everyday actions first and the rest a scroll away.
 * Each item's rows are laid out directly by the list, which is what lets them sort together.
 */
@Composable
fun MenuList(
    modifier: Modifier = Modifier,
    width: Dp = ExhaleGlassTokens.MoreMenu.MinWidthDp.dp,
    content: MenuListScope.() -> Unit,
) {
    val items = MenuListScope().apply(content).items
    Layout(
        content = { items.forEach { it() } },
        modifier = modifier
            .width(width)
            .heightIn(max = ExhaleGlassTokens.MoreMenu.QuickMaxHeightDp.dp)
            .verticalScroll(remember { ScrollState(0) })
            .padding(vertical = ExhaleGlassTokens.MoreMenu.VerticalPaddingDp.dp),
    ) { measurables, constraints ->
        val row = Constraints(minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth)
        val rows = measurables
            .sortedBy { (it.parentData as? MenuPlace)?.ordinal ?: Int.MAX_VALUE }
            .map { it.measure(row) }
        layout(constraints.maxWidth, rows.sumOf { it.height }) {
            var y = 0
            rows.forEach {
                it.placeRelative(0, y)
                y += it.height
            }
        }
    }
}

internal fun Modifier.menuPlace(place: MenuPlace?): Modifier = if (place == null) this else then(MenuPlaceData(place))

private data class MenuPlaceData(val place: MenuPlace) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = place
}
