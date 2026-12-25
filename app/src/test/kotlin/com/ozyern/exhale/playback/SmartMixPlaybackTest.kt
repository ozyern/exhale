package com.ozyern.exhale.playback

import android.app.Application
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.exoplayer.ExoPlayer
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ozyern.exhale.data.settings.AppSettings
import com.ozyern.exhale.db.InternalDatabase
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.playback.audio.DelayAudioProcessor
import com.ozyern.exhale.playback.audio.DjAmbienceAudioProcessor
import com.ozyern.exhale.playback.audio.DjFilterAudioProcessor
import com.ozyern.exhale.playback.audio.DjTailAudioProcessor
import com.ozyern.exhale.playback.audio.TrackAnalyzerAudioProcessor
import com.ozyern.exhale.playback.dj.DjEngine
import com.ozyern.exhale.playback.smart.BeatMap
import com.ozyern.exhale.playback.smart.CurveWindow
import com.ozyern.exhale.playback.smart.EnergySample
import com.ozyern.exhale.playback.smart.TrackAnalysis
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.lang.reflect.Proxy
import java.time.Duration
import kotlin.math.abs

/** Whole transitions between two stand-in players on a clock of their own. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SmartMixPlaybackTest {
    private val scope = TestScope(StandardTestDispatcher())
    private val songs = HashMap<String, TrackAnalysis>()
    private var active = Deck()
    private var spare = Deck()
    private val first = active
    private var handoffs = 0
    private val database = MusicDatabase(
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), InternalDatabase::class.java).build(),
    )
    private val engine = DjEngine(database, createProbePlayer = { error("nothing to probe") })
    private val controller = CrossfadeController(
        scope = scope,
        active = { active.player },
        standby = { spare.player },
        onHandoff = { _, _, _ -> active = spare.also { spare = active }; handoffs++ },
        analysisFor = { songs[it.mediaId] ?: TrackAnalysis() },
        djEngine = engine,
    )

    /** What the controller uses of a player: a queue, a clock that runs at its speed, and a volume. */
    private inner class Deck {
        var items = listOf<MediaItem>()
        var index = 0
        var position = 0.0
        var volume = 1f
        var play = false
        var state = Player.STATE_IDLE
        var speed: PlaybackParameters = PlaybackParameters.DEFAULT
        var speedChanges = 0
        var startDelayMs = 0L
        val listeners = LinkedHashSet<Player.Listener>()
        val playing get() = play && state == Player.STATE_READY
        val mixer = TransitionFilterProcessor().apply {
            configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
            flush()
        }

        val player: ExoPlayer = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExoPlayer::class.java)) { self, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(self)
                "equals" -> self === args[0]
                "toString" -> "deck"
                "isPlaying" -> playing
                "getPlayWhenReady" -> play
                "setPlayWhenReady" -> { play = args[0] as Boolean; null }
                "getPlaybackState" -> state
                "getRepeatMode" -> Player.REPEAT_MODE_OFF
                "getShuffleModeEnabled", "getSkipSilenceEnabled" -> false
                "hasNextMediaItem" -> index + 1 < items.size
                "getNextMediaItemIndex" -> if (index + 1 < items.size) index + 1 else C.INDEX_UNSET
                "getCurrentMediaItemIndex" -> index
                "getMediaItemCount" -> items.size
                "getMediaItemAt" -> items[args[0] as Int]
                "getCurrentMediaItem" -> items.getOrNull(index)
                "getCurrentTimeline" -> Timeline.EMPTY
                "getDuration" -> if (items.isEmpty()) C.TIME_UNSET else DURATION_MS
                // Reported in steps, as a real player does.
                "getCurrentPosition" -> position.toLong() / 100 * 100
                "getVolume" -> volume
                "setVolume" -> { volume = args[0] as Float; null }
                "getPlaybackParameters" -> speed
                "setPlaybackParameters" -> { if (speed != args[0]) speedChanges++; speed = args[0] as PlaybackParameters; null }
                "setMediaItems" -> {
                    @Suppress("UNCHECKED_CAST")
                    items = args[0] as List<MediaItem>
                    index = args[1] as Int
                    position = (args[2] as Long).toDouble()
                    null
                }
                "removeMediaItems" -> { items = items.filterIndexed { i, _ -> i < args[0] as Int || i >= args[1] as Int }; null }
                "clearMediaItems" -> { items = emptyList(); null }
                "prepare" -> { state = Player.STATE_READY; null }
                "stop" -> { state = Player.STATE_IDLE; play = false; null }
                "addListener" -> { listeners += args[0] as Player.Listener; null }
                "removeListener" -> { listeners -= args[0] as Player.Listener; null }
                "setRepeatMode", "setShuffleModeEnabled", "setSkipSilenceEnabled", "addMediaItems" -> null
                else -> error("not expected: ${method.name}")
            }
        } as ExoPlayer

        fun run(ms: Long) {
            if (!playing) return
            if (startDelayMs > 0) { startDelayMs -= ms; return }
            position += ms * speed.speed
            if (position >= DURATION_MS) {
                position = DURATION_MS.toDouble()
                state = Player.STATE_ENDED
            }
        }
    }

    private fun song(id: String, bpm: Double, sung: Boolean = false) {
        songs[id] = TrackAnalysis(
            status = TrackAnalysis.STATUS_READY, trackId = id, duration = DURATION_MS / 1000.0, bpm = bpm,
            beatInterval = 60 / bpm, beatConfidence = 0.9, firstBeat = 0.5,
            downbeats = generateSequence(0.5) { it + 240 / bpm }.takeWhile { it < DURATION_MS / 1000.0 }.toList(),
            key = "A minor", keyConfidence = 0.9, introEndTime = 16.0, outroStartTime = 216.0, contentEndTime = 239.0,
            energyCurve = List(240) { EnergySample(it.toDouble(), 0.5) },
            vocalWindows = if (sung) listOf(CurveWindow(0.0, 10.0, List(2_400) { 0.6f })) else emptyList(),
        )
    }

    private fun begin(at: Double = 185.0) {
        for (deck in listOf(active, spare)) engine.registerPlayer(
            deck.player, TrackAnalyzerAudioProcessor(onAnalysisReady = {}), DjFilterAudioProcessor(), DjTailAudioProcessor(),
            DelayAudioProcessor(), DjAmbienceAudioProcessor(), deck.mixer,
        )
        AppSettings.smartFadeEnabled.value = true
        active.items = listOf("a", "b", "c").map { MediaItem.Builder().setMediaId(it).build() }
        active.position = at * 1000
        active.state = Player.STATE_READY
        active.play = true
        controller.start()
    }

    private fun play(seconds: Double, each: () -> Unit = {}) {
        repeat((seconds * 1000 / STEP_MS).toInt()) {
            first.run(STEP_MS)
            other().run(STEP_MS)
            ShadowSystemClock.advanceBy(Duration.ofMillis(STEP_MS))
            scope.testScheduler.advanceTimeBy(STEP_MS)
            scope.testScheduler.runCurrent()
            each()
        }
    }

    private fun other() = if (active === first) spare else active

    private fun playUntil(limit: Double = 60.0, done: () -> Boolean) {
        var left = limit
        while (!done()) {
            check(left > 0) { "never happened" }
            play(STEP_MS / 1000.0)
            left -= STEP_MS / 1000.0
        }
    }

    @After
    fun tidy() {
        controller.release()
        AppSettings.crossfadeSeconds.value = 0f
    }

    @Test
    fun aMatchedPairIsBroughtInOnTheBeatAndComesBackToItsOwnTempo() {
        song("a", 120.0)
        song("b", 115.0)
        song("c", 100.0)
        spare.startDelayMs = 70
        begin()
        playUntil { handoffs == 1 }
        val into = active
        val out = spare
        val rate = 120.0 / 115
        assertEquals(rate, into.speed.speed.toDouble(), 1e-3)
        var quietest = 1f
        var apart = 0.0
        val outBeats = BeatMap.of(songs.getValue("a"), true)!!
        val inBeats = BeatMap.of(songs.getValue("b"), false)!!
        val started = out.position
        while (controller.isTransitioning()) {
            play(STEP_MS / 1000.0)
            quietest = minOf(quietest, maxOf(out.volume, into.volume))
            if (controller.isTransitioning() && out.position - started > 6_000) {
                apart = maxOf(apart, abs(BeatMap.phaseError(outBeats, out.position / 1000, inBeats, into.position / 1000, rate) ?: 1.0))
            }
        }
        assertTrue("fell to $quietest", quietest > 0.55f)
        assertTrue("${apart * 1000} ms apart", apart < 0.04)
        assertEquals(1f, into.volume)
        assertEquals(Player.STATE_IDLE, out.state)
        assertEquals("b", into.player.currentMediaItem?.mediaId)
        assertTrue("still stretched", into.speed.speed > 1.03f)
        play(8.0)
        assertEquals(PlaybackParameters.DEFAULT, into.speed)
        assertEquals(1, handoffs)
    }

    @Test
    fun anEchoOutLetsTheSongRingBeforeTheNextOne() {
        song("a", 120.0, sung = true)
        song("b", 90.0, sung = true)
        begin()
        playUntil { controller.isFading() }
        assertEquals(0, handoffs)
        assertFalse(spare.playing)
        val out = active
        playUntil { out.mixer.isEchoing }
        playUntil { handoffs == 1 }
        assertTrue(out.mixer.isEchoing)
        assertTrue(active.playing)
        // Its repeats are carried at full while its own level goes down in its channel.
        assertTrue(out.volume > 0.5f)
        playUntil { !controller.isTransitioning() }
        assertFalse(out.mixer.isEchoing)
        assertEquals(1f, active.volume)
        assertEquals(PlaybackParameters.DEFAULT, active.speed)
    }

    @Test
    fun aPauseHoldsTheMixWhereItIs() {
        song("a", 120.0)
        song("b", 120.0)
        begin()
        playUntil { handoffs == 1 }
        play(4.0)
        active.play = false
        play(1.0)
        val held = active.volume to spare.volume
        play(20.0)
        assertEquals(held, active.volume to spare.volume)
        assertFalse(spare.playing)
        active.play = true
        play(1.0)
        assertTrue(spare.playing)
        playUntil { !controller.isTransitioning() }
        assertEquals(1f, active.volume)
    }

    @Test
    fun aSeekDuringTheMixDropsTheOldSongAtOnce() {
        song("a", 120.0)
        song("b", 120.0)
        begin()
        playUntil { handoffs == 1 }
        play(4.0)
        val spot = Player.PositionInfo(null, 1, active.player.currentMediaItem, null, 1, 90_000, 90_000, C.INDEX_UNSET, C.INDEX_UNSET)
        active.position = 90_000.0
        active.listeners.toList().forEach { it.onPositionDiscontinuity(spot, spot, Player.DISCONTINUITY_REASON_SEEK) }
        play(0.3)
        assertFalse(controller.isTransitioning())
        assertEquals(1f, active.volume)
        assertEquals(Player.STATE_IDLE, spare.state)
    }

    @Test
    fun theListenersOwnTempoAndPitchSurvive() {
        song("a", 120.0)
        song("b", 116.0)
        val chosen = PlaybackParameters(1.25f, 1.1f)
        active.speed = chosen
        begin()
        playUntil { handoffs == 1 }
        assertEquals(1.1f, active.speed.pitch)
        playUntil { !controller.isTransitioning() }
        play(15.0)
        assertEquals(chosen, active.speed)
    }

    @Test
    fun songsThatWereNeverMeasuredStillCrossfade() {
        begin()
        var overlap = false
        playUntil { overlap = overlap || (active.playing && spare.playing); handoffs == 1 && !controller.isTransitioning() }
        assertTrue(overlap)
        assertEquals("b", active.player.currentMediaItem?.mediaId)
        assertEquals(1f, active.volume)
    }

    @Test
    fun theChosenCrossfadeWorksWithTheMixOff() {
        begin(at = 220.0)
        AppSettings.smartFadeEnabled.value = false
        AppSettings.crossfadeSeconds.value = 6f
        playUntil { handoffs == 1 }
        assertTrue("at ${spare.position}", spare.position in 233_500.0..234_600.0)
        playUntil { !controller.isTransitioning() }
        assertEquals(1f, active.volume)
        AppSettings.smartFadeEnabled.value = true
    }

    private companion object {
        const val DURATION_MS = 240_000L
        const val STEP_MS = 10L
    }
}
