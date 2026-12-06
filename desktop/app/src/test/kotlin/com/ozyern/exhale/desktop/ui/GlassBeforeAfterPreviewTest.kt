/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import com.ozyern.exhale.desktop.ui.glass.liquidGlass
import com.ozyern.exhale.desktop.ui.glass.menuGlass
import com.ozyern.exhale.designsystem.glass.GlassRole
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Before/after of the glass material over a bright and a dark cover: the "..." menu, a bottom
 * pill and the star/... discs. "Before" is the old recipe, inlined (82% charcoal over an opaque
 * #2C2C2E frost, 8dp blur, flat 12% white pills, flat discs); "after" is the shared GlassMaterial.
 *
 * Renders only when EXHALE_RENDER_DIR names an output folder.
 */
class GlassBeforeAfterPreviewTest {
    private class Cover(val name: String, val top: Color, val bottom: Color, val blobs: List<Color>)

    private val covers = listOf(
        Cover("bright", Color(0xFFF7E7B8), Color(0xFFF2A7B5), listOf(Color(0xFFFFFFFF), Color(0xFFFFD36B), Color(0xFF8FD3FF))),
        Cover("dark", Color(0xFF1B1530), Color(0xFF0B2A3A), listOf(Color(0xFF5B3FA8), Color(0xFF1E6F8F), Color(0xFFB0306A))),
    )

    @Test
    fun render() {
        val out = System.getenv("EXHALE_RENDER_DIR")
        assumeTrue(out != null)
        val dir = File(out!!).apply { mkdirs() }
        for (cover in covers) {
            for (after in listOf(false, true)) {
                val scene = ImageComposeScene(393 * 3, 560 * 3, Density(3f)) { Page(cover, after) }
                repeat(3) { scene.render(it * 16_000_000L) }
                val name = "glass-${cover.name}-${if (after) "after" else "before"}.png"
                File(dir, name).writeBytes(scene.render(4 * 16_000_000L).encodeToData()!!.bytes)
                scene.close()
            }
        }
    }

    @Composable
    private fun Page(cover: Cover, after: Boolean) {
        val backdrop = rememberLayerBackdrop()
        Box(Modifier.fillMaxSize()) {
            // Everything that is not glass: the cover, title, artist, seek bar and times.
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) { CoverAndText(cover) }
            // The glass, above the recording.
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Spacer(Modifier.height(96.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Menu(backdrop, cover, after)
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Disc(backdrop, cover, after, "★")
                    Disc(backdrop, cover, after, "···")
                    Spacer(Modifier.weight(1f))
                    Pill(backdrop, cover, after)
                }
                Spacer(Modifier.height(24.dp))
            }
            Text(
                if (after) "AFTER" else "BEFORE",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(12.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }

    @Composable
    private fun CoverAndText(cover: Cover) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(cover.top, cover.bottom)))
            cover.blobs.forEachIndexed { i, c ->
                drawCircle(
                    Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), center = Offset(size.width * (0.2f + 0.3f * i), size.height * (0.25f + 0.2f * i)), radius = size.width * 0.35f),
                    radius = size.width * 0.35f,
                    center = Offset(size.width * (0.2f + 0.3f * i), size.height * (0.25f + 0.2f * i)),
                )
            }
        }
        val ink = if (cover.name == "bright") Color(0xFF2A1A10) else Color.White
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(150.dp))
            Text("Midnight Avenue", color = ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("The Example Band", color = ink.copy(alpha = 0.7f), fontSize = 20.sp)
            Spacer(Modifier.height(24.dp))
            Text("and the city hums along", color = ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(140.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(ink.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth(0.42f).height(6.dp).clip(CircleShape).background(ink))
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Text("1:24", color = ink.copy(alpha = 0.7f), fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Text("-2:09", color = ink.copy(alpha = 0.7f), fontSize = 12.sp)
            }
        }
    }

    @Composable
    private fun Menu(backdrop: Backdrop, cover: Cover, after: Boolean) {
        val shape = RoundedCornerShape(32.dp)
        val glass = if (after) {
            Modifier.menuGlass(shape, backdrop, palette = cover.top)
        } else {
            // The old Android/Windows menu: 1.8x saturation, 8dp blur, 12dp lens, an opaque
            // #2C2C2E frost under the sample and 82% charcoal over it.
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    colorControls(saturation = 1.8f)
                    blur(8.dp.toPx())
                    lens(12.dp.toPx(), 12.dp.toPx())
                },
                highlight = { Highlight(width = 0.8.dp, style = HighlightStyle.Default(color = Color.White.copy(alpha = 0.20f), angle = 45f)) },
                shadow = { Shadow(radius = 40.dp, color = Color.Black.copy(alpha = 0.45f)) },
                onDrawBehind = { drawOutline(shape.createOutline(size, layoutDirection, this), Color(0xFF2C2C2E)) },
                onDrawSurface = { drawRect(Color(0xFF1C1C1E).copy(alpha = 0.82f)) },
            )
        }
        Column(Modifier.width(238.dp).then(glass).padding(vertical = 10.dp)) {
            for (label in listOf("Add to a Playlist", "Create Station", "Go to", "View Credits", "Share Lyrics")) {
                Text(
                    label,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = if (after) FontWeight.Medium else FontWeight.Normal,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp),
                )
            }
        }
    }

    @Composable
    private fun Pill(backdrop: Backdrop, cover: Cover, after: Boolean) {
        val glass = if (after) Modifier.liquidGlass(CircleShape, backdrop, palette = cover.top)
            else Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f))
        Row(
            Modifier.height(44.dp).then(glass).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            for (g in listOf("⇄", "↻", "∞")) Text(g, color = Color.White, fontSize = 20.sp)
        }
    }

    @Composable
    private fun Disc(backdrop: Backdrop, cover: Cover, after: Boolean, glyph: String) {
        val glass = if (after) Modifier.liquidGlass(CircleShape, backdrop, role = GlassRole.Chip, palette = cover.top)
            else Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.16f))
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.14f))), CircleShape)
        Box(Modifier.size(34.dp).then(glass), contentAlignment = Alignment.Center) {
            Text(glyph, color = Color.White, fontSize = 15.sp, modifier = Modifier.offset(y = (-1).dp))
        }
    }
}
