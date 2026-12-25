package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.ui.pages.CompactHeader
import com.ozyern.exhale.desktop.ui.pages.fadeUnderHeader
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import org.junit.Test
import org.junit.Assert.assertTrue

class CompactHeaderPreviewTest {
    private val ground = Color(0xFF2B1216)

    private fun page(shown: Float) = ImageComposeScene(1200, 420, Density(1.5f)) {
        MaterialTheme(darkColorScheme(primary = Color(0xFFF2596F))) {
            Box(Modifier.fillMaxSize().background(ground)) {
                Column(Modifier.fillMaxSize().fadeUnderHeader { shown }.padding(start = 32.dp)) {
                    repeat(7) { Text("${it + 1}    a song beneath it", color = Color.White, fontSize = 14.sp, modifier = Modifier.height(44.dp)) }
                }
                CompactHeader("fruitcake", "Sabrina Carpenter", null, { shown }, true, {}, {}, Modifier.padding(start = 32.dp, end = 52.dp))
            }
        }
    }.let { scene -> scene.render(); scene.render(16_000_000L).also { scene.close() } }

    @Test
    fun theTracksAreGoneBeneathIt() {
        val image = page(1f)
        System.getenv("EXHALE_RENDER_DIR")?.let { File(it, "compact-header.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        val pixels = Bitmap.makeFromImage(image)
        // Above the cover there is only the page, and below the fade the tracks are whole again.
        for (y in 0..8) for (x in 0 until 1200) assertTrue(pixels.getColor(x, y) shr 16 and 0xFF <= 0x2B)
        fun brightest(rows: IntRange) = rows.maxOf { y -> (40 until 300).maxOf { x -> pixels.getColor(x, y) and 0xFF } }
        assertTrue(brightest(190..330) > 200)
    }

    @Test
    fun theTracksAreUntouchedWithoutIt() {
        val pixels = Bitmap.makeFromImage(page(0f))
        assertTrue((0 until 60).any { y -> (40 until 300).any { x -> pixels.getColor(x, y) and 0xFF > 200 } })
    }
}
