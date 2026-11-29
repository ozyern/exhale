/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear

import android.content.Context
import android.graphics.Bitmap
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.ozyern.exhale.connect.ConnectAction
import com.ozyern.exhale.connect.ConnectMessage
import com.ozyern.exhale.connect.positionAt
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.phoneconnect.PhoneConnect
import com.ozyern.exhale.wearlink.Command
import com.ozyern.exhale.wearlink.PlaybackSource
import com.ozyern.exhale.wearlink.WearLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.concurrent.Executors

/**
 * Exhale on a paired Wear OS watch sees and controls this player: what is playing, its artwork and
 * lyrics go out as Data Layer items, and the watch's buttons come back as messages.
 *
 * The watch shows whichever device is playing: this phone, or the paired PC while the phone is
 * quiet (its buttons are passed on to the PC). And the watch can be the speaker: its own player
 * plays the phone's queue, every byte read through the phone over a Wearable channel, while the
 * phone holds its queue paused and follows the watch from song to song.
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
    /** The playback service's own source chain, which the watch's player reads songs through. */
    private val streams: () -> DataSource.Factory,
) : Player.Listener, MessageClient.OnMessageReceivedListener {
    private val dataClient by lazy { Wearable.getDataClient(context) }
    private val messageClient by lazy { Wearable.getMessageClient(context) }
    private val nodeClient by lazy { Wearable.getNodeClient(context) }
    private val channelClient by lazy { Wearable.getChannelClient(context) }

    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var listening: ExoPlayer? = null
    private val jobs = mutableListOf<Job>()

    /** The song the watch is shown, whichever device plays it: its lyrics follow it. */
    private val shownSongId = MutableStateFlow<String?>(null)

    /** Whether the watch last showed the PC rather than this phone: where its buttons go. */
    @Volatile private var showingPc = false

    /** The artwork last sent, by its address, so a play/pause does not send the picture again. */
    private var artworkFor: String? = null
    private var artwork: Asset? = null

    /** True while the watch is the speaker. Main thread. Reported to the phone's output sheet. */
    private var watchSpeaker = false
        set(value) {
            val was = field
            field = value
            WatchHandoff.report(watchName, value)
            // The phone's controls go back to showing its own player.
            if (was && !value) WatchHandoff.speakerChanged(null, jumped = true)
        }

    /** The connected watch's name, null with none; refreshed on start and when the sheet asks. */
    @Volatile private var watchName: String? = null

    /** The watch player's last report while it is the speaker. */
    private var watchStatus: WatchStatus? = null

    private class WatchStatus(
        val songId: String,
        val playing: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val state: Int,
        /** Wall clock when the report arrived, to carry the position on from. */
        val receivedAtMs: Long,
    ) {
        fun positionAt(nowMs: Long): Long {
            val at = positionMs + if (playing) (nowMs - receivedAtMs).coerceAtLeast(0) else 0
            return if (durationMs > 0) at.coerceAtMost(durationMs) else at
        }
    }

    private val streamPool = Executors.newCachedThreadPool { task ->
        Thread(task, "exhale-watch-stream").apply { isDaemon = true }
    }

    private val channelCallback = object : ChannelClient.ChannelCallback() {
        override fun onChannelOpened(channel: ChannelClient.Channel) {
            if (channel.path == WearLink.STREAM_PATH) streamPool.execute { serveStream(channel) }
        }
    }

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    fun start() {
        runCatching {
            messageClient.addListener(this)
            channelClient.registerChannelCallback(channelCallback)
        }.onFailure { Timber.tag(TAG).w(it, "Wear OS messages unavailable") }
        jobs += players.onEach { next ->
            listening?.removeListener(this)
            next?.addListener(this)
            listening = next
            changes.tryEmit(Unit)
        }.launchIn(scope)
        jobs += current.onEach { changes.tryEmit(Unit) }.launchIn(scope)
        // The phone's controls (its player, notification, lock screen) driving the watch's player.
        WatchHandoff.commandWatch = { action, value -> commandWatch(action, value) }
        // "Continue on watch" and "Play on this phone" from the phone's output sheet.
        jobs += WatchHandoff.requests.onEach { request ->
            when (request) {
                WatchHandoff.Request.REFRESH -> refreshWatch()
                WatchHandoff.Request.PLAY_ON_WATCH -> startWatchSpeaker()
                WatchHandoff.Request.PLAY_ON_PHONE -> stopWatchSpeaker(resumeHere = true)
            }
        }.launchIn(scope)
        scope.launch { refreshWatch() }
        // The PC's playback, as far as the watch can tell a change: its song, play/pause, and
        // where its song started (constant while it plays on), so the PC's periodic resync of an
        // unchanged song is not sent on to the watch each time.
        jobs += PhoneConnect.pc
            .map { pc -> pc?.let { Triple(it.track?.id, it.playing, startedAt(it)) } }
            .distinctUntilChanged()
            .onEach { changes.tryEmit(Unit) }
            .launchIn(scope)
        // A burst of player events (a skip is several) goes out as one update.
        jobs += changes.debounce(250).onEach { publishNowPlaying() }.launchIn(scope)
        // The shown song's lyrics: the PC sends its own; the phone's come from its library.
        jobs += shownSongId
            .flatMapLatest { id ->
                when {
                    id == null -> flowOf(null to null)
                    else -> kotlinx.coroutines.flow.combine(lyricsFor(id), PhoneConnect.pcLyrics) { own, pc ->
                        id to (pc?.takeIf { it.songId == id && it.lrc.isNotBlank() }?.lrc ?: own)
                    }
                }
            }
            .distinctUntilChanged()
            .onEach { (id, lyrics) -> publishLyrics(id, lyrics) }
            .launchIn(scope)
    }

    fun stop() {
        if (watchSpeaker) {
            sendToWatch(WearLink.Speaker.STOP)
            watchSpeaker = false
        }
        jobs.forEach { it.cancel() }
        jobs.clear()
        WatchHandoff.commandWatch = null
        watchName = null
        WatchHandoff.report(null, false)
        listening?.removeListener(this)
        listening = null
        runCatching {
            messageClient.removeListener(this)
            channelClient.unregisterChannelCallback(channelCallback)
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        // Played here while the watch is the speaker: the music comes back to the phone, and the
        // watch goes quiet, so the two are never heard at once.
        if (watchSpeaker && events.contains(Player.EVENT_IS_PLAYING_CHANGED) && player.isPlaying) {
            sendToWatch(WearLink.Speaker.STOP)
            watchSpeaker = false
            watchStatus = null
        }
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
        when (event.path) {
            WearLink.COMMAND_PATH -> {
                val command = Command.decode(event.data) ?: return
                scope.launch { obey(command) }
            }
            WearLink.SPEAKER_STATUS_PATH -> {
                val map = runCatching { DataMap.fromByteArray(event.data) }.getOrNull() ?: return
                scope.launch { onWatchStatus(map) }
            }
        }
    }

    /** On the player's thread (main). */
    private suspend fun obey(command: Command) {
        val player = players.value
        if (showingPc && !watchSpeaker && command.goesToPc()) {
            when (command) {
                Command.TogglePlay -> PhoneConnect.commandPc(ConnectAction.TOGGLE)
                Command.Next -> PhoneConnect.commandPc(ConnectAction.NEXT)
                Command.Previous -> PhoneConnect.commandPc(ConnectAction.PREVIOUS)
                is Command.SeekTo -> PhoneConnect.commandPc(ConnectAction.SEEK, command.positionMs)
                is Command.Volume -> PhoneConnect.pc.value?.let { pc ->
                    PhoneConnect.commandPc(ConnectAction.VOLUME, (pc.volume + command.steps * PC_VOLUME_STEP).coerceIn(0, 100).toLong())
                }
                else -> Unit
            }
            return
        }
        when (command) {
            Command.TogglePlay -> player?.let { if (it.isPlaying) it.pause() else it.play() }
            Command.Next -> player?.seekToNext()
            Command.Previous -> player?.seekToPrevious()
            is Command.SeekTo -> player?.seekTo(command.positionMs)
            Command.Refresh -> publishNowPlaying(force = true)
            Command.PlayOnWatch -> startWatchSpeaker()
            Command.PlayOnPhone -> when {
                watchSpeaker -> stopWatchSpeaker(resumeHere = true)
                // The watch shows the PC's song: its output button brings that song to this phone.
                showingPc -> if (PhoneConnect.takeOverFromPc()) publishNowPlaying(force = true)
                else -> Unit
            }
            is Command.Volume -> adjustPhoneVolume(command.steps)
        }
    }

    private fun Command.goesToPc() = this == Command.TogglePlay || this == Command.Next ||
        this == Command.Previous || this is Command.SeekTo || this is Command.Volume

    /** The phone's media volume, a step per crown notch or button press on the watch. */
    private fun adjustPhoneVolume(steps: Int) {
        val audio = context.getSystemService(android.media.AudioManager::class.java) ?: return
        val direction = if (steps > 0) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER
        repeat(kotlin.math.abs(steps).coerceAtMost(MAX_VOLUME_STEPS)) {
            runCatching { audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, direction, 0) }
        }
        // The watch shows the level it lands on.
        changes.tryEmit(Unit)
    }

    /** The phone's media volume, 0..1, or null when it cannot be read. */
    private fun phoneVolume(): Float? {
        val audio = context.getSystemService(android.media.AudioManager::class.java) ?: return null
        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: return null
        return audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / max
    }

    /**
     * The watch becomes the speaker: it is sent the phone's playing song and what follows, plays
     * them from where the phone is, and the phone pauses. Not while the watch shows the PC: the
     * PC's song is the PC's to play.
     */
    private suspend fun startWatchSpeaker() {
        if (watchSpeaker || showingPc) return
        val player = players.value ?: return
        if (player.mediaItemCount == 0) return
        val position = player.currentPosition
        val tracks = ArrayList<DataMap>()
        val first = player.currentMediaItemIndex.coerceAtLeast(0)
        for (index in first until minOf(player.mediaItemCount, first + SPEAKER_QUEUE)) {
            val item = player.getMediaItemAt(index)
            tracks += DataMap().apply {
                putString(WearLink.Keys.SONG_ID, item.mediaId)
                putString(WearLink.Keys.TITLE, item.mediaMetadata.title?.toString().orEmpty())
                putString(WearLink.Keys.ARTIST, item.mediaMetadata.artist?.toString().orEmpty())
                putString(WearLink.Keys.URI, (item.localConfiguration?.uri ?: item.mediaId).toString())
                // The song's own id, never a lossless copy's key: the link to a watch carries about
                // a megabit at best, which a FLAC stream can never keep ahead of.
                putString(WearLink.Keys.CACHE_KEY, item.mediaId)
            }
        }
        if (tracks.isEmpty()) return
        val load = DataMap().apply {
            putDataMapArrayList(WearLink.Keys.TRACKS, tracks)
            putLong(WearLink.Keys.POSITION_MS, position.coerceAtLeast(0))
            putBoolean(WearLink.Keys.PLAYING, true)
        }
        if (!sendToWatchNow(WearLink.Speaker.LOAD, load.toByteArray())) return
        watchSpeaker = true
        watchStatus = WatchStatus(
            songId = player.currentMediaItem?.mediaId.orEmpty(),
            playing = true,
            positionMs = position,
            durationMs = player.duration.coerceAtLeast(0),
            state = Player.STATE_BUFFERING,
            receivedAtMs = System.currentTimeMillis(),
        )
        player.pause()
        publishNowPlaying(force = true)
    }

    /** The phone's transport, for the watch's player while it is the speaker. */
    private fun commandWatch(action: ConnectAction, value: Long?) {
        if (!watchSpeaker) return
        val status = watchStatus
        when (action) {
            ConnectAction.PLAY -> sendToWatch(WearLink.Speaker.PLAY)
            ConnectAction.PAUSE -> sendToWatch(WearLink.Speaker.PAUSE)
            ConnectAction.TOGGLE -> sendToWatch(if (status?.playing == true) WearLink.Speaker.PAUSE else WearLink.Speaker.PLAY)
            ConnectAction.NEXT -> sendToWatch(WearLink.Speaker.NEXT)
            ConnectAction.PREVIOUS -> sendToWatch(WearLink.Speaker.PREVIOUS)
            ConnectAction.SEEK -> value?.let { sendToWatch(WearLink.Speaker.SEEK, it.toString().encodeToByteArray()) }
            ConnectAction.SKIP_TO -> value?.toInt()?.let { offset ->
                // The watch has no queue jump: a step at a time, which is all a notification asks for.
                repeat(kotlin.math.abs(offset).coerceAtMost(MAX_SKIP)) {
                    sendToWatch(if (offset > 0) WearLink.Speaker.NEXT else WearLink.Speaker.PREVIOUS)
                }
            }
            ConnectAction.VOLUME -> Unit
        }
    }

    /** Takes the music back from the watch, at the watch's place; plays on here when [resumeHere]. */
    private suspend fun stopWatchSpeaker(resumeHere: Boolean) {
        if (!watchSpeaker) return
        val status = watchStatus
        watchSpeaker = false
        watchStatus = null
        sendToWatch(WearLink.Speaker.STOP)
        players.value?.let { player ->
            if (status != null) {
                val index = indexOf(player, status.songId)
                val position = status.positionAt(System.currentTimeMillis())
                if (index != null) player.seekTo(index, position) else player.seekTo(position)
            }
            if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) player.prepare()
            if (resumeHere) player.play()
        }
        publishNowPlaying(force = true)
    }

    /** What the watch's player is doing, while it is the speaker. Main thread. */
    private suspend fun onWatchStatus(map: DataMap) {
        val status = WatchStatus(
            songId = map.getString(WearLink.Keys.SONG_ID).orEmpty(),
            playing = map.getBoolean(WearLink.Keys.PLAYING),
            positionMs = map.getLong(WearLink.Keys.POSITION_MS),
            durationMs = map.getLong(WearLink.Keys.DURATION_MS),
            state = map.getInt(WearLink.Keys.STATE),
            receivedAtMs = System.currentTimeMillis(),
        )
        if (status.songId.isEmpty() || status.state == Player.STATE_IDLE) {
            // The watch let go of its player (its own Stop, or it was closed): nothing to follow.
            if (watchSpeaker) {
                watchSpeaker = false
                watchStatus = null
                publishNowPlaying(force = true)
            }
            return
        }
        // A watch still playing after this phone's player came back up is still the speaker.
        val previous = watchStatus
        watchSpeaker = true
        watchStatus = status
        val now = System.currentTimeMillis()
        val jumped = previous == null || previous.songId != status.songId ||
            kotlin.math.abs(previous.positionAt(now) - status.positionAt(now)) > JUMP_MS
        WatchHandoff.speakerChanged(
            WatchHandoff.SpeakerStatus(status.playing, status.positionMs, status.durationMs, status.receivedAtMs),
            jumped,
        )
        val player = players.value
        if (player != null && player.currentMediaItem?.mediaId != status.songId) {
            // The watch moved on by itself: the phone's queue follows, paused, so its screens and
            // the watch's artwork and lyrics show the song the watch is playing.
            indexOf(player, status.songId)?.let { player.seekTo(it, 0L) }
            if (player.isPlaying) player.pause()
        }
        changes.tryEmit(Unit)
    }

    private fun indexOf(player: Player, songId: String): Int? {
        val from = player.currentMediaItemIndex.coerceAtLeast(0)
        return (from until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == songId }
            ?: (0 until from).firstOrNull { player.getMediaItemAt(it).mediaId == songId }
    }

    /** Called on the player's thread (main): reads the player there, sends from IO. */
    private suspend fun publishNowPlaying(force: Boolean = false) {
        val player = players.value
        val song = current.value
        val pc = PhoneConnect.pc.value?.takeIf { PhoneConnect.pcName() != null }
        val now = System.currentTimeMillis()
        val showPc = !watchSpeaker && pc != null && PlaybackSource.showOtherDevice(
            phoneHasSong = song != null,
            phonePlaying = player?.isPlaying == true,
            otherHasSong = pc.track != null,
            otherPlaying = pc.playing,
        )
        showingPc = showPc
        val keys = WearLink.Keys
        val request = PutDataMapRequest.create(WearLink.NOW_PLAYING_PATH)
        val map = request.dataMap
        var art: Pair<String, String?>? = null
        when {
            showPc && pc != null -> {
                val track = pc.track!!
                map.putString(keys.SONG_ID, track.id)
                map.putString(keys.TITLE, track.title)
                map.putString(keys.ARTIST, track.artists)
                map.putBoolean(keys.PLAYING, pc.playing)
                map.putLong(keys.POSITION_MS, pc.positionAt(now))
                map.putLong(keys.DURATION_MS, track.durationMs)
                map.putBoolean(keys.HAS_PREVIOUS, true)
                map.putBoolean(keys.HAS_NEXT, pc.queue.size > 1)
                map.putString(keys.DEVICE, PhoneConnect.pcName().orEmpty())
                map.putFloat(keys.VOLUME, (pc.volume / 100f).coerceIn(0f, 1f))
                art = track.id to track.artworkUrl
            }
            song != null && player != null -> {
                val status = watchStatus?.takeIf { watchSpeaker }
                map.putString(keys.SONG_ID, song.id)
                map.putString(keys.TITLE, song.title)
                map.putString(keys.ARTIST, song.artists.joinToString { it.name })
                map.putBoolean(keys.PLAYING, status?.playing ?: player.isPlaying)
                map.putLong(keys.POSITION_MS, status?.positionAt(now) ?: player.currentPosition.coerceAtLeast(0))
                map.putLong(
                    keys.DURATION_MS,
                    status?.durationMs?.takeIf { it > 0 } ?: player.duration.takeIf { it > 0 } ?: (song.duration * 1000L),
                )
                map.putBoolean(keys.HAS_PREVIOUS, true)
                map.putBoolean(keys.HAS_NEXT, player.hasNextMediaItem())
                map.putString(keys.DEVICE, "")
                map.putBoolean(keys.WATCH_SPEAKER, watchSpeaker)
                phoneVolume()?.let { map.putFloat(keys.VOLUME, it) }
                art = song.id to song.thumbnailUrl
            }
            else -> map.putString(keys.SONG_ID, "")
        }
        shownSongId.value = map.getString(keys.SONG_ID)?.takeIf { it.isNotEmpty() }
        // Always changes, so a refresh the watch asked for is delivered even when nothing else did.
        map.putLong(keys.SENT_AT_MS, now)
        withContext(Dispatchers.IO) {
            sendWhenWatchConnected {
                art?.let { (id, url) -> artworkFor(id, url)?.let { map.putAsset(keys.ARTWORK, it) } }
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

    private suspend fun artworkFor(songId: String, url: String?): Asset? {
        if (artworkFor == songId) return artwork
        url ?: return null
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
            artworkFor = songId
            artwork = it
        }
    }

    /** Looks up the connected watch and tells the output sheet whether it can offer it. */
    private suspend fun refreshWatch() {
        watchName = withContext(Dispatchers.IO) {
            try {
                // A connected watch with no name still gets the option, under a plain label.
                nodeClient.connectedNodes.await().firstOrNull()?.let { it.displayName.ifBlank { DEFAULT_WATCH_NAME } }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                null
            }
        }
        WatchHandoff.report(watchName, watchSpeaker)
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

    private fun sendToWatch(command: String, payload: ByteArray = ByteArray(0)) {
        scope.launch { sendToWatchNow(command, payload) }
    }

    /** A speaker command to every connected watch; true when one took it. */
    private suspend fun sendToWatchNow(command: String, payload: ByteArray): Boolean = withContext(Dispatchers.IO) {
        try {
            val nodes = nodeClient.connectedNodes.await()
            var delivered = false
            for (node in nodes) {
                runCatching { messageClient.sendMessage(node.id, "${WearLink.SPEAKER_PATH}/$command", payload).await() }
                    .onSuccess { delivered = true }
            }
            delivered
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.tag(TAG).d(error, "Could not reach a watch")
            false
        }
    }

    /**
     * Serves one read of the watch's player (see [WearLink.STREAM_PATH]) through the phone's own
     * source chain, so the watch plays whatever the phone can: streams, downloads, local files.
     * A seek on the watch closes its channel and opens another, so an early close is normal.
     *
     * The phone's resolver hands out a stream a chunk at a time, so a read that ends before what
     * the watch asked for is opened again where it stopped, until the song really ends.
     */
    private fun serveStream(channel: ChannelClient.Channel) {
        var source: DataSource? = null
        try {
            val input = DataInputStream(com.google.android.gms.tasks.Tasks.await(channelClient.getInputStream(channel)))
            val output = DataOutputStream(BufferedOutputStream(com.google.android.gms.tasks.Tasks.await(channelClient.getOutputStream(channel)), STREAM_BUFFER))
            val uri = android.net.Uri.parse(input.readUTF())
            val key = input.readUTF()
            val position = input.readLong()
            val length = input.readLong()
            val wanted = if (length < 0) Long.MAX_VALUE else length

            fun open(at: Long): DataSource? {
                val next = streams().createDataSource()
                return runCatching {
                    next.open(
                        DataSpec.Builder()
                            .setUri(uri)
                            .setKey(key)
                            .setPosition(at)
                            .setLength(if (length < 0) C.LENGTH_UNSET.toLong() else length - (at - position))
                            .build(),
                    )
                    next
                }.onFailure {
                    runCatching { next.close() }
                    Timber.tag(TAG).d("watch stream open at $at failed: ${it.message}")
                }.getOrNull()
            }

            source = open(position)
            if (source == null) {
                output.writeByte(WearLink.STREAM_FAILED)
                output.writeLong(-1L)
                output.flush()
                return
            }
            output.writeByte(WearLink.STREAM_OK)
            output.writeLong(if (length < 0) -1L else length)
            output.flush()
            val buffer = ByteArray(STREAM_BUFFER)
            var served = 0L
            while (served < wanted) {
                val read = source!!.read(buffer, 0, minOf(buffer.size.toLong(), wanted - served).toInt())
                if (read == C.RESULT_END_OF_INPUT) {
                    // The end of a chunk, or of the song: try on from here; nothing more is the end.
                    runCatching { source?.close() }
                    source = open(position + served) ?: break
                    val more = source!!.read(buffer, 0, minOf(buffer.size.toLong(), wanted - served).toInt())
                    if (more == C.RESULT_END_OF_INPUT) break
                    if (more > 0) {
                        output.write(buffer, 0, more)
                        served += more
                    }
                    continue
                }
                if (read > 0) {
                    output.write(buffer, 0, read)
                    served += read
                }
            }
            output.flush()
        } catch (error: Exception) {
            Timber.tag(TAG).d("watch stream ended: ${error.javaClass.simpleName} ${error.message}")
        } finally {
            runCatching { source?.close() }
            runCatching { com.google.android.gms.tasks.Tasks.await(channelClient.close(channel)) }
        }
    }

    private fun startedAt(pc: ConnectMessage.NowPlaying): Long =
        if (pc.playing) (pc.sentAtMs - pc.positionMs) / RESYNC_TOLERANCE_MS else -1 - pc.positionMs / 1000

    private companion object {
        const val TAG = "WearBridge"
        const val MAX_LYRICS_CHARS = 90_000
        /** Songs handed to the watch's player at once; it plays on through them by itself. */
        const val SPEAKER_QUEUE = 25
        const val STREAM_BUFFER = 32 * 1024
        /** A PC's song start that moved by less than this is the same play, not a seek. */
        const val RESYNC_TOLERANCE_MS = 2_000L
        /** The PC's volume is 0..100: one crown notch moves it this much. */
        const val PC_VOLUME_STEP = 4
        const val MAX_VOLUME_STEPS = 5
        const val DEFAULT_WATCH_NAME = "Watch"
        /** The watch's position moving by more than this between reports is a seek, not playback. */
        const val JUMP_MS = 1_500L
        /** The most single skips a queue jump is sent to the watch as. */
        const val MAX_SKIP = 10
    }
}
