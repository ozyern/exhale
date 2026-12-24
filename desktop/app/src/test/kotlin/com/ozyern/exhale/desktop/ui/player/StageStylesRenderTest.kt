/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import com.ozyern.exhale.desktop.lyrics.LyricLine
import com.ozyern.exhale.desktop.lyrics.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The stage's looks drawn offscreen, half way through a word, so each can be looked at without the real window. */
class StageStylesRenderTest {
    private val song = listOf(
        "Under the quiet light we wait",
        "Every word a little closer now",
        "Hold the night until it breaks",
        "And let it carry us away",
    ).mapIndexed { row, text ->
        var at = 2_000L + row * 3_000L
        val words = text.split(' ').mapIndexed { i, word ->
            val start = at
            at += 340L
            LyricWord(if (i < text.split(' ').lastIndex) "$word " else word, start, start + 320L)
        }
        LyricLine(words.first().startMs, text, words, wordSynced = true)
    }

    @Test
    fun linesKeepTheirWords() {
        val lines = SungLine.of(song)
        assertEquals(4, lines.size)
        assertEquals("Every word a little closer now", lines[1].text)
        assertEquals("closer", lines[1].word(4))
        assertEquals(1, SungLine.indexAt(lines, 5_100L))
        assertEquals(2, lines[1].wordAt(5_700L))
        assertTrue(lines[1].sung(2, 5_840L) in 0.4f..0.8f)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun renderStyles() {
        val out = System.getenv("EXHALE_RENDER_DIR") ?: return
        val lines = SungLine.of(song)
        // Line two, its fifth word half sung.
        val now = 2_000L + 3_000L + 4 * 340L + 160L
        StageStyle.entries.filter { it != StageStyle.Tunnel && it != StageStyle.Vinyl }.forEach { style ->
            val pulse = StagePulse().apply {
                seconds = 12f
                level = 0.6f
                energy = 0.7f
                flight = 3f
            }
            val scene = StyleScene(
                lines = lines,
                now = { now },
                pulse = pulse,
                air = Atmosphere(0.7f, 0.6f, 0.6f),
                colors = listOf(Color(0xFFE0773A), Color(0xFF2B4FD8), Color(0xFFF2D64B)),
                title = "Night Setup",
                artist = "The Example",
                unit = 1280f / 1660f,
                still = false,
                lite = false,
                pureBlack = false,
            )
            val stage = ImageComposeScene(1280, 800, Density(1f)) { MaterialTheme { StyledStage(style, scene) } }
            val image = stage.render(0L)
            stage.close()
            File(out, "stage-${style.id.lowercase()}.png").writeBytes(image.encodeToData()!!.bytes)
        }
    }
}
