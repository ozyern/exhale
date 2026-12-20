/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeShader
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.lyrics.Lyrics
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.LocalWindowAway
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import org.jetbrains.skia.Canvas as SkCanvas
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** The stage's own clock: seconds gone by, how lively the last word left it, and how far the specks have flown. */
@Stable
private class StagePulse {
    var seconds by mutableFloatStateOf(0f)
    var energy by mutableFloatStateOf(0f)
    var flight by mutableFloatStateOf(0f)
}

/**
 * Lyrics as a place rather than a page: the words wait in line under the clock, come forward one at a time
 * as they are sung, and fly past. The cover drifts behind them out of focus, and light runs around the edge
 * of the window, flaring with each word.
 */
@Composable
internal fun ImmersiveLyrics(
    state: PlayerState,
    plate: CoverPlateState,
    lyrics: Lyrics?,
    position: State<Long>,
    offsetMs: Long,
    metrics: StageMetrics,
    onPlain: () -> Unit,
    onExit: () -> Unit,
) {
    val song = state.current ?: return
    val still = LocalSettings.current.reducedMotion
    val lite = Graphics.lite
    val tunnel = remember(lyrics) { (lyrics as? Lyrics.Synced)?.let { WordTunnel.of(it.lines) } }
    val offset by rememberUpdatedState(offsetMs)
    val pulse = rememberPulse(state.isPlaying, tunnel, still) { position.value + offset }
    val specks = remember { List(52) { Speck(Random(it * 6151 + 17)) } }

    Box(Modifier.fillMaxSize().background(Color(0xFF07080B))) {
        Canvas(Modifier.fillMaxSize()) {
            val t = pulse.seconds
            val now = plate.current ?: return@Canvas
            val sway = sin(t * 0.13f) * size.width * 0.03f
            plate.previous?.let { drawPlate(it.soft, sway, zoom = 1.2f) }
            drawPlate(now.soft, sway, plate.blend.value, zoom = 1.2f)
        }
        // The cover itself comes into focus at the top of the stage and sinks out of it again.
        Canvas(Modifier.fillMaxSize()) {
            val t = pulse.seconds
            val focus = 0.5f + 0.5f * sin(t * 0.31f + 0.9f)
            val now = plate.current ?: return@Canvas
            drawPlateMelting(
                now.wide,
                shift = sin(t * 0.13f) * size.width * 0.03f,
                alpha = plate.blend.value * (0.25f + 0.75f * focus),
                zoom = 1.16f,
                rise = size.height * (0.10f - 0.16f * focus),
                until = 0.28f + 0.52f * focus,
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.Black.copy(alpha = (0.20f + 0.75f * plate.luma).coerceAtMost(0.62f)))
            drawRect(Brush.horizontalGradient(0f to Night.copy(alpha = 0.88f), 0.32f to Night.copy(alpha = 0.14f), 0.66f to Night.copy(alpha = 0.14f), 1f to Night.copy(alpha = 0.90f)))
            drawRect(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f)))
        }
        if (!still) {
            val light = remember { RuntimeEffect.makeForShader(EdgeLight) }
            Canvas(Modifier.fillMaxSize()) {
                val shader = RuntimeShaderBuilder(light).apply {
                    uniform("size", size.width, size.height)
                    uniform("time", pulse.seconds)
                    uniform("energy", pulse.energy)
                    uniform("unit", metrics.unit * density)
                    uniform("wisps", if (lite) 0f else 1f)
                }.makeShader()
                drawRect(ShaderBrush(shader.asComposeShader()), blendMode = BlendMode.Screen)
            }
            if (!lite) Canvas(Modifier.fillMaxSize()) { specks.forEach { speck(it, pulse.flight, pulse.energy) } }
        }

        StageTimepiece(metrics)

        if (tunnel != null && tunnel.words.isNotEmpty()) {
            // Stopped, or waiting for the song, a word caught on its way is simply there: nothing is moving to smear.
            val moving = state.isPlaying && !state.isLoading && !state.isBuffering && !still
            Words(tunnel, metrics, { position.value + offset }, moving, lite)
        } else if (lyrics != null) {
            Box(Modifier.fillMaxSize().padding(top = metrics.height * 0.10f), contentAlignment = Alignment.Center) {
                Text("No timed lyrics for this song.", style = stageType(metrics.type(34f, 20f), FontWeight.SemiBold), color = Color.White.copy(alpha = 0.7f))
            }
        }

        val tile = maxOf(metrics.u(52), 44.dp)
        val shape = RoundedCornerShape(tile * 0.2f)
        AsyncImage(
            song.thumbnail.resizedThumbnail(226),
            contentDescription = "Back to the player",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .offset(x = metrics.width * 0.80f - tile / 2, y = metrics.height * 0.78f - tile / 2)
                .size(tile)
                .shadow(12.dp, shape)
                .clip(shape)
                .clickable(onClick = onExit),
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = metrics.u(34), bottom = metrics.u(30))
                .size(maxOf(metrics.u(46), 38.dp))
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Lyrics beside the player", onClick = onPlain),
            contentAlignment = Alignment.Center,
        ) {
            Text("Aa", style = stageType(metrics.type(17f, 13f), FontWeight.SemiBold), color = Color.White.copy(alpha = 0.9f))
        }
    }
}

private val Night = Color(0xFF080B10)

@Composable
private fun rememberPulse(playing: Boolean, tunnel: WordTunnel?, still: Boolean, now: () -> Long): StagePulse {
    val pulse = remember { StagePulse() }
    val window = LocalWindowAway.current
    LaunchedEffect(playing, tunnel, still) {
        if (still) return@LaunchedEffect
        var last = -1L
        var word = tunnel?.indexAt(now()) ?: -1
        while (true) {
            window.awaitBack()
            // Paused, the light dies down and then nothing asks for another frame.
            if (!playing && pulse.energy < 0.01f) return@LaunchedEffect
            withFrameNanos { frame ->
                val dt = if (last < 0) 0f else ((frame - last) / 1e9f).coerceAtMost(0.05f)
                last = frame
                val index = tunnel?.indexAt(now()) ?: -1
                if (index != word) {
                    word = index
                    // Longer-held words land harder.
                    val held = tunnel?.words?.getOrNull(index)?.let { it.endMs - it.startMs } ?: 0L
                    pulse.energy = maxOf(pulse.energy, (0.62f + held / 1_600f).coerceAtMost(1f))
                }
                val rest = if (playing) 0.40f + 0.08f * sin(pulse.seconds * 1.7f) else 0f
                pulse.energy = rest + (pulse.energy - rest) * exp(-dt * 1.7f)
                pulse.seconds += dt
                pulse.flight += dt * (0.10f + 0.75f * pulse.energy)
            }
        }
    }
    return pulse
}

/** The day over the time, the time in a cut-glass serif: an outline with only a breath of white in it. */
@Composable
private fun StageTimepiece(metrics: StageMetrics) {
    val now = rememberMinute()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val tall = with(density) { (metrics.height * 0.150f).toSp() }
    val small = with(density) { maxOf(metrics.height * 0.027f, 13.dp).toSp() }
    val time = remember(now, tall) { measurer.measure(StageTime.digits(now), TextStyle(fontFamily = FontFamily.Serif, fontSize = tall, letterSpacing = (-0.03).em)) }
    val day = remember(now, small) { measurer.measure(StageTime.day(now), TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = small)) }
    Canvas(Modifier.fillMaxSize()) {
        val middle = size.height * 0.165f
        drawText(day, Color.White.copy(alpha = 0.86f), Offset((size.width - day.size.width) / 2f, middle - size.height * 0.066f - day.size.height / 2f))
        val at = Offset((size.width - time.size.width) / 2f, middle - time.size.height / 2f)
        drawText(time, Color.White.copy(alpha = 0.26f), at)
        drawText(time, Color.White.copy(alpha = 0.62f), at, drawStyle = Stroke(1.1.dp.toPx()))
    }
}

/** Where the queue runs to: straight ahead, behind the clock. */
private const val VanishY = 0.165f

/** How long, in milliseconds, the shutter stays open: how far a moving word smears. */
private const val Shutter = 58L

@Composable
private fun Words(tunnel: WordTunnel, metrics: StageMetrics, now: () -> Long, moving: Boolean, lite: Boolean) {
    val measurer = rememberTextMeasurer(cacheSize = 24)
    val hero = with(LocalDensity.current) { (metrics.height * 0.185f).toSp() }
    val style = stageType(hero, FontWeight.Bold).copy(letterSpacing = (-0.045).em)
    val prints = remember(tunnel, style) { HashMap<Int, WordPrint>() }
    val icons = remember(tunnel) { tunnel.words.mapNotNull { it.icon }.distinct() }
    val painters = HashMap<ImageVector, VectorPainter>()
    icons.forEach { icon -> key(icon.name) { painters[icon] = rememberVectorPainter(icon) } }

    Canvas(Modifier.fillMaxSize()) {
        val ms = now()
        val camera = tunnel.cameraAt(ms)
        val front = tunnel.indexAt(ms)
        if (prints.size > 24) prints.keys.removeAll { abs(it - front) > 10 }
        val moved = if (!moving) 0f else abs(camera - tunnel.cameraAt(ms - Shutter))
        fun printOf(j: Int) = prints.getOrPut(j) {
            val word = tunnel.words[j]
            print(measurer.measure(word.text, style, softWrap = false, maxLines = 1), word.icon?.let(painters::get))
        }
        for (j in (camera + 4f).toInt().coerceAtMost(tunnel.words.lastIndex) downTo (camera - 1f).toInt().coerceAtLeast(0)) {
            val word = tunnel.words[j]
            val depth = j - camera
            val presence = wordAlpha(depth) * if (j == front) tunnel.holdAt(j, ms) else 1f
            if (presence <= 0.01f) continue
            val print = printOf(j)
            val copies = when {
                moved < 0.012f -> 1
                lite -> 5
                // Close enough together that they read as one blur: a word covers more ground the nearer it is.
                else -> (moved * size.height * 0.5f / (1f + 1.08f * depth).coerceAtLeast(0.3f).let { it * it } / 3.dp.toPx()).toInt().coerceIn(6, 30)
            }
            val each = if (copies == 1) presence else 1f - (1f - presence.coerceAtMost(0.97f)).pow(1f / copies)
            for (k in copies - 1 downTo 0) {
                val at = if (copies == 1) depth else j - tunnel.cameraAt(ms - Shutter * k / (copies - 1))
                word(word, print, at, each, glow = if (copies == 1 && j == front) presence else 0f)
            }
        }
        // Nothing is moving: the time to set a word that will be wanted soon, one to a frame.
        if (moved < 0.012f) (front + 1..front + 9).firstOrNull { it in tunnel.words.indices && it !in prints }?.let(::printOf)
    }
}

/** Full at the front, dimmer with each place back, and gone soon after it has passed. */
private fun wordAlpha(depth: Float): Float = when {
    depth >= 4f -> 0f
    depth >= 3f -> 0.14f * (4f - depth)
    depth >= 2f -> 0.14f + 0.26f * (3f - depth)
    depth >= 1f -> 0.40f + 0.40f * (2f - depth)
    depth >= 0f -> 0.80f + 0.20f * (1f - depth)
    depth >= -0.2f -> 1f
    else -> (1f - (-0.2f - depth) / 0.68f).coerceIn(0f, 1f)
}

/**
 * A word set once, as a picture: [image] is the type with its icon, [halo] the light around it at a quarter
 * of the size. A smear is the word drawn two dozen times over, which type this large can't be as outlines;
 * and they are Skia's own images, since Compose uploads an ImageBitmap afresh for every draw of it.
 */
private class WordPrint(val image: Image, val halo: Image, val width: Float, val height: Float, val bleed: Float)

private fun DrawScope.print(layout: TextLayoutResult, picture: VectorPainter?): WordPrint {
    val cap = layout.size.height * 0.60f
    val gap = cap * 0.30f
    val width = layout.size.width + if (picture != null) gap + cap else 0f
    val height = layout.size.height.toFloat()
    // Set at the size it is seen at, when it is too long to be seen whole.
    val fit = minOf(1f, size.width * 0.70f / width)
    val bleed = height * 0.5f
    fun draw(scale: Float, around: Float): Image {
        val side = Size((width + around * 2f) * scale, (height + around * 2f) * scale)
        val image = ImageBitmap(ceil(side.width).toInt().coerceAtLeast(1), ceil(side.height).toInt().coerceAtLeast(1))
        CanvasDrawScope().draw(this, layoutDirection, Canvas(image), side) {
            withTransform({
                scale(scale, scale, Offset.Zero)
                translate(around, around)
            }) {
                drawText(layout, Color.White)
                if (picture != null) translate(layout.size.width + gap, (height - cap) / 2f) { with(picture) { draw(Size(cap, cap), 1f, ColorFilter.tint(Color.White)) } }
            }
        }
        return Image.makeFromBitmap(image.asSkiaBitmap().setImmutable())
    }
    // Blurred heavily enough that nothing of the letters' own edge is left to show beside the sharp ones.
    val light = draw(fit * 0.25f, bleed)
    val halo = ImageBitmap(light.width, light.height)
    halo.asSkiaBitmap().let { soft ->
        SkCanvas(soft).use { it.drawImage(light, 0f, 0f, Paint().apply { imageFilter = ImageFilter.makeBlur(12.dp.toPx() * 0.25f, 12.dp.toPx() * 0.25f, FilterTileMode.DECAL) }) }
    }
    light.close()
    return WordPrint(draw(fit, 0f), Image.makeFromBitmap(halo.asSkiaBitmap().setImmutable()), width, height, bleed)
}

/** One word, [depth] places from the camera: the same perspective moves it down, outward and closer at once. */
private fun DrawScope.word(word: StageWord, print: WordPrint, depth: Float, alpha: Float, glow: Float) {
    val near = 1f / (1f + 1.08f * depth).coerceAtLeast(0.13f)
    val fit = minOf(1f, size.width * 0.70f / print.width)
    val scale = near * fit
    // Long words take the middle; short ones swing out to their side.
    val swing = word.side * size.width * 0.062f * (1f - 0.8f * print.width * fit / (size.width * 0.70f)) * maxOf(near, 0.75f)
    val x = size.width / 2f + swing
    val y = size.height * (VanishY + 0.375f * near)
    if (y - print.height * 0.6f * scale > size.height) return
    withTransform({
        translate(x, y)
        if (word.slanted) transform(Matrix().apply { values[Matrix.SkewX] = -0.16f })
        scale(scale, scale, Offset.Zero)
        translate(-print.width / 2f, -print.height / 2f)
    }) {
        if (glow > 0.01f) stretch(print.halo, -print.bleed, print.width + print.bleed * 2f, print.height + print.bleed * 2f, 0.5f * glow)
        stretch(print.image, 0f, print.width, print.height, alpha)
    }
}

private val Smooth = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)

private fun DrawScope.stretch(image: Image, from: Float, width: Float, height: Float, alpha: Float) = drawIntoCanvas { canvas ->
    Paint().use { paint ->
        paint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        canvas.nativeCanvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), Rect.makeXYWH(from, from, width, height), Smooth, paint, true)
    }
}

private class Speck(random: Random) {
    val turn = random.nextFloat() * 6.2832f
    val start = random.nextFloat()
    val pace = 0.5f + random.nextFloat() * 0.9f
    val weight = 0.5f + random.nextFloat() * 0.9f
}

/** Dust in the headlights: each speck leaves the vanishing point and stretches into a line as it nears. */
private fun DrawScope.speck(speck: Speck, flight: Float, energy: Float) {
    val life = (speck.start + flight * speck.pace) % 1f
    val out = life.pow(2.1f) * hypot(size.width, size.height) * 0.62f
    if (out < size.height * 0.10f) return
    val length = out * (0.012f + 0.085f * energy)
    val way = Offset(cos(speck.turn), sin(speck.turn))
    val start = Offset(size.width / 2f, size.height * 0.30f) + way * out
    val end = start + way * length
    val alpha = (life * 2.2f).coerceAtMost(1f) * (1f - life).pow(0.6f) * 0.62f
    drawLine(
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = alpha)), start = start, end = end),
        start, end, strokeWidth = speck.weight * 1.3.dp.toPx() * (0.5f + life), cap = StrokeCap.Round,
    )
}

/**
 * Light around the rim of the window. Two crests run round it in opposite directions; where one is, the
 * white edge thickens and swells inward like a wave and its glow reaches further in. `energy` is the last
 * word's impact. The wisps are the same light caught as smoke across the middle.
 */
private const val EdgeLight = """
uniform float2 size;
uniform float time;
uniform float energy;
uniform float unit;
uniform float wisps;

float strand(float2 q, float at, float bend, float wide) {
    float y = at + bend * sin(q.x * 2.3 + time * 0.21) + 0.06 * sin(q.x * 5.1 - time * 0.34 + at * 9.0);
    float d = q.y - y;
    // A bright filament with its smoke trailing off below it.
    return exp(-abs(d) / (d > 0.0 ? wide : wide * 0.08)) + 1.5 * exp(-abs(d) / 0.010) * (0.5 + 0.5 * sin(q.x * 4.0 + time * 0.5));
}

half4 main(float2 p) {
    float2 c = size * 0.5;
    float2 q = (p - c) / c;
    float d = min(min(p.x, size.x - p.x), min(p.y, size.y - p.y));
    float a = atan(q.y, abs(q.x) < 0.0001 ? 0.0001 : q.x);
    float one = pow(max(0.0, 0.5 + 0.5 * cos(a - time * 0.95)), 2.4);
    float two = pow(max(0.0, 0.5 + 0.5 * cos(a + time * 0.62 + 2.4)), 3.4);
    float crest = clamp((one + 0.75 * two) * (0.16 + 0.98 * energy), 0.0, 1.25);
    float swell = 0.62 + 0.38 * sin(a * 6.0 - time * 2.6) * sin(a * 3.0 + time * 1.1);
    float thick = unit * (1.2 + 15.0 * crest * crest * swell);
    float core = (1.0 - smoothstep(thick * 0.45, thick, d)) * min(1.0, crest * 1.7);
    float glow = (exp(-d / (unit * (10.0 + 34.0 * crest))) * 0.62 + exp(-d / (unit * (60.0 + 130.0 * crest))) * 0.24) * crest;
    float light = clamp(core + glow, 0.0, 1.0);

    float smoke = 0.0;
    if (wisps > 0.5) {
        float left = strand(q, 0.28, 0.34, 0.15) * smoothstep(0.1, 0.7, -q.x);
        float right = strand(q + float2(0.7, 0.0), 0.02, 0.40, 0.17) * smoothstep(0.1, 0.65, q.x);
        smoke = (left + right) * (0.045 + 0.075 * energy) * (1.0 - smoothstep(0.55, 1.0, abs(q.y)));
    }
    half3 cool = half3(0.93, 0.97, 1.0);
    float v = clamp(light + smoke, 0.0, 1.0);
    return half4(cool * v, v);
}
"""
