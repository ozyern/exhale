/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.ListeningLog
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.data.StreamSource
import com.ozyern.exhale.desktop.player.mix.MixRide
import com.ozyern.exhale.desktop.player.mix.SongAnalyses
import com.ozyern.exhale.desktop.player.mix.Tone
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.PlaylistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.WatchEndpoint
import com.ozyern.exhale.innertube.models.YTItem
import com.ozyern.exhale.openflac.OpenFlac
import com.ozyern.exhale.playback.CrossfadeEnvelope
import com.ozyern.exhale.playback.smart.CrossfadeMode
import com.ozyern.exhale.playback.smart.TransitionPlan
import com.ozyern.exhale.playback.smart.TransitionStyle
import com.ozyern.exhale.playback.smart.TransitionTrackInfo
import com.ozyern.exhale.playback.smart.planTransition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.ozyern.exhale.connect.ConnectAction
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cbrt

enum class RepeatMode { OFF, ALL, ONE }

data class PlayerState(
    val queue: List<SongItem> = emptyList(),
    val index: Int = -1,
    val isLoading: Boolean = false,
    /** The song is open but waiting on the network, so nothing can be heard. Pausing still works. */
    val isBuffering: Boolean = false,
    val isPlaying: Boolean = false,
    val durationSeconds: Double = 0.0,
    /** Bumped on every seek, so what follows this state rather than [DesktopPlayer.position] (Discord) still hears about jumps. */
    val seekGeneration: Int = 0,
    val streamInfo: String? = null,
    val isLossless: Boolean = false,
    val isHiRes: Boolean = false,
    val bitDepth: Int? = null,
    val sampleRate: Int? = null,
    /** How many channels the decoder gives, once it has opened the stream. */
    val channels: Int? = null,
    val sourceLabel: String? = null,
    /** The decoder mpv opened for the playing stream ("FLAC", "Opus"), once it has opened it. */
    val codec: String? = null,
    /** The immersive format the music itself is in — Dolby Atmos, TrueHD… — or null for ordinary stereo. */
    val immersive: ImmersiveFormat? = null,
    /** True while a Dolby track goes out to the receiver as it is, decoded there rather than here. */
    val passthrough: Boolean = false,
    val error: String? = null,
    val volume: Int = 100,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
) {
    val current: SongItem? get() = queue.getOrNull(index)
    val hasNext: Boolean get() = index + 1 < queue.size || (repeat == RepeatMode.ALL && queue.isNotEmpty())
    val hasPrevious: Boolean get() = index > 0
}

/** Queue + transport on top of [Mpv], with the Player & audio settings applied. [scope] must run on the UI dispatcher. */
class DesktopPlayer(private val scope: CoroutineScope) : AutoCloseable {
    private val _state = MutableStateFlow(
        PlayerState(volume = if (AppSettings.current.rememberVolume) DesktopPrefs.volume else 100),
    )
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    /**
     * The playback position, kept out of [state] on purpose. mpv reports it many times a second, and
     * as part of [state] every report recomposed every page, card and control holding it — the whole
     * app, continuously, for as long as music played. Mpv reads it five times a second; the lyrics
     * clock runs smoothly between readings on its own.
     */
    private val _position = MutableStateFlow(0.0)
    val position: StateFlow<Double> = _position.asStateFlow()

    private val _buffered = MutableStateFlow(0.0)

    /** How far the stream has been fetched, in seconds. Everything past it is not there to seek to yet. */
    val buffered: StateFlow<Double> = _buffered.asStateFlow()

    private var loadJob: Job? = null
    private var queueJob: Job? = null
    private var skipJob: Job? = null
    private var volumeSaveJob: Job? = null

    /** The song mpv actually has loaded — differs from the queue's current song after a restore. */
    @Volatile private var loadedSongId: String? = null
    @Volatile private var pendingSeek: Double? = null
    @Volatile private var fade = 1.0
    private var lastPersistAt = 0L
    private var unshuffled: List<SongItem>? = null

    private val _sleepAt = MutableStateFlow<Long?>(null)
    /** When the sleep timer pauses playback, or null. */
    val sleepTimerEndsAt: StateFlow<Long?> = _sleepAt.asStateFlow()
    private val _sleepAtEndOfSong = MutableStateFlow(false)
    val sleepAtEndOfSong: StateFlow<Boolean> = _sleepAtEndOfSong.asStateFlow()
    private var sleepJob: Job? = null
    @Volatile private var sleepFade = 1f

    private var probeJob: Job? = null

    /** The song whose lossless copy has had its one retry; the next failure plays YouTube's stream. */
    @Volatile private var losslessRetriedSongId: String? = null

    /** The song already given one fresh-URL retry after mpv failed on it; see onError. */
    @Volatile private var retriedSongId: String? = null

    /** The copy playing came from a lossless source, so YouTube's stream is there to fall back on. */
    @Volatile private var playingFromLibrary = false

    /** What [load] last handed mpv, until mpv has said what it really is; see verifyQuality. */
    private var loadedStream: ResolvedStream?
        get() = deck.stream
        set(value) { deck.stream = value }

    /** The track mpv has open, once it's loaded: what [AudioEffects.filterChain] must leave alone. */
    private var sourceAudio: SourceAudio?
        get() = deck.source
        set(value) { deck.source = value }

    private var normalizationDb: Double
        get() = deck.normalizationDb
        set(value) { deck.normalizationDb = value }

    /** The stream playing is lossless at all: a FLAC-page song, a library copy, or YouTube's own FLAC. */
    @Volatile private var playingLossless = false

    /** Playing JioSaavn's copy of a YouTube Music song, which YouTube's stream can stand in for. */
    @Volatile private var playingSaavn = false

    /** The song [load] last started, so moving on from it gives its rejected copy another chance. */
    private var lastStartedSongId: String? = null

    /** The address the stream playing was issued under, before any shortcut to its server. */
    @Volatile private var playingOriginalUrl: String? = null

    @Volatile private var loadStartedAt = 0L
    @Volatile private var startedInMs: Long? = null

    /** Times this load has run dry since it started playing. */
    private var rebuffers = 0
    private var stallJob: Job? = null

    /** Songs in a row that wouldn't start; see [scheduleAutoSkip]. */
    private var failuresInARow = 0

    // Your Sound Chem: how long the loaded song has actually been heard — playing time, not position,
    // so seeking around a song doesn't count as listening to it.
    @Volatile private var listenSong: SongItem? = null
    @Volatile private var listenedMs = 0L
    @Volatile private var lastListenTick = 0L

    /**
     * One libmpv and what has been set on it. There is one, except in a mix: the next song is held ready
     * on a second, and takes over as [deck] the moment the two start to overlap. Only [deck] speaks for
     * the player; what the others report is kept to themselves.
     */
    private inner class Deck(windowId: Long? = null) {
        @Volatile var stream: ResolvedStream? = null
        @Volatile var source: SourceAudio? = null
        @Volatile var normalizationDb = 0.0
        @Volatile var durationSeconds = 0.0
        @Volatile var opened = false
        @Volatile var failed = false

        /** Its share of the sound in a mix, as a gain. */
        @Volatile var level = 1.0

        /** How far its tempo is pulled to the other song's. */
        @Volatile var rate = 1.0
        @Volatile var tone = Tone.Open

        var appliedFilters: String? = null
        var appliedPassthrough: Boolean? = null
        var appliedSpeed: Double? = null
        var appliedPitchCorrection: Boolean? = null
        var appliedProxy: String? = null
        var appliedGain: Double? = null
        var appliedChannels: String? = null
        var appliedExclusive: Boolean? = null
        var appliedResampler: String? = null

        /** Where this deck's limiter stands now; null while its chain has none. */
        var guardLimit: Double? = null

        val mpv: Mpv = Mpv(
            object : Mpv.Listener {
                private val current: Mpv.Listener? get() = mpvListener.takeIf { deck === this@Deck }

                override fun onFileLoaded() {
                    opened = true
                    current?.onFileLoaded()
                }

                override fun onEndOfFile() {
                    current?.onEndOfFile()
                }

                override fun onError(message: String) {
                    failed = true
                    current?.onError(message)
                }

                override fun onPositionChanged(seconds: Double) {
                    current?.onPositionChanged(seconds)
                }

                override fun onDurationChanged(seconds: Double) {
                    durationSeconds = seconds
                    current?.onDurationChanged(seconds)
                }

                override fun onPauseChanged(paused: Boolean) {
                    current?.onPauseChanged(paused)
                }

                override fun onBufferingChanged(buffering: Boolean) {
                    current?.onBufferingChanged(buffering)
                }

                override fun onOutputsChanged() {
                    current?.onOutputsChanged()
                }
            },
            windowId,
        )
    }

    private val mpvListener: Mpv.Listener = object : Mpv.Listener {
        override fun onOutputsChanged() = followOutputs()

        // load() always unpauses, and mpv only reports pause when it *changes* — so a song that
        // starts while already unpaused never sends one.
        override fun onFileLoaded() {
            pendingSeek?.let {
                pendingSeek = null
                mpv.seekTo(it)
            }
            if (startedInMs == null) startedInMs = (System.nanoTime() - loadStartedAt) / 1_000_000
            _state.update { it.copy(isLoading = false, isPlaying = true) }
            WindowsMediaSession.setPlaying(true)
            scope.launch {
                probeSource()
                probeOutput()
            }
        }

        override fun onEndOfFile() {
            flushListen()
            scope.launch {
                // A server that closes the connection partway (archive.org's item servers do, on long
                // FLAC files) reads to mpv as the end of the song, and the queue moved on: lossless
                // songs were skipped mid-way. Short of the song's length, it's a failure to recover
                // from at the same place — the copy again, or YouTube's stream — not the end.
                val duration = _state.value.durationSeconds
                val at = _position.value
                val early = if (duration > 0) at < duration - EarlyEndSeconds else at < 1.0
                if (early && recover("stream ended at ${at.toInt()} s of ${duration.toInt()} s")) return@launch
                onTrackEnded()
            }
        }

        override fun onError(message: String) {
            scope.launch {
                if (recover(message)) return@launch
                _state.update { it.copy(isLoading = false, isBuffering = false, isPlaying = false, error = message) }
                scheduleAutoSkip()
            }
        }

        override fun onBufferingChanged(buffering: Boolean) {
            scope.launch { onBuffering(buffering) }
        }

        override fun onPositionChanged(seconds: Double) {
            // The last word of the song before, arriving after the next one was asked for.
            if (_state.value.isLoading) return
            if (failuresInARow != 0 && seconds > 1.0) scope.launch { failuresInARow = 0 }
            // Only called while playing, a few times a second; a gap longer than a second is a stall
            // or a resume, not listening.
            if (listenSong != null) {
                val now = System.nanoTime()
                if (lastListenTick != 0L) listenedMs += ((now - lastListenTick) / 1_000_000L).coerceIn(0L, 1_000L)
                lastListenTick = now
            }
            // mpv's clock is the video's in video mode; everything else (the bar, the lyrics) runs on
            // the song's, which starts the length of the video's intro later.
            val songSeconds = (seconds - videoOffsetSec).coerceAtLeast(0.0)
            _position.value = songSeconds
            _buffered.value = ((mpv.bufferedTo() ?: 0.0) - videoOffsetSec).coerceAtLeast(0.0)
            updateFade(songSeconds)
            val now = System.currentTimeMillis()
            if (now - lastPersistAt > 10_000) {
                lastPersistAt = now
                scope.launch { persistQueue() }
            }
        }

        override fun onDurationChanged(seconds: Double) = _state.update { it.copy(durationSeconds = seconds) }
        override fun onPauseChanged(paused: Boolean) {
            lastListenTick = 0L
            _state.update { it.copy(isPlaying = !paused && it.current != null) }
            WindowsMediaSession.setPlaying(!paused)
            leaving?.mpv?.setPaused(paused)
        }
    }

    // Rebuilt when the song switches between sound and picture: mpv's window is fixed once it starts.
    @Volatile private var deck: Deck = Deck()
    private val mpv: Mpv get() = deck.mpv

    /** The song on its way out of a mix, still sounding under the one that has taken over. */
    @Volatile private var leaving: Deck? = null

    private val _videoMode = MutableStateFlow(false)

    /** Whether this song is playing as a video rather than as sound alone. */
    val videoMode: StateFlow<Boolean> = _videoMode.asStateFlow()

    private val _videoQualities = MutableStateFlow<List<Int>>(emptyList())

    /** The heights this video has, for the picker — so it never offers 4K to a video that hasn't got it. */
    val videoQualities: StateFlow<List<Int>> = _videoQualities.asStateFlow()

    private val _videoAspect = MutableStateFlow(16f / 9f)

    /** The shape of the picture now playing, so the surface can be cut to it rather than letterbox it. */
    val videoAspect: StateFlow<Float> = _videoAspect.asStateFlow()

    private val _videoAvailable = MutableStateFlow(false)

    /** Whether YouTube has a video of what's playing — an official video, a live take — at all. */
    val videoAvailable: StateFlow<Boolean> = _videoAvailable.asStateFlow()

    @Volatile private var videoSurface: Long? = null

    init {
        scope.launch { AppSettings.state.collect { applyEngineSettings(it) } }
        // Whether there's a video of whatever is playing — the song itself, or the music video made
        // for it when the song is an album track — so it's known for a song restored from last time
        // as well as one just started.
        scope.launch {
            state.map { it.current }.distinctUntilChanged { a, b -> a?.id == b?.id }.collect { song ->
                _videoAvailable.value = false
                if (song == null || OpenFlacSongs.isFlacId(song.id) || SaavnStreams.isSaavnId(song.id)) return@collect
                val answer = runCatching { MusicVideoMatch.videoIdFor(song) != null }.getOrDefault(false)
                if (_state.value.current?.id == song.id) _videoAvailable.value = answer
            }
        }
        // An archive copy that turned up after the song had started on YouTube's stream: moved onto it
        // in place, as Android does.
        scope.launch {
            LosslessLibrary.copyFound.collect { songId ->
                val current = _state.value.current ?: return@collect
                if (current.id != songId || loadedSongId != songId || playingLossless || _videoMode.value || remote != null) return@collect
                if (!AppSettings.current.preferLossless || songId in SongSources.picked.value) return@collect
                StreamLog.add("Exhale: FLAC copy of ${current.title} found, moving onto it")
                load(_state.value.index, _position.value.takeIf { it > 1.0 })
            }
        }
        // Whatever lossless music is already on this PC, ready before the first song plays.
        scope.launch { runCatching { LosslessLibrary.ensureDefaultSource() } }
        restoreQueue()
        // The first song after launch pays for everything the rest are spared — YouTube's player script,
        // the client that works — so the restored song is worked out now, while the window is still coming up.
        _state.value.current?.takeUnless { OpenFlacSongs.isFlacId(it.id) || SaavnStreams.isSaavnId(it.id) }?.let { song -> scope.launch { runCatching { StreamResolver.warm(song.id) } } }
    }

    /** Settings that act on the audio engine itself. */
    private fun applyEngineSettings(settings: Settings) {
        listOfNotNull(deck, cued?.deck, leaving).forEach { it.fit(settings) }
        // The keyboard's own media keys. Only worth claiming while Windows isn't already sending them
        // to Exhale as session buttons.
        MediaKeys.apply(this, settings.mediaKeys && !WindowsMediaSession.active)
    }

    private fun Deck.fit(settings: Settings) {
        val opened = AudioOutputStatus.state.value?.channels
        val sourceChannels = source?.channels
        // The mix's own filters sit at the end of the chain and let everything through until one runs.
        val mixing = if (mixMode(settings) == "AUTOMIX") MixFilters else ""
        val chain = AudioEffects.filterChain(settings, opened, sourceChannels = sourceChannels)
        // Last of all, the limiter; exclusive output, the untouched path, has none.
        val guard = if (settings.exclusiveAudio) "" else PeakGuard.limiter()
        if (chain + mixing + guard != appliedFilters) {
            // A libmpv without the upmix filter refuses the whole chain; keep the rest of it. And one
            // without 8D's graph either, so the equalizer at least survives — as the linear-phase FIR if
            // this build has it, as the classic band filters if not.
            val fallbacks = sequenceOf(
                chain,
                AudioEffects.filterChain(settings.copy(spatialAudio = "OFF")),
                AudioEffects.filterChain(settings.copy(spatialAudio = "OFF", eightD = false)),
                AudioEffects.filterChain(settings, opened, linearPhase = false, sourceChannels = sourceChannels),
                AudioEffects.filterChain(settings.copy(spatialAudio = "OFF", eightD = false), linearPhase = false),
            )
            // An older libmpv's limiter may not know every option; the plainer one still holds the ceiling.
            val guards = listOf(guard, guard.replace(":asc=1:asc_level=0.5:level=0:latency=1", ":level=0"), "").distinct()
            val applied = fallbacks.flatMap { effects -> guards.asSequence().map { effects to it } }.firstOrNull { (effects, limiter) ->
                mpv.setProperty("af", listOf(effects, mixing, limiter).filter(String::isNotEmpty).joinToString(","))
            }
            guardLimit = if (applied?.second.isNullOrEmpty()) null else PeakGuard.limit()
            appliedFilters = chain + mixing + guard
        }
        // Dolby passthrough: Dolby Digital, Dolby Digital Plus (and the Atmos it carries) and TrueHD go
        // to the receiver or soundbar bit for bit, which decodes them — Atmos' objects and all — rather
        // than Exhale decoding them to channels. Stereo music is unaffected; it isn't in those codecs.
        if (settings.dolbyPassthrough != appliedPassthrough) {
            mpv.setProperty("audio-spdif", if (settings.dolbyPassthrough) ImmersiveAudio.PassthroughCodecs else "")
            appliedPassthrough = settings.dolbyPassthrough
        }
        val channels = AudioEffects.outputChannels(settings)
        val resampler = AudioEffects.resamplerOptions(settings)
        if (channels != appliedChannels || settings.exclusiveAudio != appliedExclusive || resampler != appliedResampler) {
            val firstTime = appliedChannels == null
            mpv.setProperty("audio-channels", channels)
            // Should anything still fold surround down to stereo, it is scaled to fit rather than clipped.
            mpv.setProperty("audio-normalize-downmix", "yes")
            mpv.setProperty("audio-exclusive", if (settings.exclusiveAudio) "yes" else "no")
            mpv.setProperty("audio-swresample-o", resampler)
            appliedChannels = channels
            appliedExclusive = settings.exclusiveAudio
            appliedResampler = resampler
            if (!firstTime) {
                mpv.reloadAudioOutput()
                if (this === deck) probeOutput()
            }
        }
        // A Sound preset plays the song like a record at another speed, the pitch going with it; the
        // plain speed setting keeps the pitch where it was.
        val speed = AudioEffects.effectiveSpeed(settings) * rate
        val pitchCorrection = AudioEffects.pitchCorrection(settings)
        if (speed != appliedSpeed || pitchCorrection != appliedPitchCorrection) {
            mpv.setProperty("audio-pitch-correction", if (pitchCorrection) "yes" else "no")
            mpv.setProperty("speed", String.format(Locale.US, "%.4f", speed))
            appliedSpeed = speed
            appliedPitchCorrection = pitchCorrection
        }
        val proxy = if (settings.proxyEnabled && settings.proxyType == "HTTP" && settings.proxyUrl.isNotBlank()) {
            if ("://" in settings.proxyUrl) settings.proxyUrl.trim() else "http://${settings.proxyUrl.trim()}"
        } else {
            ""
        }
        if (proxy != appliedProxy) {
            mpv.setProperty("http-proxy", proxy)
            appliedProxy = proxy
        }
        applyVolume(this)
    }

    /**
     * The user's level, scaled by the fade, over a pre-amp that brings every track to YouTube's
     * loudness target. Like Android's normalizeFactor, it only ever turns a loud track down.
     */
    private fun applyVolume() {
        leaving?.let(::applyVolume)
        applyVolume(deck)
    }

    private fun applyVolume(to: Deck) {
        // Exclusive output takes the samples as decoded: no level change but the user's own volume.
        val settings = AppSettings.current
        val gain = if (settings.normalization && !settings.exclusiveAudio) to.normalizationDb else 0.0
        if (gain != to.appliedGain) {
            to.mpv.setProperty("volume-gain", String.format(Locale.US, "%.2f", gain))
            to.appliedGain = gain
        }
        // mpv's volume is a cube; a deck's level is a plain gain, so it goes in as its cube root.
        to.mpv.setVolume(_state.value.volume * fade * sleepFade * cbrt(to.level))
        to.guard(overlap)
    }

    /**
     * The summed level of the decks sounding together, 1 with one deck. Each is mixed by Windows on its
     * own stream, so each limiter lowers its ceiling by this much and the sum still can't pass it.
     */
    @Volatile private var overlap = 1.0

    private fun Deck.guard(overlap: Double) {
        val current = guardLimit ?: return
        val wanted = PeakGuard.limit(overlap)
        if (wanted == current) return
        mpv.turnFilter("guard", "limit", PeakGuard.format(wanted), "alimiter")
        guardLimit = wanted
    }

    /**
     * What the music itself is: its codec, channels, and whether it's Dolby Atmos. A multichannel
     * source must never meet the stereo upmix (it would rebuild the surrounds from the front pair and
     * throw the real ones away), so the effects are laid out again once this is known.
     */
    private suspend fun probeSource() {
        val source = withContext(Dispatchers.IO) { ImmersiveAudio.fromTrackList(mpv.getProperty("track-list")) }
        sourceAudio = source
        val passthrough = AppSettings.current.dolbyPassthrough &&
            source?.codec in setOf("ac3", "eac3", "truehd") &&
            withContext(Dispatchers.IO) { mpv.getProperty("audio-out-params/format") }?.startsWith("spdif") == true
        _state.update { it.copy(immersive = source?.format, passthrough = passthrough) }
        applyEngineSettings(AppSettings.current)
        loadedStream?.let { verifyQuality(it, source) }
    }

    /**
     * The badge, from what mpv actually decodes rather than what the source said it would send. A
     * source's word is a guess at best (Tidal's "HI_RES" was taken as 24-bit/96 kHz, whatever arrived),
     * and a copy that turned out to be AAC was still shown as lossless. FLAC decodes to 16-bit samples
     * or to 32-bit ones holding 24, so a 32-bit file keeps the depth its source gave, or 24.
     */
    private suspend fun verifyQuality(stream: ResolvedStream, source: SourceAudio?) {
        // audio-params exist once the decoder has produced its first frame, a moment after the file opens.
        var rate: Int? = null
        var format: String? = null
        var channels: Int? = null
        for (attempt in 1..QualityProbeAttempts) {
            if (loadedStream !== stream) return
            withContext(Dispatchers.IO) {
                rate = mpv.getProperty("audio-params/samplerate")?.toIntOrNull()
                format = mpv.getProperty("audio-params/format")
                channels = mpv.getProperty("audio-params/channel-count")?.toIntOrNull()
            }
            if (rate != null && format != null) break
            delay(QualityProbeIntervalMs)
        }
        if (loadedStream !== stream) return
        val codec = source?.codec
        val lossless = codec != null && LosslessCodecs.any { codec.startsWith(it) }
        val depth = when {
            !lossless -> null
            format == null -> stream.bitDepth
            format.startsWith("s16") -> 16
            format.startsWith("s32") -> stream.bitDepth?.takeIf { it > 16 } ?: 24
            format.startsWith("u8") -> 8
            else -> stream.bitDepth
        }
        if (stream.lossless && !lossless) {
            StreamLog.add("Exhale quality: ${stream.sourceLabel ?: stream.clientName} promised lossless, mpv is decoding ${codec ?: "nothing it can name"}")
        }
        val verified = stream.copy(
            mimeType = if (stream.lossless != lossless && codec != null) "audio/$codec" else stream.mimeType,
            sampleRate = rate ?: stream.sampleRate,
            bitDepth = depth,
            lossless = lossless,
        )
        StreamLog.add("Exhale quality: ${verified.describe()} (${format ?: "?"} from mpv)")
        _state.update {
            it.copy(
                streamInfo = verified.describe(),
                isLossless = lossless,
                isHiRes = lossless && ((rate ?: 0) > 48_000 || (depth ?: 0) > 16),
                bitDepth = depth,
                sampleRate = rate,
                codec = codec?.uppercase(Locale.US),
                channels = channels,
            )
        }
        // A song slow to start had nothing decoded yet: what it is gets filled in once it sounds.
        if (rate == null) scope.launch {
            while (loadedStream === stream) {
                delay(LateProbeIntervalMs)
                if (withContext(Dispatchers.IO) { mpv.getProperty("audio-params/samplerate") } == null) continue
                if (loadedStream === stream) verifyQuality(stream, source)
                break
            }
        }
    }

    /** Reads back what the audio device actually opened with — Settings and the player badge show it. */
    private fun probeOutput() {
        probeJob?.cancel()
        probeJob = scope.launch {
            delay(900)
            val output = withContext(Dispatchers.IO) {
                val channels = mpv.getProperty("audio-out-params/channel-count")?.toIntOrNull() ?: return@withContext null
                AudioOutput(
                    channels = channels,
                    sampleRate = mpv.getProperty("audio-out-params/samplerate")?.toIntOrNull(),
                    codec = mpv.getProperty("audio-codec-name"),
                    driver = mpv.getProperty("current-ao"),
                    exclusive = AppSettings.current.exclusiveAudio,
                )
            }
            if (output != null) {
                val before = AudioOutputStatus.state.value?.channels
                AudioOutputStatus.publish(output)
                // The upmix follows what the device opened, so it is laid out (or taken away) now.
                if (output.channels != before) applyEngineSettings(AppSettings.current)
            }
        }
    }

    /** "Fade between songs": ease out over the last seconds of a track and back in at the start of the next. */
    private fun updateFade(position: Double) {
        // Only where two songs can't sound at once; everywhere else they overlap, see the mixer below.
        val seconds = plainFadeSeconds(AppSettings.current)
        val duration = _state.value.durationSeconds
        val target = if (seconds <= 0 || duration <= 0) {
            1.0
        } else {
            val out = ((duration - position) / seconds).coerceIn(0.0, 1.0)
            val `in` = (position / (seconds / 2.0).coerceAtLeast(0.5)).coerceIn(0.0, 1.0)
            minOf(out, `in`)
        }
        if (abs(target - fade) >= 0.02 || (target == 1.0 && fade != 1.0)) {
            fade = target
            applyVolume()
        }
    }

    /**
     * A song that won't play, or has stopped: move it to another copy where there is one, keeping the
     * place. A lossless copy goes first to YouTube's stream of the same song; a YouTube URL gets one
     * fresh try, since they go stale and get throttled. False when nothing is left to try.
     */
    private fun recover(reason: String): Boolean {
        val song = _state.value.current ?: return false
        if (loadedSongId != song.id || _videoMode.value) return false
        stallJob?.cancel()
        val at = _position.value.takeIf { it > 1.0 }
        if (Downloads.reject(song.id)) {
            StreamLog.add("Exhale: the downloaded file of ${song.id} wouldn't play, streaming it — $reason")
            load(_state.value.index, at)
            return true
        }
        // If a direct server was at fault, the next try asks archive.org where the file is.
        OpenFlac.forgetServerFor(song.id.removePrefix("flac:"))
        playingOriginalUrl?.let(OpenFlac::forgetServerFor)
        // And the range reader races the servers afresh rather than staying on the one that failed.
        playingOriginalUrl?.let(LosslessRangeProxy::forget)
        if (playingFromLibrary && LosslessLibrary.retryArchiveCopy(song.id, playingOriginalUrl)) {
            // First failure of an archive copy: once more through archive.org, which knows where the
            // file is now, before the song is given up to YouTube's stream.
            StreamLog.add("Exhale: archive copy of ${song.id} failed, retrying through archive.org — $reason")
            losslessRetriedSongId = song.id
            load(_state.value.index, at)
            return true
        }
        if (playingFromLibrary && losslessRetriedSongId != song.id) {
            // Any other source gets the same one clean retry: looked up afresh (a signed URL may simply
            // have expired) and read from whichever of its servers answers best now.
            StreamLog.add("Exhale: lossless copy of ${song.id} failed, looking it up again — $reason")
            losslessRetriedSongId = song.id
            LosslessLibrary.refresh(song.id)
            load(_state.value.index, at)
            return true
        }
        if (playingFromLibrary) {
            StreamLog.add(
                "Exhale fallback: song=${song.id} from=\"${_state.value.sourceLabel ?: "lossless"}\" to=YouTube " +
                    "at=${at?.toInt() ?: 0}s reason=\"$reason\"",
            )
            LosslessLibrary.reject(song.id)
            load(_state.value.index, at)
            return true
        }
        if (playingSaavn && !SaavnStreams.isSaavnId(song.id)) {
            StreamLog.add("Exhale fallback: song=${song.id} from=\"JioSaavn\" to=next source at=${at?.toInt() ?: 0}s reason=\"$reason\"")
            SaavnStreams.reject(song.id)
            load(_state.value.index, at)
            return true
        }
        if (song.id == retriedSongId) return false
        retriedSongId = song.id
        StreamResolver.forget(song.id)
        StreamLog.add("Exhale: retrying ${song.id} with a fresh stream — $reason")
        load(_state.value.index, at)
        return true
    }

    /**
     * Keeps a song from sitting silent with the bar saying it plays. mpv stops the clock when it runs
     * out of stream and says nothing more, so a server that has gone quiet, or a FLAC file arriving
     * slower than it plays, used to look like a song that simply wasn't playing.
     */
    private fun onBuffering(buffering: Boolean) {
        _state.update { it.copy(isBuffering = buffering) }
        stallJob?.cancel()
        if (!buffering) return
        val started = _position.value > 1.0
        if (started) {
            rebuffers++
            // This connection is slower than the music: more in hand before carrying on, each time it
            // happens, trades many stutters for one wait. Only ever after it has actually run dry.
            val cushion = (Mpv.StartingCushionSeconds * (1 shl rebuffers.coerceAtMost(4))).coerceAtMost(MaxCushionSeconds)
            mpv.setProperty("cache-pause-wait", cushion.toString())
        }
        // Running dry over and over: this connection can't carry this copy. YouTube's stream can.
        if (playingFromLibrary && rebuffers >= MaxRebuffers && recover("kept running out of stream")) return
        // The cushion a lossless stream asks for takes longer to fill before it counts as stuck.
        val patience = if (playingLossless) LosslessStallMs else StallMs
        stallJob = scope.launch {
            delay(patience)
            if (_state.value.isPlaying && _state.value.isBuffering) recover("no data for ${patience / 1000} s")
        }
    }

    /** Starts [index] of [queue]. With shuffle on, everything after the chosen song is shuffled. */
    /** Plays [queue] from [index]; [startAtSeconds] picks up partway in (a handoff from the phone). */
    /**
     * Another device (the paired phone) playing in this player, the way a cast device does: its song
     * is the current one and its position the clock, so the bar, the player and the lyrics show it,
     * and the transport goes to it through [Remote.command]. Nothing is loaded or heard here, and no
     * listens are counted. Starting anything here ends it.
     */
    class Remote(
        val device: String,
        val command: (ConnectAction, Long?) -> Unit,
        /** A queue chosen here while the other device plays: it plays there, from the index. */
        val playThere: (queue: List<SongItem>, index: Int) -> Unit,
    )

    private var remote: Remote? = null
    private var remoteClock: Job? = null
    private val _remoteDevice = MutableStateFlow<String?>(null)

    /** The device whose playback this player shows, or null when it plays its own. */
    val remoteDevice: StateFlow<String?> = _remoteDevice.asStateFlow()

    /** Shows [queue] from [index] as the other device plays it, at [positionSeconds]. */
    fun mirror(source: Remote, queue: List<SongItem>, index: Int, positionSeconds: Double, playing: Boolean, jumped: Boolean, volume: Int) {
        val song = queue.getOrNull(index) ?: return
        if (remote == null) {
            loadJob?.cancel()
            skipJob?.cancel()
            stallJob?.cancel()
            cutMix()
            mpv.stop()
            flushListen()
            listenSong = null
            loadedSongId = null
            pendingSeek = null
            unshuffled = null
            ownVolume = _state.value.volume
        }
        remote = source
        _remoteDevice.value = source.device
        val duration = song.duration?.toDouble() ?: 0.0
        _state.update {
            it.copy(
                queue = queue,
                index = index,
                isLoading = false,
                isBuffering = false,
                isPlaying = playing,
                durationSeconds = duration,
                streamInfo = null,
                isLossless = false,
                isHiRes = false,
                bitDepth = null,
                sampleRate = null,
                sourceLabel = null,
                codec = null,
                channels = null,
                immersive = null,
                passthrough = false,
                error = null,
                // What was asked for here stands until the other device has had time to answer it.
                volume = if (volumeSending?.isActive == true) it.volume else volume.coerceIn(0, 100),
                seekGeneration = if (jumped) it.seekGeneration + 1 else it.seekGeneration,
            )
        }
        _position.value = positionSeconds
        remoteClock?.cancel()
        // The other device's clock, carried on here between its messages.
        if (playing) {
            remoteClock = scope.launch {
                var last = System.nanoTime()
                while (true) {
                    delay(200)
                    val now = System.nanoTime()
                    val next = _position.value + (now - last) / 1e9
                    _position.value = if (duration > 0) next.coerceAtMost(duration) else next
                    last = now
                }
            }
        }
    }

    /** Stops showing the other device; its song stays as this player's, paused where it was. */
    fun endMirror(): Boolean {
        remote ?: return false
        remote = null
        _remoteDevice.value = null
        remoteClock?.cancel()
        remoteClock = null
        volumeSending?.cancel()
        _state.update { it.copy(isPlaying = false, volume = ownVolume) }
        return true
    }

    /** The transport, sent to the other device while mirroring; false when this player plays its own. */
    private fun forward(action: ConnectAction, value: Long? = null): Boolean {
        val source = remote ?: return false
        source.command(action, value)
        return true
    }

    fun play(queue: List<SongItem>, index: Int, startAtSeconds: Double? = null, carryOn: Boolean = false) {
        carryingOn = if (carryOn) queue.getOrNull(index)?.id else null
        val song = queue.getOrNull(index) ?: return
        // The other device is the one playing: what is chosen here plays there, as on a cast
        // device, and shows here once it reports back. "Play here" is how the music moves over.
        remote?.let { source ->
            _state.update { it.copy(queue = queue, index = index) }
            _position.value = startAtSeconds ?: 0.0
            source.playThere(queue, index)
            return
        }
        if (_state.value.shuffle) {
            unshuffled = queue
            val rest = queue.filterIndexed { i, _ -> i != index }.shuffled()
            _state.update { it.copy(queue = listOf(song) + rest, index = 0) }
        } else {
            unshuffled = null
            _state.update { it.copy(queue = queue, index = index) }
        }
        if (AppSettings.current.preferLossless) {
            scope.launch {
                queue.drop(index).take(8).forEach { LosslessLibrary.lookup(it) }
            }
        }
        load(_state.value.index, startAt = startAtSeconds?.takeIf { it > 0.5 })
    }

    private fun load(index: Int, startAt: Double? = null) {
        val song = _state.value.queue.getOrNull(index) ?: return
        // Something chosen here while the phone's song was showing: this PC plays now, the phone stops.
        remote?.let { source ->
            endMirror()
            source.command(ConnectAction.PAUSE, null)
        }
        if (song.id != retriedSongId) retriedSongId = null
        if (song.id != losslessRetriedSongId) losslessRetriedSongId = null
        lastStartedSongId?.takeIf { it != song.id }?.let(LosslessLibrary::forgive)
        lastStartedSongId = song.id
        loadJob?.cancel()
        skipJob?.cancel()
        stallJob?.cancel()
        cutMix()
        loadStartedAt = System.nanoTime()
        startedInMs = null
        rebuffers = 0
        playingFromLibrary = false
        playingSaavn = false
        playingLossless = false
        mpv.stop()
        flushListen()
        listenSong = song
        loadedSongId = null
        pendingSeek = null
        // Until the next track says what it is, nothing about this one's channels applies.
        sourceAudio = null
        fade = if (plainFadeSeconds(AppSettings.current) > 0) 0.0 else 1.0
        _state.update {
            it.copy(
                index = index,
                isLoading = true,
                isBuffering = false,
                isPlaying = false,
                durationSeconds = song.duration?.toDouble() ?: 0.0,
                streamInfo = null,
                isLossless = false,
                isHiRes = false,
                bitDepth = null,
                sampleRate = null,
                sourceLabel = null,
                codec = null,
                channels = null,
                immersive = null,
                passthrough = false,
                error = null,
            )
        }
        loadedStream = null
        _position.value = startAt ?: 0.0
        _buffered.value = 0.0
        // A new song starts on its own clock; video mode sets its offset again once it knows it.
        if (videoOffsetSec != 0.0) {
            videoOffsetSec = 0.0
            mpv.setProperty("audio-delay", "0")
        }
        // What Windows shows in its own panel and on the volume overlay.
        WindowsMediaSession.nowPlaying(song.title, song.artists.joinToString { it.name })
        loadJob = scope.launch {
            // A FLAC-page song is its own file: no video, no YouTube, nothing to look up.
            val direct = OpenFlacSongs.streamFor(song.id)
            val fromSaavn = SaavnStreams.isSaavnId(song.id)
            // Watching rather than listening: the picture and its own sound track, into the surface.
            if (direct == null && !fromSaavn && _videoMode.value && videoSurface != null) {
                _videoAvailable.value = true
                // An album track has no picture of its own: the music video's picture is shown, and
                // the sound stays the song's — the video's own track can carry skits, a longer intro
                // or a radio edit.
                val videoId = runCatching { MusicVideoMatch.videoIdFor(song) }.getOrNull() ?: song.id
                // The video's own soundtrack, kept for lining the two up before it is swapped out.
                var videoSound: Pair<String, StreamHeaders>? = null
                var songSound: Pair<String, StreamHeaders>? = null
                StreamResolver.resolveVideo(videoId)
                    .map { video ->
                        if (videoId == song.id) return@map video
                        val sound = StreamResolver.resolve(song.id).getOrNull() ?: return@map video
                        videoSound = (video.audioUrl ?: video.videoUrl) to video.headers
                        songSound = sound.url to sound.headers
                        video.copy(audioUrl = sound.url, headers = video.headers.merge(sound.headers))
                    }
                    .onSuccess { video ->
                        StreamLog.add("Exhale video: playing ${video.quality} from ${video.clientName}")
                        ensureActive()
                        normalizationDb = 0.0
                        _state.update { it.copy(streamInfo = "Video · ${video.quality}") }
                        _videoAspect.value = video.aspect
                        _videoQualities.value = video.available
                        DesktopPrefs.recordPlayed(song)
                        loadedSongId = song.id
                        applyVolume()
                        // Started in step when this pair has been measured before; otherwise together,
                        // and lined up the moment the measurement lands.
                        val known = if (videoId == song.id) 0L else VideoAlignment.known(videoId, song.id)
                        videoOffsetSec = (known ?: 0L) / 1000.0
                        mpv.setProperty("audio-delay", videoOffsetSec.toString())
                        val start = (startAt ?: 0.0) + videoOffsetSec
                        mpv.loadVideo(video.videoUrl, video.audioUrl, video.headers, start.takeIf { it > 1.0 })
                        persistQueue()
                        val ownSound = videoSound
                        val itsSong = songSound
                        if (known == null && ownSound != null && itsSong != null) {
                            scope.launch {
                                val measured = VideoAlignment.offsetMs(videoId, song.id, ownSound.first, ownSound.second, itsSong.first, itsSong.second)
                                    ?: return@launch
                                StreamLog.add("Exhale video: $videoId starts its song ${measured} ms in")
                                if (_videoMode.value && loadedSongId == song.id) applyVideoOffset(measured / 1000.0)
                            }
                        }
                    }
                    .onFailure { error ->
                        if (error is CancellationException) throw error
                        // No video after all: fall back to the sound rather than stopping.
                        StreamLog.add("Exhale video: failed — ${error.message}")
                        _state.update { it.copy(error = error.message ?: "No video for this song") }
                        setVideoMode(false)
                    }
                return@launch
            }
            val pendingFlac = if (AppSettings.current.preferLossless && song.id !in SongSources.picked.value) LosslessLibrary.lookup(song) else null
            val resolved = when {
                direct != null -> Result.success(direct)
                fromSaavn -> SaavnStreams.streamFor(song.id)
                carryingOn == song.id -> SongSources.choose(song, carryOn = true)
                else -> SongSources.choose(song)
            }
            resolved
                .onSuccess { stream ->
                    ensureActive()
                    normalizationDb = stream.levelDb
                    // The badge waits for mpv to say what it opened; see verifyQuality.
                    loadedStream = stream
                    _state.update { it.copy(streamInfo = if (stream.lossless) null else stream.describe(), sourceLabel = stream.sourceLabel) }
                    DesktopPrefs.recordPlayed(song)
                    loadedSongId = song.id
                    playingSaavn = SaavnStreams.isSaavnStream(stream)
                    playingFromLibrary = stream.sourceLabel != null && !playingSaavn
                    playingLossless = stream.lossless
                    LosslessLibrary.announce(song.id.takeIf { playingFromLibrary })
                    applyVolume()
                    playingOriginalUrl = stream.url
                    mpv.load(SongSources.address(stream), stream.headers, startAt?.takeIf { it > 1.0 }, lossless = stream.lossless)
                    persistQueue()
                    prefetchNext(index)

                    // If started on lossy audio, wait for FLAC in background and seamlessly hot-swap
                    if (!stream.lossless && pendingFlac != null) {
                        scope.launch {
                            val flac = runCatching { pendingFlac.await() }.getOrNull()
                            // Not while the song is mixing into or out of another: the swap would be heard.
                            while (leaving != null || cued != null) delay(500)
                            if (flac != null && flac.lossless && loadedSongId == song.id && canReadAhead(flac)) {
                                val reader = readAhead(flac, song.id)
                                if (reader == null) {
                                    if (loadedSongId == song.id) StreamLog.add("Exhale: the lossless copy from ${flac.sourceLabel} comes in too slowly, staying put")
                                } else {
                                    while (leaving != null || cued != null) delay(500)
                                    moveOnto(reader, flac, song.id)
                                }
                                return@launch
                            }
                            while (leaving != null || cued != null) delay(500)
                            if (flac != null && flac.lossless && loadedSongId == song.id) {
                                StreamLog.add("Exhale: hot-swapping to lossless FLAC stream from ${flac.sourceLabel}")
                                val curPos = _position.value
                                normalizationDb = flac.levelDb
                                loadedStream = flac
                                _state.update {
                                    it.copy(streamInfo = null, isLossless = false, isHiRes = false, bitDepth = null, sampleRate = null, codec = null, channels = null, sourceLabel = flac.sourceLabel)
                                }
                                playingSaavn = false
                                playingFromLibrary = flac.sourceLabel != null
                                playingLossless = true
                                LosslessLibrary.announce(song.id.takeIf { playingFromLibrary })
                                applyVolume()
                                playingOriginalUrl = flac.url
                                mpv.load(SongSources.address(flac), flac.headers, curPos.takeIf { it > 1.0 }, lossless = true)
                            }
                        }
                    }
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    // YouTube turning a song down is usually a passing check on this network, and
                    // walking down the queue straight away only asks it harder. One more go after a
                    // breath, before this song is given up on.
                    if (song.id != retriedSongId) {
                        retriedSongId = song.id
                        StreamLog.add("Exhale: no stream for ${song.id}, trying once more — ${error.message}")
                        delay(RetryNoStreamMs)
                        ensureActive()
                        StreamResolver.forget(song.id)
                        load(_state.value.index, startAt)
                        return@launch
                    }
                    StreamLog.add("Exhale: giving up on ${song.id} — ${error.message}")
                    _state.update { it.copy(isLoading = false, error = StreamResolver.explain(error, song.title)) }
                    scheduleAutoSkip()
                }
        }
    }

    /**
     * Switch what's playing between sound and picture. Turning it on only sets the intent — the player
     * puts a video surface on screen and hands its handle to [attachVideoSurface], because mpv can only
     * be told which window to draw into as it starts.
     */
    fun setVideoMode(on: Boolean) {
        if (_videoMode.value == on) return
        StreamLog.add("Exhale video: mode -> $on")
        _videoMode.value = on
        if (!on) {
            videoSurface = null
            rebuildMpv(null)
        }
    }

    /** The video surface is on screen: rebuild mpv against it and pick the song up where it was. */
    /**
     * The surface has gone — the player is collapsing, or the picture is being taken down. mpv must
     * be told: it is drawing into a window of the toolkit's that no longer exists, and a handle that
     * has been destroyed underneath it is not something to leave it holding.
     */
    fun detachVideoSurface(handle: Long) {
        if (videoSurface != handle || handle == 0L) return
        StreamLog.add("Exhale video: surface $handle gone")
        videoSurface = null
        if (_videoMode.value) rebuildMpv(null)
    }

    fun attachVideoSurface(handle: Long) {
        if (!_videoMode.value || videoSurface == handle || handle == 0L) return
        StreamLog.add("Exhale video: attaching surface $handle")
        videoSurface = handle
        rebuildMpv(handle)
    }

    /** Starts mpv again — drawing into [windowId], or into nothing — and resumes the song where it stood. */
    /** Which window mpv is currently drawing into, so it isn't rebuilt onto the one it already has. */
    @Volatile private var mpvWindowId: Long? = null

    private fun rebuildMpv(windowId: Long?) {
        if (mpvWindowId == windowId && loadedSongId != null) return
        mpvWindowId = windowId
        val resumeAt = _position.value
        val index = _state.value.index
        cutMix()
        runCatching { mpv.close() }
        deck = Deck(windowId)
        applyEngineSettings(AppSettings.current)
        outputNow?.let { mpv.setProperty("audio-device", it) }
        if (index in _state.value.queue.indices) load(index, startAt = resumeAt)
    }

    /** One way out of the PC: mpv's name for it, and the name Windows gives it. */
    data class AudioOutput(val name: String, val description: String)

    /** The output chosen in setup or the player bar, kept in settings; null is Windows' default. */
    @Volatile private var audioDevice: String? = AppSettings.current.audioOutput.takeUnless { it == "auto" }

    init {
        // The saved output, while it is still plugged in; otherwise Windows' default for now.
        audioDevice?.let { saved ->
            scope.launch(Dispatchers.IO) {
                if (audioOutputs().any { it.name == saved }) mpv.setProperty("audio-device", saved) else audioDevice = null
            }
        }
    }

    /** Every output mpv can play to, Windows' default first. */
    /** The outputs as last listed, for a menu to open on at once while [audioOutputs] asks again. */
    @Volatile var knownOutputs: List<AudioOutput> = emptyList()
        private set

    fun audioOutputs(): List<AudioOutput> = runCatching {
        val list = org.json.JSONArray(mpv.getProperty("audio-device-list") ?: "[]")
        (0 until list.length()).mapNotNull { i ->
            val entry = list.optJSONObject(i) ?: return@mapNotNull null
            val name = entry.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            // Only the shared-mode WASAPI devices and "auto": the rest are the same speakers again.
            if (name != "auto" && !name.startsWith("wasapi/")) return@mapNotNull null
            AudioOutput(name, if (name == "auto") "Windows default" else entry.optString("description").ifBlank { name })
        }
    }.getOrDefault(emptyList()).also { knownOutputs = it }

    fun currentAudioOutput(): String = audioDevice ?: "auto"

    /** The chosen output has been unplugged: Windows' default stands in until it comes back. */
    @Volatile private var standingIn = false

    private val outputNow: String? get() = audioDevice.takeUnless { standingIn }

    private fun followOutputs() {
        val chosen = audioDevice ?: return
        scope.launch(Dispatchers.IO) {
            val present = audioOutputs().any { it.name == chosen }
            if (present == !standingIn) return@launch
            standingIn = !present
            val name = if (present) chosen else "auto"
            listOfNotNull(deck, cued?.deck, leaving).forEach { it.mpv.setProperty("audio-device", name) }
        }
    }

    private val _chosenOutputName = MutableStateFlow<String?>(null)

    /**
     * Windows' name for the output picked this session, or null on the default. mpv reports the
     * default only as "auto", so which device that is stays unnamed rather than guessed.
     */
    val chosenOutputName: StateFlow<String?> = _chosenOutputName.asStateFlow()

    fun setAudioOutput(name: String) {
        audioDevice = name.takeUnless { it == "auto" }
        standingIn = false
        if (AppSettings.current.audioOutput != name) AppSettings.update { it.copy(audioOutput = name) }
        _chosenOutputName.value = audioDevice?.let { device ->
            audioOutputs().firstOrNull { it.name == device }?.description ?: device
        }
        listOfNotNull(deck, cued?.deck, leaving).forEach { it.mpv.setProperty("audio-device", name) }
    }

    /** Works out the next song's URL while this one plays, so pressing skip starts it at once. */
    private fun prefetchNext(index: Int) {
        _state.value.queue.getOrNull(index + 1)?.let(::prepare)
    }

    /** The song another device handed over: it is already being listened to, so it starts on the first source to answer. */
    private var carryingOn: String? = null

    /** Has [next] ready to start: its stream worked out, its lossless copy found and its opening read ahead. */
    fun prepare(next: SongItem) {
        if (OpenFlacSongs.isFlacId(next.id) || SaavnStreams.isSaavnId(next.id)) return
        scope.launch { runCatching { StreamResolver.warm(next.id) } }
        if (AppSettings.current.saavnStreaming) scope.launch { runCatching { SaavnStreams.match(next) } }
        // Its lossless copy too, and the copy's opening (server, cover, first seconds) read ahead, so it
        // starts in FLAC the moment this song ends rather than waiting on a slow server.
        if (AppSettings.current.preferLossless) {
            val lookup = LosslessLibrary.lookup(next) ?: return
            scope.launch {
                val copy = runCatching { lookup.await() }.getOrNull() ?: return@launch
                if (!StreamResolver.isYouTubeMedia(copy.url)) LosslessRangeProxy.prefetch(copy.url, copy.headers)
            }
        }
    }

    /**
     * Play anything a home shelf shows. A song starts at once and its radio fills the queue in
     * behind it; albums, playlists and artists start from the queue YouTube hands back.
     */
    fun playItem(item: YTItem) {
        val endpoint = when (item) {
            is SongItem -> item.endpoint ?: WatchEndpoint(videoId = item.id)
            is AlbumItem -> WatchEndpoint(playlistId = item.playlistId)
            is PlaylistItem -> item.playEndpoint ?: WatchEndpoint(playlistId = item.id.removePrefix("VL"))
            is ArtistItem -> item.radioEndpoint ?: item.shuffleEndpoint ?: item.playEndpoint ?: return
        }
        if (item is SongItem) {
            play(listOf(item), 0)
            // JioSaavn's songs and files on this PC have no radio on YouTube to follow them.
            if (SaavnStreams.isSaavnId(item.id) || OpenFlacSongs.isFlacId(item.id)) return
        }

        queueJob?.cancel()
        queueJob = scope.launch {
            withContext(Dispatchers.IO) { YouTube.next(endpoint) }
                .onSuccess { result ->
                    if (result.items.isEmpty()) return@onSuccess
                    if (item is SongItem) {
                        // Only if the user hasn't moved on while the radio was loading.
                        if (_state.value.current?.id != item.id) return@onSuccess
                        val others = result.items.filterNot { it.id == item.id }
                        val rest = if (_state.value.shuffle) others.shuffled() else others
                        _state.update { it.copy(queue = listOf(item) + rest, index = 0) }
                        persistQueue()
                    } else {
                        play(result.items, result.currentIndex ?: 0)
                    }
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    if (item !is SongItem) _state.update { it.copy(error = error.message ?: "Couldn't start ${item.title}") }
                }
        }
    }

    /** An artist's station, for places that only know the artist's id. */
    fun playArtist(browseId: String) {
        queueJob?.cancel()
        queueJob = scope.launch {
            withContext(Dispatchers.IO) { YouTube.artist(browseId) }
                .onSuccess { page -> playItem(page.artist) }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    _state.update { it.copy(error = error.message ?: "Couldn't start that artist") }
                }
        }
    }

    /** The song shown for another device plays on here, from where it has got to there. */
    fun carryOnHere() {
        val at = _position.value
        endMirror()
        val state = _state.value
        carryingOn = state.current?.id ?: return
        load(state.index, startAt = at)
    }

    fun togglePlayPause() {
        if (forward(ConnectAction.TOGGLE)) return
        val current = _state.value
        val song = current.current ?: return
        if (current.isLoading) return
        // After a restore the queue is there but nothing is loaded yet: start where it was left.
        if (loadedSongId != song.id) {
            load(current.index, startAt = _position.value)
            return
        }
        mpv.togglePause()
    }

    /** Fetch the picture again — a different quality was asked for — without losing the place. */
    fun refreshVideo() {
        val index = _state.value.index
        if (index in _state.value.queue.indices) load(index, startAt = _position.value)
    }

    fun seekTo(seconds: Double) {
        if (remote != null) {
            _position.value = seconds
            _state.update { it.copy(seekGeneration = it.seekGeneration + 1) }
            forward(ConnectAction.SEEK, (seconds * 1000).toLong().coerceAtLeast(0))
            return
        }
        val current = _state.value
        if (current.current == null) return
        _position.value = seconds
        _state.update { it.copy(seekGeneration = it.seekGeneration + 1) }
        if (loadedSongId != current.current?.id) return
        cutMix()
        mpv.seekTo(seconds + videoOffsetSec)
    }

    /**
     * In video mode, how far into the video its song begins (see VideoAlignment): the song's sound is
     * delayed by this in mpv, and positions are reported on the song's clock. 0 for everything else.
     */
    @Volatile private var videoOffsetSec = 0.0

    /** Lines the playing video up with its song, once measured: sound delayed, picture moved on with it. */
    private fun applyVideoOffset(seconds: Double) {
        val change = seconds - videoOffsetSec
        if (kotlin.math.abs(change) < 0.05) return
        videoOffsetSec = seconds
        mpv.setProperty("audio-delay", seconds.toString())
        // The picture jumps on by the change, so the song carries on from where it was heard.
        mpv.seekTo(_position.value + seconds)
    }

    fun seekBy(deltaSeconds: Double) {
        val current = _state.value
        val limit = current.durationSeconds.takeIf { it > 0 } ?: Double.MAX_VALUE
        seekTo((_position.value + deltaSeconds).coerceIn(0.0, limit))
    }

    fun next() {
        if (forward(ConnectAction.NEXT)) return
        val current = _state.value
        when {
            current.index + 1 < current.queue.size -> load(current.index + 1)
            current.repeat == RepeatMode.ALL && current.queue.isNotEmpty() -> load(0)
            else -> {
                _state.update { it.copy(isPlaying = false) }
                _position.value = 0.0
                _buffered.value = 0.0
            }
        }
    }

    fun previous() {
        if (forward(ConnectAction.PREVIOUS)) return
        val current = _state.value
        // Like every music player: past the first few seconds, "previous" restarts the song.
        if (_position.value > 3.0 || !current.hasPrevious) {
            seekTo(0.0)
        } else {
            load(current.index - 1)
        }
    }

    /** Jump to a song already in the queue. */
    fun skipTo(index: Int) {
        if (forward(ConnectAction.SKIP_TO, (index - _state.value.index).toLong())) return
        if (index in _state.value.queue.indices) load(index)
    }

    private fun onTrackEnded() {
        if (_sleepAtEndOfSong.value) {
            _sleepAtEndOfSong.value = false
            _state.update { it.copy(isPlaying = false) }
            return
        }
        if (_state.value.repeat == RepeatMode.ONE) load(_state.value.index) else next()
    }

    // Mixing one song into the next: AutoMix and Crossfade.

    /** What is wanted between songs, or OFF where the output can only carry one at a time. */
    private fun mixMode(settings: Settings): String =
        if (settings.exclusiveAudio || settings.dolbyPassthrough) "OFF" else settings.songMix

    /** Seconds of the plain fade out and in, for an output that can't overlap two songs. */
    private fun plainFadeSeconds(settings: Settings): Int =
        if (settings.songMix == "CROSSFADE" && mixMode(settings) == "OFF") settings.crossfadeSeconds else 0

    /** The next song, open on a deck of its own and holding at the place it will come in. */
    private inner class Cued(val from: String, val song: SongItem, val plan: TransitionPlan, val deck: Deck) {
        @Volatile var stream: ResolvedStream? = null
        var job: Job? = null
    }

    /** A mix being heard: the song coming in, and how long the two overlap. */
    data class Mixing(val songId: String, val millis: Int)

    @Volatile private var cued: Cued? = null
    private var mixRun: Any? = null

    private val _mixing = MutableStateFlow<Mixing?>(null)
    val mixing: StateFlow<Mixing?> = _mixing.asStateFlow()

    private val _mixWindow = MutableStateFlow<ClosedFloatingPointRange<Float>?>(null)

    /** Where in the song playing the next one is due to come in and take over, as shares of its length. */
    val mixWindow: StateFlow<ClosedFloatingPointRange<Float>?> = _mixWindow.asStateFlow()

    private val mixLoop: Job = scope.launch {
        AppSettings.state.map(::mixMode).distinctUntilChanged().collectLatest { mode ->
            if (mode == "OFF") return@collectLatest
            try {
                while (true) {
                    state.first { it.isPlaying }
                    mixStep(mode)
                    delay(if (cued == null) 250 else 60)
                }
            } finally {
                cutMix()
            }
        }
    }

    private fun nextIndex(state: PlayerState): Int? = when {
        state.index + 1 < state.queue.size -> state.index + 1
        state.repeat == RepeatMode.ALL && state.queue.size > 1 -> 0
        else -> null
    }

    private suspend fun mixStep(mode: String) {
        val now = _state.value
        val song = now.current
        val next = nextIndex(now)?.let(now.queue::get)
        val duration = now.durationSeconds
        if (song == null || next == null || duration <= 0 || now.isLoading || loadedSongId != song.id || remote != null ||
            _videoMode.value || now.repeat == RepeatMode.ONE || _sleepAtEndOfSong.value || now.passthrough
        ) {
            uncue()
            _mixWindow.value = null
            return
        }
        if (mode == "AUTOMIX") {
            SongAnalyses.request(song)
            SongAnalyses.request(next)
        }
        if (cued?.let { it.from != song.id || it.song.id != next.id || it.deck.failed } == true) uncue()
        val at = _position.value
        val ready = cued
        val plan = ready?.plan ?: planMix(mode, song, next, at, duration, now.shuffle)
        if (plan.blocked || plan.transitionEnd <= plan.transitionStart) {
            _mixWindow.value = null
            return
        }
        _mixWindow.value = (plan.transitionStart / duration).toFloat().coerceIn(0f, 1f)..(plan.transitionEnd / duration).toFloat().coerceIn(0f, 1f)
        val left = plan.transitionStart - at
        when {
            ready == null -> if (left < CueLeadSeconds && duration - at > ShortestMixSeconds) cue(song, next, plan)
            left < 0.5 -> mix(ready)
        }
    }

    private fun planMix(mode: String, song: SongItem, next: SongItem, at: Double, duration: Double, shuffled: Boolean): TransitionPlan {
        if (mode == "CROSSFADE") {
            val seconds = CrossfadeEnvelope.durationMs(AppSettings.current.crossfadeSeconds * 1000L, (duration * 1000).toLong()) / 1000.0
            return TransitionPlan(markerVisible = true, transitionStart = duration - seconds, transitionEnd = duration, fadeSeconds = seconds)
        }
        fun SongItem.info(ms: Long) = TransitionTrackInfo(id, ms, title, artists.joinToString { it.name }, album?.name.orEmpty(), album?.id.orEmpty())
        val sameAlbum = song.album?.id != null && song.album?.id == next.album?.id
        val plan = planTransition(
            analysis = SongAnalyses.of(song.id),
            nextAnalysis = SongAnalyses.of(next.id),
            currentTrack = song.info((duration * 1000).toLong()),
            nextTrack = next.info((next.duration ?: 0) * 1000L),
            currentTime = at,
            duration = duration,
            fadeSeconds = FallbackMixSeconds,
            mode = CrossfadeMode.SMART,
            albumSequential = sameAlbum && !shuffled,
        )
        // Songs that run into one another on their album: the next starts as the last one's final moment plays out.
        return if (plan.transitionStyle == TransitionStyle.GAPLESS) plan.copy(transitionStart = duration - GaplessLeadSeconds, transitionEnd = duration) else plan
    }

    /** Opens [next] on a second deck, silent and still at the place the mix brings it in. */
    private suspend fun cue(song: SongItem, next: SongItem, plan: TransitionPlan) {
        val made = withContext(Dispatchers.IO) { Deck() }
        if (_state.value.current?.id != song.id || cued != null) {
            withContext(Dispatchers.IO) { made.mpv.close() }
            return
        }
        val held = Cued(song.id, next, plan, made)
        cued = held
        made.level = 0.0
        made.rate = plan.incomingPlaybackRate.takeIf { it in 0.8..1.25 } ?: 1.0
        made.fit(AppSettings.current)
        outputNow?.let { made.mpv.setProperty("audio-device", it) }
        made.turn(MixRide.incoming(plan, 0.0))
        held.job = scope.launch {
            val stream = OpenFlacSongs.streamFor(next.id)
                ?: if (SaavnStreams.isSaavnId(next.id)) SaavnStreams.streamFor(next.id).getOrNull() else SongSources.choose(next).getOrNull()
            if (stream == null) {
                made.failed = true
                return@launch
            }
            made.stream = stream
            made.normalizationDb = stream.levelDb
            held.stream = stream
            made.mpv.load(SongSources.address(stream), stream.headers, plan.incomingCueTime.takeIf { it > 0.05 }, lossless = stream.lossless, cued = true)
        }
    }

    /** Two decks can't hold a device between them, and a file on this PC opens at once: those simply reopen in place. */
    private fun canReadAhead(flac: ResolvedStream): Boolean =
        LosslessRangeProxy.wants(flac.url) && !StreamResolver.isYouTubeMedia(flac.url) && !AppSettings.current.exclusiveAudio

    /**
     * Opens [flac] on a deck nobody hears and reads it past where [songId] has got to, while the song plays on
     * from what it has: the player can then move onto the copy without a silence. Null when it can't be read that fast.
     */
    private suspend fun readAhead(flac: ResolvedStream, songId: String): Deck? = withContext(Dispatchers.IO) {
        val reader = Deck()
        reader.level = 0.0
        reader.stream = flac
        reader.normalizationDb = flac.levelDb
        var ready = false
        try {
            outputNow?.let { reader.mpv.setProperty("audio-device", it) }
            reader.fit(AppSettings.current)
            reader.mpv.load(SongSources.address(flac), flac.headers, (_position.value + 1.0).coerceAtLeast(0.1), lossless = true, cued = true)
            val until = System.nanoTime() + ReadAheadSeconds * 1_000_000_000L
            while (!ready && System.nanoTime() < until && loadedSongId == songId && !reader.failed) {
                delay(200)
                val held = reader.mpv.bufferedTo() ?: continue
                ready = reader.opened && (held > _position.value + HeldAheadSeconds || reader.mpv.getProperty("demuxer-cache-idle") == "yes")
            }
        } finally {
            if (!ready) withContext(NonCancellable) { reader.mpv.close() }
        }
        reader.takeIf { ready }
    }

    /** The song goes on from [reader], at the very place it has got to; the two cross over too quickly to notice. */
    private suspend fun moveOnto(reader: Deck, flac: ResolvedStream, songId: String) {
        val from = deck
        val inPlace = withContext(Dispatchers.IO) {
            repeat(3) {
                val target = (from.mpv.position() ?: return@withContext false) + if (_state.value.isPlaying) MoveLeadSeconds else 0.0
                reader.mpv.seekTo(target)
                val giveUp = System.nanoTime() + 2_000_000_000L
                while (System.nanoTime() < giveUp && (reader.mpv.getProperty("seeking") == "yes" || abs((reader.mpv.position() ?: -9.0) - target) > 0.1)) delay(10)
                while (_state.value.isPlaying && (from.mpv.position() ?: target) < target - 0.004 && System.nanoTime() < giveUp) delay(4)
                if (abs((from.mpv.position() ?: -9.0) - target) < 0.12) return@withContext true
            }
            false
        }
        if (!inPlace || deck !== from || loadedSongId != songId || leaving != null || cued != null) {
            closing { reader.mpv.close() }
            return
        }
        StreamLog.add("Exhale: moving onto the lossless copy from ${flac.sourceLabel}")
        if (_state.value.isPlaying) reader.mpv.setPaused(false)
        deck = reader
        playingSaavn = false
        playingFromLibrary = flac.sourceLabel != null
        playingLossless = true
        playingOriginalUrl = flac.url
        LosslessLibrary.announce(songId.takeIf { playingFromLibrary })
        _state.update {
            it.copy(
                streamInfo = null, isLossless = false, isHiRes = false, bitDepth = null, sampleRate = null, codec = null, channels = null, sourceLabel = flac.sourceLabel,
                durationSeconds = reader.durationSeconds.takeIf { d -> d > 0 } ?: it.durationSeconds,
            )
        }
        closing {
            for (step in 1..12) {
                reader.level = step / 12.0
                from.level = 1.0 - reader.level
                applyVolume(reader)
                applyVolume(from)
                delay(12)
            }
            from.mpv.close()
        }
        probeSource()
        probeOutput()
    }

    private fun uncue() {
        val held = cued ?: return
        cued = null
        held.job?.cancel()
        closing { held.deck.mpv.close() }
    }

    /** Off the thread that draws: mpv takes a moment to wind down. */
    private fun closing(work: suspend () -> Unit) {
        scope.launch(Dispatchers.IO) { runCatching { work() } }
    }

    private fun Deck.turn(to: Tone) {
        if (to == tone) return
        fun set(filter: String, hz: Double, working: Boolean) {
            mpv.turnFilter("mix", "frequency", String.format(Locale.US, "%.1f", hz), filter)
            mpv.turnFilter("mix", "mix", if (working) "1" else "0", filter)
        }
        if (to.lowPass != tone.lowPass) set("lowpass", to.lowPass, to.lowPass < Tone.OpenHz * 0.98)
        if (to.highPass != tone.highPass) set("highpass", to.highPass, to.highPass > Tone.OffHz * 1.05)
        tone = to
    }

    /** Waits for the moment, starts the cued song under the one playing, hands the player over to it, and rides the two across. */
    private suspend fun mix(held: Cued) {
        val run = Any()
        mixRun = run
        fun current() = mixRun === run
        val plan = held.plan
        val from = deck
        val speed = AudioEffects.effectiveSpeed(AppSettings.current).toDouble()

        // The moment itself, read off mpv's own clock rather than the five-times-a-second one.
        var at: Double
        while (true) {
            val (position, filled) = withContext(Dispatchers.IO) { from.mpv.position() to held.deck.isFilled() }
            at = position ?: return
            if (!current() || cued !== held || deck !== from || held.deck.failed || !_state.value.isPlaying) return
            val left = (plan.transitionStart - at) / speed
            if (left <= 0.012 && filled) break
            if (left > 1.0) return
            delay((left * 1000).toLong().coerceIn(6, 40))
        }
        val stream = held.stream ?: return
        val gapless = plan.transitionStyle == TransitionStyle.GAPLESS
        val length = held.deck.durationSeconds
        val late = at - plan.transitionStart > 0.35
        // Late to its place, the beats no longer line up: what is left of the song is an ordinary fade.
        val shape = if (late && !gapless) TransitionPlan(vocalOverlap = plan.vocalOverlap) else plan
        var seconds = (if (late) maxOf(plan.transitionEnd, at + ShortestMixSeconds) - at else plan.fadeSeconds) / speed
        if (length > 0) seconds = minOf(seconds, (length - plan.incomingCueTime) / 3.0)
        seconds = seconds.coerceAtLeast(0.1)

        val to = held.deck
        if (gapless) to.level = 1.0
        // A gapless join meets a song that has already ended; anything else overlaps two at full scale.
        overlap = if (gapless) 1.0 else PeakGuard.FadeOverlap
        withContext(Dispatchers.IO) {
            applyVolume(from)
            applyVolume(to)
            to.mpv.setPaused(false)
        }
        if (!current() || cued !== held || deck !== from) return
        takeOver(held, stream, from)
        _mixWindow.value = null
        if (!gapless) _mixing.value = Mixing(held.song.id, (seconds * 1000).toInt())
        StreamLog.add("Exhale mix: into ${held.song.title}, ${shape.transitionStyle} over %.1f s at ×%.3f, ${plan.reason}".format(seconds, to.rate))

        val startRate = to.rate
        if (shape.transitionStyle == TransitionStyle.DJ_BLEND) scope.launch { lineUp(held, from, to, startRate, seconds) }
        var elapsed = 0.0
        var last = System.nanoTime()
        var retuned = 0.0
        val span = if (gapless) GaplessLeadSeconds + 0.6 else seconds
        while (elapsed < span) {
            delay(MixStepMs)
            if (!current() || deck !== to) return
            val now = System.nanoTime()
            if (_state.value.isPlaying && !_state.value.isBuffering) elapsed += (now - last) / 1e9
            last = now
            if (gapless) continue
            val progress = (elapsed / seconds).coerceIn(0.0, 1.0)
            val room = CrossfadeEnvelope.headroom(progress.toFloat())
            to.level = (CrossfadeEnvelope.incomingGain(progress.toFloat()) * room).toDouble()
            from.level = (CrossfadeEnvelope.outgoingGain(progress.toFloat()) * room).toDouble()
            // Filters act on sound still waiting in mpv's buffer, so they run ahead by its length.
            val heard = (progress + FilterLeadSeconds / seconds).coerceAtMost(1.0)
            val retune = progress > TempoBackFrom && startRate != 1.0 && elapsed - retuned > 0.1
            if (retune) {
                retuned = elapsed
                to.rate = startRate + (1.0 - startRate) * ((progress - TempoBackFrom) / (1.0 - TempoBackFrom))
            }
            withContext(Dispatchers.IO) {
                from.turn(MixRide.outgoing(shape, heard))
                to.turn(MixRide.incoming(shape, heard))
                if (retune) to.fit(AppSettings.current)
                applyVolume(from)
                applyVolume(to)
            }
        }
        if (current()) settle(0)
    }

    /** Opening the speakers takes a moment that isn't the same twice: brings the new song's beat back onto the old one's. */
    private suspend fun lineUp(held: Cued, from: Deck, to: Deck, rate: Double, seconds: Double) {
        repeat(2) {
            delay(600)
            if (deck !== to || leaving !== from || !_state.value.isPlaying) return
            val (old, new) = withContext(Dispatchers.IO) { from.mpv.position() to to.mpv.position() }
            if (old == null || new == null) return
            val off = held.plan.incomingCueTime + (old - held.plan.transitionStart) * rate - new
            if (abs(off) < 0.012 || abs(off) > 0.5) return
            // Three hundredths faster or slower for as long as it takes; kept clear of the tempo's own return.
            val nudge = if (off > 0) 0.03 else -0.03
            val took = abs(off) / 0.03
            if (took > seconds * 0.5) return
            to.rate = rate + nudge
            to.fit(AppSettings.current)
            delay((took * 1000).toLong())
            if (deck !== to || leaving !== from) return
            to.rate = rate
            to.fit(AppSettings.current)
        }
    }

    /** Enough of the song in hand to start at once. */
    private fun Deck.isFilled(): Boolean {
        if (!opened) return false
        if (mpv.getProperty("demuxer-cache-idle") == "yes") return true
        return (mpv.getProperty("demuxer-cache-duration")?.toDoubleOrNull() ?: 0.0) >= CuedCushionSeconds
    }

    /** The cued song becomes the one playing, everywhere at once; the other carries on underneath as [leaving]. */
    private fun takeOver(held: Cued, stream: ResolvedStream, from: Deck) {
        val song = held.song
        val index = nextIndex(_state.value) ?: return
        flushListen()
        stallJob?.cancel()
        skipJob?.cancel()
        loadJob?.cancel()
        cued = null
        leaving = from
        deck = held.deck
        lastStartedSongId?.takeIf { it != song.id }?.let(LosslessLibrary::forgive)
        lastStartedSongId = song.id
        retriedSongId = null
        losslessRetriedSongId = null
        loadedSongId = song.id
        listenSong = song
        rebuffers = 0
        loadStartedAt = System.nanoTime()
        startedInMs = 0
        playingSaavn = SaavnStreams.isSaavnStream(stream)
        playingFromLibrary = stream.sourceLabel != null && !playingSaavn
        playingLossless = stream.lossless
        playingOriginalUrl = stream.url
        LosslessLibrary.announce(song.id.takeIf { playingFromLibrary })
        _state.update {
            it.copy(
                index = index,
                isLoading = false,
                isBuffering = false,
                isPlaying = true,
                durationSeconds = held.deck.durationSeconds.takeIf { d -> d > 0 } ?: song.duration?.toDouble() ?: 0.0,
                seekGeneration = it.seekGeneration + 1,
                streamInfo = if (stream.lossless) null else stream.describe(),
                isLossless = false,
                isHiRes = false,
                bitDepth = null,
                sampleRate = null,
                sourceLabel = stream.sourceLabel,
                codec = null,
                channels = null,
                immersive = null,
                passthrough = false,
                error = null,
            )
        }
        _position.value = held.plan.incomingCueTime
        _buffered.value = 0.0
        WindowsMediaSession.nowPlaying(song.title, song.artists.joinToString { it.name })
        WindowsMediaSession.setPlaying(true)
        DesktopPrefs.recordPlayed(song)
        persistQueue()
        prefetchNext(index)
        scope.launch {
            probeSource()
            probeOutput()
        }
    }

    /** Ends a mix: the song that took over stands alone, and the other goes, over [fadeMs] if it can still be heard. */
    private fun settle(fadeMs: Int) {
        mixRun = null
        _mixing.value = null
        val gone = leaving ?: return
        leaving = null
        deck.level = 1.0
        deck.rate = 1.0
        deck.fit(AppSettings.current)
        deck.turn(Tone.Open)
        // The deck going out still sounds while it fades: the ceiling stays down until it is shut.
        overlap = 1.0 + gone.level
        applyVolume(deck)
        closing {
            val from = gone.level
            val steps = fadeMs / 15
            for (step in 1..steps) {
                gone.level = from * (1.0 - step / steps.toDouble())
                applyVolume(gone)
                delay(15)
            }
            gone.mpv.close()
            if (leaving == null) {
                overlap = 1.0
                applyVolume(deck)
            }
        }
    }

    /** Something else was asked for: whatever is mixing, or waiting to, is let go of. */
    private fun cutMix() {
        uncue()
        settle(CutMs)
        _mixWindow.value = null
    }

    private val ResolvedStream.levelDb: Double get() = loudnessDb?.let { (-it).coerceIn(-20.0, 0.0) } ?: 0.0

    /** Menu → Start radio: the song keeps playing and everything after it becomes its radio. */
    fun startRadio(song: SongItem) {
        queueJob?.cancel()
        queueJob = scope.launch {
            withContext(Dispatchers.IO) { YouTube.next(WatchEndpoint(videoId = song.id)) }
                .onSuccess { result ->
                    if (_state.value.current?.id != song.id) return@onSuccess
                    val rest = result.items.filterNot { it.id == song.id }
                    _state.update { it.copy(queue = listOf(song) + (if (it.shuffle) rest.shuffled() else rest), index = 0) }
                    persistQueue()
                }
        }
    }

    /** Puts [song] straight after the one playing. */
    fun playNext(song: SongItem) {
        val current = _state.value
        if (current.current == null) {
            play(listOf(song), 0)
            return
        }
        val queue = current.queue.toMutableList().apply { add(current.index + 1, song) }
        _state.update { it.copy(queue = queue) }
        persistQueue()
    }

    /** Onto the end of the queue. With nothing playing it simply starts. */
    fun addToQueue(songs: List<SongItem>) {
        if (songs.isEmpty()) return
        val current = _state.value
        if (current.current == null) {
            play(songs, 0)
            return
        }
        _state.update { it.copy(queue = it.queue + songs) }
        persistQueue()
    }

    fun addToQueue(song: SongItem) = addToQueue(listOf(song))

    /** A whole album or playlist straight after the song playing, in its own order. */
    fun playNext(songs: List<SongItem>) {
        if (songs.isEmpty()) return
        val current = _state.value
        if (current.current == null) {
            play(songs, 0)
            return
        }
        val queue = current.queue.toMutableList().apply { addAll(current.index + 1, songs) }
        _state.update { it.copy(queue = queue) }
        persistQueue()
    }

    /**
     * Takes one song out. Removing the song playing moves on to the next; removing one before it keeps
     * the same song playing, since the index it sits at has shifted.
     */
    fun removeFromQueue(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        val queue = current.queue.toMutableList().apply { removeAt(index) }
        when {
            queue.isEmpty() -> {
                cutMix()
                mpv.stop()
                loadedSongId = null
                _state.update { it.copy(queue = emptyList(), index = -1, isPlaying = false, isLoading = false) }
            }
            index < current.index -> _state.update { it.copy(queue = queue, index = it.index - 1) }
            index > current.index -> _state.update { it.copy(queue = queue) }
            else -> {
                // The song playing: hold its place and start whatever fell into it.
                _state.update { it.copy(queue = queue, index = index.coerceAtMost(queue.size - 1)) }
                if (AppSettings.current.preferLossless) {
            scope.launch {
                queue.drop(index).take(8).forEach { LosslessLibrary.lookup(it) }
            }
        }
        load(_state.value.index)
            }
        }
        persistQueue()
    }

    /** Drags a song to another place in the queue, keeping whatever is playing playing. */
    fun moveInQueue(from: Int, to: Int) {
        val current = _state.value
        if (from !in current.queue.indices || to !in current.queue.indices || from == to) return
        val queue = current.queue.toMutableList()
        val song = queue.removeAt(from)
        queue.add(to, song)
        val index = when (current.index) {
            from -> to
            in (minOf(from, to))..(maxOf(from, to)) -> if (from < to) current.index - 1 else current.index + 1
            else -> current.index
        }
        _state.update { it.copy(queue = queue, index = index.coerceIn(0, queue.size - 1)) }
        persistQueue()
    }

    /** Puts a song back where it was taken from. */
    fun insertInQueue(index: Int, song: SongItem) {
        val current = _state.value
        if (current.queue.isEmpty()) {
            play(listOf(song), 0)
            return
        }
        val at = index.coerceIn(0, current.queue.size)
        _state.update { it.copy(queue = it.queue.toMutableList().apply { add(at, song) }, index = if (at <= it.index) it.index + 1 else it.index) }
        persistQueue()
    }

    /** Moves the song playing onto its copy from [source], at the same place; null is the usual order. */
    fun playFrom(source: StreamSource?) {
        val song = _state.value.current ?: return
        SongSources.pick(song.id, source)
        if (_videoMode.value) setVideoMode(false) else load(_state.value.index, _position.value.takeIf { it > 1.0 })
    }

    /** What the audio engine says about the stream open right now. Anything it has no reading for is absent. */
    suspend fun measured(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        fun read(name: String) = mpv.getProperty(name)?.takeIf { it.isNotBlank() && it != "unknown" }
        fun rate(name: String) = read(name)?.toDoubleOrNull()?.let { "%.1f kHz".format(it / 1000).replace(".0 ", " ") }
        fun samples(name: String) = read(name)?.let { format ->
            when (format.removeSuffix("p")) {
                "s16" -> "16-bit"
                "s32" -> "32-bit integer"
                "float" -> "32-bit float"
                "double" -> "64-bit float"
                else -> format
            }
        }
        fun joined(vararg parts: String?) = parts.filterNotNull().joinToString(" · ").ifEmpty { null }
        listOf(
            "Codec" to joined(read("audio-codec-name")?.uppercase(), read("file-format")?.substringBefore(',')),
            "Decoded" to joined(samples("audio-params/format"), rate("audio-params/samplerate"), read("audio-params/hr-channels")),
            "Bitrate" to read("audio-bitrate")?.toDoubleOrNull()?.takeIf { it > 0 }?.let { "${(it / 1000).toInt()} kbps" },
            "Output" to joined(samples("audio-out-params/format"), rate("audio-out-params/samplerate"), read("audio-out-params/hr-channels")),
            "Driver" to read("current-ao")?.let { if (it == "wasapi" && AppSettings.current.exclusiveAudio) "WASAPI, exclusive" else it.uppercase() },
            "Level change" to normalizationDb.takeIf { it != 0.0 && AppSettings.current.normalization }?.let { "%.1f dB".format(it) },
            "Buffered" to read("demuxer-cache-duration")?.toDoubleOrNull()?.let { "%.0f s".format(it) },
            "Arriving at" to read("cache-speed")?.toDoubleOrNull()?.takeIf { it >= 1_000 }?.let { if (it < 1_000_000) "%.0f kB/s".format(it / 1_000) else "%.1f MB/s".format(it / 1_000_000) },
            "Started in" to startedInMs?.let { "%.2f s".format(it / 1000.0) },
            "Ran dry" to rebuffers.takeIf { it > 0 }?.let { if (it == 1) "once" else "$it times" },
        ).mapNotNull { (name, value) -> value?.let { name to it } }
    }

    /** Everything after the song playing, gone. */
    fun clearUpNext() {
        val current = _state.value
        if (current.index < 0 || current.index >= current.queue.size - 1) return
        _state.update { it.copy(queue = it.queue.take(it.index + 1)) }
        persistQueue()
    }

    /** Menu → Sleep timer. Null turns it off; 0 means "at the end of this song". */
    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        sleepFade = 1f
        applyVolume()
        _sleepAt.value = null
        _sleepAtEndOfSong.value = false
        when {
            minutes == null -> Unit
            minutes <= 0 -> _sleepAtEndOfSong.value = true
            else -> {
                _sleepAt.value = System.currentTimeMillis() + minutes * 60_000L
                sleepJob = scope.launch {
                    delay(minutes * 60_000L - SleepFadeMs)
                    // Down over the last half minute, slowly at first, so nobody is woken by the silence.
                    val steps = (SleepFadeMs / 100).toInt()
                    for (step in 1..steps) {
                        val left = 1f - step / steps.toFloat()
                        sleepFade = left * left * (3f - 2f * left)
                        applyVolume()
                        delay(100)
                    }
                    if (_state.value.isPlaying) mpv.setPaused(true)
                    _sleepAt.value = null
                    // The level comes back once it has stopped, ready for the morning.
                    delay(400)
                    sleepFade = 1f
                    applyVolume()
                }
            }
        }
    }

    /**
     * Moves past a song that wouldn't play, but not forever. With YouTube refusing this network every
     * song fails the same way, and each one asked for is one more request to the thing doing the
     * refusing. After a few in a row it stops and says so.
     */
    private fun scheduleAutoSkip() {
        if (!AppSettings.current.autoSkipOnError || !_state.value.hasNext) return
        if (++failuresInARow > MaxFailuresInARow) {
            failuresInARow = 0
            _state.update { it.copy(isPlaying = false, error = "Several songs in a row wouldn't play, so playback stopped. Try again in a few minutes.") }
            return
        }
        skipJob?.cancel()
        skipJob = scope.launch {
            delay(1_500)
            next()
        }
    }

    fun toggleShuffle() {
        val current = _state.value
        val song = current.current
        if (!current.shuffle) {
            unshuffled = current.queue
            val rest = current.queue.filterIndexed { i, _ -> i != current.index }.shuffled()
            _state.update { it.copy(shuffle = true, queue = listOfNotNull(song) + rest, index = if (song != null) 0 else -1) }
        } else {
            val original = unshuffled
            val originalIndex = original?.indexOfFirst { it.id == song?.id } ?: -1
            _state.update {
                if (original != null && originalIndex >= 0) it.copy(shuffle = false, queue = original, index = originalIndex)
                else it.copy(shuffle = false)
            }
            unshuffled = null
        }
        persistQueue()
    }

    fun cycleRepeat() {
        _state.update { it.copy(repeat = RepeatMode.entries[(it.repeat.ordinal + 1) % RepeatMode.entries.size]) }
    }

    private var volumeBeforeMute = 100

    fun setVolume(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        _state.update { it.copy(volume = clamped) }
        if (remote != null) return sendVolume()
        applyVolume()
        volumeSaveJob?.cancel()
        volumeSaveJob = scope.launch {
            delay(500)
            if (AppSettings.current.rememberVolume) DesktopPrefs.volume = clamped
        }
    }

    /** This PC's own volume, put by while the slider is the other device's. */
    private var ownVolume = 100
    private var volumeSending: Job? = null
    private var volumeAskedAt = 0L

    /** A drag asks far more often than is worth sending; the last of it always goes. */
    private fun sendVolume() {
        volumeAskedAt = System.nanoTime()
        if (volumeSending?.isActive == true) return
        volumeSending = scope.launch {
            var sent = -1
            while (remote != null && System.nanoTime() - volumeAskedAt < 900_000_000L) {
                val wanted = _state.value.volume
                if (wanted != sent) forward(ConnectAction.VOLUME, wanted.toLong())
                sent = wanted
                delay(60)
            }
        }
    }

    fun toggleMute() {
        val current = _state.value.volume
        if (current > 0) {
            volumeBeforeMute = current
            setVolume(0)
        } else {
            setVolume(volumeBeforeMute.coerceAtLeast(10))
        }
    }

    private fun persistQueue() {
        if (!AppSettings.current.persistentQueue) return
        val current = _state.value
        runCatching { DesktopPrefs.saveQueue(current.queue, current.index, _position.value) }
    }

    /** "Resume where you left off": the queue comes back paused, and play picks it up at the same second. */
    private fun restoreQueue() {
        if (!AppSettings.current.persistentQueue) return
        val saved = DesktopPrefs.savedQueue() ?: return
        _state.update {
            it.copy(
                queue = saved.songs,
                index = saved.index,
                durationSeconds = saved.songs[saved.index].duration?.toDouble() ?: 0.0,
            )
        }
        _position.value = saved.positionSeconds
    }

    /** Writes down how long the song that's ending was heard, if it was heard long enough to count. */
    private fun flushListen(immediately: Boolean = false) {
        val song = listenSong ?: return
        val heard = listenedMs
        listenSong = null
        listenedMs = 0L
        lastListenTick = 0L
        if (heard < ListeningLog.MinimumListenMs) return
        if (immediately) ListeningLog.record(song, heard) else scope.launch(Dispatchers.IO) { ListeningLog.record(song, heard) }
    }

    override fun close() {
        flushListen(immediately = true)
        persistQueue()
        loadJob?.cancel()
        MediaKeys.stop()
        mixLoop.cancel()
        listOfNotNull(cued?.deck, leaving).forEach { runCatching { it.mpv.close() } }
        cued = null
        leaving = null
        mpv.close()
    }

    private companion object {
        /** Open on the way in: `mix=0` passes the sound through them untouched. */
        const val MixFilters = "@mix:lavfi=[highpass=f=20:mix=0,lowpass=f=20000:mix=0]"

        /** How long before it is due the next song is opened: room to find its best copy and fill a buffer. */
        const val CueLeadSeconds = 25.0
        const val CuedCushionSeconds = 2.0

        /** How long a lossless copy is given to get ahead of the song it is to take over, and how far ahead that is. */
        const val ReadAheadSeconds = 60L
        const val HeldAheadSeconds = 8.0
        const val MoveLeadSeconds = 0.4
        const val ShortestMixSeconds = 1.5
        const val FallbackMixSeconds = 6.0
        const val GaplessLeadSeconds = 0.06
        const val MixStepMs = 30L
        const val FilterLeadSeconds = 0.35
        const val TempoBackFrom = 0.8
        const val CutMs = 120

        /** How long a song waits for a lossless copy to be found before starting on YouTube's stream. */
        const val StallMs = 20_000L
        const val LosslessStallMs = 25_000L
        const val MaxRebuffers = 3
        const val QualityProbeAttempts = 20
        const val QualityProbeIntervalMs = 250L
        const val LateProbeIntervalMs = 1_000L

        /** ffmpeg decoder names that keep every bit: what may be badged lossless. */
        val LosslessCodecs = listOf("flac", "alac", "pcm_", "wavpack", "ape", "tta", "truehd", "mlp", "wmalossless")

        /** An end of file further than this from the song's length is a dropped stream, not its end. */
        const val EarlyEndSeconds = 5.0
        const val MaxCushionSeconds = 12.0
        const val MaxFailuresInARow = 4
        const val RetryNoStreamMs = 3_000L
        const val SleepFadeMs = 30_000L
    }
}
