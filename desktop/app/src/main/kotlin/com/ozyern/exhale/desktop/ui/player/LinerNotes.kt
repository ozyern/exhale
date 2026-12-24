/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.ozyern.exhale.desktop.ui.NavIcons
import java.util.Random
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect

/** The inks and papers of a record sleeve's notes. */
internal object LinerInk {
    val Cream = Color(0xFFF6ECD9)
    val Faded = Color(0x52F6ECD9)
    val Gold = Color(0xFFD9B26A)
    val Brass = Color(0xFFB08A4A)
    val Tungsten = Color(0xFFFFC98A)
    val Walnut = Color(0xFF160F0B)
    val WalnutDeep = Color(0xFF0C0806)
}

/** A book serif with real italics, from what Windows has. */
@OptIn(ExperimentalTextApi::class)
private val LinerFace: FontFamily by lazy {
    listOf("Constantia", "Georgia", "Cambria").firstOrNull { FontMgr.default.matchFamily(it).count() > 0 }?.let { name ->
        FontFamily(
            SystemFont(name, FontWeight.Normal, FontStyle.Normal),
            SystemFont(name, FontWeight.Normal, FontStyle.Italic),
            SystemFont(name, FontWeight.Bold, FontStyle.Normal),
            SystemFont(name, FontWeight.Bold, FontStyle.Italic),
        )
    } ?: FontFamily.Serif
}

internal fun linerType(size: TextUnit, weight: FontWeight = FontWeight.Normal, italic: Boolean = false): TextStyle = TextStyle(
    fontFamily = LinerFace,
    fontSize = size,
    lineHeight = size * 1.28f,
    fontWeight = weight,
    fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
    fontFeatureSettings = "lnum",
    textDirection = TextDirection.Content,
)

/** The strip under the title: the speed, the channels and what is really being decoded. */
@Composable
internal fun CatalogueStrip(text: String, size: TextUnit, modifier: Modifier = Modifier) = BasicText(
    text,
    style = linerType(size).copy(color = LinerInk.Gold.copy(alpha = 0.85f), letterSpacing = 0.14.em),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier,
)

/**
 * The lyrics as the notes inside a record sleeve: cream serif on walnut, the line being sung lit by a
 * warm lamp and swept in gold, the rest waiting in faded ink. All of it is one sheet, laid out once,
 * that slides under the reader.
 */
@Composable
internal fun LinerNotes(
    lines: List<NoteLine>,
    synced: Boolean,
    now: () -> Long,
    textSize: Float,
    centred: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latest by rememberUpdatedState(now)
    val current by remember(lines, synced) { derivedStateOf { if (synced) NoteLine.indexAt(lines, latest()) else -1 } }
    val sheet = remember(lines) { LinerSheet(lines.size) }
    val seek by rememberUpdatedState(onSeek)

    // The wheel reads ahead; the page finds its place again a moment after it is let go.
    var reading by remember(lines) { mutableStateOf(!synced) }
    var turns by remember(lines) { mutableIntStateOf(0) }
    val drag = rememberScrollableState { delta ->
        val before = sheet.scroll
        sheet.scroll = (before - delta).coerceIn(sheet.first, sheet.last)
        if (sheet.scroll != before) {
            reading = true
            turns++
        }
        before - sheet.scroll
    }
    LaunchedEffect(turns) {
        if (reading && synced) {
            delay(READING_MS)
            reading = false
        }
    }
    LaunchedEffect(sheet, sheet.laidOut, current, reading) {
        if (sheet.laidOut == 0) return@LaunchedEffect
        val target = sheet.placeOf(current)
        if (!sheet.placed) {
            sheet.scroll = target
            sheet.placed = true
        } else if (!reading) {
            animate(sheet.scroll, target, sheet.speed, PageSpring) { value, speed ->
                sheet.scroll = value
                sheet.speed = speed
            }
            sheet.speed = 0f
        }
    }

    Layout(
        content = {
            lines.forEachIndexed { index, line ->
                LinerLine(line, active = index == current, plain = !synced, now = { latest() }, textSize = textSize, centred = centred, onClick = if (!synced) null else {
                    {
                        reading = false
                        seek(line.timeMs)
                    }
                })
            }
        },
        modifier = modifier
            .clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade = Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color.Black, 0.80f to Color.Black, 1f to Color.Transparent)
                onDrawWithContent {
                    drawContent()
                    drawRect(fade, blendMode = BlendMode.DstIn)
                }
            }
            .scrollable(drag, Orientation.Vertical),
    ) { measurables, constraints ->
        val gap = (textSize * LINE_GAP).dp.roundToPx()
        val rows = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth, minWidth = constraints.maxWidth)) }
        var y = 0
        rows.forEachIndexed { i, row ->
            sheet.tops[i] = y
            sheet.heights[i] = row.height
            y += row.height + gap
        }
        sheet.measured(constraints.maxHeight)
        layout(constraints.maxWidth, constraints.maxHeight) {
            rows.forEachIndexed { i, row -> row.placeWithLayer(0, sheet.tops[i]) { translationY = -sheet.scroll } }
        }
    }
}

/** Where each line sits on the sheet, and how far the sheet has slid. */
private class LinerSheet(lines: Int) {
    val tops = IntArray(lines)
    val heights = IntArray(lines)
    var scroll by mutableFloatStateOf(0f)
    var speed = 0f
    var placed = false

    /** Counts layouts, so a window resized finds the line again. */
    var laidOut by mutableIntStateOf(0)
        private set
    private var viewport = 0
    private var bottom = 0

    val first: Float get() = placeOf(0).coerceAtMost(0f)
    val last: Float get() = placeOf(tops.lastIndex).coerceAtLeast(first)

    fun measured(height: Int) {
        val end = tops.lastOrNull()?.plus(heights.last()) ?: 0
        if (height == viewport && end == bottom) return
        viewport = height
        bottom = end
        placed = false
        laidOut++
    }

    fun placeOf(line: Int): Float {
        if (tops.isEmpty()) return 0f
        val at = line.coerceIn(tops.indices)
        return tops[at] + heights[at] / 2f - viewport * FOCUS
    }
}

@Composable
private fun LinerLine(line: NoteLine, active: Boolean, plain: Boolean, now: () -> Long, textSize: Float, centred: Boolean, onClick: (() -> Unit)?) {
    val lit = animateFloatAsState(if (active) 1f else 0f, tween(if (active) 260 else 420), label = "liner_line")
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pointed = animateFloatAsState(if (hovered && onClick != null) 1f else 0f, tween(140), label = "liner_hover")
    Column(
        Modifier
            .fillMaxWidth()
            .semantics { selected = active }
            .hoverable(interaction)
            .then(if (onClick == null) Modifier else Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick))
            .padding(horizontal = 14.dp),
    ) {
        SungWords(line.lead, now, active, lit::value, pointed::value, plain, textSize, italic = false, centred = centred)
        line.echo?.let { SungWords(it, now, active, lit::value, pointed::value, plain, textSize * 0.72f, italic = true, centred = centred) }
    }
}

@Composable
private fun SungWords(
    sung: SungText,
    now: () -> Long,
    active: Boolean,
    lit: () -> Float,
    pointed: () -> Float,
    plain: Boolean,
    textSize: Float,
    italic: Boolean,
    centred: Boolean,
) {
    var layout by remember(sung) { mutableStateOf<TextLayoutResult?>(null) }
    val text = remember(sung) { withItalicAsides(sung.text) }
    // The lamp over a line is painted once when the line's turn comes, and uncovered as it is sung.
    val halo = remember(layout, active) { if (active) layout?.let { LampLight() } else null }
    BasicText(
        text = text,
        style = linerType(textSize.sp, FontWeight.Bold, italic).copy(
            color = if (plain) LinerInk.Cream.copy(alpha = 0.86f) else LinerInk.Faded,
            textAlign = if (centred) TextAlign.Center else TextAlign.Start,
        ),
        onTextLayout = { layout = it },
        modifier = Modifier.fillMaxWidth().drawWithContent {
            drawContent()
            val measured = layout ?: return@drawWithContent
            val under = pointed()
            if (under > 0f && !plain) drawText(measured, LinerInk.Cream, alpha = 0.22f * under)
            val shown = lit()
            if (shown > 0f) drawSung(measured, sung.revealed(now() + WORD_LEAD_MS), shown, halo)
        },
    )
}

/** The warm light around a line's letters, at a quarter of their size: a blur has nothing finer in it. */
internal class LampLight {
    private var image: Image? = null

    fun of(scope: DrawScope, layout: TextLayoutResult): Image = image ?: with(scope) {
        val reach = HALO_REACH.toPx()
        val whole = Size((layout.size.width + reach * 2f) * HALO_SCALE, (layout.size.height + reach * 2f) * HALO_SCALE)
        val sharp = ImageBitmap(ceil(whole.width).toInt().coerceAtLeast(1), ceil(whole.height).toInt().coerceAtLeast(1))
        CanvasDrawScope().draw(this, layoutDirection, Canvas(sharp), whole) {
            scale(HALO_SCALE, HALO_SCALE, Offset.Zero) { translate(reach, reach) { drawText(layout, LinerInk.Tungsten) } }
        }
        val soft = ImageBitmap(sharp.width, sharp.height)
        val sigma = reach * HALO_SCALE * 0.36f
        org.jetbrains.skia.Canvas(soft.asSkiaBitmap()).use { canvas ->
            Image.makeFromBitmap(sharp.asSkiaBitmap().setImmutable()).use { from ->
                canvas.drawImage(from, 0f, 0f, Paint().apply { imageFilter = ImageFilter.makeBlur(sigma, sigma, FilterTileMode.DECAL) })
            }
        }
        Image.makeFromBitmap(soft.asSkiaBitmap().setImmutable()).also { image = it }
    }
}

private fun DrawScope.drawLamp(layout: TextLayoutResult, halo: LampLight, alpha: Float) {
    val reach = HALO_REACH.toPx()
    val picture = halo.of(this, layout)
    drawPicture(
        picture,
        Rect.makeXYWH(-reach, -reach, picture.width / HALO_SCALE, picture.height / HALO_SCALE),
        Paint().apply { this.alpha = (255 * alpha.coerceIn(0f, 1f)).roundToInt() },
    )
}

/** The sung part over the faded ink: cream under a warm lamp, gold where the voice is. */
internal fun DrawScope.drawSung(layout: TextLayoutResult, sung: Float, alpha: Float, halo: LampLight?) {
    if (sung <= 0f) return
    val room = HALO_REACH.toPx()
    val length = layout.layoutInput.text.length
    for (row in 0 until layout.lineCount) {
        val from = layout.getLineStart(row)
        val to = layout.getLineEnd(row, visibleEnd = true)
        if (sung <= from) return
        // The light reaches past the first and last rows; between rows each keeps to its own.
        val top = if (row == 0) -room else layout.getLineTop(row)
        val bottom = if (row == layout.lineCount - 1) size.height + room else layout.getLineBottom(row)
        if (sung >= to) {
            clipRect(-room, top, size.width + room, bottom) {
                if (halo != null) drawLamp(layout, halo, HALO_STRENGTH * alpha)
                drawText(layout, color = LinerInk.Cream, alpha = alpha)
            }
            continue
        }
        val at = sung.toInt().coerceIn(from, (length - 1).coerceAtLeast(from))
        val x0 = layout.getHorizontalPosition(at, usePrimaryDirection = true)
        val x1 = if (at + 1 >= to) {
            if (layout.getParagraphDirection(at) == ResolvedTextDirection.Rtl) layout.getLineLeft(row) else layout.getLineRight(row)
        } else {
            layout.getHorizontalPosition(at + 1, usePrimaryDirection = true)
        }
        val x = x0 + (x1 - x0) * (sung - at)
        val rtl = x1 < x0
        val soft = SWEEP_SOFT.toPx()
        val tail = SWEEP_GOLD.toPx()
        val brush = if (rtl) {
            Brush.horizontalGradient(0f to Color.Transparent, soft / (soft + tail) to LinerInk.Gold, 1f to LinerInk.Cream, startX = x - soft, endX = x + tail)
        } else {
            Brush.horizontalGradient(0f to LinerInk.Cream, tail / (soft + tail) to LinerInk.Gold, 1f to Color.Transparent, startX = x - tail, endX = x + soft)
        }
        if (halo != null) {
            // The lamp dims toward the voice in narrow steps, so its light has no edge.
            val step = (soft + tail) / HALO_STEPS
            val lit = if (rtl) x + tail else x - tail
            clipRect(if (rtl) lit else -room, top, if (rtl) size.width + room else lit, bottom) { drawLamp(layout, halo, HALO_STRENGTH * alpha) }
            for (i in 0 until HALO_STEPS) {
                val left = if (rtl) lit - step * (i + 1) else lit + step * i
                clipRect(left, top, left + step, bottom) { drawLamp(layout, halo, HALO_STRENGTH * alpha * (1f - (i + 0.5f) / HALO_STEPS)) }
            }
        }
        clipRect(if (rtl) x - soft else -room, top, if (rtl) size.width + room else x + soft, bottom) {
            drawText(layout, brush = brush, alpha = alpha)
        }
    }
}

/** Words in brackets are sung behind the lead, so they lean. */
internal fun withItalicAsides(text: String): AnnotatedString = buildAnnotatedString {
    append(text)
    var open = -1
    text.forEachIndexed { i, c ->
        when {
            c == '(' && open < 0 -> open = i
            c == ')' && open >= 0 -> {
                addStyle(SpanStyle(fontStyle = FontStyle.Italic), open, i + 1)
                open = -1
            }
        }
    }
}

/**
 * The line being sung, on one row under the artist while the notes are put away. A line that is too
 * long moves as it is sung; a click opens the notes.
 */
@Composable
internal fun LinerStrip(lines: List<NoteLine>, now: () -> Long, size: TextUnit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val latest by rememberUpdatedState(now)
    val current by remember(lines) { derivedStateOf { NoteLine.indexAt(lines, latest()) } }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val chevron = animateFloatAsState(if (hovered) 0.9f else 0.42f, tween(140), label = "strip_chevron")
    Row(
        modifier.hoverable(interaction).clickable(interaction, indication = null, onClickLabel = "Open lyrics", onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            targetState = lines to current,
            transitionSpec = { fadeIn(tween(STRIP_IN_MS, delayMillis = STRIP_OUT_MS)) togetherWith fadeOut(tween(STRIP_OUT_MS)) },
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.weight(1f),
            label = "strip_line",
        ) { (sheet, index) ->
            val line = sheet.getOrNull(index)
            if (line == null) {
                Spacer(Modifier.fillMaxWidth())
            } else {
                PannedLyric(line, sheet.getOrNull(index + 1)?.timeMs, { latest() }, rtl = line.lead.text.isRightToLeft(), room = 6.dp) { onLayout ->
                    var layout by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
                    BasicText(
                        remember(line) { withItalicAsides(line.lead.text) },
                        style = linerType(size).copy(color = LinerInk.Cream.copy(alpha = 0.42f)),
                        softWrap = false,
                        maxLines = 1,
                        onTextLayout = {
                            layout = it
                            onLayout(it)
                        },
                        modifier = Modifier.drawWithContent {
                            drawContent()
                            layout?.let { drawSung(it, line.lead.revealed(latest() + WORD_LEAD_MS), 1f, null) }
                        },
                    )
                }
            }
        }
        Icon(NavIcons.ChevronRight, contentDescription = null, tint = LinerInk.Gold, modifier = Modifier.padding(start = 6.dp).size(18.dp).graphicsLayer { alpha = chevron.value })
    }
}

/**
 * Walnut under a low lamp, tinted by the cover, with the grain of old paper; plain black on pure black.
 * Painted once for a window's size and a cover's colour, and one picture from then on.
 */
@Composable
internal fun LinerPaper(tint: Color, pureBlack: Boolean, modifier: Modifier = Modifier) {
    if (pureBlack) {
        Spacer(modifier.fillMaxSize().drawBehind { drawRect(Color.Black) })
        return
    }
    var room by remember { mutableStateOf(Size.Zero) }
    val sheets = remember { PaperSheets() }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(room, tint) {
        if (room.minDimension < 1f) return@LaunchedEffect
        // A window being dragged larger settles before its paper is cut again.
        if (sheets.top != null) delay(160)
        val cut = withContext(Dispatchers.Default) { paper(room, tint) }
        val recoloured = sheets.top != null && sheets.tint != tint
        fade.snapTo(if (recoloured) 0f else 1f)
        sheets.lay(cut, tint)
        if (recoloured) fade.animateTo(1f, tween(700))
        sheets.settle()
    }
    Spacer(
        modifier.fillMaxSize().onSizeChanged { room = it.toSize() }.drawBehind {
            drawRect(LinerInk.WalnutDeep)
            val whole = Rect.makeWH(size.width, size.height)
            sheets.under?.let { drawPicture(it, whole) }
            sheets.top?.let { drawPicture(it, whole, Paint().apply { alpha = (255 * fade.value).roundToInt() }) }
        },
    )
}

private class PaperSheets {
    var top by mutableStateOf<Image?>(null)
        private set
    var under by mutableStateOf<Image?>(null)
        private set
    var tint = Color.Unspecified
        private set

    fun lay(sheet: Image, tint: Color) {
        under = top
        top = sheet
        this.tint = tint
    }

    fun settle() {
        under = null
    }
}

/** Walnut, lamp, grain and dark corners on one opaque picture the size of the window. */
internal fun paper(room: Size, tint: Color): Image {
    // Nothing in it is finer than its grain, so a very large window is given it a little enlarged.
    val shrink = minOf(1f, PAPER_LARGEST / room.maxDimension)
    val whole = Size(ceil(room.width * shrink), ceil(room.height * shrink))
    val sheet = ImageBitmap(whole.width.toInt(), whole.height.toInt())
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(sheet), whole) {
        drawRect(
            Brush.radialGradient(
                listOf(lerp(LinerInk.Walnut, tint, 0.16f), LinerInk.Walnut, LinerInk.WalnutDeep),
                center = Offset(size.width * 0.5f, size.height * 0.36f),
                radius = size.maxDimension * 0.78f,
            ),
        )
        drawRect(ShaderBrush(ImageShader(paperGrain, TileMode.Repeated, TileMode.Repeated)), alpha = GRAIN)
        drawRect(Brush.radialGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.42f), center = center, radius = size.maxDimension * 0.68f))
    }
    return Image.makeFromBitmap(sheet.asSkiaBitmap().setImmutable())
}

/** One tile of noise, made once and repeated. */
private val paperGrain: ImageBitmap by lazy {
    val side = 160
    val random = Random(33)
    val tile = ImageBitmap(side, side)
    val pixels = ByteArray(side * side * 4)
    for (i in 0 until side * side) {
        val v = (128 + random.nextGaussian() * 58).roundToInt().coerceIn(0, 255)
        pixels[i * 4] = (v * 0.88f).toInt().toByte()
        pixels[i * 4 + 1] = (v * 0.96f).toInt().toByte()
        pixels[i * 4 + 2] = v.toByte()
        pixels[i * 4 + 3] = -1
    }
    tile.apply { asSkiaBitmap().installPixels(pixels) }
}

/** Heavy enough to feel like a sheet of card, and it never overshoots. */
private val PageSpring = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessVeryLow * 1.5f, visibilityThreshold = 0.4f)
private const val FOCUS = 0.38f
private const val LINE_GAP = 0.72f
private const val READING_MS = 4_000L
private const val WORD_LEAD_MS = 120L
private const val HALO_SCALE = 0.25f
private const val HALO_STRENGTH = 0.55f
private const val HALO_STEPS = 12
private const val GRAIN = 0.03f
private const val PAPER_LARGEST = 2560f
private const val STRIP_OUT_MS = 180
private const val STRIP_IN_MS = 200
private val HALO_REACH = 14.dp
private val SWEEP_SOFT = 8.dp
private val SWEEP_GOLD = 46.dp
