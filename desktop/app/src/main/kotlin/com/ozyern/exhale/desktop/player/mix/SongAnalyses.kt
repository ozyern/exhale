/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player.mix

import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.player.Downloads
import com.ozyern.exhale.desktop.player.Mpv
import com.ozyern.exhale.desktop.player.OpenFlacSongs
import com.ozyern.exhale.desktop.player.ResolvedStream
import com.ozyern.exhale.desktop.player.SaavnStreams
import com.ozyern.exhale.desktop.player.SongSources
import com.ozyern.exhale.desktop.player.StreamHeaders
import com.ozyern.exhale.desktop.player.StreamLog
import com.ozyern.exhale.desktop.player.StreamResolver
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.playback.smart.TrackAnalysis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** What each song is made of, for AutoMix: measured once from its own sound, in the background, and kept on this PC. */
internal object SongAnalyses {
    /** Raised when the measuring changes, so older results are measured again. */
    private const val Version = 1
    private const val MaxSeconds = 10 * 60
    private const val DecodeTimeoutSeconds = 240.0
    private const val RetryMs = 60_000L
    private const val KeptFiles = 3_000

    /** How much of each end the vocal model hears: longer than any blend. */
    private const val VoiceSeconds = 22.0
    private const val UnknownVoice = 0.5

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val json = Json { ignoreUnknownKeys = true }
    private val folder by lazy { File(DesktopPrefs.dataDir, "mix-analysis-v$Version").apply { mkdirs() } }
    private val known = ConcurrentHashMap<String, TrackAnalysis>()
    private val asked = ConcurrentHashMap<String, Long>()
    private val waiting = AtomicInteger()

    fun of(songId: String): TrackAnalysis = known[songId] ?: TrackAnalysis(trackId = songId)

    /** Measures [song] unless it has been, or is being, already. */
    fun request(song: SongItem) {
        if (known.containsKey(song.id)) return
        val now = System.currentTimeMillis()
        if (now - (asked[song.id] ?: 0L) < RetryMs) return
        asked[song.id] = now
        waiting.incrementAndGet()
        scope.launch {
            try {
                work(song)
            } finally {
                asked[song.id] = System.currentTimeMillis()
                // The models are a hundred megabytes between them once open; nothing else may be wanted for minutes.
                if (waiting.decrementAndGet() == 0) {
                    BeatModel.rest()
                    VocalModel.rest()
                }
            }
        }
    }

    private suspend fun work(song: SongItem) {
        restore(song.id)?.let {
            known[song.id] = it
            return
        }
        val started = System.nanoTime()
        val analysis = try {
            measure(song)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            StreamLog.add("AutoMix: couldn't measure ${song.title} — ${error.message}")
            null
        }
        if (analysis == null) return
        known[song.id] = analysis
        keep(song.id, analysis)
        StreamLog.add(
            "AutoMix: ${song.title} is %.1f bpm (%.2f sure), %s, %d bars, measured in %.1f s"
                .format(analysis.bpm, analysis.beatConfidence, analysis.key, analysis.downbeats.size, (System.nanoTime() - started) / 1e9),
        )
    }

    private fun fileOf(songId: String) = File(folder, songId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(120) + ".json")

    private fun restore(songId: String): TrackAnalysis? = runCatching {
        fileOf(songId).takeIf { it.exists() }?.let { file ->
            file.setLastModified(System.currentTimeMillis())
            json.decodeFromString<TrackAnalysis>(file.readText())
        }
    }.getOrNull()?.takeIf { it.trackId == songId }

    private fun keep(songId: String, analysis: TrackAnalysis) {
        runCatching {
            fileOf(songId).writeText(json.encodeToString(TrackAnalysis.serializer(), analysis))
            val files = folder.listFiles().orEmpty()
            if (files.size > KeptFiles) files.sortedBy { it.lastModified() }.take(files.size - KeptFiles + 100).forEach { it.delete() }
        }
    }

    /** The smallest copy that is the same recording: the file on this PC, or YouTube's stream rather than a whole FLAC. */
    private suspend fun copyOf(song: SongItem): ResolvedStream? =
        Downloads.streamFor(song.id)
            ?: OpenFlacSongs.streamFor(song.id)
            ?: if (SaavnStreams.isSaavnId(song.id)) SaavnStreams.streamFor(song.id).getOrNull() else StreamResolver.resolve(song.id).getOrNull()

    private suspend fun measure(song: SongItem): TrackAnalysis? {
        if ((song.duration ?: 0) > MaxSeconds) return TrackAnalysis(trackId = song.id, status = "long")
        val stream = copyOf(song) ?: return null
        val sound = decode(SongSources.address(stream), stream.headers) ?: return null
        // A stream that stopped partway would put the end of the song in the middle of it.
        val wanted = song.duration?.toDouble() ?: 0.0
        if (wanted > 0 && sound.seconds < wanted - 4.0) {
            StreamLog.add("AutoMix: only ${sound.seconds.toInt()} s of ${wanted.toInt()} s of ${song.title} arrived")
            return null
        }
        return analyze(song.id, sound)
    }

    /** A song decoded: all of it in mono at [BeatModel.Rate], its two ends in stereo at [VocalModel.Rate]. */
    internal class Sound(val mono: FloatArray, val head: Pair<FloatArray, FloatArray>, val tail: Pair<FloatArray, FloatArray>?, val tailAt: Double) {
        val seconds: Double get() = mono.size / BeatModel.Rate.toDouble()
    }

    internal fun analyze(songId: String, sound: Sound): TrackAnalysis {
        val pcm = sound.mono
        val measured = TrackDsp.analyze(songId, halve(pcm))
        if (measured.status != TrackAnalysis.STATUS_READY) return measured
        // Only the opening and the ending are ever mixed, so those are where the models listen.
        val window = (BeatModel.WindowSeconds * BeatModel.Rate).toInt()
        val head = BeatModel.track(pcm.copyOf(minOf(window, pcm.size)), 0.0)
        val tailAt = pcm.size - window
        val tail = if (tailAt > window / 2) BeatModel.track(pcm.copyOfRange(tailAt, pcm.size), tailAt / BeatModel.Rate.toDouble()) else null
        val leading = tail ?: head
        val voiced = withVoice(measured, sound)
        if (leading == null) return voiced
        return voiced.copy(
            bpm = leading.bpm,
            beatInterval = 60.0 / leading.bpm,
            beatConfidence = leading.confidence,
            downbeats = (head?.downbeats.orEmpty() + tail?.downbeats.orEmpty()).ifEmpty { measured.downbeats }.sorted(),
            firstBeat = head?.beats?.first() ?: measured.firstBeat,
        )
    }

    /** Puts what the vocal model hears at both ends in place of the guess made from the sound's shape. */
    private fun withVoice(measured: TrackAnalysis, sound: Sound): TrackAnalysis {
        val mask = DoubleArray(measured.energyCurve.size) { UnknownVoice }
        var heard = false
        for ((ends, from) in listOfNotNull(sound.head to 0.0, sound.tail?.let { it to sound.tailAt })) {
            val voice = VocalModel.track(ends.first, ends.second) ?: continue
            heard = true
            measured.energyCurve.forEachIndexed { i, point ->
                val frame = ((point.time - from) * VocalModel.Rate / VocalModel.Hop).toInt()
                if (point.time >= from && frame in voice.indices) mask[i] = voice[frame].toDouble()
            }
        }
        return if (heard) measured.copy(vocalActivityMask = mask.toList()) else measured
    }

    /** Half the sample rate, with what would fold back filtered out first. */
    internal fun halve(samples: FloatArray): FloatArray = FloatArray(samples.size / 2) { i ->
        val at = i * 2
        var sum = samples[at] * HalfBand[0]
        for (k in 1 until HalfBand.size) {
            sum += HalfBand[k] * ((samples.getOrElse(at - k) { 0f }) + (samples.getOrElse(at + k) { 0f }))
        }
        sum
    }

    private val HalfBand: FloatArray = run {
        val reach = 31
        val taps = DoubleArray(reach + 1) { k ->
            val ideal = if (k == 0) 0.46 else kotlin.math.sin(Math.PI * 0.46 * k) / (Math.PI * k)
            ideal * (0.54 + 0.46 * kotlin.math.cos(Math.PI * k / (reach + 1)))
        }
        val gain = taps[0] + 2 * taps.drop(1).sum()
        FloatArray(reach + 1) { (taps[it] / gain).toFloat() }
    }

    /** [url]'s sound, decoded as fast as it arrives by a libmpv with no speakers. */
    internal fun decode(url: String, headers: StreamHeaders): Sound? {
        val out = File.createTempFile("exhale-mix-", ".pcm")
        return try {
            if (decodeInto(out, url, headers)) read(out) else null
        } finally {
            out.delete()
        }
    }

    private fun read(file: File): Sound {
        val frames = (file.length() / 4).toInt()
        val ends = minOf(frames, (VoiceSeconds * VocalModel.Rate).toInt())
        val head = FloatArray(ends) to FloatArray(ends)
        val tailFrom = frames - ends
        val tail = if (tailFrom > ends / 2) FloatArray(ends) to FloatArray(ends) else null
        val whole = FloatArray(frames)
        file.inputStream().buffered(1 shl 20).use { input ->
            val block = ByteArray(1 shl 18)
            var frame = 0
            while (frame < frames) {
                val got = input.readNBytes(block, 0, minOf(block.size, (frames - frame) * 4)) / 4
                if (got == 0) break
                for (i in 0 until got) {
                    val left = ((block[i * 4 + 1].toInt() shl 8) or (block[i * 4].toInt() and 0xFF)).toShort() / 32768f
                    val right = ((block[i * 4 + 3].toInt() shl 8) or (block[i * 4 + 2].toInt() and 0xFF)).toShort() / 32768f
                    val at = frame + i
                    whole[at] = (left + right) / 2f
                    if (at < ends) {
                        head.first[at] = left
                        head.second[at] = right
                    }
                    if (tail != null && at >= tailFrom) {
                        tail.first[at - tailFrom] = left
                        tail.second[at - tailFrom] = right
                    }
                }
                frame += got
            }
        }
        return Sound(halve(whole), head, tail, tailFrom / VocalModel.Rate.toDouble())
    }

    private fun decodeInto(out: File, url: String, headers: StreamHeaders): Boolean {
        val lib = runCatching { Mpv.loadLibrary() }.getOrNull() ?: return false
        val ctx = lib.mpv_create() ?: return false
        try {
            for ((name, value) in mapOf(
                "vid" to "no",
                "sid" to "no",
                "ao" to "pcm",
                "ao-pcm-file" to out.absolutePath,
                "ao-pcm-waveheader" to "no",
                "untimed" to "yes",
                "audio-samplerate" to VocalModel.Rate.toString(),
                "audio-channels" to "stereo",
                "audio-normalize-downmix" to "yes",
                "audio-format" to "s16",
                "cache-on-disk" to "no",
                "terminal" to "no",
                "msg-level" to "all=no",
                "user-agent" to headers.userAgent,
                "referrer" to headers.referer.orEmpty(),
                "http-header-fields" to headers.origin?.let { "Origin: $it" }.orEmpty(),
            )) lib.mpv_set_option_string(ctx, name, value)
            if (lib.mpv_initialize(ctx) < 0) return false
            if (lib.mpv_command(ctx, arrayOf("loadfile", url, "replace")) < 0) return false
            val deadline = System.nanoTime() + (DecodeTimeoutSeconds * 1e9).toLong()
            while (System.nanoTime() < deadline) {
                val event = lib.mpv_wait_event(ctx, 1.0)
                when (event.getInt(0)) {
                    Mpv.EVENT_END_FILE -> return event.getPointer(16)?.getInt(0) == Mpv.END_REASON_EOF
                    Mpv.EVENT_SHUTDOWN -> return false
                }
            }
            return false
        } finally {
            lib.mpv_terminate_destroy(ctx)
        }
    }
}
