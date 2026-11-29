/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The artwork is shrunk to this many pixels across: just its colours and their layout. */
private const val WASH_SMALL_PX = 18

/** Then drawn back up to this, smoothly, so the screen's own scaling adds no blockiness. */
private const val WASH_LARGE_PX = 144

/**
 * The artwork as a soft wash of its own colours, the way a watch music player fills the screen
 * behind its controls. Made once per picture, off the main thread, and drawn as a plain image:
 * a live blur over the whole screen was redone on every frame the watch drew, which made every
 * animation over it stutter. Null until it is ready, or when there is no artwork.
 */
@Composable
internal fun rememberArtworkWash(artwork: Bitmap?): ImageBitmap? {
    val wash by produceState<ImageBitmap?>(initialValue = null, artwork) {
        value = artwork?.let { source ->
            withContext(Dispatchers.Default) {
                runCatching {
                    // Two filtered passes: shrinking straight to a few pixels would sample, not average.
                    val mid = Bitmap.createScaledBitmap(source, WASH_SMALL_PX * 4, WASH_SMALL_PX * 4, true)
                    val small = Bitmap.createScaledBitmap(mid, WASH_SMALL_PX, WASH_SMALL_PX, true)
                    val large = Bitmap.createScaledBitmap(small, WASH_LARGE_PX, WASH_LARGE_PX, true)
                    if (mid !== source) mid.recycle()
                    small.recycle()
                    large.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    return wash
}
