/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.screens.settings

import com.ozyern.exhale.ui.component.settingsGlyph
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Switch
import com.ozyern.exhale.ui.ios.compat.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.CanvasSource
import com.ozyern.exhale.constants.CanvasSourceKey
import com.ozyern.exhale.constants.CanvasThumbnailAnimationKey
import com.ozyern.exhale.ui.component.IosSettingsGroup
import com.ozyern.exhale.ui.component.IosSettingsItem
import com.ozyern.exhale.ui.ios.compat.Switch
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CanvasSelection(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val (canvasThumbnailAnimation, onCanvasThumbnailAnimationChange) = rememberPreference(
        CanvasThumbnailAnimationKey,
        defaultValue = true
    )
    val (canvasSource, onCanvasSourceChange) = rememberEnumPreference(
        CanvasSourceKey,
        defaultValue = CanvasSource.AUTO
    )

    SettingsPage(
        navController = navController,
        title = stringResource(R.string.exhale_canvas),
        pageColor = AppTheme.colorScheme.background,
        horizontalPadding = 16.dp,
    ) {
        Text(
            text = stringResource(R.string.exhale_canvas_desc),
            style = AppTheme.typography.bodyMedium,
            color = AppTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 24.dp, top = 16.dp)
        )

        IosSettingsGroup(
            items = listOf(
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_canvas),
                    title = { Text(stringResource(R.string.use_canvas)) },
                    trailingContent = { Switch(checked = canvasThumbnailAnimation, onCheckedChange = onCanvasThumbnailAnimationChange) },
                    onClick = { onCanvasThumbnailAnimationChange(!canvasThumbnailAnimation) },
                ),
            ),
        )

        Spacer(modifier = Modifier.height(24.dp))

        IosSettingsGroup(
            title = stringResource(R.string.canvas_source),
            items = listOf(
                IosSettingsItem(
                    selected = canvasSource == CanvasSource.AUTO,
                    title = { Text(stringResource(R.string.canvas_source_auto)) },
                    description = { Text(stringResource(R.string.canvas_source_auto_desc)) },
                    enabled = canvasThumbnailAnimation,
                    onClick = { onCanvasSourceChange(CanvasSource.AUTO) }
                ),
                IosSettingsItem(
                    selected = canvasSource == CanvasSource.APPLE_MUSIC,
                    title = { Text(stringResource(R.string.canvas_source_apple_music)) },
                    description = { Text(stringResource(R.string.canvas_source_apple_music_desc)) },
                    enabled = canvasThumbnailAnimation,
                    onClick = { onCanvasSourceChange(CanvasSource.APPLE_MUSIC) }
                ),
                IosSettingsItem(
                    selected = canvasSource == CanvasSource.EXHALE,
                    title = { Text(stringResource(R.string.canvas_source_exhale)) },
                    description = { Text(stringResource(R.string.canvas_source_exhale_desc)) },
                    enabled = canvasThumbnailAnimation,
                    onClick = { onCanvasSourceChange(CanvasSource.EXHALE) }
                ),
                IosSettingsItem(
                    selected = canvasSource == CanvasSource.TIDAL,
                    title = { Text(stringResource(R.string.canvas_source_tidal)) },
                    description = { Text(stringResource(R.string.canvas_source_tidal_desc)) },
                    enabled = canvasThumbnailAnimation,
                    onClick = { onCanvasSourceChange(CanvasSource.TIDAL) }
                ),
                IosSettingsItem(
                    selected = canvasSource == CanvasSource.SPOTIFY,
                    title = { Text(stringResource(R.string.canvas_source_spotify)) },
                    description = { Text(stringResource(R.string.canvas_source_spotify_desc)) },
                    enabled = canvasThumbnailAnimation,
                    onClick = { onCanvasSourceChange(CanvasSource.SPOTIFY) }
                )
            )
        )
        Spacer(modifier = Modifier.height(36.dp))
    
    }
}
