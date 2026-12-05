/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.playback.queues

/** Where the user started playback from, shown above the Now Playing artwork. */
enum class PlaybackSource {
    SEARCH,
    ALBUM,
    RADIO,

    /** A named collection (playlist, library list, home shelf); labelled with the queue's title. */
    COLLECTION,
}
