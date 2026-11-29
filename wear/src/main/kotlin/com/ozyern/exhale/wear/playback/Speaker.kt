/*
 * Exhale Project (2026)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear.playback

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.Wearable
import com.google.common.util.concurrent.ListenableFuture
import com.ozyern.exhale.wear.NowPlaying
import com.ozyern.exhale.wearlink.WearLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * This watch as the speaker. The phone hands it its playing song and what follows; from then on
 * the watch's player is in charge: the watch's buttons drive it directly, and every change is
 * reported to the phone, whose queue follows along paused. "Play on phone", or pressing play on
 * the phone, hands the music back at the watch's place.
 *
 * Main thread throughout; the listener service posts here.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object Speaker {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private var app: Context? = null
    private var player: ExoPlayer? = null

    /** A load that arrived before the service had built its player. */
    private var pendingLoad: DataMap? = null

    /** Keeps the service bound, and so alive, while the watch is the speaker. */
    private var binding: ListenableFuture<MediaController>? = null

    private val _state = MutableStateFlow<NowPlaying?>(null)

    /** What the watch's own player plays, or null while the watch is not the speaker. */
    val state: StateFlow<NowPlaying?> = _state.asStateFlow()

    /** One message from the phone, on any thread. */
    fun handle(context: Context, command: String, payload: ByteArray?) {
        val appContext = context.applicationContext
        main.post { handleOnMain(appContext, command, payload) }
    }

    private fun handleOnMain(context: Context, command: String, payload: ByteArray?) {
        app = context
        when (command) {
            WearLink.Speaker.LOAD -> {
                val map = payload?.let { runCatching { DataMap.fromByteArray(it) }.getOrNull() } ?: return
                if (player == null) {
                    pendingLoad = map
                    bind(context)
                } else {
                    load(map)
                }
            }
            WearLink.Speaker.STOP -> release()
            WearLink.Speaker.PLAY -> if (player?.playWhenReady == false) togglePlay()
            WearLink.Speaker.PAUSE -> player?.pause()
            WearLink.Speaker.NEXT -> next()
            WearLink.Speaker.PREVIOUS -> previous()
            WearLink.Speaker.SEEK -> payload?.decodeToString()?.toLongOrNull()?.let(::seekTo)
        }
    }

    /** The service's player, from its onCreate. */
    fun attach(context: Context, exoPlayer: ExoPlayer) {
        app = context.applicationContext
        player = exoPlayer
        exoPlayer.addListener(listener)
        pendingLoad?.let(::load)
        pendingLoad = null
    }

    fun detach(exoPlayer: ExoPlayer) {
        exoPlayer.removeListener(listener)
        if (player === exoPlayer) player = null
        main.removeCallbacks(reportNow)
        main.removeCallbacks(heartbeat)
        _state.value = null
    }

    fun togglePlay() {
        val p = player ?: return
        if (p.playWhenReady) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0L)
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
            p.play()
        }
    }

    fun next() {
        player?.takeIf { it.hasNextMediaItem() }?.seekToNextMediaItem()
    }

    fun previous() {
        player?.seekToPrevious()
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.coerceAtLeast(0))
    }

    /** Tells the phone exactly where the watch is, just before the music goes back to it. */
    fun reportPlace() = report()

    /** The watch's own media volume, 0..1, or null when it cannot be read. */
    private fun watchVolume(context: Context): Float? {
        val audio = context.getSystemService(AudioManager::class.java) ?: return null
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: return null
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    /** The crown while the watch is the speaker: [steps] of the watch's own media volume. */
    fun nudgeVolume(context: Context, steps: Int): Float? {
        val audio = context.getSystemService(AudioManager::class.java) ?: return null
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: return null
        val target = (audio.getStreamVolume(AudioManager.STREAM_MUSIC) + steps).coerceIn(0, max)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
        return target.toFloat() / max
    }

    private fun bind(context: Context) {
        if (binding != null) return
        binding = MediaController.Builder(context, SessionToken(context, ComponentName(context, WatchPlaybackService::class.java)))
            .buildAsync()
    }

    private fun release() {
        pendingLoad = null
        player?.run {
            stop()
            clearMediaItems()
        }
        binding?.let(MediaController::releaseFuture)
        binding = null
        _state.value = null
    }

    private fun load(map: DataMap) {
        val p = player ?: return
        val items = map.getDataMapArrayList(WearLink.Keys.TRACKS).orEmpty().map { track ->
            MediaItem.Builder()
                .setMediaId(track.getString(WearLink.Keys.SONG_ID).orEmpty())
                .setUri(track.getString(WearLink.Keys.URI).orEmpty())
                .setCustomCacheKey(track.getString(WearLink.Keys.CACHE_KEY))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.getString(WearLink.Keys.TITLE))
                        .setArtist(track.getString(WearLink.Keys.ARTIST))
                        .build(),
                )
                .build()
        }
        if (items.isEmpty()) return
        p.setMediaItems(items, 0, map.getLong(WearLink.Keys.POSITION_MS))
        p.prepare()
        p.playWhenReady = map.getBoolean(WearLink.Keys.PLAYING, true)
        publish()
        report()
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish()
            // Coalesced: one change of song is several events in a row.
            main.removeCallbacks(reportNow)
            main.postDelayed(reportNow, REPORT_COALESCE_MS)
        }
    }

    /** The watch's screen reads the player through [state], carried on between events. */
    private fun publish() {
        val p = player ?: return
        val item = p.currentMediaItem
        if (item == null) {
            _state.value = null
            return
        }
        _state.value = NowPlaying(
            songId = item.mediaId,
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            playing = p.isPlaying,
            positionMs = p.currentPosition.coerceAtLeast(0),
            durationMs = p.duration.coerceAtLeast(0),
            sentAtMs = System.currentTimeMillis(),
            hasPrevious = true,
            hasNext = p.hasNextMediaItem(),
            device = "",
            watchSpeaker = true,
            buffering = p.playbackState == Player.STATE_BUFFERING,
            volume = app?.let(::watchVolume),
        )
    }

    private val reportNow = Runnable { report() }

    /** While playing, a periodic report keeps the phone's idea of the position honest. */
    private val heartbeat = Runnable { report() }

    private fun report() {
        val p = player ?: return
        val context = app ?: return
        val map = DataMap().apply {
            putString(WearLink.Keys.SONG_ID, p.currentMediaItem?.mediaId.orEmpty())
            putInt(WearLink.Keys.STATE, p.playbackState)
            putBoolean(WearLink.Keys.PLAYING, p.playWhenReady)
            putLong(WearLink.Keys.POSITION_MS, p.currentPosition.coerceAtLeast(0L))
            putLong(WearLink.Keys.DURATION_MS, p.duration.coerceAtLeast(0L))
        }
        val bytes = map.toByteArray()
        io.execute {
            val node = PhoneStreamDataSource.phoneNode(context) ?: return@execute
            runCatching {
                Tasks.await(
                    Wearable.getMessageClient(context).sendMessage(node, WearLink.SPEAKER_STATUS_PATH, bytes),
                    10, TimeUnit.SECONDS,
                )
            }
        }
        main.removeCallbacks(heartbeat)
        if (p.isPlaying) main.postDelayed(heartbeat, HEARTBEAT_MS)
    }

    private const val REPORT_COALESCE_MS = 120L
    private const val HEARTBEAT_MS = 15_000L
}
