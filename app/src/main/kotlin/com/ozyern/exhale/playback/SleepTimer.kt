/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.ozyern.exhale.playback.PlaybackSleepTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class SleepTimer(
    private val scope: CoroutineScope,
    var player: Player,
    /** Holds the music down to this share of its volume, 0 to 1. */
    private val setFade: (Float) -> Unit,
) : Player.Listener {
    private val policy = PlaybackSleepTimer(
        scope = scope,
        nowMillis = System::currentTimeMillis,
        pausePlayback = {
            player.pause()
            // Back to full for whenever playback is started again.
            setFade(1f)
        },
    )

    val sharedPolicy: PlaybackSleepTimer get() = policy

    var triggerTime by mutableLongStateOf(-1L)
        private set
    var pauseWhenSongEnd by mutableStateOf(false)
        private set
    /** Songs still to finish while [pauseWhenSongEnd]. */
    var songsLeft by mutableIntStateOf(0)
        private set
    val isActive: Boolean
        get() = policy.state.value.isActive

    init {
        scope.launch {
            policy.state.collect { state ->
                triggerTime = state.triggerTimeMs
                pauseWhenSongEnd = state.pauseWhenTrackEnds
                songsLeft = state.tracksLeft
            }
        }
        // The last stretch of a timed sleep fades the music out rather than cutting it: the
        // volume eases down over [FADE_MS] and the pause lands on silence. Cleared or
        // restarted, the fade lets go and the volume comes back.
        scope.launch {
            policy.state.map { it.triggerTimeMs }.distinctUntilChanged().collectLatest { trigger ->
                if (trigger < 0L) {
                    setFade(1f)
                    return@collectLatest
                }
                val fadeStart = trigger - FADE_MS
                // A timer set again part-way through a fade starts over from the full volume.
                if (fadeStart > System.currentTimeMillis()) setFade(1f)
                delay((fadeStart - System.currentTimeMillis()).coerceAtLeast(0L))
                while (true) {
                    val left = trigger - System.currentTimeMillis()
                    if (left <= 0L) break
                    val t = (left.toFloat() / FADE_MS).coerceIn(0f, 1f)
                    // Eased: loudness falls evenly to the ear rather than dropping off late.
                    setFade(t * t)
                    delay(FADE_STEP_MS)
                }
                setFade(0f)
            }
        }
    }

    fun start(minute: Int) {
        policy.start(minute)
    }

    fun startAfterSongs(songs: Int) = policy.startAfterTracks(songs)

    /** Also called when crossfade swaps the session player. */
    fun notifySongTransition() = pauseAtSongEnd()

    fun clear() = policy.clear()

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        pauseAtSongEnd()
    }

    override fun onPlaybackStateChanged(
        @Player.State playbackState: Int,
    ) {
        if (playbackState == Player.STATE_ENDED) pauseAtSongEnd()
    }

    private fun pauseAtSongEnd() {
        policy.onTrackEnded()
    }

    private companion object {
        /** The fade before a timed sleep pauses. */
        const val FADE_MS = 30_000L
        const val FADE_STEP_MS = 50L
    }
}
