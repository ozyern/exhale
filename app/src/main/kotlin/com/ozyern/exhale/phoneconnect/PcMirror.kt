/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.phoneconnect

import androidx.media3.common.DeviceInfo
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.FlagSet
import com.ozyern.exhale.connect.ConnectAction
import com.ozyern.exhale.connect.ConnectMessage
import com.ozyern.exhale.connect.positionAt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.roundToInt

/**
 * The paired PC playing in the phone's own player, the way a cast device does.
 *
 * While the PC plays and the phone does not, the phone's player holds the PC's song, paused and
 * silent, so every screen shows it: the mini player, the full player, its artwork and lyrics. The
 * player those screens read is a [MirrorPlayer]: while mirroring it reports the PC's position and
 * play state, and sends play, pause, seeks and skips to the PC. "Play here" hands the song to the
 * phone's player at the PC's place and pauses the PC.
 *
 * Main thread only. [PhoneConnectBridge] decides when the mirror starts and ends.
 */
object PcMirror {
    private val _device = MutableStateFlow<String?>(null)

    /** The PC's name while its playback is in the phone's player, otherwise null. */
    val device: StateFlow<String?> = _device.asStateFlow()

    val active: Boolean get() = _device.value != null

    /** What the PC is playing, while mirroring. */
    internal val remote: ConnectMessage.NowPlaying?
        get() = if (active) PhoneConnect.pc.value?.takeIf { it.track != null } else null

    private val players = CopyOnWriteArraySet<MirrorPlayer>()

    internal fun start(deviceName: String) {
        if (_device.value == deviceName) return
        _device.value = deviceName
        changed(jumped = true)
    }

    internal fun stop() {
        if (_device.value == null) return
        _device.value = null
        changed(jumped = true)
    }

    /** The PC said something new: the screens hear it as their player changing. */
    internal fun changed(jumped: Boolean) {
        players.forEach { it.dispatchChange(jumped) }
    }

    /** [OutputVolume] moved, or ([routeChanged]) came or went: it stands in for the phone's. */
    internal fun outputVolumeChanged(routeChanged: Boolean) {
        players.forEach { it.dispatchOutputVolume(routeChanged) }
    }

    internal fun register(player: MirrorPlayer) {
        players += player
    }

    internal fun unregister(player: MirrorPlayer) {
        players -= player
    }
}

/**
 * The phone's player as the screens see it. Outside a mirror it is the player itself; during one
 * (see [PcMirror]) its clock, play state and transport are the PC's.
 */
class MirrorPlayer(private val local: Player) : ForwardingPlayer(local) {
    private val listeners = CopyOnWriteArraySet<Player.Listener>()
    private var lastPlaying: Boolean? = null

    /** The player underneath, for code that must reach the phone's own playback. */
    val wrapped: Player get() = local

    override fun addListener(listener: Player.Listener) {
        super.addListener(listener)
        if (listeners.isEmpty()) PcMirror.register(this)
        listeners += listener
    }

    override fun removeListener(listener: Player.Listener) {
        super.removeListener(listener)
        listeners -= listener
        if (listeners.isEmpty()) PcMirror.unregister(this)
    }

    /**
     * The device playing this player's song instead of the phone, if any: the PC while its song is
     * mirrored here, or the watch while it is the speaker.
     */
    private val remote: Remote?
        get() {
            PcMirror.remote?.let { pc ->
                return Remote(pc.playing, pc.positionAt(System.currentTimeMillis()), pc.track?.durationMs ?: 0) { action, value ->
                    PhoneConnect.commandPc(action, value)
                }
            }
            val watch = com.ozyern.exhale.wear.WatchHandoff.speaker ?: return null
            val send = com.ozyern.exhale.wear.WatchHandoff.commandWatch ?: return null
            return Remote(watch.playing, watch.positionAt(System.currentTimeMillis()), watch.durationMs, send)
        }

    private class Remote(
        val playing: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val send: (ConnectAction, Long?) -> Unit,
    )

    override fun isPlaying(): Boolean = remote?.playing ?: super.isPlaying()

    override fun getPlayWhenReady(): Boolean = remote?.playing ?: super.getPlayWhenReady()

    override fun getPlaybackState(): Int = if (remote != null) Player.STATE_READY else super.getPlaybackState()

    override fun getCurrentPosition(): Long = remote?.positionMs ?: super.getCurrentPosition()

    override fun getContentPosition(): Long = currentPosition

    override fun getBufferedPosition(): Long = if (remote != null) duration else super.getBufferedPosition()

    override fun getDuration(): Long = remote?.durationMs?.takeIf { it > 0 } ?: super.getDuration()

    override fun getContentDuration(): Long = duration

    override fun play() {
        if (!command(ConnectAction.PLAY)) super.play()
    }

    override fun pause() {
        if (!command(ConnectAction.PAUSE)) super.pause()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (!command(if (playWhenReady) ConnectAction.PLAY else ConnectAction.PAUSE)) super.setPlayWhenReady(playWhenReady)
    }

    override fun seekTo(positionMs: Long) {
        if (!command(ConnectAction.SEEK, positionMs.coerceAtLeast(0))) super.seekTo(positionMs)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        if (remote == null) return super.seekTo(mediaItemIndex, positionMs)
        val offset = mediaItemIndex - currentMediaItemIndex
        if (offset == 0) command(ConnectAction.SEEK, positionMs.coerceAtLeast(0)) else command(ConnectAction.SKIP_TO, offset.toLong())
    }

    override fun seekToDefaultPosition(mediaItemIndex: Int) = seekTo(mediaItemIndex, 0L)

    override fun seekToNext() {
        if (!command(ConnectAction.NEXT)) super.seekToNext()
    }

    override fun seekToNextMediaItem() {
        if (!command(ConnectAction.NEXT)) super.seekToNextMediaItem()
    }

    override fun seekToPrevious() {
        if (!command(ConnectAction.PREVIOUS)) super.seekToPrevious()
    }

    override fun seekToPreviousMediaItem() {
        if (!command(ConnectAction.PREVIOUS)) super.seekToPreviousMediaItem()
    }

    /** With the sound on the PC or a DAC, the phone's volume reaches nothing: the system's panel and keys move theirs. */
    private val outputLevel: Float? get() = OutputVolume.level.value.takeIf { PcMirror.remote != null || remote == null }

    override fun getDeviceInfo(): DeviceInfo = if (outputLevel != null) ELSEWHERE else super.getDeviceInfo()

    override fun getDeviceVolume(): Int = outputLevel?.let { (it * ELSEWHERE.maxVolume).roundToInt() } ?: super.getDeviceVolume()

    override fun isDeviceMuted(): Boolean = if (outputLevel != null) false else super.isDeviceMuted()

    override fun setDeviceVolume(volume: Int, flags: Int) {
        if (outputLevel != null) OutputVolume.set(volume.toFloat() / ELSEWHERE.maxVolume) else super.setDeviceVolume(volume, flags)
    }

    override fun increaseDeviceVolume(flags: Int) {
        if (outputLevel != null) OutputVolume.step(+1) else super.increaseDeviceVolume(flags)
    }

    override fun decreaseDeviceVolume(flags: Int) {
        if (outputLevel != null) OutputVolume.step(-1) else super.decreaseDeviceVolume(flags)
    }

    internal fun dispatchOutputVolume(routeChanged: Boolean) {
        listeners.forEach { listener ->
            if (routeChanged) listener.onDeviceInfoChanged(deviceInfo)
            listener.onDeviceVolumeChanged(deviceVolume, isDeviceMuted)
        }
    }

    private companion object {
        val ELSEWHERE: DeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE).setMinVolume(0).setMaxVolume(100).build()
    }

    /** Sends [action] to the device playing; false when the phone plays, for its own player. */
    private fun command(action: ConnectAction, value: Long? = null): Boolean {
        val target = remote ?: return false
        target.send(action, value)
        return true
    }

    /** Tells the listeners (the screens, the system's media controls) the other device's state moved. */
    internal fun dispatchChange(jumped: Boolean) {
        if (listeners.isEmpty()) return
        val playing = isPlaying
        val flags = FlagSet.Builder().add(Player.EVENT_PLAY_WHEN_READY_CHANGED).add(Player.EVENT_IS_PLAYING_CHANGED)
            .add(Player.EVENT_PLAYBACK_STATE_CHANGED)
        val position = Player.PositionInfo(
            null, currentMediaItemIndex, currentMediaItem, null, currentPeriodIndex,
            currentPosition, contentPosition, -1, -1,
        )
        if (jumped) flags.add(Player.EVENT_POSITION_DISCONTINUITY)
        val events = Player.Events(flags.build())
        listeners.forEach { listener ->
            if (playing != lastPlaying) {
                listener.onPlayWhenReadyChanged(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
                listener.onIsPlayingChanged(playing)
            }
            listener.onPlaybackStateChanged(playbackState)
            if (jumped) listener.onPositionDiscontinuity(position, position, Player.DISCONTINUITY_REASON_SEEK)
            listener.onEvents(this, events)
        }
        lastPlaying = playing
    }
}

/**
 * [artists] as the player shows them: "artists · On <PC>" while the PC plays in the phone's
 * player, so it is plain where the sound is. The artist leads: in front, the device's name pushed
 * it past the end of a short line, and the artist looked lost.
 */
@androidx.compose.runtime.Composable
fun rememberArtistLine(artists: String): String {
    val device = PcMirror.device.collectAsStateLocal()
    return device?.let { if (artists.isBlank()) "On $it" else "$artists · On $it" } ?: artists
}

@androidx.compose.runtime.Composable
private fun StateFlow<String?>.collectAsStateLocal(): String? {
    val state = androidx.compose.runtime.produceState(value, this) { collect { value = it } }
    return state.value
}
