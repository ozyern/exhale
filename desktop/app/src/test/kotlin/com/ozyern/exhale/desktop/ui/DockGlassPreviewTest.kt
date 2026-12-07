package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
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
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.ozyern.exhale.designsystem.glass.GlassMaterial
import com.ozyern.exhale.designsystem.glass.GlassRole
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Before/after of the Android dock (bar, selection lens held mid-drag, the mini player above it) as
 * the page scrolls under it: a near-black home section, then a colourful artwork section.
 *
 * "Before" inlines the Android recipes this branch replaced: legacy liquidGlass (#171717 at 50%,
 * 3dp blur, saturation 2.0, a dim rim plus a dark outer rim) and the old lens (8% white sheen, an
 * inner shadow, 1.12x tabs). "After" is the shared GlassMaterial's dock and lens roles, drawn by
 * the Windows renderer: the same numbers the Android exhaleGlass/exhaleLens use.
 *
 * Renders only when EXHALE_RENDER_DIR names an output folder: stills at three scroll positions and
 * the frames of a scroll for a recording.
 */
class DockGlassPreviewTest {
    @Test
    fun render() {
        val out = System.getenv("EXHALE_RENDER_DIR")
        assumeTrue(out != null)
        val dir = File(out!!).apply { mkdirs() }
        val frames = File(dir, "dock-frames").apply { mkdirs() }
        for (after in listOf(false, true)) {
            val tag = if (after) "after" else "before"
            for ((name, scroll) in listOf("dark" to 0f, "mixed" to 260f, "colour" to 520f)) {
                renderTo(File(dir, "dock-$name-$tag.png"), after, scroll, lensAt = 1.45f)
            }
            for (i in 0 until FrameCount) {
                val t = i / (FrameCount - 1f)
                renderTo(
                    File(frames, "$tag-%03d.png".format(i)),
                    after,
                    scroll = 560f * t,
                    lensAt = 0.2f + 2.6f * t,
                )
            }
        }
    }

    private fun renderTo(file: File, after: Boolean, scroll: Float, lensAt: Float) {
        val scene = ImageComposeScene(393 * 3, 420 * 3, Density(3f)) { Scene(after, scroll, lensAt) }
        repeat(3) { scene.render(it * 16_000_000L) }
        file.writeBytes(scene.render(4 * 16_000_000L).encodeToData()!!.bytes)
        scene.close()
    }

    @Composable
    private fun Scene(after: Boolean, scroll: Float, lensAt: Float) {
        val backdrop = rememberLayerBackdrop()
        Box(Modifier.fillMaxSize().background(Page)) {
            // The recording holds the page's own ground, as the app's root backdrop does.
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(Page)) { HomePage(scroll) }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MiniPlayer(backdrop, after)
                Dock(backdrop, after, lensAt)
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

    /** The page: rows on near-black, then a colourful artwork section, scrolled by [scroll] dp. */
    @Composable
    private fun HomePage(scroll: Float) {
        Column(Modifier.fillMaxWidth().wrapContentHeight(align = Alignment.Top, unbounded = true).offset(y = (-scroll).dp).padding(top = 40.dp)) {
            Text("Recently played", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 18.dp))
            Spacer(Modifier.height(10.dp))
            val rows = listOf(
                Triple("Midnight Avenue", "The Example Band", Color(0xFF7E57C2)),
                Triple("Paper Lanterns", "Lumen", Color(0xFF26A69A)),
                Triple("Static Bloom", "Northbound", Color(0xFFEF5350)),
                Triple("Glass Harbour", "Tidewater", Color(0xFF42A5F5)),
                Triple("Low Sun", "Amber Fields", Color(0xFFFFB74D)),
                Triple("Night Swim", "Coral Drive", Color(0xFFEC407A)),
            )
            for ((title, artist, art) in rows) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(listOf(art, art.copy(red = art.red * 0.5f)))))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(artist, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Text("New for you", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 18.dp))
            Spacer(Modifier.height(10.dp))
            Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(420.dp).clip(RoundedCornerShape(18.dp))) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(Brush.verticalGradient(listOf(Color(0xFFFF8A2A), Color(0xFFE0306A), Color(0xFF2F6BFF))))
                    val blobs = listOf(Color(0xFFFFE08A), Color(0xFF8FD3FF), Color(0xFFB0FF9A))
                    blobs.forEachIndexed { i, c ->
                        val center = Offset(size.width * (0.2f + 0.3f * i), size.height * (0.2f + 0.28f * i))
                        drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), center = center, radius = size.width * 0.4f), radius = size.width * 0.4f, center = center)
                    }
                }
                Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                    Text("Summer Static", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("Coral Drive · Album", color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp)
                }
            }
            Spacer(Modifier.height(400.dp))
        }
    }

    @Composable
    private fun MiniPlayer(backdrop: Backdrop, after: Boolean) {
        val shape = RoundedCornerShape(50)
        val label = if (after) dockLabel() else Color.White
        Row(
            Modifier.fillMaxWidth().height(56.dp).then(surface(backdrop, after, shape)).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(Color(0xFF7E57C2), Color(0xFF3F2A6B)))))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Midnight Avenue", style = glow(after), color = label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("The Example Band", style = glow(after), color = label.copy(alpha = 0.65f), fontSize = 13.sp)
            }
            Text("❚❚", style = glow(after), color = label, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 10.dp))
            Text("▶▶", style = glow(after), color = label, fontSize = 16.sp, modifier = Modifier.padding(end = 8.dp))
        }
    }

    @Composable
    private fun Dock(backdrop: Backdrop, after: Boolean, lensAt: Float) {
        val shape = RoundedCornerShape(50)
        val tabs = listOf("⌂" to "Home", "◉" to "New", "♪" to "Radio", "▤" to "Library")
        val label = if (after) dockLabel() else Color.White
        val selected = Math.round(lensAt).coerceIn(0, tabs.size - 1)
        Box(Modifier.fillMaxWidth().height(64.dp).then(surface(backdrop, after, shape))) {
            Row(Modifier.fillMaxSize().padding(4.dp)) {
                tabs.forEachIndexed { i, (icon, title) ->
                    val ink = if (i == selected) Accent else label.copy(alpha = 0.82f)
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(icon, style = glow(after), color = ink, fontSize = 20.sp)
                        Text(title, style = glow(after), color = ink, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Lens(backdrop, after, lensAt, tabs.size, tabs[selected])
        }
    }

    /** The held lens at [at] (in tabs), lifted 12 of 56: the dock mid-drag. */
    @Composable
    private fun Lens(backdrop: Backdrop, after: Boolean, at: Float, count: Int, tab: Pair<String, String>) {
        val shape = RoundedCornerShape(50)
        val cell = (393f - 28f - 8f) / count
        val restH = 56f
        val liftedH = restH + 12f
        val scaleUp = liftedH / restH
        val w = cell * scaleUp
        val x = 4f + at * cell + cell / 2f - w / 2f
        val spec = GlassMaterial.spec(GlassRole.Lens, Page.luminanceApprox())
        val mod = Modifier.offset(x = x.dp, y = ((64f - liftedH) / 2f).dp).width(w.dp).height(liftedH.dp)
        val lensModifier = if (after) {
            mod.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    colorControls(saturation = spec.saturation)
                    lens(spec.refractionHeightDp.dp.toPx(), spec.refractionAmountDp.dp.toPx(), true, true)
                },
                highlight = null,
                shadow = { Shadow(radius = spec.shadowRadiusDp.dp, color = Color.Black.copy(alpha = spec.shadowAlpha)) },
                onDrawBackdrop = { draw -> scale(spec.magnification, spec.magnification, pivot = center) { draw() } },
                onDrawSurface = {
                    drawRect(Color.White.copy(alpha = 0x1C / 255f))
                    drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = spec.innerGlowAlpha), 0.45f to Color.Transparent))
                },
                onDrawFront = { drawRim(shape, spec.rimAlpha) },
            )
        } else {
            mod.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    colorControls(saturation = 1.5f)
                    lens(10.dp.toPx(), 8.dp.toPx())
                },
                highlight = { Highlight.Default },
                shadow = { Shadow() },
                innerShadow = { InnerShadow(radius = 6.dp, alpha = 0.45f) },
                onDrawSurface = { drawRect(Color.White.copy(alpha = 0.08f)) },
            )
        }
        Box(lensModifier, contentAlignment = Alignment.Center) {
            val magnify = if (after) spec.magnification else 1.12f
            val ink = if (after) dockLabel() else Color.White
            Column(Modifier.graphicsLayer { scaleX = magnify; scaleY = magnify }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tab.first, style = glow(after), color = ink, fontSize = 20.sp)
                Text(tab.second, style = glow(after), color = ink, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            }
        }
    }

    /** The bar and the mini player: one material in each version. */
    private fun surface(backdrop: Backdrop, after: Boolean, shape: RoundedCornerShape): Modifier =
        if (after) {
            // Android's exhaleGlass, Full tier, dock role, over the dark home page's estimate.
            val spec = GlassMaterial.spec(GlassRole.Dock, Page.luminanceApprox())
            val tint = GlassMaterial.surfaceTint(Color.Unspecified, Page.luminanceApprox())
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    colorControls(saturation = spec.saturation)
                    blur(spec.blurDp.dp.toPx())
                    lens(spec.refractionHeightDp.dp.toPx(), spec.refractionAmountDp.dp.toPx(), spec.magnification > 1f, true)
                },
                highlight = null,
                shadow = { Shadow(radius = spec.shadowRadiusDp.dp, color = Color.Black.copy(alpha = spec.shadowAlpha)) },
                onDrawBackdrop = { draw -> scale(spec.magnification, spec.magnification, pivot = center) { draw() } },
                onDrawSurface = {
                    drawRect(tint)
                    drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = spec.innerGlowAlpha), 0.45f to Color.White.copy(alpha = spec.innerGlowAlpha * 0.25f), 1f to Color.Transparent))
                },
                onDrawFront = { drawRim(shape, spec.rimAlpha) },
            )
        } else {
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    colorControls(saturation = 2f)
                    blur(3.dp.toPx())
                    lens((0.60f * 48f).dp.toPx(), (0.69f * 48f).dp.toPx())
                },
                highlight = { Highlight.Default.copy(alpha = 0.18f) },
                shadow = { Shadow.Default },
                onDrawSurface = { drawRect(Color(0xFF171717).copy(alpha = 0.5f)) },
            ).drawWithContent {
                drawContent()
                drawOutline(shape.createOutline(size, layoutDirection, this), Color.Black.copy(alpha = 0.19f), style = Stroke(1.6.dp.toPx()))
            }
        }

    private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRim(shape: RoundedCornerShape, alpha: Float) {
        val outline = shape.createOutline(size, layoutDirection, this)
        drawOutline(
            outline,
            Brush.verticalGradient(0f to Color.White.copy(alpha = alpha), 0.5f to Color.White.copy(alpha = alpha * 0.2f), 1f to Color.White.copy(alpha = alpha * 0.4f)),
            style = Stroke(2.dp.toPx()),
        )
    }

    /** Android's dock label glow (glassLookFor, Dock role): sized for bright content under the dock. */
    private fun glow(after: Boolean): androidx.compose.ui.text.TextStyle {
        if (!after) return androidx.compose.ui.text.TextStyle.Default
        val c = GlassMaterial.glassContrast(Color.White, GlassMaterial.surfaceTint(Color.Unspecified, 1f), Color.White)
        return androidx.compose.ui.text.TextStyle(
            shadow = androidx.compose.ui.graphics.Shadow(c.glowColor.copy(alpha = (c.glowAlpha * 1.8f).coerceAtMost(1f)), blurRadius = 12f),
        )
    }

    /** Android's dock label: GlassMaterial's pick on the dock tint over the page estimate. */
    private fun dockLabel(): Color =
        GlassMaterial.glassContrast(Page, GlassMaterial.surfaceTint(Color.Unspecified, Page.luminanceApprox())).label

    private fun Color.luminanceApprox(): Float = 0.2126f * red * red + 0.7152f * green * green + 0.0722f * blue * blue

    private companion object {
        val Page = Color(0xFF0E0E10)
        val Accent = Color(0xFFFF375F)
        const val FrameCount = 36
    }
}
