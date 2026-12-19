/**
 * Exhale Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import com.ozyern.exhale.ui.component.LocalHideScreenBack
import com.ozyern.exhale.ui.screens.navigationBuilder
import com.ozyern.exhale.ui.utils.PageMotion

/**
 * The right-hand side of landscape Settings: every settings page opens here, beside the sidebar,
 * with its own back stack. A page that leads on (a hub row, About's changelog) pushes inside the
 * pane; picking something in the sidebar starts the pane again from that page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsDetailPane(
    paneNav: NavHostController,
    startRoute: String,
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
) {
    val activity = LocalContext.current.findActivity() ?: return
    val snackbarHostState = remember { SnackbarHostState() }
    val entry by paneNav.currentBackStackEntryAsState()
    // Read through the entry so this recomposes as the pane's stack changes.
    val atRoot = entry != null && paneNav.previousBackStackEntry == null
    CompositionLocalProvider(
        LocalSettingsPane provides true,
        LocalHideScreenBack provides atRoot,
    ) {
        com.ozyern.exhale.ui.utils.TrackBackSwipes()
        NavHost(
            navController = paneNav,
            startDestination = startRoute,
            enterTransition = { PageMotion.enter(initialState.destination.route, targetState.destination.route) },
            exitTransition = { PageMotion.exit(initialState.destination.route, targetState.destination.route) },
            popEnterTransition = { PageMotion.popEnter(initialState.destination.route, targetState.destination.route, initialState.id) },
            popExitTransition = { PageMotion.popExit(initialState.destination.route, targetState.destination.route, initialState.id) },
            modifier = modifier,
        ) {
            navigationBuilder(
                navController = paneNav,
                scrollBehavior = scrollBehavior,
                activity = activity,
                snackbarHostState = snackbarHostState,
            )
        }
    }
}

/** Starts the pane again from [route], as picking a row in the sidebar does. */
internal fun NavHostController.showInPane(route: String) {
    if (currentDestination?.route == route && previousBackStackEntry == null) return
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
