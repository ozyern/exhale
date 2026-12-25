/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.toBitmap
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.data.ThemeDoomsday
import com.ozyern.exhale.desktop.data.ThemeFruitcake
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode
import java.util.Locale

/** The metal and trim a turntable wears. */
internal data class VinylFinish(val accent: Color, val light: Color, val metal: Color, val shade: Color)

internal val SilverFinish = VinylFinish(Color(0xFFC9CED6), Color(0xFFF4F6F9), Color(0xFF9DA3AD), Color(0xFF3B3F47))
internal val EspressoFinish = VinylFinish(Color(0xFFD2AA5E), Color(0xFFF7EBD3), Color(0xFFB08A4A), Color(0xFF3E2C18))
internal val FruitcakeFinish = VinylFinish(Color(0xFFE0566B), Color(0xFFF8E6C8), Color(0xFFCDA978), Color(0xFF4A1620))
internal val DoomsdayFinish = VinylFinish(Color(0xFF3FC28A), Color(0xFFEAD9A0), Color(0xFFB49A5A), Color(0xFF12382A))

/** The finish that goes with the theme being worn; the coffee accents take the gold one. */
internal fun Settings.vinylFinish(): VinylFinish = when {
    theme == ThemeFruitcake -> FruitcakeFinish
    theme == ThemeDoomsday -> DoomsdayFinish
    accent == "coffee" || accent == "mocha" -> EspressoFinish
    else -> SilverFinish
}

/** The label's share of the record. */
internal const val VINYL_LABEL = 0.40f

/** Clear pixels around a record's picture, so its edge stays smooth as it turns. */
private const val PRINT_MARGIN = 2

/**
 * The parts of a turntable that never change, each painted once off the UI thread. On screen a turn of
 * the record is one picture turned by the graphics chip.
 */
internal object VinylPrints {
    /** A record [side] pixels across: a photographed [pressing], or wax with [cover] for its label. */
    fun record(side: Int, density: Density, finish: VinylFinish, cover: Image?, pressing: Image?): Image = paint(side, density) {
        if (pressing != null) {
            drawPicture(pressing, Rect.makeWH(size.width, size.height))
            return@paint
        }
        drawVinylDisc()
        val r = size.minDimension / 2f * VINYL_LABEL
        if (cover != null) {
            drawIntoCanvas {
                val canvas = it.skiaCanvas
                canvas.save()
                PathBuilder().use { path ->
                    path.addCircle(center.x, center.y, r)
                    path.detach().use { round -> canvas.clipPath(round, true) }
                }
                val crop = minOf(cover.width, cover.height).toFloat()
                canvas.drawImageRect(
                    cover,
                    Rect.makeXYWH((cover.width - crop) / 2f, (cover.height - crop) / 2f, crop, crop),
                    Rect.makeXYWH(center.x - r, center.y - r, r * 2f, r * 2f),
                    SamplingMode.MITCHELL, null, true,
                )
                canvas.restore()
            }
        } else {
            drawCircle(Brush.linearGradient(listOf(finish.accent, finish.shade), start = center - Offset(r, r), end = center + Offset(r, r)), r, center)
        }
        drawVinylLabel(finish)
    }

    /** The light on the grooves: two opposing fans from a lamp that does not move with the record. */
    fun sheen(side: Int, density: Density, finish: VinylFinish): Image = paint(side, density) {
        val lit = lerp(Color.White, finish.light, 0.45f)
        val shader = RuntimeShaderBuilder(grooveLight).apply {
            uniform("centre", center.x, center.y)
            uniform("radius", size.minDimension / 2f)
            uniform("label", VINYL_LABEL)
            uniform("tint", lit.red, lit.green, lit.blue)
        }.makeShader()
        drawIntoCanvas { it.skiaCanvas.drawRect(Rect.makeWH(size.width, size.height), Paint().apply { this.shader = shader }) }
        shader.close()
    }

    suspend fun cover(song: SongItem): Image? = withContext(Dispatchers.IO) {
        runCatching {
            val context = PlatformContext.INSTANCE
            val request = ImageRequest.Builder(context).data(song.thumbnail.resizedThumbnail(544)).build()
            SingletonImageLoader.get(context).execute(request).image?.let { Image.makeFromBitmap(it.toBitmap()) }
        }.getOrNull()
    }

    /** The photograph of the song's own pressing, where there is one. */
    suspend fun pressing(song: SongItem): Image? {
        val name = pressingFor(song.title, song.artists.map { it.name }, song.album?.name) ?: return null
        return withContext(Dispatchers.IO) {
            runCatching { VinylPrints::class.java.getResourceAsStream("/vinyl/$name.webp")!!.use { Image.makeFromEncoded(it.readAllBytes()) } }.getOrNull()
        }
    }

    private fun paint(side: Int, density: Density, block: DrawScope.() -> Unit): Image {
        val whole = side + PRINT_MARGIN * 2
        val bitmap = ImageBitmap(whole, whole)
        val canvas = Canvas(bitmap)
        canvas.translate(PRINT_MARGIN.toFloat(), PRINT_MARGIN.toFloat())
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, canvas, Size(side.toFloat(), side.toFloat()), block)
        return Image.makeFromBitmap(bitmap.asSkiaBitmap().setImmutable())
    }

    private val grooveLight by lazy { RuntimeEffect.makeForShader(GROOVE_LIGHT) }
}

/** A print over the whole of this scope, its clear margin just outside. */
internal fun DrawScope.drawPrint(print: Image) {
    val margin = PRINT_MARGIN * size.width / (print.width - PRINT_MARGIN * 2)
    drawPicture(print, Rect.makeLTRB(-margin, -margin, size.width + margin, size.height + margin))
}

internal fun DrawScope.drawPicture(image: Image, to: Rect, paint: Paint? = null) = drawIntoCanvas {
    it.skiaCanvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), to, FilterMipmap(FilterMode.LINEAR, MipmapMode.NEAREST), paint, true)
}

/** The black wax: grooves, the gaps between songs, the glossy run-out and the bevelled rim. */
internal fun DrawScope.drawVinylDisc(label: Float = VINYL_LABEL) {
    val c = center
    val r = size.minDimension / 2f
    drawCircle(
        Brush.radialGradient(
            0f to Color(0xFF0A0A0C),
            label to Color(0xFF0C0C0F),
            0.72f to Color(0xFF141418),
            0.955f to Color(0xFF0F0F12),
            0.965f to Color(0xFF1D1D22),
            1f to Color(0xFF08080A),
            center = c,
            radius = r,
        ),
        r,
        c,
    )
    val fine = Stroke(r * 0.0022f)
    var at = label + 0.075f
    var ring = 0
    while (at < 0.95f) {
        val gap = ring % 23 == 22
        if (gap) {
            drawCircle(Color.Black.copy(alpha = 0.62f), r * at, c, style = Stroke(r * 0.009f))
            drawCircle(Color.White.copy(alpha = 0.055f), r * (at + 0.005f), c, style = fine)
        } else {
            drawCircle(Color.White.copy(alpha = if (ring % 3 == 0) 0.048f else 0.024f), r * at, c, style = fine)
        }
        at += if (gap) 0.014f else 0.0052f
        ring++
    }
    // The run-out is smooth and polished, with one locked groove.
    drawCircle(Color(0xFF17171C), r * (label + 0.036f), c, style = Stroke(r * 0.066f))
    drawCircle(Color.White.copy(alpha = 0.10f), r * (label + 0.045f), c, style = fine)
    val line = 1.dp.toPx()
    drawCircle(
        Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.16f)),
            start = Offset(c.x - r, c.y - r),
            end = Offset(c.x + r, c.y + r),
        ),
        r - line / 2f,
        c,
        style = Stroke(line),
    )
}

/** The label's recessed edge, its matte ring and the hole through it. */
internal fun DrawScope.drawVinylLabel(finish: VinylFinish, label: Float = VINYL_LABEL) {
    val c = center
    val r = size.minDimension / 2f
    val edge = r * label
    drawCircle(Brush.radialGradient(0.8f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f), center = c, radius = edge), edge, c)
    drawCircle(finish.accent.copy(alpha = 0.85f), edge, c, style = Stroke(r * 0.010f))
    drawCircle(Color.Black.copy(alpha = 0.5f), edge + r * 0.011f, c, style = Stroke(r * 0.012f))
    drawCircle(finish.shade, r * 0.052f, c)
    drawCircle(finish.metal.copy(alpha = 0.9f), r * 0.052f, c, style = Stroke(r * 0.007f))
    drawCircle(Color.Black, r * 0.024f, c)
}

private const val GROOVE_LIGHT = """
uniform float2 centre;
uniform float radius;
uniform float label;
uniform float3 tint;

half4 main(float2 p) {
    float2 d = (p - centre) / radius;
    float r = length(d);
    if (r <= label || r >= 1.0) return half4(0.0);
    float a = atan(d.y, d.x) + 2.25;
    float wide = pow(abs(cos(a)), 22.0);
    float side = 0.34 * pow(abs(cos(a - 0.5)), 46.0);
    float groove = 0.84 + 0.16 * sin(r * 380.0);
    float fall = smoothstep(label, label + 0.06, r) * (1.0 - smoothstep(0.93, 1.0, r));
    float light = clamp((wide + side) * groove * fall * 0.36, 0.0, 1.0);
    return half4(half3(tint * light), half(light));
}
"""

/**
 * The photograph of a song's actual pressing, where there is one to play instead of a drawn record.
 * Matched on the song, wherever it is playing from.
 */
internal fun pressingFor(title: String, artists: List<String>, album: String?): String? {
    if (artists.none { it.contains("sabrina carpenter", ignoreCase = true) }) return null
    // The title without what streaming adds to it: "(Official Video)", "- Remastered" and so on.
    val name = title.lowercase(Locale.ROOT).substringBefore(" (").substringBefore(" [").substringBefore(" - ").replace(Regex("[^a-z]"), "")
    return when {
        name.startsWith("bedchem") -> "bed_chem_vinyl"
        name == "pleasepleaseplease" -> "please_please_please_vinyl"
        name == "taste" -> "taste_vinyl"
        name == "espresso" -> "espresso_vinyl"
        name == "manchild" -> "manchild_vinyl"
        name == "tears" -> "tears_vinyl"
        name == "housetour" -> "house_tour_vinyl"
        name in MansBestFriend -> "mans_best_friend_vinyl"
        name in ShortNSweet -> "short_n_sweet_vinyl"
        name in FruitcakeSongs -> "fruitcake_vinyl"
        else -> {
            val record = album?.lowercase(Locale.ROOT)?.replace(Regex("[^a-z]"), "").orEmpty()
            when {
                record.startsWith("mansbestfriend") -> "mans_best_friend_vinyl"
                record.startsWith("shortnsweet") -> "short_n_sweet_vinyl"
                record == "fruitcake" -> "fruitcake_vinyl"
                else -> null
            }
        }
    }
}

private val ShortNSweet = setOf(
    "goodgraces", "sharpesttool", "coincidence", "dumbpoetic", "dumbandpoetic", "slimpickins", "juno",
    "lietogirls", "dontsmile", "minutes", "couldntmakeitanyharder", "busywoman",
)

private val FruitcakeSongs = setOf(
    "anonsensechristmas", "buymepresents", "santadoesntknowyoulikeido", "cindylouwho", "isitnewyearsyet", "whitexmas",
)

private val MansBestFriend = setOf(
    "mymanonwillpower", "sugartalking", "wealmostbrokeupagainlastnight", "nobodysson", "nevergettinglaid",
    "whendidyougethot", "amen", "goodbye", "dontworryillmakeyouworry",
)
