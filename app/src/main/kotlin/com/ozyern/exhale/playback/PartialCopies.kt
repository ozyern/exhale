package com.ozyern.exhale.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata

/**
 * Lets go of the part of [key] already stored when the stream about to continue it is a different
 * file, as when another client answers with another format: the two would be joined into one that
 * plays as noise from the seam on. True when there was such a part.
 */
@OptIn(UnstableApi::class)
internal fun Cache.dropForeignPart(key: String, nextLength: Long?): Boolean {
    val stored = ContentMetadata.getContentLength(getContentMetadata(key))
    if (!isForeignPart(stored, nextLength) || getCachedSpans(key).isEmpty()) return false
    removeResource(key)
    return true
}

internal fun isForeignPart(storedLength: Long, nextLength: Long?): Boolean =
    storedLength > 0 && nextLength != null && nextLength > 0 && storedLength != nextLength
