/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.lyricsflow

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.ui.player.MiniVinyl
import com.ozyern.exhale.ui.player.controls.rememberPlayerHaptics
import com.ozyern.exhale.ui.player.rememberCatalogueLine
import kotlinx.coroutines.delay
import java.util.Random
import kotlin.math.roundToInt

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

/** Whether the page around the lyrics already names the song, so the notes need no heading. */
internal val LocalLinerHeading = staticCompositionLocalOf { false }

/**
 * Vintage Vinyl: the lyrics as the notes inside a record sleeve. Cream serif on walnut, the line
 * being sung lit by a warm lamp and swept in gold, the rest waiting in faded ink.
 */
@Composable
internal fun LinerNotesLyrics(
    sliderPositionProvider: () -> Long?,
    /** The song's own lyric offset, in ms, added to the playhead. */
    offsetMs: Long,
    textSize: Float,
    /** Null when the listener may not move the song. */
    onSeek: ((Long) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val metadata by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val currentLyrics by playerConnection.currentLyrics.collectAsState(initial = null)
    val song = metadata ?: return
    val lyrics = currentLyrics?.lyrics
    val lines = remember(lyrics) {
        if (lyrics == null || lyrics == LYRICS_NOT_FOUND) emptyList() else toFlowLines(lyrics).filterNot { it.isGap }
    }
    val (shown, _) = rememberRomanizedLines(lines)
    LaunchedEffect(offsetMs) { PlayerSettings.lyricsOffsetMs.value = -offsetMs.toInt() }

    Column(modifier) {
        if (LocalLinerHeading.current) LinerHeading(song, isPlaying)
        if (shown.isEmpty()) {
            LyricsLoadingOrNone(looking = currentLyrics == null, modifier = Modifier.fillMaxSize())
            return@Column
        }
        val position = rememberFlowPosition(playerConnection.player, sliderPositionProvider)
        val clock = rememberLyricClock(song.id, rememberLyricPlayhead(position), isPlaying)
        LinerPage(
            lines = shown,
            clock = clock,
            textSize = textSize,
            onSeek = onSeek?.let { seek -> { ms: Long -> seek(adjustedLyricsSeekTarget(ms, PlayerSettings.lyricsOffsetMs.value)) } },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** The small record still turning, the song's name, and what pressing this is. */
@Composable
private fun LinerHeading(song: MediaMetadata, isPlaying: Boolean) {
    val catalogue = rememberCatalogueLine()
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MiniVinyl(song, isPlaying, Modifier.size(48.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                BasicText(
                    song.title,
                    style = LinerType.copy(color = LinerInk.Cream, fontSize = 20.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    song.artists.joinToString { it.name },
                    style = LinerType.copy(color = LinerInk.Cream.copy(alpha = 0.66f), fontSize = 15.sp, fontStyle = FontStyle.Italic),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        CatalogueStrip(catalogue)
        Spacer(Modifier.height(8.dp))
        Spacer(
            Modifier.fillMaxWidth().height(1.dp).drawBehind {
                drawRect(
                    Brush.horizontalGradient(
                        0f to LinerInk.Brass.copy(alpha = 0.8f),
                        0.7f to LinerInk.Brass.copy(alpha = 0.35f),
                        1f to Color.Transparent,
                    ),
                )
            },
        )
    }
}

@Composable
internal fun CatalogueStrip(text: String, modifier: Modifier = Modifier) = BasicText(
    text,
    style = LinerType.copy(color = LinerInk.Gold.copy(alpha = 0.85f), fontSize = 10.5.sp, letterSpacing = 0.14.em, fontWeight = FontWeight.Medium),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier,
)

private val LinerType = TextStyle(fontFamily = FontFamily.Serif)

/** The lines on one sheet, laid out once; the sheet slides under the reader. */
@Composable
internal fun LinerPage(
    lines: List<LyricLine>,
    clock: LongState,
    textSize: Float,
    onSeek: ((Long) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val synced = remember(lines) { lines.any { it.timeMs > 0L } }
    val current by remember(lines, clock, synced) {
        derivedStateOf { if (synced) latestLyricRow(lines, clock.longValue) else -1 }
    }
    val sheet = remember(lines) { LinerSheet(lines.size) }
    val haptics = rememberPlayerHaptics()
    val seek by rememberUpdatedState(onSeek)

    // A drag reads ahead; the page finds its place again a moment after it is let go.
    var reading by remember(lines) { mutableStateOf(!synced) }
    val drag = rememberScrollableState { delta ->
        val before = sheet.scroll
        sheet.scroll = (before - delta).coerceIn(sheet.first, sheet.last)
        if (sheet.scroll != before) reading = true
        before - sheet.scroll
    }
    LaunchedEffect(reading, drag.isScrollInProgress, synced) {
        if (reading && synced && !drag.isScrollInProgress) {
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
                LinerLine(
                    line = line,
                    active = index == current,
                    plain = !synced,
                    clock = clock,
                    textSize = textSize,
                    onClick = if (synced && onSeek != null) {
                        {
                            haptics.light()
                            reading = false
                            seek?.invoke(line.timeMs)
                        }
                    } else null,
                )
            }
        },
        modifier = modifier
            .clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade = Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.12f to Color.Black,
                    0.80f to Color.Black,
                    1f to Color.Transparent,
                )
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

    /** Counts layouts, so a turn of the phone finds the line again. */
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
private fun LinerLine(
    line: LyricLine,
    active: Boolean,
    plain: Boolean,
    clock: LongState,
    textSize: Float,
    onClick: (() -> Unit)?,
) {
    val lit = animateFloatAsState(if (active) 1f else 0f, tween(if (active) 260 else 420), label = "linerLine")
    val end = line.alignment == LyricAlignment.End
    Column(
        Modifier
            .fillMaxWidth()
            .semantics { selected = active }
            .then(
                if (onClick == null) Modifier
                else Modifier.clickable(interactionSource = null, indication = null, onClick = onClick),
            )
            .padding(horizontal = 8.dp),
    ) {
        SungText(line, clock, lit::value, plain, textSize, italic = false, end = end)
        line.background?.let { SungText(it, clock, lit::value, plain, textSize * 0.72f, italic = true, end = end) }
    }
}

@Composable
private fun SungText(
    line: LyricLine,
    clock: LongState,
    lit: () -> Float,
    plain: Boolean,
    textSize: Float,
    italic: Boolean,
    end: Boolean,
) {
    var layout by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
    val text = remember(line.text) { withItalicAsides(line.text) }
    BasicText(
        text = text,
        style = LinerType.copy(
            color = if (plain) LinerInk.Cream.copy(alpha = 0.86f) else LinerInk.Faded,
            fontSize = textSize.sp,
            lineHeight = (textSize * 1.28f).sp,
            fontWeight = FontWeight.SemiBold,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            textAlign = if (end) TextAlign.End else TextAlign.Start,
        ),
        onTextLayout = { layout = it },
        modifier = Modifier.fillMaxWidth().drawWithContent {
            drawContent()
            val shown = lit()
            val measured = layout
            if (shown > 0f && measured != null) {
                val sung = if (line.isWordSynced) line.revealedChars(clock.longValue) else line.text.length.toFloat()
                drawSung(measured, sung, shown)
            }
        },
    )
}

/** The sung part over the faded ink: cream under a warm lamp, gold where the voice is. */
private fun DrawScope.drawSung(layout: TextLayoutResult, sung: Float, alpha: Float) {
    if (sung <= 0f) return
    val glow = Shadow(LinerInk.Tungsten.copy(alpha = 0.34f * alpha), Offset.Zero, 5.dp.toPx())
    val room = 6.dp.toPx()
    val length = layout.layoutInput.text.length
    for (row in 0 until layout.lineCount) {
        val from = layout.getLineStart(row)
        val to = layout.getLineEnd(row, visibleEnd = true)
        if (sung <= from) return
        val top = layout.getLineTop(row)
        val bottom = layout.getLineBottom(row)
        if (sung >= to) {
            clipRect(-room, top, size.width + room, bottom) {
                drawText(layout, color = LinerInk.Cream, alpha = alpha, shadow = glow)
            }
            continue
        }
        val at = sung.toInt().coerceIn(from, (length - 1).coerceAtLeast(from))
        val x0 = layout.getHorizontalPosition(at, usePrimaryDirection = true)
        val x1 = if (at + 1 >= to) {
            if (layout.getParagraphDirection(at) == androidx.compose.ui.text.style.ResolvedTextDirection.Rtl) layout.getLineLeft(row) else layout.getLineRight(row)
        } else layout.getHorizontalPosition(at + 1, usePrimaryDirection = true)
        val x = x0 + (x1 - x0) * (sung - at)
        val rtl = x1 < x0
        val soft = SWEEP_SOFT.toPx()
        val tail = SWEEP_GOLD.toPx()
        val brush = if (rtl) {
            Brush.horizontalGradient(
                0f to Color.Transparent, soft / (soft + tail) to LinerInk.Gold, 1f to LinerInk.Cream,
                startX = x - soft, endX = x + tail,
            )
        } else {
            Brush.horizontalGradient(
                0f to LinerInk.Cream, tail / (soft + tail) to LinerInk.Gold, 1f to Color.Transparent,
                startX = x - tail, endX = x + soft,
            )
        }
        clipRect(if (rtl) x - soft else -room, top, if (rtl) size.width + room else x + soft, bottom) {
            drawText(layout, brush = brush, alpha = alpha, shadow = glow)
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

/** Walnut under a low lamp, tinted by the cover, with the grain of old paper; plain black for OLED screens. */
@Composable
internal fun LinerPaper(tint: Color, pureBlack: Boolean, modifier: Modifier = Modifier) {
    val grain = remember { paperGrain }
    Spacer(
        modifier.fillMaxSize().drawWithCache {
            val centre = Offset(size.width * 0.5f, size.height * 0.36f)
            val lamp = Brush.radialGradient(
                listOf(lerp(LinerInk.Walnut, tint, 0.16f), LinerInk.Walnut, LinerInk.WalnutDeep),
                center = centre,
                radius = size.maxDimension * 0.78f,
            )
            val corners = Brush.radialGradient(
                0.55f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.42f),
                center = center,
                radius = size.maxDimension * 0.68f,
            )
            val paper = ShaderBrush(ImageShader(grain, TileMode.Repeated, TileMode.Repeated))
            onDrawBehind {
                if (pureBlack) {
                    drawRect(Color.Black)
                } else {
                    drawRect(lamp)
                    drawRect(paper, alpha = 0.03f)
                    drawRect(corners)
                }
            }
        },
    )
}

private val androidx.compose.ui.draw.CacheDrawScope.center get() = Offset(size.width / 2f, size.height / 2f)

/** One tile of noise, made once and repeated. */
private val paperGrain: ImageBitmap by lazy {
    val side = 160
    val random = Random(33)
    val pixels = IntArray(side * side) {
        val v = (128 + random.nextGaussian() * 58).roundToInt().coerceIn(0, 255)
        android.graphics.Color.rgb(v, (v * 0.96f).toInt(), (v * 0.88f).toInt())
    }
    android.graphics.Bitmap.createBitmap(pixels, side, side, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Heavy enough to feel like a sheet of card, and it never overshoots. */
private val PageSpring = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessVeryLow * 1.5f, visibilityThreshold = 0.4f)
private const val FOCUS = 0.38f
private const val LINE_GAP = 0.72f
private const val READING_MS = 3_000L
private val SWEEP_SOFT = 8.dp
private val SWEEP_GOLD = 46.dp
