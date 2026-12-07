/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.theme

import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.ozyern.exhale.BuildConfig
import com.ozyern.exhale.constants.HapticsEnabledKey
import com.ozyern.exhale.utils.rememberPreference

/**
 * The app's haptic vocabulary. Every pattern is short (under ~65 ms) and built from the
 * platform's own primitives where the phone supports them.
 */
enum class OHaptic {
    /** The lightest, shortest pulse: a tab boundary crossed while dragging. */
    Tick,

    /** A plain button press. */
    Tap,

    /** A firmer single beat: something has landed (a tab, a choice). */
    Select,

    /** Rising pair: a switch turned on. */
    ToggleOn,

    /** Falling pair: a switch turned off. */
    ToggleOff,

    /** Accelerating triplet: next track. */
    SkipNext,

    /** The same triplet reversed: previous track. */
    SkipPrevious,

    /** A swell: playback resumes. */
    Resume,

    /** A release: playback pauses. */
    Pause,

    /** A short climb: the mini player opens into the full player. */
    Expand,
}

/**
 * Plays [OHaptic]s on the vibrator.
 *
 * - API 30+ with the primitives supported: a [VibrationEffect.Composition] per pattern
 *   (PRIMITIVE_TICK, PRIMITIVE_LOW_TICK on 31+, PRIMITIVE_CLICK), its gaps trimmed so the whole
 *   pattern stays under [MaxPatternMs] on this phone's primitive durations.
 * - Otherwise: one [HapticFeedbackConstants] effect on the view (CLOCK_TICK, CONFIRM, TOGGLE_ON…).
 *
 * Silent when [enabled] is false: the app's Haptic feedback switch is off, or the system's
 * "Touch feedback" setting is.
 */
class OHaptics internal constructor(
    private val vibrator: Vibrator?,
    private val view: View?,
    private val enabled: () -> Boolean,
) {
    private val composition: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vibrator?.hasVibrator() == true &&
            Primitives.supported(vibrator)

    fun play(haptic: OHaptic) {
        if (!enabled()) {
            debugLog(haptic, "muted")
            return
        }
        if (composition && vibrator != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            vibrator.vibrate(Primitives.compose(vibrator, beatsOf(haptic)))
            debugLog(haptic, "composition")
            return
        }
        val v = view
        if (v != null) {
            v.performHapticFeedback(fallbackOf(haptic))
            debugLog(haptic, "view-constant")
        }
    }

    private fun debugLog(haptic: OHaptic, path: String) {
        // Debug builds, or any build after `adb shell setprop log.tag.OHaptics INFO`.
        if (BuildConfig.DEBUG || Log.isLoggable("OHaptics", Log.INFO)) Log.i("OHaptics", "t=${SystemClock.uptimeMillis()} haptic=$haptic path=$path")
    }

    /** One primitive and the pause before it. */
    internal class Beat(val kind: Kind, val scale: Float, val gapMs: Int) {
        enum class Kind { Tick, LowTick, Click }
    }

    internal companion object {
        /** The longest a pattern may run, start to end. */
        const val MaxPatternMs = 65

        fun beatsOf(haptic: OHaptic): List<Beat> = when (haptic) {
            OHaptic.Tick -> listOf(Beat(Beat.Kind.Tick, 0.3f, 0))
            OHaptic.Tap -> listOf(Beat(Beat.Kind.Click, 0.45f, 0))
            OHaptic.Select -> listOf(Beat(Beat.Kind.Click, 0.8f, 0))
            OHaptic.ToggleOn -> listOf(Beat(Beat.Kind.Tick, 0.35f, 0), Beat(Beat.Kind.Click, 0.85f, 20))
            OHaptic.ToggleOff -> listOf(Beat(Beat.Kind.Click, 0.7f, 0), Beat(Beat.Kind.Tick, 0.3f, 20))
            OHaptic.SkipNext -> listOf(
                Beat(Beat.Kind.Tick, 0.3f, 0),
                Beat(Beat.Kind.Tick, 0.5f, 16),
                Beat(Beat.Kind.Click, 0.7f, 10),
            )
            OHaptic.SkipPrevious -> listOf(
                Beat(Beat.Kind.Click, 0.7f, 0),
                Beat(Beat.Kind.Tick, 0.5f, 10),
                Beat(Beat.Kind.Tick, 0.3f, 16),
            )
            OHaptic.Resume -> listOf(Beat(Beat.Kind.LowTick, 0.4f, 0), Beat(Beat.Kind.Click, 0.85f, 24))
            OHaptic.Pause -> listOf(Beat(Beat.Kind.Click, 0.85f, 0), Beat(Beat.Kind.LowTick, 0.35f, 24))
            OHaptic.Expand -> listOf(
                Beat(Beat.Kind.Tick, 0.3f, 0),
                Beat(Beat.Kind.Tick, 0.45f, 12),
                Beat(Beat.Kind.Click, 0.65f, 12),
            )
        }

        fun fallbackOf(haptic: OHaptic): Int = when (haptic) {
            OHaptic.Tick -> HapticFeedbackConstants.CLOCK_TICK
            OHaptic.Tap -> HapticFeedbackConstants.VIRTUAL_KEY
            OHaptic.Select, OHaptic.Resume, OHaptic.SkipNext, OHaptic.SkipPrevious, OHaptic.Expand ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            OHaptic.ToggleOn ->
                if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_ON
                else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
                else HapticFeedbackConstants.VIRTUAL_KEY
            OHaptic.ToggleOff ->
                if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
            OHaptic.Pause -> HapticFeedbackConstants.CLOCK_TICK
        }
    }

    /** Everything that touches [VibrationEffect.Composition], kept apart for the API checks. */
    @RequiresApi(Build.VERSION_CODES.R)
    private object Primitives {
        fun supported(vibrator: Vibrator): Boolean = vibrator.areAllPrimitivesSupported(
            VibrationEffect.Composition.PRIMITIVE_TICK,
            VibrationEffect.Composition.PRIMITIVE_CLICK,
        )

        fun compose(vibrator: Vibrator, beats: List<Beat>): VibrationEffect {
            val ids = beats.map { primitive(vibrator, it.kind) }
            val gaps = trimmedGaps(vibrator, beats, ids)
            var c = VibrationEffect.startComposition()
            beats.forEachIndexed { i, beat -> c = c.addPrimitive(ids[i], beat.scale, gaps[i]) }
            return c.compose()
        }

        private fun primitive(vibrator: Vibrator, kind: Beat.Kind): Int = when (kind) {
            Beat.Kind.Tick -> VibrationEffect.Composition.PRIMITIVE_TICK
            Beat.Kind.Click -> VibrationEffect.Composition.PRIMITIVE_CLICK
            Beat.Kind.LowTick ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
                ) VibrationEffect.Composition.PRIMITIVE_LOW_TICK else VibrationEffect.Composition.PRIMITIVE_TICK
        }

        /** The gaps, shrunk in proportion where this phone's primitives would run the pattern past [MaxPatternMs]. */
        private fun trimmedGaps(vibrator: Vibrator, beats: List<Beat>, ids: List<Int>): IntArray {
            val gaps = IntArray(beats.size) { beats[it].gapMs }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return gaps
            val durations = vibrator.getPrimitiveDurations(*ids.toIntArray())
            val pulses = durations.sum()
            val gapTotal = gaps.sum()
            if (pulses + gapTotal <= MaxPatternMs || gapTotal == 0) return gaps
            val room = (MaxPatternMs - pulses).coerceAtLeast(0)
            for (i in gaps.indices) gaps[i] = gaps[i] * room / gapTotal
            return gaps
        }
    }
}

/** The app's [OHaptics]; provided at the theme root. */
val LocalOHaptics = staticCompositionLocalOf<OHaptics> { OHaptics(null, null) { false } }

/**
 * [OHaptics] for this screen: the app's Haptic feedback switch and the system's Touch feedback
 * setting are both followed live.
 */
@Composable
fun rememberOHaptics(): OHaptics {
    val context = LocalContext.current
    val view = LocalView.current
    val (appEnabled) = rememberPreference(HapticsEnabledKey, defaultValue = true)
    val appEnabledState = rememberUpdatedState(appEnabled)
    val system = remember(context) { SystemTouchFeedback(context) }
    DisposableEffect(system) {
        system.register()
        onDispose { system.unregister() }
    }
    return remember(context, view, system) {
        OHaptics(context.vibrator(), view) { appEnabledState.value && system.enabled }
    }
}

/** Compose's [HapticFeedback] on [OHaptics], so `LocalHapticFeedback` callers follow the same switches. */
class OHapticFeedback(private val haptics: OHaptics) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        haptics.play(
            when (hapticFeedbackType) {
                HapticFeedbackType.LongPress, HapticFeedbackType.Confirm, HapticFeedbackType.Reject -> OHaptic.Select
                HapticFeedbackType.ToggleOn -> OHaptic.ToggleOn
                HapticFeedbackType.ToggleOff -> OHaptic.ToggleOff
                HapticFeedbackType.TextHandleMove, HapticFeedbackType.SegmentTick,
                HapticFeedbackType.SegmentFrequentTick, HapticFeedbackType.GestureThresholdActivate -> OHaptic.Tick
                else -> OHaptic.Tap
            },
        )
    }
}

/** The system "Touch feedback" (haptic feedback) setting, watched live. */
private class SystemTouchFeedback(private val context: Context) {
    @Volatile
    var enabled: Boolean = read()
        private set

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            enabled = read()
        }
    }

    private fun read(): Boolean = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
    }.getOrDefault(true)

    fun register() {
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.HAPTIC_FEEDBACK_ENABLED), false, observer,
            )
        }
        enabled = read()
    }

    fun unregister() {
        runCatching { context.contentResolver.unregisterContentObserver(observer) }
    }
}

internal fun Context.vibrator(): Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
