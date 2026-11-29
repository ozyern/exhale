/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * "Continue on watch" from the phone's own screens. The Wear bridge (GMS build only) reports
 * whether a watch is connected and whether it is the speaker, and carries out the requests;
 * the FOSS build never reports a watch, so the option never shows there.
 */
object WatchHandoff {
    enum class Request { REFRESH, PLAY_ON_WATCH, PLAY_ON_PHONE }

    private val _watchName = MutableStateFlow<String?>(null)
    /** The connected watch's name, or null when no watch running Exhale is connected. */
    val watchName: StateFlow<String?> = _watchName.asStateFlow()

    private val _onWatch = MutableStateFlow(false)
    /** True while the watch plays the phone's queue. */
    val onWatch: StateFlow<Boolean> = _onWatch.asStateFlow()

    private val _requests = MutableSharedFlow<Request>(extraBufferCapacity = 4)
    internal val requests: SharedFlow<Request> = _requests

    /** Looks for a connected watch again, e.g. when the output sheet opens. */
    fun refresh() { _requests.tryEmit(Request.REFRESH) }

    /** The watch takes over the phone's queue where it is; the phone pauses. */
    fun continueOnWatch() { _requests.tryEmit(Request.PLAY_ON_WATCH) }

    /** The music comes back from the watch and plays on here. */
    fun playOnPhone() { _requests.tryEmit(Request.PLAY_ON_PHONE) }

    internal fun report(watchName: String?, onWatch: Boolean) {
        _watchName.value = watchName
        _onWatch.value = onWatch && watchName != null
        if (!onWatch) speaker = null
    }

    /** What the watch's player is doing while it is the speaker, as it last reported. */
    class SpeakerStatus(
        val playing: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        /** Wall clock when the report arrived, to carry the position on from. */
        val receivedAtMs: Long,
    ) {
        fun positionAt(nowMs: Long): Long {
            val at = positionMs + if (playing) (nowMs - receivedAtMs).coerceAtLeast(0) else 0
            return if (durationMs > 0) at.coerceAtMost(durationMs) else at
        }
    }

    /** Set by the Wear bridge while the watch plays: the phone's controls show and drive it. */
    @Volatile var speaker: SpeakerStatus? = null
        internal set

    /** Sends the phone's transport to the watch's player; set by the Wear bridge. */
    @Volatile internal var commandWatch: ((com.ozyern.exhale.connect.ConnectAction, Long?) -> Unit)? = null

    /** The watch reported: the phone's screens and the system's media controls follow it. */
    internal fun speakerChanged(status: SpeakerStatus?, jumped: Boolean) {
        speaker = status
        com.ozyern.exhale.phoneconnect.PcMirror.changed(jumped)
    }
}
