/*
 * Adapted from BitChord (https://github.com/kushagrasinghx/BitChord), Copyright (c) kushagrasinghx, GPLv3
 *
 * Changes for Exhale (2026, ozyern, GPL-3.0): the still card only (Exhale has its own video share);
 * plain text lines instead of BitChord's timed lyric model; the song's cover, blurred, as the
 * backdrop instead of the player's captured one; Exhale's mark and type.
 */

package com.ozyern.exhale.ui.component.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.ozyern.exhale.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** What a shared card shows: the picked lines and the song they are from. */
data class LyricsShareCardRequest(
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    /** One entry per lyric line; [GAP] marks lines left out between two picked stretches. */
    val lines: List<String>,
) {
    companion object {
        const val GAP = "\u0000gap"
    }
}

/**
 * The picked lines as one picture, drawn to a bitmap you can send.
 *
 * Drawn rather than screenshotted, so two people sharing the same verse send the same picture:
 * the verse, the sleeve and the app's mark, nothing else, and only as tall as the verse needs,
 * inside 1080x1920 (9:16). A software `Canvas`, which draws the same on every device.
 *
 * The type size is chosen down a fixed ladder until the rows fit, and the card is grown to exactly
 * the room they take. The bottom rung is a floor: a passage too long for the frame lengthens the
 * card instead of being set too small to read.
 *
 * [story] is the 9:16 frame instead: the song's colours fill it and the passage sits in a frosted
 * panel in the middle, with the song under the words, clear of a story app's own furniture.
 */
suspend fun renderLyricsShareCard(
    context: Context,
    card: LyricsShareCardRequest,
    story: Boolean = false,
    showLogo: Boolean = true,
): Bitmap = withContext(Dispatchers.Default) {
    val type = Fonts(context)
    val cover = card.artworkUrl?.let { loadBitmap(context, it) }
    if (story) layoutStory(context, type, card, cover, showLogo) else layoutCard(context, type, card, cover, showLogo)
}

private class Row(
    val text: String,
    val paint: Paint,
    val height: Float,
    val gapBefore: Float,
    val isGap: Boolean = false,
)

private class Plan(val rows: List<Row>, val ascent: Float) {
    val content: Float get() = ascent + rows.fold(0f) { total, row -> total + row.gapBefore + row.height }
}

private fun drawRows(canvas: Canvas, plan: Plan, x: Float, top: Float) {
    var y = top
    plan.rows.forEach { row ->
        val baseline = y + row.gapBefore - row.paint.ascent() +
            if (row.isGap) row.paint.textSize * GAP_MARKER_OFFSET else 0f
        y += row.gapBefore + row.height
        canvas.drawText(row.text, x, baseline, row.paint)
    }
}

private fun layoutCard(context: Context, type: Fonts, card: LyricsShareCardRequest, cover: Bitmap?, showLogo: Boolean): Bitmap {
    // With no mark the passage starts at the same margin the footer keeps below.
    val headTop = if (showLogo) HEADER_BOTTOM + GAP_ABOVE_BODY else FOOTER_PAD
    val frameRoom = MAX_CARD_H - FOOTER_THUMB - FOOTER_PAD - GAP_BELOW_BODY - headTop
    val plan = fittestPlan(type, card.lines, frameRoom)
    val bodyBottom = headTop + plan.content
    val cardH = bodyBottom + GAP_BELOW_BODY + FOOTER_THUMB + FOOTER_PAD

    val bitmap = Bitmap.createBitmap(CARD_W, cardH.roundToInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawBackdrop(canvas, cover, card.title, cardH)

    if (showLogo) {
        val brand = type.heading(46f, 0xE6FFFFFF.toInt()).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText(BRAND, CARD_W - CARD_MARGIN, HEADER_BASELINE, brand)
        drawLogo(canvas, context, CARD_W - CARD_MARGIN - brand.measureText(BRAND) - LOGO_GAP, HEADER_BASELINE, LOGO_SIZE)
    }

    val thumbY = cardH - FOOTER_PAD - FOOTER_THUMB
    drawArtwork(canvas, cover, card.title, CARD_MARGIN, thumbY, FOOTER_THUMB)
    val textX = CARD_MARGIN + FOOTER_THUMB + 34f
    val room = CARD_W - CARD_MARGIN - textX
    val title = type.body(50f, Color.WHITE, bold = true)
    canvas.drawText(ellipsised(card.title, title, room), textX, thumbY + 74f, title)
    val artist = type.body(42f, 0x99FFFFFF.toInt())
    canvas.drawText(ellipsised(card.artist, artist, room), textX, thumbY + 132f, artist)

    drawRows(canvas, plan, CARD_MARGIN, headTop)
    return bitmap
}

private fun layoutStory(context: Context, type: Fonts, card: LyricsShareCardRequest, cover: Bitmap?, showLogo: Boolean): Bitmap {
    val height = MAX_CARD_H
    val bitmap = Bitmap.createBitmap(CARD_W, height.roundToInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawBackdrop(canvas, cover, card.title, height)

    val left = (CARD_W - STORY_PANEL_W) / 2f
    val contentW = STORY_PANEL_W - STORY_PAD * 2
    val bandH = STORY_BAND_PAD * 2 + STORY_THUMB
    val lyricRoom = STORY_PANEL_MAX_H - STORY_PAD * 2 - bandH
    val plan = fittestPlan(type, card.lines, lyricRoom, contentW, STORY_LADDER)
    val panelH = STORY_PAD + plan.content + STORY_PAD + bandH
    val top = (height - panelH) / 2f
    val panel = RectF(left, top, left + STORY_PANEL_W, top + panelH)

    // Frosted glass on a software canvas: the backdrop is already a blur, so a light veil and a
    // hairline rim read as the same material.
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    fill.color = 0x12000000
    canvas.drawRoundRect(panel, STORY_RADIUS, STORY_RADIUS, fill)
    fill.color = 0x1FFFFFFF
    canvas.drawRoundRect(panel, STORY_RADIUS, STORY_RADIUS, fill)
    val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = 0x1FFFFFFF
    }
    val bandTop = panel.bottom - bandH
    canvas.save()
    canvas.clipPath(Path().apply { addRoundRect(panel, STORY_RADIUS, STORY_RADIUS, Path.Direction.CW) })
    fill.color = 0x1AFFFFFF
    canvas.drawRect(panel.left, bandTop, panel.right, panel.bottom, fill)
    canvas.restore()
    canvas.drawRoundRect(panel, STORY_RADIUS, STORY_RADIUS, rim)

    val x = left + STORY_PAD
    val thumbY = bandTop + STORY_BAND_PAD
    drawArtwork(canvas, cover, card.title, x, thumbY, STORY_THUMB)
    val textX = x + STORY_THUMB + 28f
    val room = left + STORY_PANEL_W - STORY_PAD - textX
    val title = type.body(36f, Color.WHITE, bold = true)
    val artist = type.body(36f, 0xE6FFFFFF.toInt())
    val lines = if (showLogo) 3 else 2
    val lineH = 44f
    var baseline = thumbY + (STORY_THUMB - lineH * lines) / 2f + lineH - 10f
    canvas.drawText(ellipsised(card.title, title, room), textX, baseline, title)
    baseline += lineH
    canvas.drawText(ellipsised(card.artist, artist, room), textX, baseline, artist)
    if (showLogo) {
        baseline += lineH
        val brand = type.body(30f, 0x99FFFFFF.toInt(), bold = true)
        val markH = 26f
        drawLogo(canvas, context, textX + markH, baseline + 3f, markH, tint = 0x99FFFFFF.toInt())
        canvas.drawText(BRAND, textX + markH + 8f, baseline, brand)
    }
    drawRows(canvas, plan, x, top + STORY_PAD)
    return bitmap
}

/**
 * The song's cover, blurred and darkened, filling the card from its middle: the colours the
 * player was in. The blur is a downscale to a few pixels and back with filtering, which a
 * software canvas does quickly and the same on every device.
 */
private fun drawBackdrop(canvas: Canvas, cover: Bitmap?, title: String, height: Float) {
    canvas.drawColor(Color.BLACK)
    if (cover == null) {
        val hue = (title.hashCode().toFloat() % 360f + 360f) % 360f
        val paint = Paint().apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, 0f, height,
                ColorUtils.HSLToColor(floatArrayOf(hue, 0.45f, 0.32f)), Color.BLACK, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, CARD_W.toFloat(), height, paint)
        return
    }
    val tiny = Bitmap.createScaledBitmap(cover, BLUR_PX, BLUR_PX, true)
    val soft = Bitmap.createScaledBitmap(tiny, BLUR_PX * 8, BLUR_PX * 8, true)
    val scale = maxOf(CARD_W / soft.width.toFloat(), height / soft.height)
    val w = soft.width * scale
    val h = soft.height * scale
    val dst = RectF((CARD_W - w) / 2f, (height - h) / 2f, (CARD_W + w) / 2f, (height + h) / 2f)
    canvas.drawBitmap(soft, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    canvas.drawColor(0x66000000)
}

private fun fittestPlan(
    type: Fonts,
    lines: List<String>,
    room: Float,
    width: Float = CARD_CONTENT_W,
    ladder: FloatArray = FIT_LADDER,
): Plan {
    for (size in ladder) {
        val plan = planAt(type, lines, size, width)
        if (plan.content <= room) return plan
    }
    return planAt(type, lines, ladder.last(), width)
}

private fun planAt(type: Fonts, lines: List<String>, size: Float, width: Float): Plan {
    val primary = type.heading(size, Color.WHITE).apply { letterSpacing = TRACKING }
    val rows = mutableListOf<Row>()
    lines.forEachIndexed { index, line ->
        if (line == LyricsShareCardRequest.GAP) {
            // The skipped lines, as "(...)": the editorial mark for an omission.
            val marker = type.body(size * 0.65f, 0x66FFFFFF.toInt())
            rows += Row("(...)", marker, marker.descent() - marker.ascent(), 0f, isGap = true)
            return@forEachIndexed
        }
        // One verse line is one paragraph: its first row carries the space above it.
        wrap(line, primary, width).forEachIndexed { piece, text ->
            val gap = if (rows.isNotEmpty() && piece == 0 && index > 0) size * 0.55f else 0f
            rows += Row(text, primary, size * LEAD, gap)
        }
    }
    return Plan(rows, -primary.ascent())
}

/**
 * Greedy wrap at [width], breaking wherever the line has to: `breakText` finds the character that
 * fits and only then is the break walked back to a space, so Japanese, Chinese and Korean lines,
 * which have no spaces, still wrap instead of running off the card.
 */
internal fun wrap(text: String, paint: Paint, width: Float): List<String> {
    val source = text.trim()
    if (source.isEmpty()) return listOf("")
    val out = mutableListOf<String>()
    var rest = source
    while (rest.isNotEmpty()) {
        val fit = paint.breakText(rest, true, width, null)
        if (fit <= 0) {
            out += rest
            break
        }
        val space = rest.lastIndexOf(' ', fit - 1)
        val take = if (space > 0 && fit < rest.length) space else fit
        if (take <= 0) {
            out += rest
            break
        }
        out += rest.substring(0, take).trimEnd()
        rest = rest.substring(take).trimStart()
    }
    return out.filter { it.isNotEmpty() }.ifEmpty { listOf("") }
}

private fun drawArtwork(canvas: Canvas, bitmap: Bitmap?, fallback: String, x: Float, y: Float, size: Float) {
    val bounds = RectF(x, y, x + size, y + size)
    val radius = size * 0.10f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    if (bitmap != null) {
        val scale = size / minOf(bitmap.width, bitmap.height).toFloat()
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(x - (bitmap.width * scale - size) / 2f, y - (bitmap.height * scale - size) / 2f)
        }
        paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
        canvas.drawRoundRect(bounds, radius, radius, paint)
    } else {
        val hue = (fallback.hashCode().toFloat() % 360f + 360f) % 360f
        paint.color = ColorUtils.HSLToColor(floatArrayOf(hue, 0.55f, 0.45f))
        canvas.drawRoundRect(bounds, radius, radius, paint)
    }
}

/** Exhale's mark, [size] square, its right edge at [right] and its foot on [baseline]. */
private fun drawLogo(canvas: Canvas, context: Context, right: Float, baseline: Float, size: Float, tint: Int = 0xE6FFFFFF.toInt()) {
    val logo = runCatching { ResourcesCompat.getDrawable(context.resources, R.drawable.exhale_logo, null) }.getOrNull() ?: return
    val w = size * logo.intrinsicWidth / logo.intrinsicHeight.coerceAtLeast(1)
    logo.setTint(tint)
    logo.setBounds((right - w).toInt(), (baseline - size).toInt(), right.toInt(), baseline.toInt())
    logo.draw(canvas)
}

internal fun ellipsised(text: String, paint: Paint, width: Float): String {
    if (paint.measureText(text) <= width) return text
    var end = text.length
    while (end > 1 && paint.measureText(text.take(end) + "…") > width) end--
    return text.take(end).trimEnd() + "…"
}

private class Fonts(context: Context) {
    private val heavy = font(context, R.font.sfprodisplaybold) ?: Typeface.DEFAULT_BOLD
    private val semibold = font(context, R.font.sf_pro_text_semibold) ?: Typeface.DEFAULT_BOLD
    private val regular = font(context, R.font.sf_pro_text_regular) ?: Typeface.DEFAULT

    fun heading(size: Float, color: Int) = paint(heavy, size, color)
    fun body(size: Float, color: Int, bold: Boolean = false) = paint(if (bold) semibold else regular, size, color)

    private fun paint(face: Typeface, size: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face
        textSize = size
        this.color = color
    }

    private fun font(context: Context, id: Int): Typeface? = runCatching { ResourcesCompat.getFont(context, id) }.getOrNull()
}

private suspend fun loadBitmap(context: Context, url: String): Bitmap? = runCatching {
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(CARD_ART_PX)
        // A hardware bitmap cannot be drawn into a software canvas.
        .allowHardware(false)
        .build()
    (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
}.getOrNull()

private const val CARD_W = 1080
private const val MAX_CARD_H = 1920f
private const val CARD_MARGIN = 72f
private const val CARD_CONTENT_W = CARD_W - CARD_MARGIN * 2
private const val CARD_ART_PX = 600
private const val BLUR_PX = 12
private const val LOGO_GAP = 20f
private const val LOGO_SIZE = 48f
private const val BRAND = "Exhale"
private const val HEADER_BASELINE = 132f
private const val HEADER_BOTTOM = 170f
private const val GAP_ABOVE_BODY = 20f
private const val GAP_BELOW_BODY = 20f
private const val FOOTER_THUMB = 160f
private const val FOOTER_PAD = 96f
private const val GAP_MARKER_OFFSET = 0.18f
private const val TRACKING = -0.7f / 34f
private const val LEAD = 41f / 34f
private val FIT_LADDER = floatArrayOf(96f, 88f, 80f, 72f, 64f, 56f, 50f, 44f, 38f, 32f)
private const val STORY_PANEL_W = 760f
private const val STORY_PANEL_MAX_H = 1280f
private const val STORY_PAD = 52f
private const val STORY_RADIUS = 44f
private const val STORY_THUMB = 128f
private const val STORY_BAND_PAD = 40f
private val STORY_LADDER = floatArrayOf(60f, 56f, 52f, 48f, 44f, 40f, 36f, 32f)
