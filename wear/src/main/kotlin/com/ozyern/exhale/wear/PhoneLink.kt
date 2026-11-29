/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.ozyern.exhale.wearlink.Command
import com.ozyern.exhale.wearlink.LyricLine
import com.ozyern.exhale.wearlink.Lyrics
import com.ozyern.exhale.wearlink.WearLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** What the phone says is playing. */
data class NowPlaying(
    val songId: String,
    val title: String,
    val artist: String,
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    /** When [positionMs] was read on the phone. */
    val sentAtMs: Long,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    /** The device it plays on when that is not the phone (the paired PC); empty for the phone. */
    val device: String = "",
    /** True while this watch is the speaker. */
    val watchSpeaker: Boolean = false,
    /** Waiting for sound: a song just loaded, or the stream caught up with. */
    val buffering: Boolean = false,
    /** The volume of whatever plays, 0..1, or null when the phone did not say. */
    val volume: Float? = null,
) {
    /** Where the song is now, carried on from [positionMs] while it plays. */
    fun positionAt(nowMs: Long): Long {
        val moved = if (playing) (nowMs - sentAtMs).coerceAtLeast(0) else 0
        val at = positionMs + moved
        return if (durationMs > 0) at.coerceAtMost(durationMs) else at
    }
}

/** The lyrics of one song, as timed lines. */
data class SongLyrics(val songId: String, val lines: List<LyricLine>)

/**
 * The watch's side of the Data Layer: reads what the phone publishes and sends it commands.
 * Lives as long as the screen; [start] and [stop] follow the activity.
 */
class PhoneLink(context: Context, private val scope: CoroutineScope) : DataClient.OnDataChangedListener {
    private val dataClient = Wearable.getDataClient(context)
    private val messageClient = Wearable.getMessageClient(context)
    private val capabilityClient = Wearable.getCapabilityClient(context)

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    private val _artwork = MutableStateFlow<Bitmap?>(null)
    val artwork: StateFlow<Bitmap?> = _artwork.asStateFlow()

    private val _lyrics = MutableStateFlow<SongLyrics?>(null)
    val lyrics: StateFlow<SongLyrics?> = _lyrics.asStateFlow()

    /** False once a command found no phone with Exhale to send to. */
    private val _phoneReachable = MutableStateFlow(true)
    val phoneReachable: StateFlow<Boolean> = _phoneReachable.asStateFlow()

    /** The asset the artwork was decoded from, so an unchanged one is not read again. */
    private var artworkDigest: String? = null

    fun start() {
        dataClient.addListener(this)
        scope.launch {
            // Data items persist: what the phone last published is here even if it said it while
            // the watch was asleep.
            runCatching {
                val items = dataClient.dataItems.await()
                try {
                    items.forEach(::read)
                } finally {
                    items.release()
                }
            }.onFailure { rethrowCancellation(it); Log.w(TAG, "could not read the phone's state", it) }
            send(Command.Refresh)
        }
    }

    fun stop() {
        dataClient.removeListener(this)
    }

    override fun onDataChanged(events: DataEventBuffer) {
        events.filter { it.type == DataEvent.TYPE_CHANGED }.forEach { read(it.dataItem) }
    }

    fun send(command: Command) {
        scope.launch {
            runCatching {
                val nodes = capabilityClient
                    .getCapability(WearLink.PHONE_CAPABILITY, CapabilityClient.FILTER_REACHABLE)
                    .await().nodes
                // The nearby node first: the phone on the wrist's Bluetooth over one in the cloud.
                val target = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
                _phoneReachable.value = target != null
                if (target != null) messageClient.sendMessage(target.id, WearLink.COMMAND_PATH, command.encode()).await()
            }.onFailure {
                rethrowCancellation(it)
                Log.w(TAG, "could not send $command", it)
                _phoneReachable.value = false
            }
        }
    }

    private fun read(item: DataItem) {
        val map = runCatching { DataMapItem.fromDataItem(item).dataMap }.getOrNull() ?: return
        when (item.uri.path) {
            WearLink.NOW_PLAYING_PATH -> readNowPlaying(map)
            WearLink.LYRICS_PATH -> readLyrics(map)
        }
    }

    private fun readNowPlaying(map: DataMap) {
        val keys = WearLink.Keys
        val songId = map.getString(keys.SONG_ID).orEmpty()
        if (songId.isEmpty()) {
            _nowPlaying.value = null
            return
        }
        _nowPlaying.value = NowPlaying(
            songId = songId,
            title = map.getString(keys.TITLE).orEmpty(),
            artist = map.getString(keys.ARTIST).orEmpty(),
            playing = map.getBoolean(keys.PLAYING),
            positionMs = map.getLong(keys.POSITION_MS),
            durationMs = map.getLong(keys.DURATION_MS),
            sentAtMs = map.getLong(keys.SENT_AT_MS),
            hasPrevious = map.getBoolean(keys.HAS_PREVIOUS, true),
            hasNext = map.getBoolean(keys.HAS_NEXT, true),
            device = map.getString(keys.DEVICE).orEmpty(),
            watchSpeaker = map.getBoolean(keys.WATCH_SPEAKER),
            volume = if (map.containsKey(keys.VOLUME)) map.getFloat(keys.VOLUME).coerceIn(0f, 1f) else null,
        )
        val asset = map.getAsset(keys.ARTWORK)
        if (asset == null) {
            artworkDigest = null
            _artwork.value = null
        } else if (asset.digest != artworkDigest) {
            artworkDigest = asset.digest
            scope.launch { _artwork.value = decode(asset) }
        }
    }

    private fun readLyrics(map: DataMap) {
        val songId = map.getString(WearLink.Keys.SONG_ID).orEmpty()
        val text = map.getString(WearLink.Keys.LYRICS)
        scope.launch(Dispatchers.Default) {
            _lyrics.value = SongLyrics(songId, Lyrics.parse(text))
        }
    }

    private suspend fun decode(asset: Asset): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            dataClient.getFdForAsset(asset).await().inputStream.use(BitmapFactory::decodeStream)
        }.onFailure { rethrowCancellation(it); Log.w(TAG, "could not read the artwork", it) }.getOrNull()
    }

    private fun rethrowCancellation(error: Throwable) {
        if (error is CancellationException) throw error
    }

    private companion object {
        const val TAG = "ExhaleWear"
    }
}
