/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.playback

/**
 * The volume a player plays at outside a crossfade: what the listener chose, times whatever is holding it
 * down for now. Each cause keeps its own share, so when one lets go the volume returns to where the others
 * put it, and nobody has to remember a level to go back to.
 */
class OutputLevel {
    var chosen = 1f
        set(value) { field = share(value) }
    var muted = false

    /** Another app talking over the music. */
    var focusDuck = 1f
        set(value) { field = share(value) }

    /** A join request asking for attention. */
    var requestDuck = 1f
        set(value) { field = share(value) }

    /** The last stretch of a sleep timer. */
    var sleepFade = 1f
        set(value) { field = share(value) }

    val value: Float
        get() = if (muted) 0f else chosen * focusDuck * requestDuck * sleepFade

    private fun share(value: Float) = if (value.isFinite()) value.coerceIn(0f, 1f) else 1f
}
