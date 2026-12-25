package com.ozyern.exhale.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.ozyern.exhale.data.settings.AppSettings
import com.ozyern.exhale.data.settings.SmartAnalysis
import com.ozyern.exhale.data.settings.TrackAnalysisState
import com.ozyern.exhale.data.settings.TransitionWindow
import com.ozyern.exhale.eq.audio.CustomEqualizerAudioProcessor
import com.ozyern.exhale.playback.smart.BeatMap
import com.ozyern.exhale.playback.smart.CrossfadeMode
import com.ozyern.exhale.playback.smart.MixLane
import com.ozyern.exhale.playback.smart.MixLanes
import com.ozyern.exhale.playback.smart.MixPlan
import com.ozyern.exhale.playback.smart.MixPlanInput
import com.ozyern.exhale.playback.smart.MixPlanner
import com.ozyern.exhale.playback.smart.MixStyleId
import com.ozyern.exhale.playback.smart.TrackAnalysis
import com.ozyern.exhale.playback.smart.TransitionPlan
import com.ozyern.exhale.playback.smart.TransitionTrackInfo
import com.ozyern.exhale.playback.smart.planTransition
import com.ozyern.exhale.playback.audio.DjMixTier
import com.ozyern.exhale.playback.audio.DjFilterAudioProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToLong

@UnstableApi
class CrossfadeController(
    private val scope: CoroutineScope,
    private val active: () -> ExoPlayer,
    private val standby: () -> ExoPlayer,
    private val onHandoff: (outgoing: ExoPlayer, incoming: ExoPlayer, fadeMs: Long) -> Unit,
    private val analysisFor: (MediaItem) -> TrackAnalysis = { TrackAnalysis() },
    private val requestAnalysis: (MediaItem, Long) -> Unit = { _, _ -> },
    private val filters: TransitionFilters = TransitionFilters.None,
    private val analysisRunningFor: (MediaItem) -> Boolean = { false },
    private val djEngine: com.ozyern.exhale.playback.dj.DjEngine? = null,
    private val warmUpcoming: () -> Unit = {},
    private val allowed: () -> Boolean = { true },
    /** What a player that isn't fading should play at: the listener's volume, mute included. */
    private val fullVolume: () -> Float = { 1f },
) {

    private enum class Phase {
        IDLE,

        ARMING,

        FADING,

        BAILING,
    }

    private var phase = Phase.IDLE

    private var outgoing: ExoPlayer? = null

    private var incoming: ExoPlayer? = null

    private var handedOff = false

    private var queuedItemCount = 0

    private var listeningTo: ExoPlayer? = null

    private var fadeMs = 0L

    private var fadeEndMs = 0L

    private var fadePlayedMs = 0L

    private var smartFadeActive = false

    private var incomingCueTimeMs: Long = 0L

    private var incomingPlaybackRate: Double = 1.0
    private var lastTempoUpdateAt = 0L

    private val transitionFilters = object : TransitionFilters {
        override fun incoming(lowPassHz: Float, highPassHz: Float) {
            filters.incoming(lowPassHz, highPassHz)
            applyCutoffs(this@CrossfadeController.incoming, lowPassHz, highPassHz)
        }

        override fun outgoing(lowPassHz: Float, highPassHz: Float) {
            filters.outgoing(lowPassHz, highPassHz)
            applyCutoffs(this@CrossfadeController.outgoing, lowPassHz, highPassHz)
        }

        override fun open() {
            filters.open()
            applyCutoffs(this@CrossfadeController.incoming, TransitionFilterProcessor.OPEN_HZ, TransitionFilterProcessor.OFF_HZ)
            applyCutoffs(this@CrossfadeController.outgoing, TransitionFilterProcessor.OPEN_HZ, TransitionFilterProcessor.OFF_HZ)
        }
    }

    private fun applyCutoffs(player: ExoPlayer?, lowPassHz: Float, highPassHz: Float) {
        val filter = djEngine?.filterFor(player) ?: return
        filter.lowPassHz = lowPassHz
        filter.highPassHz = if (highPassHz <= TransitionFilterProcessor.OFF_HZ) {
            DjFilterAudioProcessor.OPEN_HIGH_PASS_HZ
        } else highPassHz
    }

    /** The smart mix under way; null for a plain crossfade. */
    private var mix: MixLanes? = null
    private var outgoingBeats: BeatMap? = null
    private var incomingBeats: BeatMap? = null

    /** The tempo and pitch the listener chose, which a mix stretches from and comes back to. */
    private var basePlayback = PlaybackParameters.DEFAULT

    private val outClock = PositionClock()
    private val inClock = PositionClock()

    /** A player reports its position in steps of up to a third of a second; this runs on between them. */
    private class PositionClock {
        private var player: ExoPlayer? = null
        private var reported = 0L
        private var seenAt = 0L

        fun reset() {
            player = null
        }

        fun read(target: ExoPlayer): Double {
            val now = SystemClock.elapsedRealtimeNanos()
            val position = target.currentPosition
            if (target !== player || position != reported) {
                // On average a report landed half a tick before it was seen.
                seenAt = if (target === player) now - FADE_STEP_MS * 500_000L else now
                player = target
                reported = position
            }
            if (!target.isPlaying) return position.toDouble()
            val since = (now - seenAt).coerceIn(0L, MAX_EXTRAPOLATION_NANOS)
            return position + since / 1e6 * target.playbackParameters.speed
        }
    }

    /** A plan is kept until its start has passed, so it doesn't change its mind as it comes near. */
    private data class PlanKey(
        val out: TrackAnalysis,
        val into: TrackAnalysis,
        val outId: String,
        val inId: String,
        val durationMs: Long,
        val nextDurationMs: Long,
        val sequential: Boolean,
        val seek: Pair<String, Double>?,
        val fallback: Double,
    )

    private var planKey: PlanKey? = null
    private var planned: MixPlan? = null
    private var plannedFromSec = 0.0

    /** Where the listener last jumped to: too near the end or the mix, the songs simply follow on. */
    private var seekTarget: Pair<String, Double>? = null

    private var nudgeUntil = 0L
    private var lockQuietUntil = 0L
    private val lockErrors = DoubleArray(LOCK_SAMPLES)
    private var lockCount = 0

    /** The song still coming back to its own tempo after a mix. */
    private var easing: ExoPlayer? = null
    private var easeRate = 1.0
    private var easeStep = 0.0
    private var easeStepMs = 0L
    private var easeNextAtMs = 0L
    private var easeMediaId: String? = null
    private var easeSetSpeed = 1f

    private var bailStartedAt = 0L
    private var armDeadline = 0L
    private var lastStreamWarmAt = 0L

    private var settledAt = 0L

    private var bailFromGain = 0f

    private var lastPlanVerdict = ""
    private var lastLoggedPlan: TransitionPlan? = null
    private var lastAnalysisPublishAt = 0L
    private val timelineWindow = Timeline.Window()

    fun isTransitioning(): Boolean = phase != Phase.IDLE

    /** Whether the playing song's volume is this fade's to set for now. */
    fun isFading(): Boolean = phase == Phase.FADING

    fun msSinceTransition(): Long? =
        settledAt.takeIf { it != 0L }?.let { SystemClock.elapsedRealtime() - it }

    private val listener = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                seekTarget = newPosition.mediaItem?.mediaId?.let { it to newPosition.positionMs / 1000.0 }
                bail()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            when (reason) {
                Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> bail()
                Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> bail()
                // The song the fade was measured against has ended by itself. Against the next one's
                // clock the fade would stand still, and hold it silent.
                Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
                Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> bail()
            }
        }

        override fun onPlayerError(error: PlaybackException) = bail()
    }

    private fun listenTo(target: ExoPlayer) {
        if (listeningTo === target) return
        listeningTo?.removeListener(listener)
        target.addListener(listener)
        listeningTo = target
    }

    private var tickJob: Job? = null

    private var tailPlayer: ExoPlayer? = null
    private var tailJob: Job? = null

    /** Lets the outgoing player keep running silently so its reverb and echo decay instead of being cut. */
    private fun ringOut(player: ExoPlayer) {
        endTail()
        tailPlayer = player
        CustomEqualizerAudioProcessor.overlap = HELD_TAIL_OVERLAP
        tailJob = scope.launch {
            delay(TAIL_RING_MS)
            endTail()
        }
    }

    private fun endTail() {
        val player = tailPlayer ?: return
        tailPlayer = null
        CustomEqualizerAudioProcessor.overlap = 1.0
        tailJob?.cancel()
        tailJob = null
        djEngine?.stopTailEffects(player)
        retire(player)
    }

    fun start() {
        listenTo(active())
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive) {
                tick()
                delay(
                    when (phase) {
                        Phase.IDLE -> if (AppSettings.smartFadeEnabled.value || configuredFadeMs() > 0L) IDLE_STEP_MS else DISABLED_STEP_MS
                        Phase.ARMING -> ARM_STEP_MS
                        Phase.FADING -> if (active().isPlaying) FADE_STEP_MS else IDLE_STEP_MS
                        Phase.BAILING -> BAIL_STEP_MS
                    },
                )
            }
        }
    }

    fun release() {
        endTail()
        tickJob?.cancel()
        tickJob = null
        listeningTo?.removeListener(listener)
        listeningTo = null
        finish()
    }

    fun onSkipRequested() {
        if (phase != Phase.IDLE) bail()
    }

    private fun tick() {
        if (!allowed()) {
            if (phase != Phase.IDLE) finish()
            endEase()
            endTail()
            return
        }
        if (tailPlayer != null && !active().playWhenReady) endTail()
        driveEase()
        if (handedOff && (phase == Phase.FADING || phase == Phase.BAILING)) {
            outgoing?.playWhenReady = incoming?.playWhenReady ?: true
        }

        publishAnalysisState()

        when (phase) {
            Phase.IDLE -> considerAutoTransition()
            Phase.ARMING -> driveArming()
            Phase.FADING -> driveFade()
            Phase.BAILING -> driveBail()
        }
    }

    private fun considerAutoTransition() {
        val player = active()
        if (!player.isPlaying) return
        if (player.repeatMode == Player.REPEAT_MODE_ONE) return
        if (!player.hasNextMediaItem()) {
            AppSettings.smartTransitionWindow.value = null
            return
        }

        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0L) return
        val now = SystemClock.elapsedRealtime()
        if (duration - player.currentPosition <= 30_000L && now - lastStreamWarmAt >= 20_000L) {
            lastStreamWarmAt = now
            warmUpcoming()
        }

        if (AppSettings.smartFadeEnabled.value) {
            considerSmartTransition(duration)
            return
        }

        if (configuredFadeMs() <= 0L) return
        val fade = fadeFor(duration)
        if (fade <= 0L) return

        val remaining = duration - player.currentPosition
        if (remaining > fade + ARM_LEAD_MS) return

        begin(fade, endMs = duration, smart = false)
    }

    private fun considerSmartTransition(duration: Long) {
        val player = active()
        val currentItem = player.currentMediaItem ?: return
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return
        if (nextIndex == player.currentMediaItemIndex) return
        val nextItem = player.getMediaItemAt(nextIndex)
        val nextDuration = nextItemDurationMs(nextIndex, nextItem)

        requestAnalysis(currentItem, duration)
        requestAnalysis(nextItem, nextDuration)

        val fallbackSeconds = configuredFadeMs().takeIf { it > 0L }
            ?.div(1000.0)
            ?: DEFAULT_SMART_FALLBACK_SECONDS

        val currentAnalysis = analysisFor(currentItem)
        val nextAnalysis = analysisFor(nextItem)
        val analysisState = AppSettings.smartAnalysis.value

        val sequential = !player.shuffleModeEnabled && nextIndex == player.currentMediaItemIndex + 1
        // Speech, live recordings and very short songs are never mixed.
        val refused = planTransition(
            analysis = currentAnalysis,
            nextAnalysis = nextAnalysis,
            currentTrack = currentItem.toTransitionInfo(duration),
            nextTrack = nextItem.toTransitionInfo(nextDuration),
            currentTime = player.currentPosition / 1000.0,
            duration = duration / 1000.0,
            fadeSeconds = fallbackSeconds,
            mode = CrossfadeMode.SMART,
            albumSequential = sequential,
        ).takeIf { it.blocked }
        val mixPlan = if (refused != null) null else mixFor(
            PlanKey(
                currentAnalysis, nextAnalysis, currentItem.mediaId, nextItem.mediaId, duration, nextDuration,
                sequential && sameAlbum(currentItem, nextItem), seekTarget, fallbackSeconds,
            ),
            player.currentPosition / 1000.0,
        )
        val plan = refused ?: MixPlanner.toTransitionPlan(mixPlan ?: return)
        logPlanIfChanged(plan, currentItem, nextItem, currentAnalysis, nextAnalysis)

        val markable = !plan.blocked &&
            plan.markerVisible &&
            duration > 0L &&
            analysisState.current == TrackAnalysisState.ANALYSED &&
            analysisState.next in MEASURED_ENOUGH_TO_ENTER_ON
        AppSettings.smartTransitionWindow.value = if (markable) {
            TransitionWindow(
                plan = plan,
                startMs = (plan.transitionStart * 1000).roundToLong(),
                endMs = (plan.transitionEnd * 1000).roundToLong(),
                totalMs = duration,
            )
        } else {
            null
        }

        if (plan.blocked || mixPlan == null) return
        // Two songs that run on to the end of the file and from its start: the player's own join has no seam at all.
        if (mixPlan.style.id == MixStyleId.SEAM &&
            duration / 1000.0 - plan.transitionEnd <= OWN_JOIN_SEC && mixPlan.mixInSec <= OWN_JOIN_SEC
        ) return

        val fade = plan.fadeMs
        if (fade <= 0L) return

        val transitionStartMs = (plan.transitionStart * 1000).roundToLong()
        val remaining = transitionStartMs - player.currentPosition
        if (remaining > ARM_LEAD_MS) return

        begin(
            fade,
            endMs = (plan.transitionEnd * 1000).roundToLong(),
            smart = true,
            cueTimeMs = (plan.incomingCueTime * 1000).roundToLong(),
            playbackRate = plan.incomingPlaybackRate,
            lanes = MixLanes(mixPlan),
            outgoingBeats = BeatMap.of(currentAnalysis, outgoing = true),
            incomingBeats = BeatMap.of(nextAnalysis, outgoing = false),
        )
    }

    private fun mixFor(key: PlanKey, nowSec: Double): MixPlan {
        val earliest = nowSec + PLAN_LEAD_SEC
        planned?.let {
            if (key == planKey && earliest >= plannedFromSec && earliest <= it.mixOutSec) return it
        }
        val input = MixPlanInput(
            out = key.out,
            into = key.into,
            outId = key.outId,
            inId = key.inId,
            outDurationSec = key.durationMs / 1000.0,
            inDurationSec = key.nextDurationMs / 1000.0,
            earliestOutSec = earliest,
            fallbackSec = key.fallback,
        )
        val natural = MixPlanner.plan(input)
        val seam = seamReason(key, natural.mixOutSec)
        return (if (seam == null) natural else MixPlanner.plan(input.copy(seamReason = seam))).also {
            planKey = key
            planned = it
            plannedFromSec = earliest
        }
    }

    private fun seamReason(key: PlanKey, mixOutSec: Double): String? {
        if (key.sequential) return "same album in order"
        val (id, sec) = key.seek ?: return null
        if (id != key.outId) return null
        if (key.durationMs / 1000.0 - sec < SEEK_TOO_LATE_SEC) return "jumped near the end"
        if (sec < mixOutSec && mixOutSec < sec + SEEK_GUARD_SEC) return "jumped to just before the mix"
        return null
    }

    private fun sameAlbum(a: MediaItem, b: MediaItem): Boolean {
        val album = a.mediaMetadata.albumTitle?.toString()?.trim().orEmpty()
        if (album.isEmpty() || !album.equals(b.mediaMetadata.albumTitle?.toString()?.trim(), ignoreCase = true)) return false
        // Compared only when both name an album artist: song artists differ within one album.
        val artistA = a.mediaMetadata.albumArtist?.toString()?.trim().orEmpty()
        val artistB = b.mediaMetadata.albumArtist?.toString()?.trim().orEmpty()
        return artistA.isEmpty() || artistB.isEmpty() || artistA.equals(artistB, ignoreCase = true)
    }

    private fun logPlanIfChanged(
        plan: TransitionPlan,
        currentItem: MediaItem,
        nextItem: MediaItem,
        currentAnalysis: TrackAnalysis,
        nextAnalysis: TrackAnalysis,
    ) {
        if (plan == lastLoggedPlan) return
        lastLoggedPlan = plan
        val verdict = "${plan.reason}|${plan.transitionStyle}|fade=${plan.fadeMs}" +
            "|cue=${plan.incomingCueTime}|rate=${plan.incomingPlaybackRate}" +
            "|start=${plan.transitionStart.toInt()}s|beats=${plan.transitionBeats}" +
            "|blocked=${plan.blocked}|policy=${plan.policyReasons.joinToString(",")}"
        if (verdict == lastPlanVerdict) return

        lastPlanVerdict = verdict
        Log.d(
            TAG,
            "plan ${currentItem.mediaId}->${nextItem.mediaId}: $verdict " +
                "bpm=${currentAnalysis.bpm}/${nextAnalysis.bpm} " +
                "conf=${currentAnalysis.beatConfidence}/${nextAnalysis.beatConfidence}",
        )
    }

    private fun publishAnalysisState() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAnalysisPublishAt < IDLE_STEP_MS) return
        lastAnalysisPublishAt = now
        val player = active()
        val currentItem = player.currentMediaItem
        val nextIndex = player.nextMediaItemIndex
        val nextItem = if (nextIndex == C.INDEX_UNSET) null else player.getMediaItemAt(nextIndex)
        val currentState = currentItem?.let { stateOf(it, analysisFor(it)) } ?: TrackAnalysisState.WAITING
        val nextState = nextItem?.let { stateOf(it, analysisFor(it)) } ?: TrackAnalysisState.WAITING
        val previous = AppSettings.smartAnalysis.value
        if (previous.current != currentState || previous.next != nextState) {
            AppSettings.smartAnalysis.value = SmartAnalysis(currentState, nextState)
        }
    }

    private fun stateOf(item: MediaItem, analysis: TrackAnalysis): TrackAnalysisState = when {
        analysis.isUsable ->
            if (analysisRunningFor(item)) TrackAnalysisState.REFINING else TrackAnalysisState.ANALYSED
        analysisRunningFor(item) -> TrackAnalysisState.ANALYSING
        analysis.status == TrackAnalysis.STATUS_READY -> TrackAnalysisState.FAILED
        else -> TrackAnalysisState.WAITING
    }

    private fun nextItemDurationMs(nextIndex: Int, item: MediaItem): Long {
        val timeline = active().currentTimeline
        if (!timeline.isEmpty) {
            timeline.getWindow(nextIndex, timelineWindow).durationMs
                .takeIf { it != C.TIME_UNSET && it > 0 }
                ?.let { return it }
        }
        return queuedDurationMs(item)
    }

    private fun queuedDurationMs(item: MediaItem): Long {
        val uri = item.localConfiguration?.uri ?: return 0L
        val seconds = runCatching { uri.getQueryParameter("d") }.getOrNull()?.toLongOrNull() ?: return 0L
        return if (seconds > 0) seconds * 1000L else 0L
    }

    private fun MediaItem.toTransitionInfo(durationMs: Long) = TransitionTrackInfo(
        id = mediaId,
        durationMs = durationMs,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString().orEmpty(),
        album = mediaMetadata.albumTitle?.toString().orEmpty(),
    )

    private fun begin(
        fade: Long,
        endMs: Long,
        smart: Boolean,
        cueTimeMs: Long = 0L,
        playbackRate: Double = 1.0,
        lanes: MixLanes? = null,
        outgoingBeats: BeatMap? = null,
        incomingBeats: BeatMap? = null,
    ): Boolean {
        endEase()
        endTail()
        val out = active()
        val into = standby()
        if (out === into) return false
        val nextIndex = out.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return false

        val outgoingMediaId = out.currentMediaItem?.mediaId
        val incomingMediaId = out.getMediaItemAt(nextIndex).mediaId
        val djPlan = djEngine?.planTransition(
            outgoingMediaId,
            incomingMediaId,
            out.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
        )
        fadeMs = fade
        fadeEndMs = endMs
        smartFadeActive = smart
        incomingCueTimeMs = cueTimeMs.coerceAtLeast(0L)
        incomingPlaybackRate = if (lanes != null) {
            // The planner has already kept to what a song can be stretched.
            playbackRate.takeIf { it.isFinite() && it > 0 } ?: 1.0
        } else {
            val requested = djPlan?.takeIf { it.tier != DjMixTier.PLAIN_CROSSFADE }
                ?.incomingSpeedAdjustment?.toDouble() ?: playbackRate
            requested.takeIf { it.isFinite() && it in 0.94..1.06 } ?: 1.0
        }
        lastTempoUpdateAt = 0L
        basePlayback = out.playbackParameters
        mix = lanes
        this.outgoingBeats = outgoingBeats
        this.incomingBeats = incomingBeats
        djEngine?.announceMix(lanes?.style?.takeIf { isRealMix() }?.name)
        armDeadline = SystemClock.elapsedRealtime() + ARM_TIMEOUT_MS
        handedOff = false
        outgoing = out
        incoming = into

        val items = (0 until out.mediaItemCount).map { out.getMediaItemAt(it) }
        queuedItemCount = items.size

        Log.d(
            TAG,
            "arm ${if (smart) "smart" else "standard"} fade=${fade}ms end=${endMs}ms " +
                "cue=${incomingCueTimeMs}ms rate=$incomingPlaybackRate at=${out.currentPosition}ms " +
                "style=${lanes?.style?.id?.id ?: "plain"}",
        )

        into.skipSilenceEnabled = out.skipSilenceEnabled
        into.repeatMode = out.repeatMode
        into.shuffleModeEnabled = out.shuffleModeEnabled
        into.playbackParameters = atRate(incomingPlaybackRate)
        into.volume = 0f
        lanes?.let {
            // It fills its buffer while it waits, so its opening sound has to be set before then.
            rideMixer(it, outgoing = false, it.inStartsAt)
            djEngine?.mixerFor(into)?.snapToTargets()
        }
        into.setMediaItems(items, nextIndex, incomingCueTimeMs)
        into.playWhenReady = false
        into.prepare()

        phase = Phase.ARMING
        return true
    }

    private fun driveArming() {
        val out = outgoing ?: return bail()
        val into = incoming ?: return bail()
        if (!stillWorthFading()) return bail()
        if (!out.playWhenReady) return bail()

        val expired = SystemClock.elapsedRealtime() > armDeadline
        val ready = into.playbackState == Player.STATE_READY

        if (expired && !ready) return bail()

        mix?.let { lanes ->
            // The outgoing song is written ahead of what is heard, so its channel enters the blend first.
            val at = (out.currentPosition + leadMs(out) - (fadeEndMs - fadeMs)) / fadeMs.coerceAtLeast(1L)
            if (at > 0f) rideMixer(lanes, outgoing = true, at)
        }

        val atFadePoint = fadeEndMs <= 0L || fadeEndMs - out.currentPosition <= fadeMs
        if (!atFadePoint) return
        if (ready) startFade()
    }

    private fun startFade() {
        val outgoingPlayer = outgoing ?: return bail()
        val incomingPlayer = incoming ?: return bail()
        val lanes = mix

        // A mix that leaves through its own echo has its effect already.
        if (lanes?.echoes != true) djEngine?.startTransitionEffects(outgoingPlayer, incomingPlayer, fadeMs)
        if (lanes == null) {
            rideFilters(0f)
            djEngine?.filterFor(incomingPlayer)?.snapToTargets()
        }

        incomingPlayer.volume = 0f
        AppSettings.smartMixInProgress.value = isRealMix()
        AppSettings.smartTransitionWindow.value = null
        fadePlayedMs = 0L
        outClock.reset()
        inClock.reset()
        nudgeUntil = 0L
        lockCount = 0
        phase = Phase.FADING
        // Some styles let the outgoing song ring by itself first.
        if (lanes == null || lanes.inStartsAt <= 0f) startIncoming(outgoingPlayer, incomingPlayer)
    }

    /** Starts the incoming song, which the listener's player is from here on. */
    private fun startIncoming(outgoingPlayer: ExoPlayer, incomingPlayer: ExoPlayer) {
        if (handedOff) return
        reconcileQueue(outgoingPlayer, incomingPlayer)
        incomingPlayer.playWhenReady = true
        inClock.reset()
        lockQuietUntil = SystemClock.elapsedRealtime() + LOCK_START_MS

        Log.d(TAG, "handoff at cue=${incomingPlayer.currentPosition}ms out=${outgoingPlayer.currentPosition}ms")

        listenTo(incomingPlayer)
        handedOff = true
        onHandoff(outgoingPlayer, incomingPlayer, fadeMs)

        if (outgoingPlayer.mediaItemCount > outgoingPlayer.currentMediaItemIndex + 1) {
            outgoingPlayer.removeMediaItems(
                outgoingPlayer.currentMediaItemIndex + 1,
                outgoingPlayer.mediaItemCount,
            )
        }
    }

    private fun reconcileQueue(out: ExoPlayer, into: ExoPlayer) {
        val appended = (queuedItemCount until out.mediaItemCount).map { out.getMediaItemAt(it) }
        if (appended.isEmpty()) return
        into.addMediaItems(appended)
        queuedItemCount = out.mediaItemCount
        Log.d(TAG, "reconciled ${appended.size} appended item(s) onto the incoming player")
    }

    private fun driveFade() {
        val outgoingPlayer = outgoing ?: return bail()
        val incomingPlayer = incoming ?: return bail()
        mix?.let { return driveMix(it, outgoingPlayer, incomingPlayer) }
        val remainingIncomingMs = incomingPlayer.duration
            .takeIf { it != C.TIME_UNSET && it > 0L }
            ?.minus(incomingCueTimeMs)
            ?.coerceAtLeast(0L)
        val incomingFadeCapMs = remainingIncomingMs?.div(3) ?: Long.MAX_VALUE
        val fadeDurationMs = minOf(fadeMs, incomingFadeCapMs).coerceAtLeast(1L)
        val elapsedMs = (incomingPlayer.currentPosition - incomingCueTimeMs).coerceAtLeast(0L)
        val fadeProgress = CrossfadeEnvelope.progress(elapsedMs, fadeDurationMs)

        if (djEngine?.holdsTail == true) {
            CustomEqualizerAudioProcessor.overlap = HELD_TAIL_OVERLAP
            incomingPlayer.volume = riseGain(fadeProgress) * fullVolume()
            outgoingPlayer.volume = fullVolume()
        } else {
            CustomEqualizerAudioProcessor.overlap = FADE_OVERLAP
            val headroom = CrossfadeEnvelope.headroom(fadeProgress)
            incomingPlayer.volume = riseGain(fadeProgress) * headroom * fullVolume()
            outgoingPlayer.volume = fallGain(fadeProgress) * headroom * fullVolume()
        }
        rideFilters(fadeProgress)
        djEngine?.driveTransitionEffects(outgoingPlayer, incomingPlayer, fadeProgress)
        recoverTempo(incomingPlayer, fadeProgress)

        val settingSwitchedOff = if (smartFadeActive) {
            !AppSettings.smartFadeEnabled.value
        } else {
            configuredFadeMs() <= 0L
        }
        if (incomingPlayer.isPlaying) fadePlayedMs += FADE_STEP_MS
        val done = fadeProgress >= 1f ||
            // Playing for well over the fade's length with its clock not getting there: let the song be heard.
            fadePlayedMs > fadeDurationMs * 2 + FADE_GRACE_MS ||
            outgoingPlayer.playbackState == Player.STATE_ENDED ||
            outgoingPlayer.playbackState == Player.STATE_IDLE ||
            settingSwitchedOff
        if (done) finish()
    }

    /**
     * One step of a smart mix. It runs on the incoming song's position once that plays and on the outgoing
     * one's before, never on a clock, so a pause holds it where it is.
     */
    private fun driveMix(lanes: MixLanes, out: ExoPlayer, into: ExoPlayer) {
        val incomingCapMs = into.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?.minus(incomingCueTimeMs)?.coerceAtLeast(0L)?.div(3) ?: Long.MAX_VALUE
        val spanMs = minOf(fadeMs, incomingCapMs).coerceAtLeast(1L).toFloat()
        // The blend is as long as the outgoing song has it; a stretched song covers more or less of itself in that time.
        val incomingSpanMs = spanMs * incomingPlaybackRate.toFloat()

        val outPosition = outClock.read(out)
        val remainingMs = out.duration.takeIf { it != C.TIME_UNSET && it > 0L }?.minus(outPosition)
        // The file may end sooner than was measured; the blend is over by then all the same.
        val byTheEnd = remainingMs?.let { ((spanMs - it) / spanMs).toFloat().coerceIn(0f, 1f) } ?: 0f

        if (!handedOff) {
            if (into.playbackState == Player.STATE_IDLE) return bail()
            val at = maxOf(((outPosition - (fadeEndMs - fadeMs)) / fadeMs.coerceAtLeast(1L)).toFloat(), byTheEnd)
            if (at >= lanes.inStartsAt || (remainingMs != null && remainingMs <= END_GUARD_MS)) startIncoming(out, into)
        }
        val elapsedMs = if (handedOff) (inClock.read(into) - incomingCueTimeMs).coerceAtLeast(0.0).toFloat() else 0f
        // Runs past 1 while an echo rings on.
        val heard = maxOf(
            if (handedOff) {
                lanes.inStartsAt + elapsedMs / incomingSpanMs
            } else {
                ((outPosition - (fadeEndMs - fadeMs)) / fadeMs.coerceAtLeast(1L)).toFloat().coerceIn(0f, lanes.inStartsAt)
            },
            byTheEnd,
        )
        val progress = heard.coerceIn(0f, 1f)

        // Volume is heard at once, the mixer only when what it is working on is played.
        val outgoingAt = heard + leadMs(out) / spanMs
        val incomingAt = if (handedOff) lanes.inStartsAt + (elapsedMs + leadMs(into)) / incomingSpanMs else lanes.inStartsAt
        rideMixer(lanes, outgoing = true, outgoingAt)
        rideMixer(lanes, outgoing = false, incomingAt)

        val rise = lanes.gain(false, progress)
        val echoed = djEngine?.mixerFor(out)?.isEchoing == true
        val level = if (echoed) lanes.outgoingLevel(heard, spanMs) else lanes.gain(true, progress)
        val washed = djEngine?.holdsTail == true
        val headroom = (FADE_OVERLAP.toFloat() / (rise + level).coerceAtLeast(0.01f)).coerceAtMost(1f)
        into.volume = rise * headroom * fullVolume()
        // While repeats or a wash carry the song out, its own level comes down in its channel instead.
        out.volume = (if (echoed || washed) 1f else level) * headroom * fullVolume()
        CustomEqualizerAudioProcessor.overlap = if (washed) HELD_TAIL_OVERLAP else FADE_OVERLAP
        djEngine?.driveTransitionEffects(out, into, progress, outgoingLevel = lanes.gain(true, progress))

        if (handedOff && lanes.style.beatMatched) holdPhase(out, into, progress)

        if (active().isPlaying) fadePlayedMs += FADE_STEP_MS
        val stalled = fadePlayedMs > fadeMs * 2 + MIX_GRACE_MS
        if (lanes.finishedBy(heard, spanMs) || stalled || !AppSettings.smartFadeEnabled.value) {
            startIncoming(out, into)
            finish()
        }
    }

    private fun leadMs(player: ExoPlayer): Float = (djEngine?.mixerFor(player)?.leadUs ?: 0L) / 1000f

    private fun rideMixer(lanes: MixLanes, outgoing: Boolean, at: Float) {
        val mixer = djEngine?.mixerFor(if (outgoing) this.outgoing else incoming) ?: return
        mixer.setCutoffs(lanes.value(outgoing, MixLane.LP, at), lanes.value(outgoing, MixLane.HP, at))
        mixer.setEq(
            lanes.value(outgoing, MixLane.LOW, at),
            lanes.value(outgoing, MixLane.MID, at),
            lanes.value(outgoing, MixLane.HIGH, at),
        )
        // Only where the channel is really in the path: elsewhere the song fades by volume.
        if (outgoing && lanes.echoes && at >= lanes.echoFrom && mixer.isActive) {
            mixer.setEcho(lanes.echoSeconds, lanes.value(true, MixLane.ECHO, at), lanes.gain(true, at))
        }
    }

    /**
     * Keeps the incoming beats on the outgoing ones, as a DJ leans on the platter: the median of a few
     * readings, then a slightly different speed for exactly as long as closing the gap takes. What is
     * buffered has to play out before a change is heard, so it waits before measuring again.
     */
    private fun holdPhase(out: ExoPlayer, into: ExoPlayer, progress: Float) {
        val now = SystemClock.elapsedRealtime()
        if (nudgeUntil != 0L) {
            if (now < nudgeUntil && into.isPlaying) return
            nudgeUntil = 0L
            into.playbackParameters = atRate(incomingPlaybackRate)
            lockQuietUntil = now + LOCK_SETTLE_MS + leadMs(into).toLong()
            lockCount = 0
            return
        }
        if (progress >= LOCK_UNTIL || now < lockQuietUntil) return
        if (!out.isPlaying || !into.isPlaying) {
            lockCount = 0
            return
        }
        val error = BeatMap.phaseError(
            outgoingBeats ?: return, outClock.read(out) / 1000.0,
            incomingBeats ?: return, inClock.read(into) / 1000.0,
            incomingPlaybackRate,
        ) ?: return
        lockErrors[lockCount++] = error
        if (lockCount < LOCK_SAMPLES) return
        lockCount = 0
        lockErrors.sort()
        val apart = lockErrors[LOCK_SAMPLES / 2]
        if (abs(apart) < LOCK_DEADBAND_SEC) {
            lockQuietUntil = now + LOCK_IN_PHASE_MS
            return
        }
        // A song already sped up a lot is not pushed further.
        val factor = if (apart > 0) 1 - NUDGE else minOf(1 + NUDGE, MAX_SPEED_UP / incomingPlaybackRate)
        if (apart < 0 && factor <= 1.0) return
        into.playbackParameters = atRate(incomingPlaybackRate * factor)
        val speed = basePlayback.speed * incomingPlaybackRate
        nudgeUntil = now + (abs(apart) / (speed * abs(factor - 1)) * 1000).roundToLong().coerceIn(1L, MAX_NUDGE_MS)
        Log.d(TAG, "beat ${(apart * 1000).toInt()}ms apart, nudging x$factor")
    }

    private fun atRate(rate: Double) = PlaybackParameters((basePlayback.speed * rate).toFloat(), basePlayback.pitch)

    /** Brings a stretched song back to its own tempo a hair per beat, too little at a time to hear. */
    private fun beginEase(player: ExoPlayer, rate: Double, beatSec: Double?) {
        player.playbackParameters = atRate(rate)
        if (abs(rate - 1) < EASE_DONE) return
        val steps = ceil(abs(rate - 1) / TEMPO_STEP_PER_BEAT)
        easeRate = rate
        easeStep = (rate - 1) / steps
        easeStepMs = beatSec?.let { (it * 1000).roundToLong() }?.coerceIn(200L, 2_000L) ?: EASE_FALLBACK_STEP_MS
        easeMediaId = player.currentMediaItem?.mediaId
        easeNextAtMs = player.currentPosition + easeStepMs
        easeSetSpeed = player.playbackParameters.speed
        easing = player
    }

    private fun driveEase() {
        val player = easing ?: return
        // Changed by the listener meanwhile: theirs now.
        if (player.playbackParameters.speed != easeSetSpeed) {
            easing = null
            return
        }
        val position = player.currentPosition
        if (player !== active() || player.currentMediaItem?.mediaId != easeMediaId || position < easeNextAtMs - 2 * easeStepMs) {
            endEase()
            return
        }
        if (position < easeNextAtMs) return
        easeRate -= easeStep
        if (abs(easeRate - 1) < EASE_DONE) {
            endEase()
            return
        }
        player.playbackParameters = atRate(easeRate)
        easeSetSpeed = player.playbackParameters.speed
        easeNextAtMs += easeStepMs
    }

    private fun endEase() {
        val player = easing ?: return
        easing = null
        if (player.playbackParameters.speed == easeSetSpeed) player.playbackParameters = basePlayback
    }

    private fun recoverTempo(player: ExoPlayer, progress: Float) {
        if (incomingPlaybackRate == 1.0 || progress < TEMPO_RECOVERY_FROM || !player.isPlaying) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastTempoUpdateAt < TEMPO_UPDATE_MS && progress < 1f) return
        val recovery = ((progress - TEMPO_RECOVERY_FROM) / (1f - TEMPO_RECOVERY_FROM)).coerceIn(0f, 1f)
        val correction = incomingPlaybackRate + (1.0 - incomingPlaybackRate) * recovery
        val target = atRate(correction)
        if (abs(player.playbackParameters.speed - target.speed) >= MIN_TEMPO_CHANGE) player.playbackParameters = target
        lastTempoUpdateAt = now
    }

    private fun driveBail() {
        val out = outgoing
        if (out == null) {
            finish()
            return
        }
        val progress = (SystemClock.elapsedRealtime() - bailStartedAt).toFloat() / BAIL_MS
        if (progress < 1f) {
            out.volume = bailFromGain * fallGain(progress)
            return
        }
        finish()
    }

    private fun bail() {
        if (phase == Phase.IDLE || phase == Phase.BAILING) return
        Log.d(TAG, "bail from $phase")
        AppSettings.smartMixInProgress.value = false
        if (!handedOff) {
            finish()
            return
        }
        transitionFilters.open()
        djEngine?.mixerFor(incoming)?.open()
        djEngine?.stopTailEffects(outgoing, incoming)
        incoming?.volume = fullVolume()
        bailFromGain = outgoing?.volume ?: 0f
        CustomEqualizerAudioProcessor.overlap = 1.0 + bailFromGain
        bailStartedAt = SystemClock.elapsedRealtime()
        phase = Phase.BAILING
    }

    private fun finish() {
        if (phase != Phase.IDLE) {
            Log.d(TAG, "finish from $phase")
            settledAt = SystemClock.elapsedRealtime()
        }
        AppSettings.smartMixInProgress.value = false
        transitionFilters.open()
        val ringing = handedOff && djEngine?.holdsTail == true
        // A held tail keeps the ceiling lowered (see ringOut) until it stops ringing under the new song.
        if (!ringing) CustomEqualizerAudioProcessor.overlap = 1.0
        djEngine?.stopTailEffects(*(if (ringing) arrayOf(incoming) else arrayOf(outgoing, incoming)))
        val lanes = mix
        mix = null
        nudgeUntil = 0L

        if (handedOff) {
            incoming?.let {
                it.volume = fullVolume()
                djEngine?.mixerFor(it)?.open()
                if (lanes != null) {
                    beginEase(it, incomingPlaybackRate, incomingBeats?.beatAt(it.currentPosition / 1000.0)?.length)
                } else {
                    it.playbackParameters = basePlayback
                }
            }
            outgoing?.let { if (ringing) ringOut(it) else retire(it) }
        } else {
            outgoing?.let {
                it.volume = fullVolume()
                djEngine?.mixerFor(it)?.run {
                    open()
                    parkEcho()
                }
            }
            incoming?.let(::retire)
        }

        outgoing = null
        incoming = null
        handedOff = false
        queuedItemCount = 0
        incomingCueTimeMs = 0L
        incomingPlaybackRate = 1.0
        outgoingBeats = null
        incomingBeats = null
        djEngine?.announceMix(null)
        djEngine?.clearActivePlan()
        phase = Phase.IDLE
    }

    private fun stillWorthFading(): Boolean {
        val stillOn = if (smartFadeActive) AppSettings.smartFadeEnabled.value else configuredFadeMs() > 0L
        return stillOn && (outgoing ?: active()).hasNextMediaItem()
    }

    private fun retire(player: ExoPlayer) {
        // Silent first: letting go of its channel brings its own level back up.
        player.volume = 0f
        player.stop()
        player.clearMediaItems()
        djEngine?.mixerFor(player)?.run {
            open()
            parkEcho()
            snapToTargets()
        }
        player.volume = fullVolume()
        player.playbackParameters = basePlayback
    }

    private fun configuredFadeMs(): Long = (AppSettings.crossfadeSeconds.value * 1000f).toLong()

    private fun fadeFor(duration: Long): Long {
        val configured = configuredFadeMs()
        val outgoingDuration = duration.takeUnless { it == C.TIME_UNSET }
            ?.takeIf { it > 0L }
            ?: 0L
        return CrossfadeEnvelope.durationMs(configured, outgoingDuration)
    }

    private fun rideFilters(progress: Float) {
        if (djEngine?.activePlan?.tier == DjMixTier.FULL_DJ) rideBassSwap(progress) else transitionFilters.open()
    }

    private fun entryHighPass(progress: Float): Float {
        val remaining = (1.0 - progress / BLEND_ENTRY_OPEN_BY).coerceIn(0.0, 1.0)
        return glide(TransitionFilterProcessor.OFF_HZ.toDouble(), BLEND_ENTRY_HIGH_PASS_HZ, remaining.pow(ENTRY_SHAPE))
            .toFloat()
    }

    private fun glide(from: Double, to: Double, amount: Double): Double =
        from * (to / from).pow(amount.coerceIn(0.0, 1.0))

    private fun rideBassSwap(progress: Float) {
        val handover = ((progress - BASS_SWAP_AT) / BASS_SWAP_WIDTH * 0.5 + 0.5).coerceIn(0.0, 1.0)
        val entry = maxOf(bassCutoff(1.0 - ((handover - 0.15) / 0.85).coerceIn(0.0, 1.0)), entryHighPass(progress))
        transitionFilters.incoming(TransitionFilterProcessor.OPEN_HZ, entry)
        transitionFilters.outgoing(blendExitLowPass(progress), bassCutoff((handover / 0.85).coerceIn(0.0, 1.0)))
    }

    private fun blendExitLowPass(progress: Float): Float {
        val amount = ((progress - BLEND_EXIT_FROM) / (1.0 - BLEND_EXIT_FROM)).coerceIn(0.0, 1.0)
        return glide(TransitionFilterProcessor.OPEN_HZ.toDouble(), BLEND_EXIT_LOW_PASS_HZ, amount).toFloat()
    }

    private fun bassCutoff(amount: Double): Float =
        glide(TransitionFilterProcessor.OFF_HZ.toDouble(), BASS_SWAP_HZ, amount).toFloat()

    /** Whether this is more than two songs fading past each other. */
    private fun isRealMix(): Boolean = mix?.style?.let {
        it.id != MixStyleId.SEAM && (it.id != MixStyleId.CROSSFADE || incomingCueTimeMs > 0L || incomingPlaybackRate != 1.0)
    } == true

    private fun riseGain(progress: Float): Float = CrossfadeEnvelope.incomingGain(progress)

    private fun fallGain(progress: Float): Float = CrossfadeEnvelope.outgoingGain(progress)

    private companion object {
        const val TAG = "ExhaleCrossfade"

        // The most the two players' volumes add up to during a fade: the equal-power curves with their
        // headroom peak halfway, at about 1.19; a held DJ tail plays at full under a song rising to full.
        val FADE_OVERLAP = ((CrossfadeEnvelope.incomingGain(0.5f) + CrossfadeEnvelope.outgoingGain(0.5f)) *
            CrossfadeEnvelope.headroom(0.5f)).toDouble()
        const val HELD_TAIL_OVERLAP = 2.0

        const val DEFAULT_SMART_FALLBACK_SECONDS = 6.0

        const val BAIL_MS = 120L

        const val TAIL_RING_MS = 8_000L

        const val ARM_LEAD_MS = 4_000L

        val MEASURED_ENOUGH_TO_ENTER_ON = setOf(
            TrackAnalysisState.ANALYSED,
            TrackAnalysisState.REFINING,
        )

        const val ARM_TIMEOUT_MS = 12_000L

        const val BASS_SWAP_HZ = 200.0
        const val BASS_SWAP_AT = 0.7
        const val BASS_SWAP_WIDTH = 0.10
        const val ENTRY_SHAPE = 0.35
        const val BLEND_ENTRY_HIGH_PASS_HZ = 520.0
        const val BLEND_ENTRY_OPEN_BY = 0.45
        const val BLEND_EXIT_FROM = 0.3
        const val BLEND_EXIT_LOW_PASS_HZ = 2_200.0

        const val PLAN_LEAD_SEC = 1.0
        const val SEEK_TOO_LATE_SEC = 10.0
        const val SEEK_GUARD_SEC = 10.5
        const val OWN_JOIN_SEC = 0.3
        const val END_GUARD_MS = 400.0
        const val MIX_GRACE_MS = 10_000L
        const val MAX_EXTRAPOLATION_NANOS = 600_000_000L

        const val LOCK_START_MS = 300L
        const val LOCK_SAMPLES = 5
        const val LOCK_DEADBAND_SEC = 0.008
        const val LOCK_SETTLE_MS = 400L
        const val LOCK_IN_PHASE_MS = 500L
        const val LOCK_UNTIL = 0.9f
        const val NUDGE = 0.03
        const val MAX_NUDGE_MS = 1_500L
        const val MAX_SPEED_UP = 1.12

        const val TEMPO_STEP_PER_BEAT = 0.0075
        const val EASE_DONE = 1e-4
        const val EASE_FALLBACK_STEP_MS = 500L

        const val IDLE_STEP_MS = 250L
        const val DISABLED_STEP_MS = 2_000L
        const val TEMPO_RECOVERY_FROM = 0.8f
        const val TEMPO_UPDATE_MS = 100L
        const val MIN_TEMPO_CHANGE = 0.001f

        const val ARM_STEP_MS = 40L
        const val FADE_STEP_MS = 30L
        const val FADE_GRACE_MS = 2_000L
        const val BAIL_STEP_MS = 15L
    }
}
