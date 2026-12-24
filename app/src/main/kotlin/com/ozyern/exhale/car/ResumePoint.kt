/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.car

import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.models.PersistedPlaybackSnapshot

/** Where playback stopped: the saved queue, the song in it and the place in the song. */
internal data class ResumePoint(val title: String?, val items: List<MediaMetadata>, val index: Int, val positionMs: Long)

/** Null when the snapshot holds nothing to play. A place outside the queue falls back to its nearest song. */
internal fun PersistedPlaybackSnapshot.resumePoint(): ResumePoint? {
    val saved = queue?.takeIf { it.items.isNotEmpty() } ?: return null
    val index = saved.mediaItemIndex.coerceIn(saved.items.indices)
    val position = if (index == saved.mediaItemIndex) saved.position.coerceAtLeast(0L) else 0L
    val lengthMs = saved.items[index].duration.takeIf { it > 0 }?.times(1_000L)
    // Saved as the song ran out: starting there would skip straight past it.
    val finished = lengthMs != null && position >= lengthMs - END_MARGIN_MS
    return ResumePoint(saved.title, saved.items, index, if (finished) 0L else position)
}

private const val END_MARGIN_MS = 1_500L
