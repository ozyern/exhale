/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposeShader
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.lyrics.Lyrics
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.player.SoundLevel
import com.ozyern.exhale.desktop.ui.LocalWindowAway
import com.ozyern.exhale.desktop.ui.rememberArtworkColors
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.desktop.ui.signature
import org.jetbrains.skia.Canvas as SkCanvas
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

/** The stage's own clock: seconds gone by, how lively the last word left it, and how far the specks have flown. */
@Stable
internal class StagePulse {
    var seconds by mutableFloatStateOf(0f)
    var energy by mutableFloatStateOf(0f)
    /** How loud the song is, eased until it breathes. */
    var level by mutableFloatStateOf(0.4f)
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
    onPlayPause: () -> Unit,
    onPlain: () -> Unit,
    onExit: () -> Unit,
    /** The turntable, for the look that is one. */
    vinyl: @Composable () -> Unit = {},
) {
    val song = state.current ?: return
    val settings = LocalSettings.current
    val still = settings.reducedMotion || settings.stageCalm
    val lite = Graphics.lite
    val tunnel = remember(lyrics) { (lyrics as? Lyrics.Synced)?.let { WordTunnel.of(it.lines) } }
    val offset by rememberUpdatedState(offsetMs)
    val sung = remember(lyrics) { (lyrics as? Lyrics.Synced)?.let { SungLine.of(it.lines) }.orEmpty() }
    val style = StageStyle.of(settings.stageStyle).takeIf { sung.isNotEmpty() || it == StageStyle.Vinyl } ?: StageStyle.Tunnel
    val pulse = rememberPulse(state.isPlaying, tunnel, still || style == StageStyle.Vinyl) { position.value + offset }
    val specks = remember { List(52) { Speck(Random(it * 6151 + 17)) } }

    val hudHover = remember { MutableInteractionSource() }
    val overHud by hudHover.collectIsHoveredAsState()
    var styling by remember { mutableStateOf(false) }
    val quiet = rememberStageQuiet(held = overHud || styling)
    StageFullscreen(settings.stageFullscreen)

    val air = remember { Atmosphere(settings.stageIntensity, settings.stageGlow, settings.stageMotion) }
    LaunchedEffect(settings.stageIntensity, settings.stageGlow, settings.stageMotion) {
        air.intensity = settings.stageIntensity
        air.glow = settings.stageGlow
        air.motion = settings.stageMotion
    }
    val colors by rememberArtworkColors(song.thumbnail.takeIf { style != StageStyle.Tunnel }?.resizedThumbnail(226))

    Box(Modifier.fillMaxSize().background(Color(0xFF07080B)).stagePointer(quiet)) {
        if (style == StageStyle.Vinyl) {
            vinyl()
        } else if (style != StageStyle.Tunnel) {
            val scene = StyleScene(
                lines = sung,
                now = { position.value + offset },
                pulse = pulse,
                air = air,
                colors = colors,
                title = song.title,
                artist = song.artists.joinToString(", ") { it.name },
                unit = metrics.unit,
                still = still,
                lite = lite,
                pureBlack = settings.pureBlack,
            )
            StyledStage(style, scene)
        } else {
            TunnelStage(plate, pulse, specks, metrics, settings, still, lite)
        }

        AnimatedVisibility(settings.stageClock && style.keepsClock, enter = fadeIn(tween(260)), exit = fadeOut(tween(220))) { StageTimepiece(metrics) }

        if (style == StageStyle.Tunnel && tunnel != null && tunnel.words.isNotEmpty()) {
            // Stopped, or waiting for the song, a word caught on its way is simply there: nothing is moving to smear.
            val moving = state.isPlaying && !state.isLoading && !state.isBuffering && !still
            Words(tunnel, metrics, { position.value + offset }, moving, lite, icons = settings.stageIcons, calm = still)
        } else if (style == StageStyle.Tunnel && lyrics != null) {
            Column(
                Modifier.fillMaxSize().padding(top = metrics.height * 0.10f),
                verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("No synced lyrics available", style = stageType(metrics.type(34f, 20f), FontWeight.SemiBold), color = Color.White.copy(alpha = 0.7f))
                Text(
                    "Back to the player",
                    style = stageType(metrics.type(19f, 14f), FontWeight.Medium),
                    color = Color.White,
                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).clickable(onClick = onExit).padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }

        val tile = maxOf(metrics.u(52), 44.dp)
        val shape = RoundedCornerShape(tile * 0.2f)
        if (style != StageStyle.Vinyl) AsyncImage(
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
        AnimatedVisibility(
            visible = !quiet.awake,
            enter = fadeIn(tween(420, delayMillis = 120)),
            exit = fadeOut(tween(120)),
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = metrics.u(34), bottom = metrics.u(30)),
        ) {
            Box(Modifier.size(maxOf(metrics.u(40), 34.dp)).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Text("Aa", style = stageType(metrics.type(15f, 12f), FontWeight.SemiBold), color = Color.White.copy(alpha = 0.9f))
            }
        }
        StageHud(
            quiet, hudHover, state.isPlaying, settings, onPlayPause, onPlain, onExit,
            StageLook(style, air, styling) { styling = it },
            Modifier.align(Alignment.BottomEnd).padding(end = metrics.u(30), bottom = metrics.u(26)),
        )
    }
}

private val Night = Color(0xFF080B10)

/** The word tunnel's own ground: the cover drifting out of focus, shade for the type, and light around the rim. */
@Composable
private fun TunnelStage(plate: CoverPlateState, pulse: StagePulse, specks: List<Speck>, metrics: StageMetrics, settings: Settings, still: Boolean, lite: Boolean) {
    Canvas(Modifier.fillMaxSize()) {
        val t = pulse.seconds
        plate.draw(this, sin(t * 0.13f) * size.width * 0.03f, zoom = 1.2f) { it.soft }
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
        // Only as much shade as white type needs over this cover; a dark one keeps all of its colour.
        drawRect(Color.Black.copy(alpha = (0.04f + 0.80f * plate.luma).coerceAtMost(0.56f)))
        val reach = hypot(size.width, size.height) / 2f
        drawRect(Brush.radialGradient(0.35f to Color.Transparent, 1f to Night.copy(alpha = 0.74f), center = Offset(size.width / 2f, size.height * 0.46f), radius = reach))
    }
    val beams by animateFloatAsState(if (settings.stageBeams) 1f else 0f, tween(420), label = "stage_beams")
    // Plain light is white; a signature theme's tint eases in and out over it.
    val tint by animateColorAsState(settings.signature?.beams?.takeIf { settings.stageEmerald } ?: Color.White, tween(420), label = "stage_tint")
    if (beams > 0.004f || !still) {
        Canvas(Modifier.fillMaxSize()) {
            val shader = RuntimeShaderBuilder(EdgeEffect).apply {
                uniform("beams", beams)
                uniform("level", pulse.level)
                uniform("tint", tint.red, tint.green, tint.blue)
                uniform("size", size.width, size.height)
                uniform("time", pulse.seconds)
                uniform("energy", pulse.energy)
                uniform("unit", metrics.unit * density)
                uniform("wisps", if (lite || still) 0f else 1f)
            }.makeShader()
            drawRect(ShaderBrush(shader.asComposeShader()), blendMode = BlendMode.Screen)
        }
        if (!lite && !still) Canvas(Modifier.fillMaxSize()) { specks.forEach { speck(it, pulse.flight, pulse.energy) } }
    }
}

@Composable
private fun rememberPulse(playing: Boolean, tunnel: WordTunnel?, still: Boolean, now: () -> Long): StagePulse {
    val pulse = remember { StagePulse() }
    val window = LocalWindowAway.current
    val heard = remember { SoundLevel() }
    DisposableEffect(playing && !still && !window.now) {
        if (playing && !still && !window.now) heard.start()
        onDispose { heard.stop() }
    }
    LaunchedEffect(playing, tunnel, still) {
        if (still) return@LaunchedEffect
        var last = -1L
        var word = tunnel?.indexAt(now()) ?: -1
        var body = 0.4f
        while (true) {
            window.awaitBack()
            // Paused, it only breathes, and a quarter of the frames are enough for that.
            if (!playing) delay(28)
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
                val rest = if (playing) 0.40f + 0.08f * sin(pulse.seconds * 1.7f) else 0.12f
                pulse.energy = rest + (pulse.energy - rest) * exp(-dt * 1.7f)

                // The beat is what stands out of the last second and a half; taken in quickly, let go slowly.
                val loud = heard.value
                val target = if (loud < 0f || !playing) {
                    (if (playing) 0.46f else 0.30f) + 0.12f * sin(pulse.seconds * 1.3f)
                } else {
                    body += (loud - body) * (1f - exp(-dt / 1.5f))
                    (0.30f + 0.36f * body + 1.5f * (loud - body).coerceAtLeast(0f)).coerceIn(0f, 1f)
                }
                pulse.level += (target - pulse.level) * (1f - exp(-dt / if (target > pulse.level) 0.07f else 0.34f))
                pulse.seconds += dt
                pulse.flight += dt * (0.08f + 0.62f * pulse.energy + 0.22f * pulse.level)
            }
        }
    }
    return pulse
}

/** The optical size of Windows' own serif that is drawn for large type: fine hairlines, tall figures. */
@OptIn(ExperimentalTextApi::class)
internal val ClockFace: FontFamily by lazy {
    val names = listOf("Sitka Display", "Constantia")
    names.firstOrNull { FontMgr.default.matchFamily(it).count() > 0 }?.let { FontFamily(SystemFont(it)) } ?: FontFamily.Serif
}

/** The day over the time, the time in a cut-glass serif: an outline with only a breath of white in it. */
@Composable
private fun StageTimepiece(metrics: StageMetrics) {
    val now = rememberMinute()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val tall = with(density) { (metrics.height * 0.150f).toSp() }
    val small = with(density) { maxOf(metrics.height * 0.027f, 13.dp).toSp() }
    val time = remember(now, tall) { measurer.measure(StageTime.digits(now), TextStyle(fontFamily = ClockFace, fontFeatureSettings = "lnum", fontSize = tall, letterSpacing = (-0.03).em)) }
    val day = remember(now, small) { measurer.measure(StageTime.day(now), TextStyle(fontFamily = ClockFace, fontFeatureSettings = "lnum", fontWeight = FontWeight.Bold, fontSize = small)) }
    Canvas(Modifier.fillMaxSize()) {
        val middle = size.height * 0.165f
        drawText(day, Color.White.copy(alpha = 0.86f), Offset((size.width - day.size.width) / 2f, middle - size.height * 0.080f - day.size.height / 2f))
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
private fun Words(tunnel: WordTunnel, metrics: StageMetrics, now: () -> Long, moving: Boolean, lite: Boolean, icons: Boolean, calm: Boolean) {
    val measurer = rememberTextMeasurer(cacheSize = 24)
    val hero = with(LocalDensity.current) { (metrics.height * 0.185f).toSp() }
    val style = stageType(hero, FontWeight.Bold).copy(letterSpacing = (-0.035).em)
    val prints = remember(tunnel, style, icons) { HashMap<Int, WordPrint>() }
    val drawn = remember(tunnel) { tunnel.words.mapNotNull { it.icon }.distinct() }
    val painters = HashMap<ImageVector, VectorPainter>()
    drawn.forEach { icon -> key(icon.name) { painters[icon] = rememberVectorPainter(icon) } }

    Canvas(Modifier.fillMaxSize()) {
        val ms = now()
        val camera = tunnel.cameraAt(ms)
        val front = tunnel.indexAt(ms)
        if (prints.size > 24) prints.keys.removeAll { abs(it - front) > 10 }
        fun printOf(j: Int) = prints.getOrPut(j) {
            val word = tunnel.words[j]
            print(measurer.measure(word.text, style, softWrap = false, maxLines = 1), word.icon?.takeIf { icons }?.let(painters::get))
        }
        if (calm) {
            // No flight: the word being sung takes the place of the one before it, where it stands.
            for (j in (front - 1).coerceAtLeast(0)..front) {
                val turn = ((ms - tunnel.words[front].startMs + WordTunnel.Lead) / 220f).coerceIn(0f, 1f)
                val alpha = if (j == front) turn * tunnel.holdAt(j, ms) else 1f - turn
                if (alpha > 0.01f) word(tunnel.words[j], printOf(j), 0f, alpha, glow = alpha)
            }
            return@Canvas
        }
        val moved = if (!moving) 0f else abs(camera - tunnel.cameraAt(ms - Shutter))
        for (j in (camera + 4f).toInt().coerceAtMost(tunnel.words.lastIndex) downTo (camera - 1f).toInt().coerceAtLeast(0)) {
            val word = tunnel.words[j]
            val depth = j - camera
            val presence = wordAlpha(depth) * if (j == front) tunnel.holdAt(j, ms) else 1f
            if (presence <= 0.01f) continue
            val print = printOf(j)
            if (moved < 0.012f) {
                word(word, print, depth, presence, glow = if (j == front) presence else 0f)
            } else {
                smear(word, print, j - tunnel.cameraAt(ms - Shutter), depth, presence, lite)
            }
        }
        // Nothing is moving: the time to set a word that will be wanted soon, one to a frame.
        if (moved < 0.012f) (front + 1..front + 9).firstOrNull { it in tunnel.words.indices && it !in prints }?.let(::printOf)
    }
}

/** Full at the front, dimmer with each place back, and gone soon after it has passed. */
private fun wordAlpha(depth: Float): Float = when {
    depth >= 4f -> 0f
    depth >= 3f -> 0.16f * (4f - depth)
    depth >= 2f -> 0.16f + 0.24f * (3f - depth)
    depth >= 1f -> 0.40f + 0.34f * (2f - depth)
    depth >= 0f -> 0.74f + 0.26f * (1f - depth)
    depth >= -0.35f -> 1f
    else -> (1f - (-0.35f - depth) / 0.60f).coerceIn(0f, 1f)
}

/**
 * A word set once, as a picture: [image] is the type with its icon, [halo] the light around it at a quarter
 * of the size. A smear reads the word two dozen times over, which type this large can't be as outlines;
 * and they are Skia's own images, since Compose uploads an ImageBitmap afresh for every draw of it.
 */
private class WordPrint(val image: Image, val halo: Image, val width: Float, val height: Float, val bleed: Float) {
    val shader = image.makeShader(FilterTileMode.DECAL, FilterTileMode.DECAL, SamplingMode.LINEAR)
}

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
                // Inter's bold, filled out to the weight the stage is set in.
                drawText(layout, Color.White, drawStyle = Stroke(layout.size.height * 0.019f, join = StrokeJoin.Round))
                if (picture != null) translate(layout.size.width + gap, (height - cap) / 2f) { with(picture) { draw(Size(cap, cap), 1f, ColorFilter.tint(Color.White)) } }
            }
        }
        return Image.makeFromBitmap(image.asSkiaBitmap().setImmutable())
    }
    // Blurred heavily enough that nothing of the letters' own edge is left to show beside the sharp ones.
    val light = draw(fit * 0.25f, bleed)
    val halo = ImageBitmap(light.width, light.height)
    halo.asSkiaBitmap().let { soft ->
        SkCanvas(soft).use { it.drawImage(light, 0f, 0f, Paint().apply { imageFilter = ImageFilter.makeBlur(14.dp.toPx() * 0.25f, 14.dp.toPx() * 0.25f, FilterTileMode.DECAL) }) }
    }
    light.close()
    return WordPrint(draw(fit, 0f), Image.makeFromBitmap(halo.asSkiaBitmap().setImmutable()), width, height, bleed)
}

/** How fast a word shrinks with each place back: the next at 0.55 of the size, the one after at 0.38. */
private const val Recede = 0.82f

/** One word, [depth] places from the camera: the same perspective moves it down, outward and closer at once. */
private fun DrawScope.word(word: StageWord, print: WordPrint, depth: Float, alpha: Float, glow: Float) {
    val near = 1f / (1f + Recede * depth).coerceAtLeast(0.13f)
    val fit = minOf(1f, size.width * 0.70f / print.width)
    val scale = near * fit
    // Long words take the middle; short ones swing out to their side.
    val swing = word.side * size.width * 0.056f * (1f - 0.8f * print.width * fit / (size.width * 0.70f)) * maxOf(near, 0.75f)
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

/**
 * The same word while the camera moves: everything it passed through while the shutter was open, from
 * [before] to [now], gathered along the lines that run out of the vanishing point. One pass over the
 * ground it covers, so a word flying past the camera costs about what one standing still does.
 */
private fun DrawScope.smear(word: StageWord, print: WordPrint, before: Float, now: Float, alpha: Float, lite: Boolean) {
    fun nearAt(depth: Float) = 1f / (1f + Recede * depth).coerceAtLeast(0.13f)
    val from = nearAt(before)
    val to = nearAt(now)
    val fit = minOf(1f, size.width * 0.70f / print.width)
    val swing = word.side * size.width * 0.056f * (1f - 0.8f * print.width * fit / (size.width * 0.70f))
    val slant = if (word.slanted) 0.16f else 0f
    var left = size.width
    var top = size.height
    var right = 0f
    var bottom = 0f
    for (near in floatArrayOf(from, to)) {
        val x = size.width / 2f + swing * maxOf(near, 0.75f)
        val y = size.height * (VanishY + 0.375f * near)
        val h = print.height * fit * near / 2f
        val w = print.width * fit * near / 2f + h * slant
        left = minOf(left, x - w)
        right = maxOf(right, x + w)
        top = minOf(top, y - h)
        bottom = maxOf(bottom, y + h)
    }
    left = left.coerceAtLeast(0f)
    top = top.coerceAtLeast(0f)
    right = right.coerceAtMost(size.width)
    bottom = bottom.coerceAtMost(size.height)
    if (right <= left || bottom <= top) return
    val shader = RuntimeShaderBuilder(if (lite) SmearLite else Smear).apply {
        child("word", print.shader)
        uniform("vanish", size.width / 2f, size.height * VanishY)
        uniform("path", swing, size.height * 0.375f)
        uniform("near", from, to)
        uniform("span", print.width / 2f, print.height / 2f)
        uniform("texel", print.image.width / print.width, fit)
        uniform("slant", slant)
        uniform("strength", alpha)
    }.makeShader()
    drawRect(ShaderBrush(shader.asComposeShader()), Offset(left, top), Size(right - left, bottom - top))
    shader.close()
}

private fun smearEffect(taps: Int) = RuntimeEffect.makeForShader(
    """
uniform shader word;
uniform float2 vanish;
uniform float2 path;
uniform float2 near;
uniform float2 span;
uniform float2 texel;
uniform float slant;
uniform float strength;

half4 main(float2 p) {
    // A different start for every pixel: what would be separate copies of the word becomes grain too fine to see.
    float start = fract(52.9829189 * fract(dot(p, float2(0.06711056, 0.00583715))));
    half4 sum = half4(0.0);
    for (int i = 0; i < $taps; i++) {
        float t = (float(i) + start) / float($taps);
        float n = mix(near.x, near.y, t);
        float2 v = p - vanish - float2(path.x * max(n, 0.75), path.y * n);
        v.x += slant * v.y;
        float2 u = v / (n * texel.y) + span;
        sum += word.eval(u * texel.x);
    }
    return sum * half(strength / float($taps));
}
""",
)

private val Smear by lazy { smearEffect(26) }
private val SmearLite by lazy { smearEffect(12) }

private val Smooth = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)

private fun DrawScope.stretch(image: Image, from: Float, width: Float, height: Float, alpha: Float) = drawIntoCanvas { canvas ->
    Paint().use { paint ->
        paint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        canvas.skiaCanvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), Rect.makeXYWH(from, from, width, height), Smooth, paint, true)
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

private val EdgeEffect by lazy { RuntimeEffect.makeForShader(EdgeLight) }

/**
 * Light around the rim of the window: two bands of white, opposite each other and always on the move, each
 * a little over a third of the way round. A band is solid at the very edge, thickest in its middle and
 * drawn out to nothing at its ends, and its glow falls well into the picture. `level` is the sound, which
 * the bands and their glow swell with; `energy` is the last word's impact, which the wisps answer to.
 */
private const val EdgeLight = """
uniform float2 size;
uniform float time;
uniform float energy;
uniform float level;
uniform float beams;
uniform float unit;
uniform float wisps;
uniform float3 tint;

// Light thrown through moving water: a few bright threads that wander, part and fade.
float strand(float2 q, float at, float bend, float seed) {
    float y = at + bend * sin(q.x * 3.1 + time * 0.23 + seed) + 0.11 * sin(q.x * 7.3 - time * 0.31 + seed * 2.0) + 0.035 * sin(q.x * 17.0 + time * 0.47);
    float d = q.y - y;
    float alive = smoothstep(0.15, 0.95, 0.5 + 0.5 * sin(q.x * 5.2 + seed * 3.0 - time * 0.29));
    return (0.55 * exp(-abs(d) / (d > 0.0 ? 0.055 : 0.012)) + 1.25 * exp(-abs(d) / 0.0065)) * alive;
}

// How far round the rim, 0 to 1, the point lies that p is seen against from the middle.
float around(float2 q) {
    float m = max(max(abs(q.x), abs(q.y)), 0.0001);
    float2 e = q / m * size * 0.5;
    float w = size.x;
    float h = size.y;
    float s;
    if (abs(q.y) >= abs(q.x)) {
        s = q.y < 0.0 ? e.x + w * 0.5 : w + h + (w * 0.5 - e.x);
    } else {
        s = q.x > 0.0 ? w + e.y + h * 0.5 : 2.0 * w + h + (h * 0.5 - e.y);
    }
    return s / (2.0 * (w + h));
}

float band(float s, float head, float span) {
    float d = fract(s - head) / span;
    if (d >= 1.0) return 0.0;
    return smoothstep(0.0, 0.42, d) * (1.0 - smoothstep(0.58, 1.0, d));
}

half4 main(float2 p) {
    float2 c = size * 0.5;
    float2 q = (p - c) / c;
    float d = min(min(p.x, size.x - p.x), min(p.y, size.y - p.y));
    float light = 0.0;
    if (beams > 0.0) {
        float s = around(q);
        float turn = time * 0.062 + 0.02 * sin(time * 0.37);
        float b = max(band(s, turn, 0.40), band(s, turn + 0.5, 0.37));
        float swell = 0.80 + 0.20 * sin(s * 40.0 - time * 2.3) * sin(s * 17.0 + time * 1.3);
        float power = b * (0.72 + 0.28 * level);
        float thick = unit * (0.8 + (6.0 + 7.0 * level) * b * b * swell);
        float core = (1.0 - smoothstep(thick * 0.55, thick + unit, d)) * min(1.0, b * 2.4);
        float glow = exp(-d / (unit * (7.0 + 11.0 * level))) * 0.70
                   + exp(-d / (unit * (34.0 + 40.0 * level))) * 0.40
                   + exp(-d / (unit * (130.0 + 90.0 * level))) * 0.17;
        light = clamp(core + glow * power, 0.0, 1.0) * beams;
    }

    float smoke = 0.0;
    if (wisps > 0.5) {
        float left = (strand(q, 0.12, 0.30, 0.7) + 0.7 * strand(q, 0.52, 0.16, 2.9)) * smoothstep(0.35, 0.8, -q.x);
        float right = (strand(q, 0.30, 0.26, 4.1) + 0.7 * strand(q, -0.22, 0.18, 1.8)) * smoothstep(0.35, 0.8, q.x);
        smoke = (left + right) * (0.10 + 0.14 * energy) * (1.0 - smoothstep(0.6, 1.0, abs(q.y)));
    }
    half3 cool = half3(0.95, 0.98, 1.0) * half3(mix(tint, float3(1.0), smoothstep(0.75, 1.0, light)));
    float v = clamp(light + smoke, 0.0, 1.0);
    return half4(cool * v, v);
}
"""
