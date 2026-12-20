/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.phoneconnect

import com.ozyern.exhale.connect.ConnectAction
import com.ozyern.exhale.playback.audio.bitperfect.DacVolume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The volume of wherever the sound really is, when that is not the phone's own media volume: the paired
 * PC's while it plays in the phone's player, or a DAC's under direct USB output. [level] is null the rest
 * of the time, and every caller uses the system volume then. Main thread only.
 */
internal object OutputVolume {
    private const val PcSteps = 20
    private const val SendEveryMs = 60L

    /** How long an asked-for level stands against the PC's older reports, still on their way here. */
    private const val HoldMs = 900L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val asked = MutableStateFlow<Float?>(null)
    private var sending: Job? = null
    private var holding: Job? = null

    val level: StateFlow<Float?> = combine(PcMirror.device, PhoneConnect.pc, asked, DacVolume.level) { device, pc, wanted, dac ->
        if (device != null && pc?.track != null) wanted ?: (pc.volume / 100f).coerceIn(0f, 1f) else dac
    }.stateIn(scope, SharingStarted.Eagerly, DacVolume.level.value)

    fun set(fraction: Float) {
        if (PcMirror.remote == null) return DacVolume.set(fraction)
        asked.value = fraction.coerceIn(0f, 1f)
        // A drag asks far more often than is worth sending; the last of it always goes.
        if (sending?.isActive != true) {
            sending = scope.launch {
                var sent: Int? = null
                while (true) {
                    val percent = asked.value?.let { (it * 100).roundToInt() } ?: break
                    if (percent == sent) break
                    PhoneConnect.commandPc(ConnectAction.VOLUME, percent.toLong())
                    sent = percent
                    delay(SendEveryMs)
                }
            }
        }
        holding?.cancel()
        holding = scope.launch {
            delay(HoldMs)
            asked.value = null
        }
    }

    /** One press of a volume key. False when it was already at that end. */
    fun step(direction: Int): Boolean {
        if (PcMirror.remote == null) return DacVolume.step(direction)
        val current = level.value ?: return false
        val next = ((current * PcSteps).roundToInt() + direction).coerceIn(0, PcSteps).toFloat() / PcSteps
        if (next == current) return false
        set(next)
        return true
    }
}
