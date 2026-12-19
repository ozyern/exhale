/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.screens.settings.integrations

import com.ozyern.exhale.ui.component.settingsGlyph
import androidx.compose.material3.ExperimentalMaterial3Api
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.component.IntegrationCard
import com.ozyern.exhale.ui.component.IntegrationCardItem
import com.ozyern.exhale.ui.screens.settings.SettingsPage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IntegrationScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    SettingsPage(
        navController = navController,
        title = stringResource(R.string.integrations),
        pageColor = AppTheme.colorScheme.background,
        horizontalPadding = 16.dp,
    ) {
        IntegrationCard(
            title = "Services",
            items = listOf(
                IntegrationCardItem(
                    icon = settingsGlyph(R.drawable.glyph_discord),
                    title = { Text(stringResource(R.string.discord_integration)) },
                    onClick = {
                        navController.navigate("settings/integrations/discord")
                    }
                ),
                IntegrationCardItem(
                    icon = settingsGlyph(R.drawable.glyph_lastfm),
                    title = { Text(stringResource(R.string.lastfm_integration)) },
                    onClick = {
                        navController.navigate("settings/integrations/lastfm")
                    }
                )
            )
        )
    
    }
}
