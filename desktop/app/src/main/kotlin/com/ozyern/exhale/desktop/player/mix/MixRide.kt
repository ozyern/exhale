/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player.mix

import com.ozyern.exhale.playback.smart.TransitionPlan
import com.ozyern.exhale.playback.smart.TransitionStyle
import kotlin.math.pow

/** Where a deck's filters stand: everything above [lowPass] and below [highPass] held back. */
internal data class Tone(val lowPass: Double, val highPass: Double) {
    companion object {
        const val OpenHz = 20_000.0
        const val OffHz = 20.0
        val Open = Tone(OpenHz, OffHz)
    }
}

/** How each deck's filters move through a mix, by its style. The Android app's own curves. */
internal object MixRide {
    private const val FilterEntryHz = 7_000.0
    private const val FilterFloorHz = 300.0
    private const val BassSwapHz = 200.0
    private const val BassSwapWidth = 0.10
    private const val SweepShape = 0.75
    private const val EntryHighPassHz = 1_200.0
    private const val EntryOpenBy = 0.6
    private const val EntryShape = 0.35
    private const val VocalFloorHz = 1_600.0
    private const val VocalHighPassHz = 700.0
    private const val BlendEntryHz = 520.0
    private const val BlendEntryOpenBy = 0.45
    private const val BlendEntryClashHz = 950.0
    private const val BlendEntryClashOpenBy = 0.7
    private const val BlendExitFrom = 0.3
    private const val BlendExitHz = 2_200.0
    private const val BlendExitClashFrom = 0.12
    private const val BlendExitClashHz = 1_100.0

    fun outgoing(plan: TransitionPlan, progress: Double): Tone = when (plan.transitionStyle) {
        TransitionStyle.DJ_FILTER -> {
            val sweep = plan.filterSweep.coerceIn(0.0, 1.0)
            if (sweep <= 0) Tone.Open else Tone(
                glide(glide(Tone.OpenHz, FilterEntryHz, sweep), glide(Tone.OpenHz, FilterFloorHz, sweep), progress.pow(SweepShape)),
                Tone.OffHz,
            )
        }
        TransitionStyle.DJ_BLEND -> if (plan.bassSwap) {
            val clash = plan.vocalOverlap.coerceIn(0.0, 1.0)
            val from = BlendExitFrom + (BlendExitClashFrom - BlendExitFrom) * clash
            Tone(
                glide(Tone.OpenHz, glide(BlendExitHz, BlendExitClashHz, clash), (progress - from) / (1.0 - from)),
                glide(Tone.OffHz, BassSwapHz, handover(plan, progress) / 0.85),
            )
        } else {
            apartOut(plan, progress)
        }
        TransitionStyle.EQUAL_POWER -> apartOut(plan, progress)
        TransitionStyle.GAPLESS -> Tone.Open
    }

    fun incoming(plan: TransitionPlan, progress: Double): Tone = when (plan.transitionStyle) {
        TransitionStyle.DJ_FILTER -> {
            val sweep = plan.filterSweep.coerceIn(0.0, 1.0)
            if (sweep <= 0) Tone.Open else Tone(Tone.OpenHz, entry(progress, sweep, EntryHighPassHz, EntryOpenBy))
        }
        TransitionStyle.DJ_BLEND -> if (plan.bassSwap) {
            val clash = plan.vocalOverlap.coerceIn(0.0, 1.0)
            val bass = glide(Tone.OffHz, BassSwapHz, 1.0 - ((handover(plan, progress) - 0.15) / 0.85).coerceIn(0.0, 1.0))
            val opening = entry(
                progress, 1.0, glide(BlendEntryHz, BlendEntryClashHz, clash),
                BlendEntryOpenBy + (BlendEntryClashOpenBy - BlendEntryOpenBy) * clash,
            )
            Tone(Tone.OpenHz, maxOf(bass, opening))
        } else {
            apartIn(plan, progress)
        }
        TransitionStyle.EQUAL_POWER -> apartIn(plan, progress)
        TransitionStyle.GAPLESS -> Tone.Open
    }

    private fun handover(plan: TransitionPlan, progress: Double): Double =
        ((progress - plan.bassSwapFraction.coerceIn(0.05, 0.95)) / BassSwapWidth * 0.5 + 0.5).coerceIn(0.0, 1.0)

    /** Two voices at once: the one leaving is dulled, the one arriving is thinned until it has the floor. */
    private fun apartOut(plan: TransitionPlan, progress: Double): Tone {
        val amount = plan.vocalOverlap.coerceIn(0.0, 1.0)
        return if (amount <= 0) Tone.Open else Tone(glide(Tone.OpenHz, glide(Tone.OpenHz, VocalFloorHz, amount), progress.pow(SweepShape)), Tone.OffHz)
    }

    private fun apartIn(plan: TransitionPlan, progress: Double): Tone {
        val amount = plan.vocalOverlap.coerceIn(0.0, 1.0)
        return if (amount <= 0) Tone.Open else Tone(Tone.OpenHz, entry(progress, amount, VocalHighPassHz, EntryOpenBy))
    }

    private fun entry(progress: Double, amount: Double, topHz: Double, openBy: Double): Double =
        glide(Tone.OffHz, topHz, amount * (1.0 - progress / openBy).coerceIn(0.0, 1.0).pow(EntryShape))

    private fun glide(from: Double, to: Double, amount: Double): Double = from * (to / from).pow(amount.coerceIn(0.0, 1.0))
}
