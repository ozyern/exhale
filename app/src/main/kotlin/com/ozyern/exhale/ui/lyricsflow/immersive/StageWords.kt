/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.lyricsflow.immersive

import android.graphics.Path
import androidx.core.graphics.PathParser
import com.ozyern.exhale.ui.lyricsflow.LyricLine

/** One word on its way down the stage: when it is sung, which side it comes in from, and the picture it carries. */
internal class StageWord(val text: String, val startMs: Long, val endMs: Long, val side: Int, val slanted: Boolean, val icon: Path?)

/**
 * The song as a queue of words in depth, and where the camera is along it. Position 3.0 is the fourth word
 * square in front of the camera; words ahead are small and high, words behind have gone past.
 */
internal class WordTunnel(val words: List<StageWord>) {
    /** The word in front of the listener at [ms], or -1 before the first. */
    fun indexAt(ms: Long): Int {
        var low = 0
        var high = words.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (words[mid].startMs - Lead <= ms) low = mid + 1 else high = mid - 1
        }
        return high
    }

    /** The camera's place along the queue at [ms]: it runs to each word as it is sung, then eases in on it. */
    fun cameraAt(ms: Long): Float {
        val i = indexAt(ms)
        if (i < 0) return -1f
        val word = words[i]
        val began = word.startMs - Lead
        // It has to have arrived before the next word sets off, or that one would start with a jump.
        val room = (words.getOrNull(i + 1)?.startMs ?: Long.MAX_VALUE) - word.startMs
        val travel = minOf(room, Travel).toFloat()
        val x = ((ms - began) / travel).coerceIn(0f, 1f)
        val eased = x * x * (3f - 2f * x)
        val from = if (i == 0) -1f else i - 1 + creep(i - 1, began)
        return from + (i + creep(i, ms) - from) * eased
    }

    private fun creep(i: Int, ms: Long): Float = ((ms - words[i].startMs) / 2_400f).coerceIn(0f, 1f) * 0.07f

    /** How present the word in front still is: through a long break it lets go rather than hanging there. */
    fun holdAt(i: Int, ms: Long): Float {
        val word = words.getOrNull(i) ?: return 0f
        val next = words.getOrNull(i + 1)?.startMs ?: Long.MAX_VALUE
        if (next - word.endMs < 2_500) return 1f
        return 1f - ((ms - word.endMs - 900) / 600f).coerceIn(0f, 1f)
    }

    companion object {
        const val Lead = 130L
        private const val Travel = 330L

        fun of(lines: List<LyricLine>, picture: (String) -> Path? = WordPictures::of): WordTunnel {
            val out = ArrayList<StageWord>()
            lines.filter { !it.isGap }.forEachIndexed { row, line ->
                for (sung in line.words) {
                    val word = sung.text.trim().trim('(', ')', '[', ']').trim()
                    if (word.isEmpty()) continue
                    // Some sources overlap a line's last word with the next line's first.
                    val at = maxOf(sung.startMs, (out.lastOrNull()?.startMs ?: -1L) + 60L)
                    out += StageWord(word, at, maxOf(sung.endMs, at + 60L), if (out.size % 2 == 0) -1 else 1, row % 3 == 2, picture(word))
                }
            }
            return WordTunnel(out)
        }
    }
}

/** The few words worth a picture beside them, each drawn in a 24-unit square. */
internal object WordPictures {
    private val trophy = shape("M19,5h-2V3H7v2H5C3.9,5 3,5.9 3,7v1c0,2.55 1.92,4.63 4.39,4.94 0.63,1.5 1.98,2.63 3.61,2.96V19H7v2h10v-2h-4v-3.1c1.63,-0.33 2.98,-1.46 3.61,-2.96C19.08,12.63 21,10.55 21,8V7C21,5.9 20.1,5 19,5zM5,8V7h2v3.82C5.84,10.4 5,9.3 5,8zM19,8c0,1.3 -0.84,2.4 -2,2.82V7h2V8z")
    private val moon = shape("M12,3c-4.97,0 -9,4.03 -9,9s4.03,9 9,9 9,-4.03 9,-9c0,-0.46 -0.04,-0.92 -0.1,-1.36 -0.98,1.37 -2.58,2.26 -4.4,2.26 -2.98,0 -5.4,-2.42 -5.4,-5.4 0,-1.81 0.89,-3.42 2.26,-4.4C12.92,3.04 12.46,3 12,3z")
    private val heart = shape("M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z")
    private val house = shape("M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z")
    private val up = shape("M4,12l1.41,1.41L11,7.83V20h2V7.83l5.58,5.59L20,12l-8,-8 -8,8z")
    private val down = shape("M20,12l-1.41,-1.41L13,16.17V4h-2v12.17l-5.58,-5.59L4,12l8,8 8,-8z")
    private val flame = shape("M13.5,0.67s0.74,2.65 0.74,4.8c0,2.06 -1.35,3.73 -3.41,3.73 -2.07,0 -3.63,-1.67 -3.63,-3.73l0.03,-0.36C5.21,7.51 4,10.62 4,14c0,4.42 3.58,8 8,8s8,-3.58 8,-8C20,8.61 17.41,3.8 13.5,0.67z")
    private val bolt = shape("M7,2v11h3v9l7,-12h-4l4,-8z")
    private val eye = shape("M12,4.5C7,4.5 2.73,7.61 1,12c1.73,4.39 6,7.5 11,7.5s9.27,-3.11 11,-7.5c-1.73,-4.39 -6,-7.5 -11,-7.5zM12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5 5,2.24 5,5 -2.24,5 -5,5zM12,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3 3,-1.34 3,-3 -1.34,-3 -3,-3z")
    private val drop = shape("M12,2c-5.33,4.55 -8,8.48 -8,11.8 0,4.98 3.8,8.2 8,8.2s8,-3.22 8,-8.2c0,-3.32 -2.67,-7.25 -8,-11.8z")
    private val car = shape("M18.92,6.01C18.72,5.42 18.16,5 17.5,5h-11c-0.66,0 -1.21,0.42 -1.42,1.01L3,12v8c0,0.55 0.45,1 1,1h1c0.55,0 1,-0.45 1,-1v-1h12v1c0,0.55 0.45,1 1,1h1c0.55,0 1,-0.45 1,-1v-8l-2.08,-5.99zM6.5,16c-0.83,0 -1.5,-0.67 -1.5,-1.5S5.67,13 6.5,13s1.5,0.67 1.5,1.5S7.33,16 6.5,16zM17.5,16c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5zM5,11l1.5,-4.5h11L19,11L5,11z")
    private val sun = shape("M6.76,4.84l-1.8,-1.79 -1.41,1.41 1.79,1.79 1.42,-1.41zM4,10.5L1,10.5v2h3v-2zM13,0.55h-2L11,3.5h2L13,0.55zM20.45,4.46l-1.41,-1.41 -1.79,1.79 1.41,1.41 1.79,-1.79zM17.24,18.16l1.79,1.8 1.41,-1.41 -1.8,-1.79 -1.4,1.4zM20,10.5v2h3v-2h-3zM12,5.5c-3.31,0 -6,2.69 -6,6s2.69,6 6,6 6,-2.69 6,-6 -2.69,-6 -6,-6zM11,22.45h2L13,19.5h-2v2.95zM3.55,18.54l1.41,1.41 1.79,-1.8 -1.41,-1.41 -1.79,1.8z")
    private val mind = shape("M13,3C9.25,3 6.2,5.94 6.02,9.64L4.1,12.2C3.85,12.53 4.09,13 4.5,13H6v3c0,1.1 0.9,2 2,2h1v3h7v-4.68c2.36,-1.12 4,-3.53 4,-6.32C20,6.13 16.87,3 13,3z")
    private val clock = shape("M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM16.2,16.2L11,13V7h1.5v5.2l4.5,2.7 -0.8,1.3z")
    private val dress = shape("M8,2h1.8c0.1,1.6 0.9,2.6 2.2,2.6s2.1,-1 2.2,-2.6H16v4.6L14.6,10 20,20.2c-2.3,1.2 -5,1.8 -8,1.8s-5.7,-0.6 -8,-1.8L9.4,10 8,6.6z")
    private val star = shape("M19,9l1.25,-2.75L23,5l-2.75,-1.25L19,1l-1.25,2.75L15,5l2.75,1.25L19,9zM11.5,9.5L9,4L6.5,9.5L1,12l5.5,2.5L9,20l2.5,-5.5L17,12L11.5,9.5zM19,15l-1.25,2.75L15,19l2.75,1.25L19,23l1.25,-2.75L23,19l-2.75,-1.25L19,15z")
    private val note = shape("M12,3v10.55c-0.59,-0.34 -1.27,-0.55 -2,-0.55 -2.21,0 -4,1.79 -4,4s1.79,4 4,4 4,-1.79 4,-4V7h4V3h-6z")

    private val pictures: Map<String, Lazy<Path>> = buildMap {
        fun put(picture: Lazy<Path>, vararg words: String) = words.forEach { put(it, picture) }
        put(trophy, "won", "win", "wins", "winner", "winning", "champion", "champions", "trophy", "crown")
        put(dress, "dress", "dresses", "gown")
        put(mind, "think", "thinks", "thinking", "thinkin", "thought", "mind", "brain", "dream", "dreams", "dreaming", "dreamin")
        put(up, "up", "high", "higher", "rise", "rising", "sky")
        put(down, "down", "fall", "falls", "falling", "fallin", "low", "lower")
        put(house, "home", "house")
        put(moon, "night", "nights", "tonight", "midnight", "moon", "moonlight", "goodnight")
        put(heart, "love", "loves", "loved", "lover", "lovin", "loving", "heart", "hearts", "amor")
        put(flame, "fire", "burn", "burns", "burning", "burnin", "flame", "flames")
        put(clock, "time", "times", "clock", "wait", "waiting", "waitin")
        put(star, "star", "stars", "starboy", "superstar", "shine", "shining", "shinin", "light", "lights")
        put(eye, "eye", "eyes", "look", "looking", "lookin", "see", "watch", "watching")
        put(note, "music", "song", "songs", "melody", "dance", "dancing", "dancin", "sing", "singing")
        put(drop, "rain", "cry", "crying", "cryin", "tear", "tears", "water")
        put(bolt, "lightning", "thunder", "electric")
        put(car, "car", "drive", "driving", "ride")
        put(sun, "sun", "sunlight", "sunshine", "morning", "summer")
    }

    fun of(word: String): Path? = pictures[word.lowercase().trim { !it.isLetter() }]?.value

    private fun shape(data: String): Lazy<Path> = lazy { PathParser.createPathFromPathData(data).apply { fillType = Path.FillType.EVEN_ODD } }
}
