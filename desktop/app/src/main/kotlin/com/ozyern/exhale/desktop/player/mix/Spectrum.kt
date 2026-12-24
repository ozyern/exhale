/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player.mix

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** An in-place radix-2 transform of one fixed power-of-two [size], its tables worked out once. */
internal class Fft(private val size: Int) {
    private val cosines = DoubleArray(size / 2) { cos(2.0 * PI * it / size) }
    private val sines = DoubleArray(size / 2) { -sin(2.0 * PI * it / size) }
    private val swaps = IntArray(size).also { table ->
        var swapped = 0
        for (index in 1 until size) {
            var bit = size shr 1
            while (swapped and bit != 0) {
                swapped = swapped xor bit
                bit = bit shr 1
            }
            swapped = swapped xor bit
            table[index] = swapped
        }
    }

    fun run(re: DoubleArray, im: DoubleArray) {
        for (index in 1 until size) {
            val other = swaps[index]
            if (index < other) {
                val r = re[index]; re[index] = re[other]; re[other] = r
                val i = im[index]; im[index] = im[other]; im[other] = i
            }
        }
        var length = 2
        while (length <= size) {
            val half = length / 2
            val stride = size / length
            var start = 0
            while (start < size) {
                for (offset in 0 until half) {
                    val c = cosines[offset * stride]
                    val s = sines[offset * stride]
                    val a = start + offset
                    val b = a + half
                    val oddRe = re[b] * c - im[b] * s
                    val oddIm = re[b] * s + im[b] * c
                    re[b] = re[a] - oddRe
                    im[b] = im[a] - oddIm
                    re[a] += oddRe
                    im[a] += oddIm
                }
                start += length
            }
            length = length shl 1
        }
    }
}
