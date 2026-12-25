/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.lyrics.LyricLine
import com.ozyern.exhale.desktop.lyrics.LyricWord
import com.ozyern.exhale.innertube.models.SongItem
import org.jetbrains.skia.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EspressoVinylTest {
    @Test
    fun theStripSaysOnlyWhatIsKnown() {
        assertEquals("33⅓ RPM", catalogueLine(null, null, null, null))
        assertEquals("33⅓ RPM · STEREO · FLAC 24-bit / 96 kHz", catalogueLine(2, "flac", 24, 96_000))
        assertEquals("33⅓ RPM · STEREO · AAC 44.1 kHz", catalogueLine(2, "AAC", null, 44_100))
        assertEquals("33⅓ RPM · MONO · OPUS", catalogueLine(1, "OPUS", null, null))
        assertEquals("33⅓ RPM · 6 CHANNELS · EAC3 48 kHz", catalogueLine(6, "EAC3", null, 48_000))
    }

    @Test
    fun eachThemeHasItsOwnMetal() {
        assertEquals(SilverFinish, Settings(theme = "default", accent = "default").vinylFinish())
        assertEquals(EspressoFinish, Settings(theme = "default", accent = "coffee").vinylFinish())
        assertEquals(FruitcakeFinish, Settings(theme = "fruitcake").vinylFinish())
        assertEquals(DoomsdayFinish, Settings(theme = "doomsday").vinylFinish())
    }

    @Test
    fun theRecordComesUpToSpeedAndRunsDown() {
        val platter = Platter()
        var now = 1_000_000_000L
        fun run(ms: Int, spinning: Boolean) = repeat(ms / 10) { now += 10_000_000L; platter.step(now, spinning) }
        run(200, spinning = true)
        assertTrue("${platter.speed}", platter.speed in 0.2f..0.6f)
        run(3_000, spinning = true)
        assertEquals(1f, platter.speed, 0.01f)
        val turning = platter.angle.floatValue
        run(300, spinning = false)
        assertTrue("${platter.speed}", platter.speed in 0.5f..0.9f)
        assertTrue(platter.angle.floatValue != turning)
        run(6_000, spinning = false)
        assertTrue(!platter.moving)
    }

    @Test
    fun theArmRidesInward() {
        val starts = ArmGeometry.playing(0f)
        val ends = ArmGeometry.playing(1f)
        assertTrue(starts > ArmGeometry.REST_DEGREES)
        assertTrue(ends > starts)
    }

    @Test
    fun pressingsAreThere() {
        val artist = listOf("Sabrina Carpenter")
        listOf(pressingFor("Espresso", artist, null), pressingFor("Tears (Official Video)", artist, null), pressingFor("Juno", artist, "Short n' Sweet")).forEach {
            assertNotNull(it, it?.let { name -> javaClass.getResource("/vinyl/$name.webp") })
        }
        assertNull(pressingFor("Espresso", listOf("Someone Else"), null))
        listOf("A Nonsense Christmas", "buy me presents", "santa doesn\u2019t know you like i do (Lyric Video)", "cindy lou who", "is it new years yet?", "white xmas").forEach {
            assertEquals("fruitcake_vinyl", pressingFor(it, artist, null))
        }
        assertEquals("fruitcake_vinyl", pressingFor("Another Song", artist, "fruitcake"))
        assertNotNull(javaClass.getResource("/vinyl/fruitcake_vinyl.webp"))
    }

    @Test
    fun aPrintIsClearOutsideTheRecord() {
        val print = VinylPrints.record(256, Density(1f), EspressoFinish, null, null)
        val pixels = Bitmap.makeFromImage(print)
        assertEquals(0, pixels.getColor(2, 2) ushr 24)
        assertEquals(255, pixels.getColor(130, 20) ushr 24)
        val sheen = Bitmap.makeFromImage(VinylPrints.sheen(256, Density(1f), EspressoFinish))
        assertEquals(0, sheen.getColor(130, 130) ushr 24)
        assertTrue((0 until 260).any { sheen.getColor(it, it) ushr 24 > 20 })
    }

    @Test
    fun paperIsOpaqueAndDark() {
        val sheet = Bitmap.makeFromImage(paper(Size(640f, 400f), Color(0xFF7A4B2A)))
        for (x in listOf(0, 320, 639)) for (y in listOf(0, 200, 399)) {
            val c = sheet.getColor(x, y)
            assertEquals(255, c ushr 24)
            assertTrue((c shr 16 and 0xFF) < 70)
        }
    }

    /** With EXHALE_RENDER_DIR set, the deck and its notes as pictures to look at. */
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun renderDeck() {
        val out = System.getenv("EXHALE_RENDER_DIR") ?: return
        val song = SongItem(id = "deck", title = "Night Setup", artists = emptyList(), thumbnail = "")
        val lines = NoteLine.of(
            listOf("Under the quiet light we wait", "Every word a little closer now, and nobody in a hurry (closer now)", "Hold the night until it breaks", "And let it carry us away").mapIndexed { row, text ->
                val words = text.split(' ')
                LyricLine(2_000L + row * 4_000L, text, words.mapIndexed { i, w -> LyricWord(if (i < words.lastIndex) "$w " else w, 2_000L + row * 4_000L + i * 300L, 2_290L + row * 4_000L + i * 300L) }, true)
            },
        )
        for ((name, finish, playing, black) in listOf(
            Look("espresso", EspressoFinish, true, false), Look("fruitcake", FruitcakeFinish, true, false),
            Look("doomsday", DoomsdayFinish, false, false), Look("black", SilverFinish, true, true),
        )) {
            val scene = ImageComposeScene(1660, 900, Density(1f)) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize()) {
                        LinerPaper(Color(0xFF7A4B2A), black)
                        Row(Modifier.fillMaxSize().padding(60.dp)) {
                            VinylTurntable(song, 0, { 0.4f }, playing, true, false, finish, { finish.accent.copy(alpha = if (black) 0f else 0.5f) }, Modifier.weight(1f).fillMaxSize())
                            Box(Modifier.weight(1f).fillMaxSize()) {
                                LinerNotes(lines, true, { 8_100L }, 40f, false, {}, Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
            var at = 0L
            repeat(160) {
                scene.render(at).close()
                at += 16_000_000L
                Thread.sleep(8)
            }
            File(out, "deck-$name.png").writeBytes(scene.render(at).encodeToData()!!.bytes)
            scene.close()
        }
    }

    private data class Look(val name: String, val finish: VinylFinish, val playing: Boolean, val black: Boolean)
}
