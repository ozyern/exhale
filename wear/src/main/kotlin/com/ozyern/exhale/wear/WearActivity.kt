/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import com.ozyern.exhale.wear.ui.LyricsScreen
import com.ozyern.exhale.wear.ui.PlayerScreen
import com.ozyern.exhale.wear.playback.Speaker
import com.ozyern.exhale.wearlink.Command

/**
 * Exhale on the watch. It listens to the phone only between onStart and onStop: off screen it does
 * nothing at all, so the watch is free to sleep (or hand over to its low-power chip).
 */
class WearActivity : ComponentActivity() {
    private lateinit var link: PhoneLink

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        link = PhoneLink(this, lifecycleScope)
        setContent { ExhaleWearApp(link) }
        // An update the phone sent that needs the wearer's yes: shown as soon as the app is up,
        // which is why the phone opens it after sending one.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                SelfUpdate.pendingConfirm.filterNotNull().collect { confirm ->
                    SelfUpdate.pendingConfirm.value = null
                    runCatching { startActivity(confirm) }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        link.start()
    }

    override fun onStop() {
        link.stop()
        super.onStop()
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun ExhaleWearApp(link: PhoneLink) {
    val context = LocalContext.current
    val fromPhone by link.nowPlaying.collectAsState()
    val onWatch by Speaker.state.collectAsState()
    val artwork by link.artwork.collectAsState()
    val lyrics by link.lyrics.collectAsState()
    val reachable by link.phoneReachable.collectAsState()
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    // While the watch is the speaker its own player is what plays; the phone follows it from song
    // to song, so the artwork and lyrics it sends still match.
    val nowPlaying = onWatch ?: fromPhone
    val speaker = onWatch != null

    val player = @Composable {
        PlayerScreen(
            nowPlaying = nowPlaying,
            artwork = artwork,
            phoneReachable = reachable,
            onLyrics = { showLyrics = true },
            onTogglePlay = { if (speaker) Speaker.togglePlay() else link.send(Command.TogglePlay) },
            onPrevious = { if (speaker) Speaker.previous() else link.send(Command.Previous) },
            onNext = { if (speaker) Speaker.next() else link.send(Command.Next) },
            onOutput = {
                when {
                    speaker -> {
                        // The phone carries on from exactly where the watch is.
                        Speaker.reportPlace()
                        link.send(Command.PlayOnPhone)
                    }
                    // Shown playing on the PC: the phone takes that song over.
                    !nowPlaying?.device.isNullOrEmpty() -> link.send(Command.PlayOnPhone)
                    else -> link.send(Command.PlayOnWatch)
                }
            },
            onVolume = { steps ->
                if (speaker) {
                    Speaker.nudgeVolume(context, steps)
                } else {
                    link.send(Command.Volume(steps))
                    null
                }
            },
        )
    }
    if (!showLyrics) {
        player()
        return
    }
    // Lyrics sit over the player: a swipe from the left edge takes them away, as on any watch page.
    BasicSwipeToDismissBox(
        onDismissed = { showLyrics = false },
        state = rememberSwipeToDismissBoxState(),
    ) { isBackground ->
        if (isBackground) {
            player()
        } else {
            LyricsScreen(
                nowPlaying = nowPlaying,
                lyrics = lyrics,
                artwork = artwork,
                onSeek = { if (speaker) Speaker.seekTo(it) else link.send(Command.SeekTo(it)) },
            )
        }
    }
}
