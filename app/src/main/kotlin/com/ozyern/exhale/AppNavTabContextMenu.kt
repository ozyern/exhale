/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.ios.component.IosMenuItem
import com.ozyern.exhale.ui.ios.component.IosMenuSection
import com.ozyern.exhale.ui.screens.Screens
import com.ozyern.exhale.R

/**
 * The shortcuts behind a press-and-hold on a nav bar tab.
 *
 * The design system's own tab bar opens a context menu on hold with the destinations that tab leads to
 * but the bar has no room for. Only real routes here -- a menu entry that navigates
 * nowhere is worse than no menu, so a destination with nothing to offer returns an empty
 * list and simply has no menu (see FloatingNavBar's tabContextMenu).
 */
@Composable
internal fun navTabContextMenu(
    screen: Screens,
    navController: NavController,
): List<IosMenuSection> {
    @Composable
    fun item(@StringRes titleId: Int, symbol: String, route: String) = IosMenuItem(
        title = stringResource(titleId),
        icon = { SymbolIcon(symbol = sf(symbol), contentDescription = null) },
        onClick = { navController.navigate(route) },
    )

    val items = when (screen) {
        Screens.Home -> listOf(
            item(R.string.history, "clock.arrow.circlepath", "history"),
            item(R.string.stats, "chart.bar", "stats"),
            item(R.string.together, "person.2", "listen_together/party"),
        )
        Screens.Library -> listOf(
            item(R.string.history, "clock.arrow.circlepath", "history"),
            item(R.string.stats, "chart.bar", "stats"),
            item(R.string.music_chem, "flask", "music_chem"),
            item(R.string.account, "person.crop.circle", "account"),
        )
        Screens.Search -> listOf(
            item(R.string.tab_explore, "square.grid.2x2", Screens.Explore.route),
            item(R.string.charts, "chart.line.uptrend.xyaxis", "charts_screen"),
            item(R.string.new_release_albums, "sparkles", "new_release"),
            item(R.string.mood_and_genres, "theatermasks", "mood_and_genres"),
        )
        else -> emptyList()
    }
    return if (items.isEmpty()) emptyList() else listOf(IosMenuSection(items))
}
