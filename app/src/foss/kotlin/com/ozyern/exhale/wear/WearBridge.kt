/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import com.ozyern.exhale.models.MediaMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * The FOSS build has no Google Play services, so no Wear OS Data Layer: the watch app pairs with
 * the GMS build only. Same shape as the GMS bridge so the service needs no flavor checks.
 */
@Suppress("UNUSED_PARAMETER")
class WearBridge(
    context: Context,
    scope: CoroutineScope,
    players: StateFlow<ExoPlayer?>,
    current: StateFlow<MediaMetadata?>,
    lyricsFor: (String) -> Flow<String?>,
    streams: () -> DataSource.Factory,
) {
    fun start() = Unit

    fun stop() = Unit
}
