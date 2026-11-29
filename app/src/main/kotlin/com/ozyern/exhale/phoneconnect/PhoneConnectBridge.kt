/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.phoneconnect

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.ozyern.exhale.connect.ConnectAction
import com.ozyern.exhale.connect.ConnectMessage
import com.ozyern.exhale.connect.positionAt
import com.ozyern.exhale.extensions.metadata
import com.ozyern.exhale.extensions.toMediaItem
import com.ozyern.exhale.playback.MusicService
import com.ozyern.exhale.playback.queues.ListQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The playback service's side of Exhale Connect: tells the PC what the phone plays, and does what
 * the PC asks. Follows the service's player across DJ crossfades, which swap in a new one.
 * Everything here runs on the main thread, where the player lives.
 */
class PhoneConnectBridge(
    private val service: MusicService,
    private val scope: CoroutineScope,
) : PhoneConnect.Player, Player.Listener {
    private var listening: ExoPlayer? = null
    private var follow: Job? = null
    private var lyrics: Job? = null
    private var mirror: Job? = null

    /** The PC's last word while mirroring, to tell a jump from the song simply going on. */
    private var lastPc: ConnectMessage.NowPlaying? = null

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun start() {
        // The playing song's lyrics, for the PC to show in step with it.
        lyrics = scope.launch {
            val database = runCatching {
                org.koin.core.context.GlobalContext.get().get<com.ozyern.exhale.db.MusicDatabase>()
            }.getOrNull() ?: return@launch
            service.currentMediaMetadata
                .map { it?.id }
                .distinctUntilChanged()
                .flatMapLatest { id ->
                    if (id == null) flowOf(null) else database.lyrics(id).map { id to it?.lyrics.orEmpty() }
                }
                .collect { pair -> pair?.let { (id, lrc) -> PhoneConnect.lyricsChanged(id, lrc) } }
        }
        follow = scope.launch {
            service.playerFlow.collect { next ->
                listening?.removeListener(this@PhoneConnectBridge)
                next?.addListener(this@PhoneConnectBridge)
                listening = next
                PhoneConnect.playerChanged()
            }
        }
        // The PC's playback in this phone's player while it plays and the phone does not.
        mirror = scope.launch {
            kotlinx.coroutines.flow.combine(PhoneConnect.pc, PhoneConnect.status) { pc, status ->
                pc?.takeIf { status is com.ozyern.exhale.connect.ConnectStatus.Connected }
            }.collect(::updateMirror)
        }
        PhoneConnect.attach(this)
    }

    fun stop() {
        follow?.cancel()
        lyrics?.cancel()
        mirror?.cancel()
        PcMirror.stop()
        listening?.removeListener(this)
        listening = null
        PhoneConnect.detach(this)
    }

    override fun onEvents(player: Player, events: Player.Events) {
        // Something started playing on the phone itself while it showed the PC: the phone takes
        // over from here, and the PC pauses so the two are never heard at once.
        if (PcMirror.active && events.contains(Player.EVENT_IS_PLAYING_CHANGED) && player.isPlaying) {
            PcMirror.stop()
            lastPc = null
            PhoneConnect.commandPc(ConnectAction.PAUSE)
        }
        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_VOLUME_CHANGED,
            )
        ) {
            PhoneConnect.playerChanged()
        }
    }

    override fun nowPlaying(): ConnectMessage.NowPlaying {
        val player = service.player
        val current = player.currentMediaItemIndex
        // From the playing song on: what the PC needs to show it and to carry on from it.
        val queue = if (current < 0) emptyList() else (current until minOf(player.mediaItemCount, current + QUEUE_SENT))
            .mapNotNull { player.getMediaItemAt(it).metadata?.toTrack() }
        return ConnectMessage.NowPlaying(
            track = player.currentMediaItem?.metadata?.toTrack(),
            playing = player.isPlaying,
            positionMs = player.currentPosition.coerceAtLeast(0),
            volume = (service.playerVolume.value * 100).toInt().coerceIn(0, 100),
            queue = queue,
            index = 0,
            sentAtMs = System.currentTimeMillis(),
        )
    }

    override fun command(command: ConnectMessage.Command) {
        val player = service.player
        when (command.action) {
            ConnectAction.PLAY -> player.play()
            ConnectAction.PAUSE -> player.pause()
            ConnectAction.TOGGLE -> if (player.isPlaying) player.pause() else player.play()
            ConnectAction.NEXT -> player.seekToNext()
            ConnectAction.PREVIOUS -> player.seekToPrevious()
            ConnectAction.SEEK -> command.value?.let { player.seekTo(it.coerceAtLeast(0)) }
            ConnectAction.VOLUME -> command.value?.let { percent ->
                val volume = (percent / 100f).coerceIn(0f, 1f)
                service.playerVolume.value = volume
                player.volume = volume
            }
            // Counted from the playing song, as the queue in [nowPlaying] is.
            ConnectAction.SKIP_TO -> command.value?.let { offset ->
                val index = player.currentMediaItemIndex + offset.toInt()
                if (index in 0 until player.mediaItemCount) player.seekTo(index, 0)
            }
        }
    }

    override fun handoff(handoff: ConnectMessage.Handoff) {
        val items = handoff.queue.map { it.toMediaMetadata().toMediaItem() }
        if (items.isEmpty()) return
        // The music is coming here: no longer the PC's song on show, or the queue would go back.
        PcMirror.stop()
        lastPc = null
        service.playQueue(
            ListQueue(
                items = items,
                startIndex = handoff.index.coerceIn(0, items.lastIndex),
                position = handoff.positionMs.coerceAtLeast(0),
            ),
            playWhenReady = handoff.play,
        )
    }

    /**
     * Starts, follows or ends the mirror for what the PC says. It starts when the PC plays and the
     * phone does not; it ends when the PC has nothing (or the link is gone), leaving the phone's
     * player paused at the PC's place, ready to carry on with "Play here".
     */
    private fun updateMirror(pc: ConnectMessage.NowPlaying?) {
        val player = service.player
        val track = pc?.track
        if (!PcMirror.active) {
            if (pc == null || track == null || !pc.playing || player.playWhenReady) return
            putInPlayer(pc)
            lastPc = pc
            PcMirror.start(PhoneConnect.pcName() ?: "PC")
            return
        }
        if (pc == null || track == null) {
            lastPc?.let { last -> runCatching { player.seekTo(last.positionAt(System.currentTimeMillis())) } }
            lastPc = null
            PcMirror.stop()
            return
        }
        val now = System.currentTimeMillis()
        val previous = lastPc
        val jumped = previous == null || previous.track?.id != track.id ||
            kotlin.math.abs(previous.positionAt(now) - pc.positionAt(now)) > JUMP_MS
        putInPlayer(pc)
        lastPc = pc
        PcMirror.changed(jumped)
    }

    /** The PC's song as the phone player's current one, paused: from its queue when it is there. */
    private fun putInPlayer(pc: ConnectMessage.NowPlaying) {
        val player = service.player
        val id = pc.track?.id ?: return
        if (player.currentMediaItem?.mediaId == id) return
        val index = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == id }
        if (index != null) {
            player.seekTo(index, pc.positionAt(System.currentTimeMillis()))
            player.pause()
            return
        }
        val queue = pc.queue.ifEmpty { listOfNotNull(pc.track) }
        service.playQueue(
            ListQueue(
                items = queue.map { it.toMediaMetadata().toMediaItem() },
                startIndex = pc.index.coerceIn(0, queue.lastIndex),
                position = pc.positionAt(System.currentTimeMillis()),
            ),
            playWhenReady = false,
        )
    }

    override fun takeOverMirror(): Boolean {
        val remote = PcMirror.remote ?: return false
        val position = remote.positionAt(System.currentTimeMillis())
        PcMirror.stop()
        lastPc = null
        val player = service.player
        if (player.currentMediaItem?.mediaId == remote.track?.id) player.seekTo(position)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
        PhoneConnect.commandPc(ConnectAction.PAUSE)
        return true
    }

    override fun pauseForHandoff() {
        service.player.pause()
    }

    private companion object {
        const val QUEUE_SENT = 50
        /** The PC's position moving by more than this between messages is a seek, not playback. */
        const val JUMP_MS = 1_500L
    }
}
