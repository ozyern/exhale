package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.desktop.ui.player.GlassTrack
import com.ozyern.exhale.desktop.ui.shell.DockProgress
import java.io.File
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class CoverInkTest {
    private val covers = listOf(
        listOf(Color(0xFF7A1F5C), Color(0xFFE0562B), Color(0xFFF2C14E)),
        listOf(Color(0xFF10204A), Color(0xFF1B8A8F)),
        listOf(Color(0xFF5A0A12)),
    )

    @Test
    fun everyStopCanBeSeen() {
        for (cover in covers) {
            assertTrue(lineColors(cover, onDark = true)!!.all { it.luminance() >= 0.26f })
            assertTrue(lineColors(cover, onDark = false)!!.all { it.luminance() <= 0.27f })
            assertEquals(3, lineColors(cover, onDark = true)!!.size)
        }
        assertNull(lineColors(emptyList(), onDark = true))
    }

    @Test
    fun draws() {
        val scene = ImageComposeScene(720, 400, Density(2f)) {
            Column(Modifier.fillMaxSize().background(Color(0xFF15161A)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((i, cover) in covers.withIndex()) {
                    val ink = CoverInk(lineColors(cover, true)!!.map { mutableStateOf(it) })
                    GlassTrack(0.9f - i * 0.25f, {}, Modifier.fillMaxWidth(), ink = ink)
                    DockProgress({ 0.9f - i * 0.25f }, 200.0, {}, Modifier.fillMaxWidth(), ink = ink)
                }
            }
        }
        val png = scene.render().encodeToData()!!.bytes
        scene.close()
        System.getenv("EXHALE_RENDER_DIR")?.let { File(it, "cover-ink.png").writeBytes(png) }
    }
}
