package com.ozyern.exhale.playback.audio.bitperfect

import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.audio.AudioSink
import java.nio.ByteBuffer

/** Stands in for Android's own output: takes whatever it is given and remembers what was asked of it. */
internal class FakeAudioSink : AudioSink {
    var configuredFormat: Format? = null
    var flushed = false
    var resetCount = 0
    var isEndedReturn = false
    var hasPendingDataReturn = false
    var lastHandledBuffer: ByteBuffer? = null
    var handleBufferCallCount = 0
    var playedToEndOfStream = false
    var bytesToConsumePerCall = Int.MAX_VALUE

    /** Bytes still unread in the buffer this sink was last handed. */
    var lastHandledRemaining = -1

    override fun setListener(listener: AudioSink.Listener) = Unit
    override fun supportsFormat(format: Format) = true
    override fun getFormatSupport(format: Format) = AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
    override fun getCurrentPositionUs(sourceEnded: Boolean) = 0L
    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        configuredFormat = inputFormat
    }
    override fun play() = Unit
    override fun handleDiscontinuity() = Unit
    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        handleBufferCallCount++
        lastHandledBuffer = buffer
        lastHandledRemaining = buffer.remaining()
        buffer.position(buffer.position() + minOf(buffer.remaining(), bytesToConsumePerCall))
        return !buffer.hasRemaining()
    }
    override fun playToEndOfStream() { playedToEndOfStream = true }
    override fun isEnded() = isEndedReturn
    override fun hasPendingData() = hasPendingDataReturn
    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) = Unit
    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT
    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) = Unit
    override fun getSkipSilenceEnabled() = false
    override fun setAudioAttributes(audioAttributes: AudioAttributes) = Unit
    override fun getAudioAttributes(): AudioAttributes? = null
    override fun setAudioSessionId(audioSessionId: Int) = Unit
    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) = Unit
    override fun getAudioTrackBufferSizeUs() = 0L
    override fun enableTunnelingV21() = Unit
    override fun disableTunneling() = Unit
    override fun setVolume(volume: Float) = Unit
    override fun pause() = Unit
    override fun flush() { flushed = true }
    override fun reset() { resetCount++ }
}
