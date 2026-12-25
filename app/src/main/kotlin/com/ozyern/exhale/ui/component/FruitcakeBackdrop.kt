/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import com.ozyern.exhale.ui.component.backdrop.compileShader
import android.graphics.Shader
import android.os.Build
import android.view.MotionEvent
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.ozyern.exhale.constants.DoomsdayEmbersKey
import com.ozyern.exhale.constants.HolidaySnow
import com.ozyern.exhale.constants.HolidaySnowKey
import com.ozyern.exhale.constants.ReduceDynamicBlurKey
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The Fruitcake ground: crimson velvet lit from above, with knitted snowflakes set out on it in ivory and blush
 * dots, and a little snow falling over them behind all that is on the page. The flakes frame the page from top to
 * foot and are quietest where there is something to read. On pure black the velvet is exactly #000000.
 *
 * Here and there a dot catches the light by itself, and those near a finger warm up. All of it moves on the
 * same clock as Doomsday's ground, so it comes to rest and then costs nothing.
 */
@Composable
fun FruitcakeBackdrop(
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    /** How far the ground is held back: 1 behind lists, near 0 where it is the subject. */
    dim: Float = 1f,
) {
    val (reduceMotion) = rememberPreference(ReduceDynamicBlurKey, false)
    val snow = holidaySnow()
    val time = driftClock(running = !reduceMotion && !paused)
    Box(modifier) {
        Knit(KnitScene.Page, pureBlack, light = 1.25f - 0.25f * dim, time = time)
        if (snow != HolidaySnow.OFF && !reduceMotion) SnowLayer(festive = snow == HolidaySnow.FESTIVE, time = time)
    }
}

/** The snow in use. Anyone who had switched the falling snow off before there was a choice still has none. */
@Composable
internal fun holidaySnow(): HolidaySnow {
    val (before) = rememberPreference(DoomsdayEmbersKey, true)
    val snow by rememberEnumPreference(HolidaySnowKey, if (before) HolidaySnow.FESTIVE else HolidaySnow.OFF)
    return snow
}

/** The velvet and its snowflakes. [time] moves the dots that catch the light; without it they lie still. */
@Composable
internal fun Knit(scene: KnitScene, pureBlack: Boolean, modifier: Modifier = Modifier, light: Float = 1f, time: FloatState? = null) {
    val shader = remember { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) compileShader(KNIT) else null }
    if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ShadedKnit(shader, scene, pureBlack, modifier, light, time)
    } else {
        Spacer(
            modifier.fillMaxSize().drawWithCache {
                val picture = KnitPicture.of(size, density, scene, pureBlack, light).asImageBitmap()
                onDrawBehind { drawImage(picture) }
            },
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun ShadedKnit(shader: RuntimeShader, scene: KnitScene, pureBlack: Boolean, modifier: Modifier, light: Float, time: FloatState?) {
    val origin = remember { FloatArray(2) }
    Spacer(
        modifier
            .fillMaxSize()
            .onGloballyPositioned {
                val at = it.positionInWindow()
                origin[0] = at.x
                origin[1] = at.y
            }
            // Kept as a picture: scrolling over it, and the glass on top, copy it instead of shading it again.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val grid = scene.grid(size.width, size.height, density)
                shader.setInputShader("dots", grid.shader())
                shader.setFloatUniform("size", size.width, size.height)
                shader.setFloatUniform("pitch", grid.pitch.toFloat())
                shader.setFloatUniform("radius", grid.radius)
                shader.setFloatUniform("light", if (pureBlack) light * OLED_LIGHT else light)
                shader.setFloatUniform("black", if (pureBlack) 1f else 0f)
                val brush = ShaderBrush(shader)
                onDrawBehind {
                    val now = time?.floatValue ?: 0f
                    if (time != null) GroundTouch.settle(now)
                    shader.setFloatUniform("time", now)
                    shader.setFloatUniform(
                        "touch",
                        GroundTouch.x - origin[0], GroundTouch.y - origin[1], TOUCH_REACH_DP * density, if (time != null) GroundTouch.warmth else 0f,
                    )
                    drawRect(brush)
                }
            },
    )
}

/** One texel a dot. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun DotGrid.shader(): BitmapShader {
    val texels = Bitmap.createBitmap(cells, columns, rows, Bitmap.Config.ARGB_8888)
    return BitmapShader(texels, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_NEAREST }
}

/** Which flakes lie where. */
internal class KnitScene(val grid: (w: Float, h: Float, density: Float) -> DotGrid) {
    companion object {
        /** Behind a page: they come in from the edges, and more of them down the length of a tall one. */
        val Page = KnitScene { w, h, density ->
            val unit = density * (min(w, h) / density / 560f).coerceIn(0.36f, 1f)
            DotGrid(w, h, unit, frost = true, veil = { x, y ->
                val deep = min(min(x, 1f - x) / 0.40f, min(y, 1f - y) / 0.34f).coerceIn(0f, 1f)
                1f - 0.52f * deep * deep * (3f - 2f * deep)
            }) { _, rows ->
                buildList {
                    add(DotGrid.Flake(Motif.Rose, 14, 17, 1f))
                    add(DotGrid.Flake(Motif.Crystal, 53, 9, 0.86f))
                    add(DotGrid.Flake(Motif.Frost, 3, 58, 0.95f))
                    add(DotGrid.Flake(Motif.Crystal, 6, 5, 0.80f, fromLeft = true, fromFoot = true))
                    add(DotGrid.Flake(Motif.Star, 34, 29, 0.90f))
                    add(DotGrid.Flake(Motif.Star, 79, 9, 0.80f))
                    add(DotGrid.Flake(Motif.Star, 4, 9, 0.86f, fromFoot = true))
                    if (rows > 110) {
                        add(DotGrid.Flake(Motif.Frost, 2, 46, 0.90f, fromLeft = true))
                        add(DotGrid.Flake(Motif.Star, 13, 70, 0.86f, fromLeft = true))
                        add(DotGrid.Flake(Motif.Rose, 4, 92, 0.95f, fromLeft = true))
                        add(DotGrid.Flake(Motif.Star, 9, 84, 0.86f))
                        add(DotGrid.Flake(Motif.Crystal, 5, 110, 0.90f))
                        add(DotGrid.Flake(Motif.Star, 31, 112, 0.90f))
                        add(DotGrid.Flake(Motif.Frost, 21, 134, 0.95f))
                        add(DotGrid.Flake(Motif.Star, 8, 121, 0.86f, fromLeft = true))
                    }
                }
            }
        }

        /** The About card: a flake in each corner and a star on either side of the mark. */
        val Card = KnitScene { w, h, density ->
            val clear = clearOf(w, h, KNIT_CARD_MIDDLE, KNIT_CARD_MARK * h)
            DotGrid(w, h, min(w, h) / 100f / DotGrid.PITCH_DP, veil = { x, y ->
                // Hushed behind the name above and the status below.
                val beside = (abs(x - 0.5f) * w / h / 0.30f).coerceIn(0f, 1f)
                val written = if (y < 0.23f || y > 0.80f) 0.25f + 0.75f * beside * beside else 1f
                clear(x, y) * written
            }) { columns, rows ->
                val x = columns / 2
                val y = (rows * KNIT_CARD_MIDDLE).toInt()
                buildList {
                    for (left in listOf(false, true)) {
                        add(DotGrid.Flake(Motif.Frost, 13, 14, 0.95f, fromLeft = left))
                        add(DotGrid.Flake(Motif.Frost, 13, 14, 0.95f, fromLeft = left, fromFoot = true))
                    }
                    for (s in listOf(-1, 1)) add(DotGrid.Flake(Motif.Star, x + s * 41, y, 0.90f))
                    if (columns > 160) for (s in listOf(-1, 1)) add(DotGrid.Flake(Motif.Crystal, x + s * 74, y, 0.86f))
                }
            }
        }

        /** The update page: a star behind the mark, and smaller ones around the rest of a tall page. */
        val Poster = poster(KNIT_POSTER_MARK)

        /** The same page where it has no mark. */
        val Unmarked = poster(0f)

        private fun poster(mark: Float) = KnitScene { w, h, density ->
            DotGrid(w, h, density * (min(w, h) / density / 360f).coerceIn(0.6f, 1.3f), frost = true, veil = clearOf(w, h, KNIT_POSTER_MIDDLE, mark * density)) { columns, rows ->
                val x = columns / 2
                val y = (rows * KNIT_POSTER_MIDDLE).toInt()
                buildList {
                    add(DotGrid.Flake(Motif.rose(12), x, y, 1f))
                    add(DotGrid.Flake(Motif.Crystal, 5, 11, 0.86f))
                    add(DotGrid.Flake(Motif.Star, 8, 17, 0.86f, fromLeft = true))
                    add(DotGrid.Flake(Motif.Frost, 3, 15, 0.86f, fromLeft = true, fromFoot = true))
                    add(DotGrid.Flake(Motif.Star, 12, 26, 0.86f, fromFoot = true))
                    add(DotGrid.Flake(Motif.Crystal, 6, 8, 0.80f, fromFoot = true))
                    if (columns > 70) for (s in listOf(-1, 1)) add(DotGrid.Flake(Motif.Frost, x + s * 36, y, 0.80f))
                }
            }
        }

        /** No dots in the gaps of a mark [size] wide, itself a circle, nor hard against its edge. */
        private fun clearOf(w: Float, h: Float, middle: Float, size: Float) = { x: Float, y: Float ->
            if (size == 0f) 1f else ((hypot((x - 0.5f) * w, (y - middle) * h) / (size * 0.5f) - 1.02f) / 0.14f).coerceIn(0f, 1f)
        }
    }
}

/** How far down each scene its mark sits. */
internal const val KNIT_CARD_MIDDLE = 0.515f
internal const val KNIT_POSTER_MIDDLE = 0.42f

/** How wide it is there: a share of the card's height, and on the update page in dp. */
internal const val KNIT_CARD_MARK = 0.66f
internal const val KNIT_BANNER_MARK = 0.54f
internal const val KNIT_POSTER_MARK = 148f

/** The ground painted once for a size, for phones without runtime shaders. */
private object KnitPicture {
    private const val KEPT = 2
    private val painted = object : LinkedHashMap<String, Bitmap>(KEPT, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Bitmap>) = size > KEPT
    }

    fun of(size: Size, density: Float, scene: KnitScene, pureBlack: Boolean, light: Float): Bitmap =
        painted.getOrPut("$size $density ${System.identityHashCode(scene)} $pureBlack $light") {
            val picture = Bitmap.createBitmap(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(picture)
            canvas.drawColor(0xFF000000.toInt())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            if (!pureBlack) {
                paint.shader = LinearGradient(
                    0f, size.height * 0.45f, 0f, size.height,
                    intArrayOf(0xFF21050C.toInt(), 0xFF1C040A.toInt(), 0xFF160408.toInt()), null, Shader.TileMode.CLAMP,
                )
                canvas.drawPaint(paint)
                paint.shader = RadialGradient(
                    size.width * 0.56f, -size.height * 0.04f, max(size.width, size.height) * 0.74f,
                    intArrayOf(0xFF460C18.toInt(), 0xFF3C0A15.toInt(), 0xFF2E0811.toInt(), 0x6E2E0811, 0x002E0811),
                    floatArrayOf(0f, 0.22f, 0.41f, 0.62f, 1f), Shader.TileMode.CLAMP,
                )
                canvas.drawPaint(paint)
                paint.shader = null
            }
            val grid = scene.grid(size.width, size.height, density)
            grid.each { x, y, color ->
                paint.color = color
                paint.alpha = ((color ushr 24) * light * (if (pureBlack) OLED_LIGHT else 1f)).toInt().coerceAtMost(255)
                canvas.drawCircle(x, y, grid.radius, paint)
            }
            picture
        }
}

/**
 * Where a finger is on the page, for the grounds. It is only written down here: what is drawn from it looks at
 * it on the ground's own clock, so a moving finger never asks for a frame of its own.
 */
internal object GroundTouch {
    var x = 0f
        private set
    var y = 0f
        private set
    var down = false
        private set

    /** Counts the touches, for a ground at rest to wake to. */
    var stirs by mutableIntStateOf(0)
        private set

    /** How warm the dots around it are, 0 to 1. */
    var warmth = 0f
        private set
    private var settledAt = 0f

    fun follow(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                down = true
                stirs++
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> down = false
        }
        x = event.x
        y = event.y
    }

    val position: Offset? get() = if (down) Offset(x, y) else null

    fun settle(time: Float) {
        val dt = (time - settledAt).coerceIn(0f, 0.1f)
        settledAt = time
        warmth += ((if (down) 1f else 0f) - warmth) * (1f - exp(-dt * if (down) 7f else 2.6f))
        if (warmth < 0.01f) warmth = 0f
    }
}

private const val TOUCH_REACH_DP = 130f

/** Dots need less light to stand out from pure black than from the velvet. */
private const val OLED_LIGHT = 0.88f

/**
 * Velvet lit softly from above, with a grain fine enough to keep its slow falls from showing as steps, and over
 * it the dot of the cell each pixel is in. One dot in six catches the light now and then.
 */
private const val KNIT = """
uniform shader dots;
uniform float2 size;
uniform float pitch;
uniform float radius;
uniform float light;
uniform float black;
uniform float time;
uniform float4 touch;

float hash(float2 p) {
    float3 q = fract(float3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
float glow(float2 at, float2 from, float reach) {
    float d = length(at - from) / reach;
    return exp(-4.1 * d * d) * (1.0 - smoothstep(0.8, 1.0, d));
}
half4 main(float2 at) {
    float3 ground = float3(0.0);
    if (black < 0.5) {
        float across = max(size.x, size.y);
        ground = mix(float3(0.1294, 0.0196, 0.0471), float3(0.0863, 0.0157, 0.0314), smoothstep(0.45, 1.0, at.y / size.y));
        float lamp = glow(at, float2(size.x * 0.56, -size.y * 0.04), across * 0.74);
        ground = mix(ground, float3(0.1804, 0.0314, 0.0667), min(1.0, 2.0 * lamp));
        ground = mix(ground, float3(0.2745, 0.0471, 0.0941), max(0.0, 2.0 * lamp - 1.0));
        float grain = hash(at);
        ground += (floor(max(grain * 7.0 - 3.0, 0.0)) * 0.9 + hash(at + 71.0) - 0.5) / 255.0;
    }
    float2 cell = float2(floor((size.x - at.x) / pitch), floor(at.y / pitch));
    float4 ink = float4(dots.eval(cell + 0.5));
    if (ink.a > 0.0) {
        float2 middle = floor(float2(size.x - (cell.x + 0.5) * pitch, (cell.y + 0.5) * pitch)) + 0.5;
        float far = length(at - middle);
        float lit = 0.0;
        float own = hash(cell + 17.0);
        if (own < 0.1667) {
            float turn = clamp((sin(time * (0.35 + 2.7 * own) + 6.283 * hash(cell + 5.0)) - 0.62) / 0.38, 0.0, 1.0);
            lit = 0.5 * turn * turn * (3.0 - 2.0 * turn) * min(ink.a / 0.4, 1.0);
        }
        if (touch.w > 0.0) {
            float near = clamp(1.0 - length(middle - touch.xy) / touch.z, 0.0, 1.0);
            lit = max(lit, touch.w * near * near * (3.0 - 2.0 * near));
        }
        float3 dye = ink.rgb / ink.a;
        float strong = min(1.0, ink.a * light);
        float halo = 1.0 - smoothstep(radius, pitch * 0.5, far);
        ground += dye * halo * halo * 0.13 * smoothstep(0.40, 0.84, strong);
        ground = mix(ground, dye, strong * clamp(radius - far + 0.5, 0.0, 1.0));
        if (lit > 0.02) {
            float3 warm = mix(float3(1.0, 0.576, 0.651), float3(1.0, 0.945, 0.871), lit);
            float core = clamp(radius * (1.0 + 0.25 * lit) - far + 0.5, 0.0, 1.0);
            ground = mix(ground, warm, max(0.85 * lit * core, 0.16 * lit * lit * halo));
        }
    }
    return half4(half3(ground), 1.0);
}
"""
