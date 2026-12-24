/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.lyricsflow.immersive

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.lyricsflow.LyricLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** The looks the immersive stage can take. [keepsClock] is whether the stage's clock belongs in it. */
internal enum class StageStyle(val id: String, val label: Int, val keepsClock: Boolean) {
    Tunnel("TUNNEL", R.string.immersive_style_tunnel, true),
    Perimeter("PERIMETER", R.string.immersive_style_perimeter, true),
    Constellation("CONSTELLATION", R.string.immersive_style_constellation, true),
    Highlighter("HIGHLIGHTER", R.string.immersive_style_highlighter, false),
    Bubbles("BUBBLES", R.string.immersive_style_bubbles, false),
    Poster("POSTER", R.string.immersive_style_poster, false),
    Spotlight("SPOTLIGHT", R.string.immersive_style_spotlight, true),
    ;

    companion object {
        fun of(id: String?): StageStyle = entries.firstOrNull { it.id == id } ?: Tunnel
    }
}

/**
 * The atmosphere sliders, live. The settings only hear of a change when a slider is let go of; the stage reads
 * these while drawing, so dragging one restyles the stage without recomposing it.
 */
@Stable
internal class Atmosphere(intensity: Float, glow: Float, motion: Float) {
    var intensity by mutableFloatStateOf(intensity)
    var glow by mutableFloatStateOf(glow)
    var motion by mutableFloatStateOf(motion)

    fun reset() {
        intensity = Intensity
        glow = Glow
        motion = Motion
    }

    companion object {
        const val Intensity = 0.7f
        const val Glow = 0.6f
        const val Motion = 0.6f
    }
}

/** One line of the song, word by word: where each word sits in [text] and when it is sung. */
internal class SungLine(
    val text: String,
    private val starts: IntArray,
    private val ends: IntArray,
    private val times: LongArray,
    private val untils: LongArray,
) {
    val words: Int get() = starts.size
    val startMs: Long get() = times[0]

    fun startOf(i: Int): Long = times[i]
    fun word(i: Int): String = text.substring(starts[i], ends[i])
    fun range(i: Int): IntRange = starts[i] until ends[i]

    /** The last word begun by [ms], or -1. */
    fun wordAt(ms: Long): Int {
        var i = -1
        while (i + 1 < times.size && times[i + 1] <= ms) i++
        return i
    }

    /** How much of word [i] has been sung at [ms], 0 to 1. */
    fun sung(i: Int, ms: Long): Float = ((ms - times[i]).toFloat() / (untils[i] - times[i]).coerceAtLeast(1L)).coerceIn(0f, 1f)

    companion object {
        /** The lead words of [lines], each where it stands in its line; background echoes and gaps left out. */
        fun of(lines: List<LyricLine>): List<SungLine> {
            val sung = lines.filter { it.text.isNotBlank() }
            return sung.mapIndexed { index, line ->
                val spans = line.wordSpans
                val lead = line.words.indices.filter { line.words[it].text.isNotBlank() && spans[it].last < line.text.length }
                if (lead.isEmpty()) {
                    val until = line.sungUntilMs ?: sung.getOrNull(index + 1)?.timeMs ?: (line.timeMs + 4_000)
                    return@mapIndexed SungLine(line.text, intArrayOf(0), intArrayOf(line.text.length), longArrayOf(line.timeMs), longArrayOf(until))
                }
                SungLine(
                    line.text,
                    IntArray(lead.size) { spans[lead[it]].first },
                    IntArray(lead.size) { spans[lead[it]].first + line.words[lead[it]].text.trimEnd().length },
                    LongArray(lead.size) { line.words[lead[it]].startMs },
                    LongArray(lead.size) { line.words[lead[it]].endMs },
                )
            }
        }

        /** The line being sung at [ms], or -1 before the first. */
        fun indexAt(lines: List<SungLine>, ms: Long): Int {
            var low = 0
            var high = lines.lastIndex
            while (low <= high) {
                val mid = (low + high) ushr 1
                if (lines[mid].startMs - Lead <= ms) low = mid + 1 else high = mid - 1
            }
            return high
        }

        /** A line moves into place a little before it is sung, so its first word isn't already late. */
        const val Lead = 160L
    }
}

/** Everything a style draws from, gathered so each style's signature stays short. */
internal class StyleScene(
    val lines: List<SungLine>,
    val now: () -> Long,
    val pulse: StagePulse,
    val air: Atmosphere,
    val colors: List<Color>,
    val title: String,
    val artist: String,
    /** One of the stage's own pixels, which small things are counted in. */
    val unit: Float,
    /** How round the screen's own corners are, for light that runs along its edge. */
    val corner: Float,
    val still: Boolean,
    val lite: Boolean,
    val pureBlack: Boolean,
) {
    /** Motion as the slider sets it, none at all under reduced motion. */
    val motion: Float get() = if (still) 0f else air.motion

    /** How lively the music is right now, 0 to 1: the eased loudness, lifted a little on each new word. */
    val beat: Float get() = (pulse.level * 0.8f + (pulse.energy - 0.4f).coerceAtLeast(0f) * 0.5f).coerceIn(0f, 1f)
}

private val DrawScope.upright: Boolean get() = size.height > size.width

/** What type is sized from: the height of a stage on its side, and most of the width of an upright one. */
private val DrawScope.basis: Float get() = if (upright) minOf(size.width * 1.22f, size.height) else minOf(size.height, size.width * 0.7f)

private val StageSans = FontFamily(Font(R.font.sfprodisplaybold, FontWeight.Bold))

private fun stageType(weight: FontWeight) = TextStyle(fontFamily = StageSans, fontWeight = weight, lineHeight = 1.22.em, letterSpacing = (-0.018).em)

/** Draws [style] (any but [StageStyle.Tunnel], which ImmersiveLyrics draws itself) over the whole stage. */
@Composable
internal fun StyledStage(style: StageStyle, scene: StyleScene) {
    when (style) {
        StageStyle.Perimeter -> PerimeterNight(scene)
        StageStyle.Constellation -> Constellation(scene)
        StageStyle.Highlighter -> EditorialHighlighter(scene)
        StageStyle.Bubbles -> TactileBubbles(scene)
        StageStyle.Poster -> KineticPoster(scene)
        StageStyle.Spotlight -> SpotlightStage(scene)
        StageStyle.Tunnel -> Unit
    }
}

// ---- Type, set once per line ------------------------------------------------------------------------------

/** A line set in type, with the box of each of its words and the row each falls on. */
private class SetLine(val layout: TextLayoutResult, val boxes: Array<Rect>, val rows: IntArray) {
    val height: Float get() = layout.size.height.toFloat()
    val left: Float = (0 until layout.lineCount).minOf { layout.getLineLeft(it) }
    val right: Float = (0 until layout.lineCount).maxOf { layout.getLineRight(it) }
}

private fun TextMeasurer.set(line: SungLine, style: TextStyle, width: Int): SetLine {
    val layout = measure(line.text, style, constraints = Constraints(maxWidth = width.coerceAtLeast(1)))
    val rows = IntArray(line.words)
    val boxes = Array(line.words) { i ->
        val range = line.range(i)
        val row = layout.getLineForOffset(range.first)
        rows[i] = row
        val left = layout.getHorizontalPosition(range.first, true)
        val right = if (range.isEmpty() || layout.getLineForOffset(range.last) != row) layout.getLineRight(row) else layout.getHorizontalPosition(range.last + 1, true)
        Rect(minOf(left, right), layout.getLineTop(row), maxOf(left, right), layout.getLineBottom(row))
    }
    return SetLine(layout, boxes, rows)
}

/** Lines set for one size of stage and type; set again when either changes. Only the lines near the singing are kept. */
private class LineCache<T> {
    private var key: Any? = null
    private val kept = HashMap<Int, T>()

    fun get(i: Int, key: Any, make: () -> T): T {
        if (key != this.key) {
            kept.clear()
            this.key = key
        }
        if (kept.size > 48 && i !in kept) kept.clear()
        return kept.getOrPut(i, make)
    }
}

/**
 * Hands [each] the sung stretch of every row of [set] at [ms]: rows before the word being sung are sung to their
 * end, and the row it is on up to how far through it the singer has got.
 */
private inline fun SetLine.sungRows(line: SungLine, ms: Long, each: (top: Float, bottom: Float, left: Float, right: Float) -> Unit) {
    val at = line.wordAt(ms)
    if (at < 0) return
    var row = rows[0]
    var left = boxes[0].left
    var right = left
    for (i in 0..at) {
        val box = boxes[i]
        if (rows[i] != row) {
            each(layout.getLineTop(row), layout.getLineBottom(row), left, right)
            row = rows[i]
            left = box.left
            right = box.left
        }
        right = maxOf(right, box.left + box.width * if (i < at) 1f else line.sung(i, ms))
    }
    each(layout.getLineTop(row), layout.getLineBottom(row), left, right)
}

/** The line in [dim], and over it in [lit] as far as it has been sung. */
private fun DrawScope.drawSung(set: SetLine, line: SungLine, ms: Long, at: Offset, dim: Color, lit: Color, alpha: Float = 1f) {
    drawText(set.layout, dim, at, alpha = alpha)
    set.sungRows(line, ms) { top, bottom, _, right ->
        if (right > set.left) clipRect(0f, at.y + top, at.x + right, at.y + bottom) { drawText(set.layout, lit, at, alpha = alpha) }
    }
}

/** Where the song stands as a place in its list of lines: 4.0 is the fifth line, 3.5 half way from the fourth. */
private fun focusAt(lines: List<SungLine>, ms: Long, glideMs: Float): Float {
    val i = SungLine.indexAt(lines, ms)
    if (i < 0) return -1f
    if (glideMs <= 1f) return i.toFloat()
    val t = ((ms - lines[i].startMs + SungLine.Lead) / glideMs).coerceIn(0f, 1f)
    return i - 1 + t * t * (3f - 2f * t)
}

/**
 * Stacks lines down the stage with [focus] at [anchor]: [each] is handed every line on screen and the middle of
 * it, from the top. [height] is a line's height, [gap] the space between two.
 */
private fun DrawScope.stack(count: Int, focus: Float, anchor: Float, gap: Float, height: (Int) -> Float, each: (i: Int, middle: Float) -> Unit) {
    fun h(i: Int) = if (i in 0 until count) height(i) else 0f
    fun step(i: Int) = h(i) / 2f + gap + h(i + 1) / 2f
    val base = floor(focus).toInt()
    val middle = anchor - (focus - base) * step(base)
    var first = base
    var y = middle
    while (first > 0 && y - h(first) / 2f > -size.height * 0.2f) {
        y -= step(first - 1)
        first--
    }
    var i = first
    while (i < count && y - h(i) / 2f < size.height * 1.2f) {
        if (i >= 0) each(i, y)
        y += step(i)
        i++
    }
}

private fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** Eases out past the mark and back, as a thing does that was thrown into place. */
private fun overshoot(t: Float, by: Float = 1.6f): Float {
    val x = t.coerceIn(0f, 1f) - 1f
    return 1f + x * x * ((by + 1f) * x + by)
}

private fun hsv(color: Color): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(color.toArgb(), it); it[0] /= 360f }

private fun fromHsv(h: Float, s: Float, v: Float): Color = Color(android.graphics.Color.HSVToColor(floatArrayOf(h * 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))))

/** The cover's boldest colour, or [fallback] for a cover with none. */
private fun List<Color>.boldest(fallback: Color): Color = maxByOrNull { hsv(it).let { c -> c[1] * c[2] } } ?: fallback

// ---- Perimeter Night --------------------------------------------------------------------------------------

/**
 * Light baked around the rim once for a size of screen, at a quarter of its pixels: a tight glow and a wide one,
 * tinted and faded as they are drawn. Nothing here is blurred again until the screen turns.
 */
private class RimGlow {
    private var key: Any? = null
    var tight: ImageBitmap? = null
        private set
    var wide: ImageBitmap? = null
        private set

    fun at(size: Size, corner: Float, unit: Float) {
        val next = size to corner
        if (next == key) return
        key = next
        tight = bake(size, corner, unit * 5f, unit * 4.4f)
        wide = bake(size, corner, unit * 14f, unit * 28f)
    }

    private fun bake(size: Size, corner: Float, line: Float, blur: Float): ImageBitmap {
        val w = (size.width / 4f).roundToInt().coerceAtLeast(8)
        val h = (size.height / 4f).roundToInt().coerceAtLeast(8)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = line
            maskFilter = BlurMaskFilter(blur.coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
        }
        // On the very edge: the half outside the screen is lost, and the glow falls inward.
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            .also { android.graphics.Canvas(it).drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), corner / 4f, corner / 4f, paint) }
            .asImageBitmap()
    }
}

private fun DrawScope.stretchTinted(image: ImageBitmap, color: Color, alpha: Float) =
    drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = alpha, colorFilter = ColorFilter.tint(color, BlendMode.Modulate))

/**
 * A light that runs [around] the rim, as stops of a sweep: bright where the runner is, low elsewhere. Sixteen
 * stops are plenty for a band this soft.
 */
private fun runner(center: Offset, phase: Float, low: Color, high: Color): Brush {
    val stops = Array(17) { k ->
        val a = k / 16f
        val d = abs(((a - phase) % 1f + 1.5f) % 1f - 0.5f)
        val e = abs(((a - phase - 0.5f) % 1f + 1.5f) % 1f - 0.5f)
        val lit = (exp(-d * d * 40f) + 0.55f * exp(-e * e * 60f)).coerceAtMost(1f)
        a to lerp(low, high, lit)
    }
    return Brush.sweepGradient(*stops, center = center)
}

@Composable
private fun PerimeterNight(scene: StyleScene) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val sets = remember(scene.lines) { LineCache<SetLine>() }
    val rim = remember { RimGlow() }
    val type = stageType(FontWeight.Bold).copy(letterSpacing = (-0.03).em, textAlign = TextAlign.Center)
    val warm = scene.colors.firstOrNull()?.let { lerp(it, Color.White, 0.30f) } ?: Color(0xFFFFB067)
    Canvas(Modifier.fillMaxSize()) {
        drawRect(if (scene.pureBlack) Color.Black else Color(0xFF030304))
        val air = scene.air
        val t = scene.pulse.seconds
        val beat = scene.beat
        val breath = air.intensity * (0.62f + 0.38f * beat)
        val u = scene.unit
        rim.at(size, scene.corner, u)
        rim.wide?.takeIf { !scene.lite && air.glow > 0.02f }?.let { stretchTinted(it, warm, (air.glow * 1.3f * breath).coerceIn(0f, 1f)) }
        rim.tight?.let { stretchTinted(it, warm, ((0.6f + 0.4f * air.glow) * breath * 1.8f).coerceIn(0f, 1f)) }

        // The running light: a thin core on the very edge, brightest where the runner has got to.
        val phase = t * 0.045f * (0.3f + 1.4f * scene.motion)
        val core = lerp(warm, Color.White, 0.65f)
        val peak = (0.45f + 0.75f * air.intensity).coerceAtMost(1f)
        val brush = runner(center, phase, core.copy(alpha = peak * (0.62f + 0.18f * beat)), core.copy(alpha = peak))
        drawRoundRect(brush, cornerRadius = CornerRadius(scene.corner), style = Stroke(u * (6f + 4f * beat * air.intensity)))
        if (!scene.lite) drawRoundRect(brush, cornerRadius = CornerRadius(scene.corner), alpha = 0.30f * air.glow, style = Stroke(u * 24f))

        val ms = scene.now()
        val width = (size.width * if (upright) 0.86f else 0.78f).roundToInt()
        val style = type.copy(fontSize = (basis * 0.068f).toSp())
        fun setOf(i: Int) = sets.get(i, size to style) { measurer.set(scene.lines[i], style, width) }
        val focus = focusAt(scene.lines, ms, 520f * (0.4f + scene.motion))
        val ink = lerp(warm, Color.White, 0.45f)
        stack(scene.lines.size, focus, size.height * 0.54f, basis * 0.035f, { setOf(it).height }) { i, middle ->
            val far = abs(i - focus)
            val alpha = when {
                i < focus -> (1f - far * 1.4f).coerceIn(0f, 1f)
                else -> (1f - far * 0.55f).coerceIn(0f, 1f)
            }
            if (alpha <= 0.01f) return@stack
            val set = setOf(i)
            drawSung(set, scene.lines[i], ms, Offset(size.width / 2f - (set.left + set.right) / 2f, middle - set.height / 2f), ink.copy(alpha = 0.30f), ink, alpha)
        }
    }
}

// ---- Constellation ----------------------------------------------------------------------------------------

/** A four-pointed glint, one unit across, pinched at the waist; scaled to whatever star it marks. */
private val Glint: Path by lazy {
    Path().apply {
        moveTo(0f, -1f)
        quadraticTo(0.1f, -0.1f, 1f, 0f)
        quadraticTo(0.1f, 0.1f, 0f, 1f)
        quadraticTo(-0.1f, 0.1f, -1f, 0f)
        quadraticTo(-0.1f, -0.1f, 0f, -1f)
        close()
    }
}

private fun DrawScope.glint(at: Offset, radius: Float, color: Color, turn: Float = 0f) {
    if (radius <= 0.2f) return
    withTransform({
        translate(at.x, at.y)
        rotate(turn, Offset.Zero)
        scale(radius, radius, Offset.Zero)
    }) { drawPath(Glint, color) }
}

/** Where each word of line [index] hangs: across the stage in a zigzag, its peaks and dips seeded by the line. */
private fun DrawScope.starsOf(line: SungLine, index: Int): Array<Offset> {
    val random = Random(index * 7919 + 13)
    val n = line.words
    val up = random.nextBoolean()
    // An upright stage is too narrow for a line of words side by side: there they climb down it instead.
    if (upright) return Array(n) { i ->
        val side = if ((i % 2 == 0) == up) -1f else 1f
        val down = if (n == 1) 0.5f else i / (n - 1f)
        Offset(size.width * (0.46f + side * (0.14f + random.nextFloat() * 0.16f)), size.height * (0.34f + 0.42f * down))
    }
    return Array(n) { i ->
        val across = if (n == 1) 0.5f else 0.13f + 0.74f * i / (n - 1)
        val side = if ((i % 2 == 0) == up) -1f else 1f
        val x = size.width * (across + (random.nextFloat() - 0.5f) * 0.05f)
        val y = size.height * (0.60f + side * (0.05f + random.nextFloat() * 0.07f))
        Offset(x, y)
    }
}

private class Speckle(random: Random) {
    val x = random.nextFloat()
    val y = random.nextFloat()
    val r = 0.4f + random.nextFloat() * random.nextFloat() * 1.4f
    val light = 0.15f + random.nextFloat() * 0.45f
    val beat = random.nextFloat() * 6.28f
}

@Composable
private fun Constellation(scene: StyleScene) {
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val labels = remember(scene.lines) { LineCache<List<TextLayoutResult>>() }
    val heroes = remember(scene.lines) { LineCache<TextLayoutResult>() }
    val sky = remember { List(150) { Speckle(Random(it * 4021 + 5)) } }
    val small = stageType(FontWeight.Medium)
    val hero = stageType(FontWeight.Bold).copy(letterSpacing = (-0.03).em)
    Canvas(Modifier.fillMaxSize()) {
        val air = scene.air
        if (scene.pureBlack) drawRect(Color.Black) else drawRect(Brush.verticalGradient(listOf(Color(0xFF0C1019), Color(0xFF05060A))))
        val t = scene.pulse.seconds
        val u = scene.unit
        val twinkle = if (scene.lite) 0f else scene.motion
        sky.forEach { s ->
            val shimmer = 1f - twinkle * 0.5f * (0.5f + 0.5f * sin(t * 1.3f + s.beat))
            drawCircle(Color.White, s.r * u, Offset(s.x * size.width, s.y * size.height), alpha = s.light * shimmer * (0.4f + 0.6f * air.intensity))
        }

        val ms = scene.now()
        val at = SungLine.indexAt(scene.lines, ms)
        if (at < 0) return@Canvas
        val labelStyle = small.copy(fontSize = (basis * 0.018f).coerceAtLeast(13.dp.toPx()).toSp())
        val heroStyle = hero.copy(fontSize = (basis * 0.056f).toSp())
        val key = size to labelStyle
        val entered = ((ms - scene.lines[at].startMs + SungLine.Lead) / 480f).coerceIn(0f, 1f)
        val glow = air.glow
        val ray = Color.White
        for (i in (at - 1)..at) {
            if (i < 0) continue
            val line = scene.lines[i]
            val fade = if (i == at) smooth(entered) else 1f - smooth(entered)
            if (fade <= 0.01f) continue
            val stars = starsOf(line, i)
            val word = if (i == at) line.wordAt(ms) else line.words - 1
            val words = labels.get(i, key) { List(line.words) { w -> measurer.measure(line.word(w), labelStyle, maxLines = 1, softWrap = false) } }
            // The lines between stars: each drawn out as the word it leads to is sung, a few strung across as well.
            val stroke = 1.1.dp.toPx()
            for (w in 1 until stars.size) {
                if (w > word) break
                val reach = if (w == word) smooth((ms - line.startOf(w)) / 260f) else 1f
                val from = stars[w - 1]
                drawLine(ray, from, from + (stars[w] - from) * reach, stroke, StrokeCap.Round, alpha = 0.72f * fade * air.intensity.coerceAtLeast(0.3f))
                if (w >= 2 && (w + i) % 3 == 0) drawLine(ray, stars[w - 2], stars[w], stroke * 0.7f, StrokeCap.Round, alpha = 0.22f * fade * reach)
            }
            stars.forEachIndexed { w, star ->
                val reached = w <= word
                val now = i == at && w == word
                val turn = t * 12f * scene.motion
                val r = if (reached) 4.5f * u else 2.6f * u
                if (!now) {
                    glint(star, r, ray.copy(alpha = (if (reached) 0.95f else 0.35f) * fade))
                    val x = (star.x + r + 3f * u).coerceAtMost(size.width - words[w].size.width - 10f * u)
                    drawText(words[w], Color.White, Offset(x, star.y - words[w].size.height - 1f * u), alpha = (if (reached) 0.86f else 0.30f) * fade)
                    return@forEachIndexed
                }
                // The word being sung: a starburst ringed in a fine circle, its name set large beside it.
                val pop = overshoot(((ms - line.startOf(w)) / 320f).coerceIn(0f, 1f))
                val swell = (1f + 0.18f * scene.beat * air.intensity) * pop
                if (glow > 0.02f) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.30f * glow * fade), Color.Transparent), star, 46f * u * swell), 46f * u * swell, star)
                drawCircle(ray, 20f * u * swell, star, alpha = 0.9f * fade, style = Stroke(1.4.dp.toPx()))
                glint(star, 26f * u * swell, ray.copy(alpha = fade), turn)
                glint(star, 9f * u * swell, ray.copy(alpha = fade), turn + 45f)
                val big = heroes.get(i * 1000 + w, size to heroStyle) { measurer.measure(line.word(w), heroStyle, maxLines = 1, softWrap = false) }
                val spot = Offset(
                    (star.x - big.size.width / 2f).coerceIn(24f * u, (size.width - big.size.width - 24f * u).coerceAtLeast(24f * u)),
                    star.y + 22f * u,
                )
                if (glow > 0.02f && !scene.lite) drawText(big, Color.White, spot, alpha = 0.18f * glow * fade, drawStyle = Stroke(6f * u, join = StrokeJoin.Round))
                // Said outright: a layout keeps the pen it was last drawn with, and that was the glow's.
                drawText(big, Color.White, spot, alpha = fade, drawStyle = Fill)
            }
        }
    }
}

/** A marker ink from [color]: lifted towards white until dark type on it reads as well as on paper. */
private fun highlighter(color: Color): Color {
    var ink = color
    var step = 0
    while (ink.luminance() < 0.45f && step++ < 12) ink = lerp(ink, Color.White, 0.12f)
    return ink
}

// ---- Editorial Highlighter --------------------------------------------------------------------------------

@Composable
private fun EditorialHighlighter(scene: StyleScene) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val sets = remember(scene.lines) { LineCache<SetLine>() }
    val masthead = remember(scene.title, scene.artist) { LineCache<Pair<TextLayoutResult, TextLayoutResult>>() }
    val serif = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, letterSpacing = (-0.01).em, lineHeight = 1.08.em)
    val caps = stageType(FontWeight.SemiBold).copy(letterSpacing = 0.22.em)
    val marker = scene.colors.boldest(Color(0xFFE4EE3B)).let { c -> hsv(c).let { fromHsv(it[0], 0.62f + 0.2f * it[1], 1f) } }.let { highlighter(it) }
    val paper = if (scene.pureBlack) Color.Black else Color(0xFFF1EEE6)
    val ink = if (scene.pureBlack) Color(0xFFF2EFE6) else Color(0xFF16150F)
    val onMarker = Color(0xFF0F0E0A)
    Canvas(Modifier.fillMaxSize()) {
        drawRect(paper)
        val air = scene.air
        val u = scene.unit
        val margin = size.width * if (upright) 0.075f else 0.09f
        val foot = size.height * if (upright) 0.88f else 0.93f
        val column = size.width - margin * 2f

        // The masthead: the song in spaced capitals over a hairline, the artist at the other end.
        val capStyle = caps.copy(fontSize = (basis * 0.016f).coerceAtLeast(11.dp.toPx()).toSp())
        val (name, by) = masthead.get(0, size to capStyle) {
            measurer.measure(scene.title.uppercase(), capStyle, overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false, constraints = Constraints(maxWidth = (column * 0.6f).roundToInt())) to
                measurer.measure(scene.artist.uppercase(), capStyle, overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false, constraints = Constraints(maxWidth = (column * 0.38f).roundToInt()))
        }
        val headY = size.height * if (upright) 0.075f else 0.07f
        drawText(name, ink, Offset(margin, headY), alpha = 0.82f)
        drawText(by, ink, Offset(size.width - margin - by.size.width, headY), alpha = 0.55f)
        val rule = headY + name.size.height + 10f * u
        drawLine(ink.copy(alpha = 0.55f), Offset(margin, rule), Offset(size.width - margin, rule), 1.dp.toPx())
        drawLine(ink.copy(alpha = 0.55f), Offset(margin, foot), Offset(size.width - margin, foot), 1.dp.toPx())

        val ms = scene.now()
        val style = serif.copy(fontSize = (basis * 0.074f).toSp())
        fun setOf(i: Int) = sets.get(i, size to style) { measurer.set(scene.lines[i], style, column.roundToInt()) }
        val focus = focusAt(scene.lines, ms, 360f + 380f * scene.motion)
        val now = SungLine.indexAt(scene.lines, ms)
        clipRect(0f, rule + 2f * u, size.width, foot - 2f * u) {
            stack(scene.lines.size, focus, size.height * 0.47f, basis * 0.028f, { setOf(it).height }) { i, middle ->
                val set = setOf(i)
                val line = scene.lines[i]
                val enter = if (i == now) smooth((ms - line.startMs + SungLine.Lead) / 420f) else 1f
                val at = Offset(margin + (1f - enter) * 26f * u * scene.motion, middle - set.height / 2f)
                if (i != now) {
                    drawText(set.layout, ink, at, alpha = if (i < now) 0.24f else 0.40f)
                    return@stack
                }
                drawText(set.layout, ink, at, alpha = 0.88f)
                // The marker goes down behind the sung words, a touch uneven at its ends, and they turn dark on it.
                val pad = set.height / set.layout.lineCount * 0.10f
                set.sungRows(line, ms) { top, bottom, left, right ->
                    if (right <= left) return@sungRows
                    val h = bottom - top
                    val block = Rect(at.x + left - pad, at.y + top + h * 0.12f, at.x + right + pad, at.y + bottom - h * 0.04f)
                    if (air.glow > 0.02f) {
                        drawRoundRect(marker, block.topLeft - Offset(pad, pad), Size(block.width + pad * 2f, block.height + pad * 2f), CornerRadius(pad * 2f), alpha = 0.22f * air.glow)
                    }
                    val skew = h * 0.05f
                    val swipe = Path().apply {
                        moveTo(block.left + skew, block.top)
                        lineTo(block.right + skew * 0.4f, block.top + skew * 0.3f)
                        lineTo(block.right - skew * 0.2f, block.bottom)
                        lineTo(block.left - skew * 0.3f, block.bottom - skew * 0.2f)
                        close()
                    }
                    drawPath(swipe, marker, alpha = 0.55f + 0.45f * air.intensity)
                    clipRect(0f, at.y + top, at.x + right, at.y + bottom) { drawText(set.layout, onMarker, at) }
                }
            }
        }
        if (now >= 0) {
            val folio = "${now + 1} / ${scene.lines.size}"
            val mark = measurer.measure(folio, capStyle)
            drawText(mark, ink, Offset(margin, foot + 10f * u), alpha = 0.55f)
        }
    }
}

// ---- Tactile Bubbles --------------------------------------------------------------------------------------

@Composable
private fun TactileBubbles(scene: StyleScene) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val sets = remember(scene.lines) { LineCache<SetLine>() }
    val type = stageType(FontWeight.SemiBold).copy(letterSpacing = (-0.015).em)
    val top = scene.colors.getOrNull(0) ?: Color(0xFF2B3A78)
    val bottom = scene.colors.getOrNull(1) ?: Color(0xFF5A2C6E)
    val ink = Color(0xFF111216)
    Canvas(Modifier.fillMaxSize()) {
        val air = scene.air
        if (scene.pureBlack) {
            drawRect(Color.Black)
        } else {
            val depth = 0.28f + 0.30f * air.intensity
            drawRect(Brush.verticalGradient(listOf(lerp(Color.Black, top, depth), lerp(Color.Black, bottom, depth * 0.8f))))
        }
        val u = scene.unit
        val ms = scene.now()
        val style = type.copy(fontSize = (basis * if (upright) 0.046f else 0.044f).toSp())
        val most = (size.width * if (upright) 0.70f else 0.54f).roundToInt()
        val side = size.width * if (upright) 0.05f else 0.10f
        val padX = basis * 0.030f
        val padY = basis * 0.018f
        fun setOf(i: Int) = sets.get(i, size to style) { measurer.set(scene.lines[i], style, most) }
        val focus = focusAt(scene.lines, ms, 300f + 360f * scene.motion)
        val now = SungLine.indexAt(scene.lines, ms)
        stack(scene.lines.size, focus, size.height * 0.56f, basis * 0.026f, { setOf(it).height + padY * 2f }) { i, middle ->
            val set = setOf(i)
            val line = scene.lines[i]
            val wide = set.right - set.left + padX * 2f
            val tall = set.height + padY * 2f
            // Like a conversation: lines take turns at either side, the line being sung pulled in towards the middle.
            val leftSide = i % 2 == 0
            val home = if (leftSide) side else size.width - side - wide
            val lift = if (i == now) overshoot(((ms - line.startMs + SungLine.Lead) / 380f).coerceIn(0f, 1f), 1.2f + 1.4f * scene.motion) else 0f
            val x = home + (size.width / 2f - wide / 2f - home) * 0.18f * lift
            val box = Rect(x, middle - tall / 2f, x + wide, middle + tall / 2f)
            val far = abs(i - focus)
            val alpha = (1f - 0.24f * far).coerceIn(0.10f, 1f)
            val tilt = (if (leftSide) -1.2f else 1.2f) * scene.motion * (1f - lift)
            val corner = minOf(tall / 2f, 30f * u)
            withTransform({
                rotate(tilt, box.center)
                translate(0f, -10f * u * lift)
                scale(1f + 0.04f * lift, 1f + 0.04f * lift, box.center)
            }) {
                // Shadow in a few soft steps rather than a blur: it deepens as the bubble lifts.
                for (k in 1..3) {
                    val drop = (3f + 5f * lift) * k * u
                    drawRoundRect(Color.Black, box.topLeft + Offset(0f, drop), box.size, CornerRadius(corner), alpha = (0.07f + 0.05f * lift) * alpha)
                }
                if (i == now && air.glow > 0.02f) {
                    for (k in 1..2) {
                        val spread = 9f * k * u * (0.6f + 0.4f * scene.beat)
                        drawRoundRect(Color.White, box.topLeft - Offset(spread, spread), Size(box.width + spread * 2f, box.height + spread * 2f), CornerRadius(corner + spread), alpha = 0.07f * air.glow / k * lift)
                    }
                }
                val tail = CornerRadius(corner * 0.28f)
                val round = CornerRadius(corner)
                val shape = RoundRect(
                    box,
                    topLeft = round,
                    topRight = round,
                    bottomRight = if (leftSide) round else tail,
                    bottomLeft = if (leftSide) tail else round,
                )
                val fill = Path().apply { addRoundRect(shape) }
                val solid = 0.13f + 0.83f * lift
                drawPath(fill, Color.White, alpha = solid * alpha)
                // A lit top edge and a darker foot, so the bubble reads as something that could be pressed.
                drawPath(fill, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent, Color.Black.copy(alpha = 0.10f * lift)), box.top, box.bottom), alpha = alpha)
                drawPath(fill, Color.White, alpha = 0.16f * alpha * (1f - lift), style = Stroke(1.dp.toPx()))
                val at = Offset(box.left + padX - set.left, box.top + padY)
                if (i == now) {
                    drawSung(set, line, ms, at, lerp(Color.White, ink, lift).copy(alpha = 0.40f + 0.2f * (1f - lift)), lerp(Color.White, ink, lift))
                } else {
                    drawText(set.layout, Color.White, at, alpha = 0.80f * alpha)
                }
            }
        }
    }
}

// ---- Kinetic Poster ---------------------------------------------------------------------------------------

/** A poster's two colours from the cover: a deep, saturated ground and a bright ink that stands off it. */
private fun posterColors(colors: List<Color>): Pair<Color, Color> {
    if (colors.isEmpty()) return Color(0xFF1631D6) to Color(0xFFF1E93A)
    val main = hsv(colors.boldest(colors[0]))
    val ground = fromHsv(main[0], maxOf(main[1], 0.72f), 0.62f)
    val other = colors.firstOrNull { abs(it.luminance() - ground.luminance()) > 0.38f }
    val ink = other?.let { hsv(it).let { c -> fromHsv(c[0], maxOf(c[1], 0.55f), 1f) } } ?: fromHsv((main[0] + 0.5f) % 1f, 0.70f, 1f)
    return ground to if (abs(ink.luminance() - ground.luminance()) > 0.30f) ink else Color.White
}

@Composable
private fun KineticPoster(scene: StyleScene) {
    val measurer = rememberTextMeasurer(cacheSize = 24)
    val giants = remember(scene.lines) { LineCache<TextLayoutResult>() }
    val heads = remember(scene.lines) { LineCache<SetLine>() }
    val heavy = stageType(FontWeight.Black).copy(letterSpacing = (-0.055).em, lineHeight = 1.0.em)
    val (ground, ink) = remember(scene.colors) { posterColors(scene.colors) }
    Canvas(Modifier.fillMaxSize()) {
        val air = scene.air
        drawRect(if (scene.pureBlack) Color.Black else lerp(lerp(Color.Black, ground, 0.55f), ground, air.intensity))
        val u = scene.unit
        val ms = scene.now()
        val at = SungLine.indexAt(scene.lines, ms)
        if (at < 0) return@Canvas
        val line = scene.lines[at]
        val motion = scene.motion

        // The whole line, small, over the poster: what the giant word is part of.
        val headStyle = heavy.copy(fontSize = (basis * 0.040f).toSp(), textAlign = TextAlign.Center, letterSpacing = (-0.02).em)
        val headWidth = (size.width * 0.80f).roundToInt()
        val head = heads.get(at, size to headStyle) { measurer.set(line, headStyle, headWidth) }
        val headAt = Offset(size.width / 2f - (head.left + head.right) / 2f, size.height * 0.14f)
        drawSung(head, line, ms, headAt, ink.copy(alpha = 0.32f), ink)

        val giantStyle = heavy.copy(fontSize = (basis * 0.30f).toSp())
        fun giant(w: Int) = giants.get(at * 1000 + w, size to giantStyle) { measurer.measure(line.word(w), giantStyle, maxLines = 1, softWrap = false) }
        val w = line.wordAt(ms).coerceAtLeast(0)
        val word = giant(w)
        val spot = Offset(size.width / 2f, size.height * 0.57f)
        fun DrawScope.poster(print: TextLayoutResult, index: Int, since: Float, alpha: Float, leaving: Float) {
            val fit = minOf(size.width * 0.88f / print.size.width, size.height * 0.52f / print.size.height, 1.5f)
            val land = overshoot((since / 300f).coerceIn(0f, 1f), 1.4f)
            val side = if (index % 2 == 0) -1f else 1f
            // Thrown in from a side, a size too big and turned, and still growing a little while it is sung.
            val grow = 1f + 0.05f * motion * (since / 1_400f).coerceIn(0f, 1f) + 0.025f * scene.beat * air.intensity * motion
            val scale = fit * (1f + 0.45f * motion * (1f - land)) * grow * (1f + 0.25f * leaving)
            val turn = side * motion * (5f * (1f - land) + 1.6f)
            val shift = Offset(side * size.width * 0.07f * motion * (1f - land), -side * size.height * 0.05f * motion * (1f - land))
            withTransform({
                translate(spot.x + shift.x, spot.y + shift.y)
                rotate(turn, Offset.Zero)
                scale(scale, scale, Offset.Zero)
                translate(-print.size.width / 2f, -print.size.height / 2f)
            }) {
                if (air.glow > 0.02f) {
                    val drop = print.size.height * 0.035f * air.glow
                    drawText(print, lerp(Color.Black, ground, 0.35f), Offset(drop, drop), alpha = alpha * 0.85f, drawStyle = Fill)
                }
                // Filled, said outright: a layout keeps the pen it was last drawn with.
                drawText(print, ink, alpha = alpha, drawStyle = Fill)
                drawText(print, ink, alpha = alpha, drawStyle = Stroke(print.size.height * 0.012f, join = StrokeJoin.Round))
            }
        }
        val since = (ms - line.startOf(w)).toFloat().coerceAtLeast(0f)
        if (w > 0 && !scene.lite && motion > 0f) {
            val gone = (since / 200f).coerceIn(0f, 1f)
            if (gone < 1f) poster(giant(w - 1), w - 1, 1_000f, (1f - gone) * 0.6f, gone)
        }
        poster(word, w, since, 1f, 0f)

        scene.lines.getOrNull(at + 1)?.let { next ->
            val small = measurer.measure(next.text, heavy.copy(fontSize = (basis * 0.022f).coerceAtLeast(13.dp.toPx()).toSp(), letterSpacing = 0.em), overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false, constraints = Constraints(maxWidth = (size.width * 0.7f).roundToInt()))
            drawText(small, ink, Offset((size.width - small.size.width) / 2f, size.height * if (upright) 0.85f else 0.90f), alpha = 0.38f)
        }
        if (!scene.lite && air.glow > 0.02f) {
            // Print grain at the poster's edge: a frame of ink so the ground doesn't simply stop at the glass.
            drawRect(ink, alpha = 0.10f * air.glow, style = Stroke(10f * u))
        }
    }
}

// ---- Spotlight Stage --------------------------------------------------------------------------------------

private class Mote(random: Random) {
    val across = random.nextFloat() - 0.5f
    val start = random.nextFloat()
    val pace = 0.02f + random.nextFloat() * 0.04f
    val r = 0.6f + random.nextFloat() * 1.2f
}

@Composable
private fun SpotlightStage(scene: StyleScene) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val sets = remember(scene.lines) { LineCache<SetLine>() }
    val motes = remember { List(26) { Mote(Random(it * 3301 + 9)) } }
    val type = stageType(FontWeight.Bold).copy(letterSpacing = (-0.03).em, textAlign = TextAlign.Center)
    val warm = scene.colors.firstOrNull()?.let { lerp(Color.White, it, 0.18f) } ?: Color(0xFFFFF3DE)
    Canvas(Modifier.fillMaxSize()) {
        val air = scene.air
        drawRect(if (scene.pureBlack) Color.Black else Color(0xFF060606))
        val u = scene.unit
        val t = scene.pulse.seconds
        val ms = scene.now()
        val style = type.copy(fontSize = (basis * 0.060f).toSp())
        val width = (size.width * if (upright) 0.84f else 0.74f).roundToInt()
        fun setOf(i: Int) = sets.get(i, size to style) { measurer.set(scene.lines[i], style, width) }
        val focus = focusAt(scene.lines, ms, 300f + 420f * scene.motion)
        val now = SungLine.indexAt(scene.lines, ms)

        // Where the light lands: the middle of the line being sung, as the stack has put it.
        var poolY = size.height * 0.56f
        var poolHalf = size.width * 0.16f
        if (now >= 0) {
            val set = setOf(now)
            stack(scene.lines.size, focus, size.height * 0.56f, basis * 0.05f, { setOf(it).height }) { i, middle ->
                if (i == now) {
                    poolY = middle
                    poolHalf = maxOf((set.right - set.left) * 0.62f, size.width * 0.14f)
                }
            }
        }
        val breath = air.intensity * (0.72f + 0.28f * scene.beat)
        val sway = sin(t * 0.33f) * size.width * 0.018f * scene.motion
        val source = Offset(size.width / 2f + sway, -size.height * 0.10f)
        val foot = poolY + size.height * 0.05f
        // Lit most just above the floor it lands on and gone at that floor, so the beam has no hard foot.
        val beam = Brush.verticalGradient(
            0f to warm.copy(alpha = 0.02f),
            0.82f to warm.copy(alpha = 0.12f * breath),
            1f to Color.Transparent,
            startY = source.y,
            endY = foot + size.height * 0.04f,
        )
        // A few nested cones, each wider and fainter, stand in for the soft edge a real beam has.
        val layers = if (scene.lite || air.glow <= 0.02f) 1 else 3
        for (k in 0 until layers) {
            val wide = 1f + 0.22f * k
            val cone = Path().apply {
                moveTo(source.x - size.width * 0.025f * wide, source.y)
                lineTo(source.x + size.width * 0.025f * wide, source.y)
                lineTo(size.width / 2f + poolHalf * wide, foot + size.height * 0.04f)
                lineTo(size.width / 2f - poolHalf * wide, foot + size.height * 0.04f)
                close()
            }
            drawPath(cone, beam, alpha = if (k == 0) 1f else 0.45f * air.glow / k)
        }
        withTransform({ scale(1f, 0.30f, Offset(size.width / 2f, foot)) }) {
            drawCircle(Brush.radialGradient(listOf(warm.copy(alpha = 0.30f * breath), Color.Transparent), Offset(size.width / 2f, foot), poolHalf * 1.5f), poolHalf * 1.5f, Offset(size.width / 2f, foot))
        }
        drawCircle(
            Brush.radialGradient(listOf(warm.copy(alpha = 0.16f * breath * (0.4f + 0.6f * air.glow)), Color.Transparent), Offset(size.width / 2f, poolY), poolHalf * 1.25f),
            poolHalf * 1.25f, Offset(size.width / 2f, poolY),
        )
        if (!scene.lite && scene.motion > 0f) {
            motes.forEach { m ->
                val life = (m.start + scene.pulse.flight * m.pace * 4f) % 1f
                val y = source.y + (foot - source.y) * (1f - life)
                val spread = 0.025f + (poolHalf / size.width - 0.025f) * ((y - source.y) / (foot - source.y))
                val x = source.x + (size.width / 2f - source.x) * ((y - source.y) / (foot - source.y)) + m.across * spread * size.width * 1.6f
                drawCircle(warm, m.r * u, Offset(x, y), alpha = 0.35f * sin(life * PI.toFloat()) * breath)
            }
        }

        stack(scene.lines.size, focus, size.height * 0.56f, basis * 0.05f, { setOf(it).height }) { i, middle ->
            val far = abs(i - focus)
            // Out of the light everything falls away fast: the next line can just be made out, the rest barely.
            val alpha = when {
                far < 1f -> 1f - 0.84f * far
                else -> (0.16f * exp(-(far - 1f) * 0.9f)).coerceAtLeast(0.025f)
            } * if (upright) ((middle / size.height - 0.23f) / 0.09f).coerceIn(0f, 1f) else 1f
            val set = setOf(i)
            val at = Offset(size.width / 2f - (set.left + set.right) / 2f, middle - set.height / 2f)
            if (i == now) drawSung(set, scene.lines[i], ms, at, warm.copy(alpha = 0.42f), warm, alpha) else drawText(set.layout, warm, at, alpha = alpha * 0.9f)
        }
        drawRect(Brush.radialGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f + 0.3f * air.intensity), center = Offset(size.width / 2f, poolY), radius = maxOf(size.width, size.height) * 0.75f))
    }
}
