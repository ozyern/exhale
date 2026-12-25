package com.ozyern.exhale.playback.audio

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink

/** Route encoded audio through a decoder whenever the processing chain is needed. */
@UnstableApi
internal class PcmProcessingAudioSink(
    sink: AudioSink,
    /** Told how far the audio being processed is ahead of the audio being heard, in media microseconds. */
    private val onLead: (Long) -> Unit = {},
    private val allowOffload: () -> Boolean,
) : ForwardingAudioSink(sink) {
    private var writtenUs = Long.MIN_VALUE

    override fun handleBuffer(buffer: java.nio.ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        writtenUs = presentationTimeUs
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val heardUs = super.getCurrentPositionUs(sourceEnded)
        onLead(
            if (heardUs == AudioSink.CURRENT_POSITION_NOT_SET || writtenUs == Long.MIN_VALUE) 0L
            else (writtenUs - heardUs).coerceIn(0L, MAX_LEAD_US),
        )
        return heardUs
    }

    override fun flush() {
        writtenUs = Long.MIN_VALUE
        super.flush()
    }

    override fun supportsFormat(format: Format): Boolean =
        getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getFormatSupport(format: Format): Int =
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW || allowOffload()) super.getFormatSupport(format)
        else AudioSink.SINK_FORMAT_UNSUPPORTED

    private companion object {
        const val MAX_LEAD_US = 5_000_000L
    }
}
