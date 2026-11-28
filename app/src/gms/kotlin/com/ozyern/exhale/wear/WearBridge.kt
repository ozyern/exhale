/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear

import android.content.Context
import android.graphics.Bitmap
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.wearlink.Command
import com.ozyern.exhale.wearlink.WearLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream

/**
 * Exhale on a paired Wear OS watch sees and controls this player: what is playing, its artwork and
 * lyrics go out as Data Layer items, and the watch's buttons come back as messages.
 *
 * Nothing is sent while no watch is connected, and the position goes out only when it jumps (a
 * seek, play or pause, a new song): the watch carries it on by itself in between.
 */
class WearBridge(
    private val context: Context,
    private val scope: CoroutineScope,
    private val players: StateFlow<ExoPlayer?>,
    private val current: StateFlow<MediaMetadata?>,
    private val lyricsFor: (String) -> Flow<String?>,
) : Player.Listener, MessageClient.OnMessageReceivedListener {
    private val dataClient by lazy { Wearable.getDataClient(context) }
    private val messageClient by lazy { Wearable.getMessageClient(context) }
    private val nodeClient by lazy { Wearable.getNodeClient(context) }

    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var listening: ExoPlayer? = null
    private val jobs = mutableListOf<Job>()

    /** The artwork last sent, by song, so a play/pause does not send the picture again. */
    private var artworkFor: String? = null
    private var artwork: Asset? = null

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    fun start() {
        runCatching { messageClient.addListener(this) }
            .onFailure { Timber.tag(TAG).w(it, "Wear OS messages unavailable") }
        jobs += players.onEach { next ->
            listening?.removeListener(this)
            next?.addListener(this)
            listening = next
            changes.tryEmit(Unit)
        }.launchIn(scope)
        jobs += current.onEach { changes.tryEmit(Unit) }.launchIn(scope)
        // A burst of player events (a skip is several) goes out as one update.
        jobs += changes.debounce(250).onEach { publishNowPlaying() }.launchIn(scope)
        jobs += current
            .map { it?.id }
            .distinctUntilChanged()
            .flatMapLatest { id -> if (id == null) flowOf(null to null) else lyricsFor(id).map { id to it } }
            .distinctUntilChanged()
            .onEach { (id, lyrics) -> publishLyrics(id, lyrics) }
            .launchIn(scope)
    }

    fun stop() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        listening?.removeListener(this)
        listening = null
        runCatching { messageClient.removeListener(this) }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_PLAYBACK_STATE_CHANGED,
            )
        ) {
            changes.tryEmit(Unit)
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WearLink.COMMAND_PATH) return
        val command = Command.decode(event.data) ?: return
        scope.launch {
            val player = players.value ?: return@launch
            when (command) {
                Command.TogglePlay -> if (player.isPlaying) player.pause() else player.play()
                Command.Next -> player.seekToNext()
                Command.Previous -> player.seekToPrevious()
                is Command.SeekTo -> player.seekTo(command.positionMs)
                Command.Refresh -> publishNowPlaying(force = true)
            }
        }
    }

    /** Called on the player's thread (main): reads the player there, sends from IO. */
    private suspend fun publishNowPlaying(force: Boolean = false) {
        val player = players.value
        val song = current.value
        val keys = WearLink.Keys
        val request = PutDataMapRequest.create(WearLink.NOW_PLAYING_PATH).apply {
            dataMap.putString(keys.SONG_ID, song?.id.orEmpty())
            if (song != null && player != null) {
                dataMap.putString(keys.TITLE, song.title)
                dataMap.putString(keys.ARTIST, song.artists.joinToString { it.name })
                dataMap.putBoolean(keys.PLAYING, player.isPlaying)
                dataMap.putLong(keys.POSITION_MS, player.currentPosition.coerceAtLeast(0))
                dataMap.putLong(keys.DURATION_MS, player.duration.takeIf { it > 0 } ?: (song.duration * 1000L))
                dataMap.putBoolean(keys.HAS_PREVIOUS, true)
                dataMap.putBoolean(keys.HAS_NEXT, player.hasNextMediaItem())
            }
            // Always changes, so a refresh the watch asked for is delivered even when nothing else did.
            dataMap.putLong(keys.SENT_AT_MS, System.currentTimeMillis())
        }
        withContext(Dispatchers.IO) {
            sendWhenWatchConnected {
                if (song != null) artworkFor(song)?.let { request.dataMap.putAsset(keys.ARTWORK, it) }
                dataClient.putDataItem(request.asPutDataRequest().setUrgent()).await()
            }
        }
        if (force) Timber.tag(TAG).d("Sent the watch what is playing on request")
    }

    private suspend fun publishLyrics(songId: String?, lyrics: String?) = withContext(Dispatchers.IO) {
        val request = PutDataMapRequest.create(WearLink.LYRICS_PATH).apply {
            dataMap.putString(WearLink.Keys.SONG_ID, songId.orEmpty())
            // A data item holds 100 KB; synced lyrics are a few, and longer text is not timed lines.
            dataMap.putString(WearLink.Keys.LYRICS, lyrics?.take(MAX_LYRICS_CHARS).orEmpty())
        }
        sendWhenWatchConnected { dataClient.putDataItem(request.asPutDataRequest().setUrgent()).await() }
    }

    private suspend fun artworkFor(song: MediaMetadata): Asset? {
        if (artworkFor == song.id) return artwork
        val url = song.thumbnailUrl ?: return null
        val bitmap = runCatching {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(WearLink.ARTWORK_SIZE_PX)
                .allowHardware(false)
                .build()
            (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return null
        val bytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            out.toByteArray()
        }
        return Asset.createFromBytes(bytes).also {
            artworkFor = song.id
            artwork = it
        }
    }

    /** Runs [send] only when a watch is connected; a phone with no watch does no Data Layer work. */
    private suspend fun sendWhenWatchConnected(send: suspend () -> Unit) {
        try {
            if (nodeClient.connectedNodes.await().isEmpty()) return
            send()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // No Play services, or the Wear OS app missing on this phone: nothing to send to.
            Timber.tag(TAG).d(error, "Could not reach a watch")
        }
    }

    private companion object {
        const val TAG = "WearBridge"
        const val MAX_LYRICS_CHARS = 90_000
    }
}
