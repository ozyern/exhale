/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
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
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The Fruitcake ground: cranberry velvet, nearly black at its edges, with knitted snowflakes set out on it in
 * fine dots, and a little snow falling over them behind all that is on the page. The flakes frame the page and
 * are faintest where there is something to read. On pure black the velvet is exactly #000000.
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
    val snow by rememberEnumPreference(HolidaySnowKey, if (before) HolidaySnow.SUBTLE else HolidaySnow.OFF)
    return snow
}

/** The velvet and its snowflakes. [time] moves the dots that catch the light; without it they lie still. */
@Composable
internal fun Knit(scene: KnitScene, pureBlack: Boolean, modifier: Modifier = Modifier, light: Float = 1f, time: FloatState? = null) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ShadedKnit(scene, pureBlack, modifier, light, time)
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
private fun ShadedKnit(scene: KnitScene, pureBlack: Boolean, modifier: Modifier, light: Float, time: FloatState?) {
    val shader = remember { RuntimeShader(KNIT) }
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
                shader.setFloatUniform("light", light)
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
                1f - 0.55f * deep * deep * (3f - 2f * deep)
            }) { _, rows ->
                buildList {
                    add(DotGrid.Flake(Motif.Rose, 14, 17, 0.27f))
                    add(DotGrid.Flake(Motif.Crystal, 53, 9, 0.23f))
                    add(DotGrid.Flake(Motif.Frost, 3, 58, 0.25f))
                    add(DotGrid.Flake(Motif.Crystal, 6, 5, 0.15f, fromLeft = true, fromFoot = true))
                    add(DotGrid.Flake(Motif.Star, 34, 29, 0.24f))
                    add(DotGrid.Flake(Motif.Star, 79, 9, 0.18f))
                    add(DotGrid.Flake(Motif.Star, 4, 9, 0.20f, fromFoot = true))
                    if (rows > 110) {
                        add(DotGrid.Flake(Motif.Frost, 2, 46, 0.22f, fromLeft = true))
                        add(DotGrid.Flake(Motif.Star, 13, 70, 0.22f, fromLeft = true))
                        add(DotGrid.Flake(Motif.Rose, 4, 92, 0.24f, fromLeft = true))
                        add(DotGrid.Flake(Motif.Star, 9, 84, 0.22f))
                        add(DotGrid.Flake(Motif.Crystal, 5, 112, 0.22f))
                    }
                }
            }
        }

        /** The About card: one great star opening out from behind the mark in its middle. */
        val Card = KnitScene { w, h, density ->
            DotGrid(w, h, density * (min(w, h) / density / 328f).coerceIn(0.5f, 1.4f), veil = clearOf(w, h, KNIT_CARD_MIDDLE, KNIT_CARD_MARK * density)) { columns, rows ->
                val x = columns / 2
                val y = (rows * KNIT_CARD_MIDDLE).toInt()
                buildList {
                    add(DotGrid.Flake(Motif.rose(12), x, y, 0.42f))
                    for (sx in listOf(-1, 1)) for (sy in listOf(-1, 1)) add(DotGrid.Flake(Motif.Star, x + sx * 17, y + sy * 17, 0.24f))
                    if (columns > 60) for (s in listOf(-1, 1)) add(DotGrid.Flake(Motif.Crystal, x + s * 38, y, 0.20f))
                }
            }
        }

        /** The update page: the same star behind the mark, and smaller ones around the rest of a tall page. */
        val Poster = poster(KNIT_POSTER_MARK)

        /** The same page where it has no mark. */
        val Unmarked = poster(0f)

        private fun poster(mark: Float) = KnitScene { w, h, density ->
            DotGrid(w, h, density * (min(w, h) / density / 360f).coerceIn(0.6f, 1.3f), frost = true, veil = clearOf(w, h, KNIT_POSTER_MIDDLE, mark * density)) { columns, rows ->
                val x = columns / 2
                val y = (rows * KNIT_POSTER_MIDDLE).toInt()
                buildList {
                    add(DotGrid.Flake(Motif.rose(12), x, y, 0.46f))
                    add(DotGrid.Flake(Motif.Crystal, 5, 11, 0.24f))
                    add(DotGrid.Flake(Motif.Star, 8, 17, 0.24f, fromLeft = true))
                    add(DotGrid.Flake(Motif.Frost, 3, 15, 0.22f, fromLeft = true, fromFoot = true))
                    add(DotGrid.Flake(Motif.Star, 12, 26, 0.24f, fromFoot = true))
                    add(DotGrid.Flake(Motif.Crystal, 6, 8, 0.20f, fromFoot = true))
                    if (columns > 70) for (s in listOf(-1, 1)) add(DotGrid.Flake(Motif.Frost, x + s * 36, y, 0.20f))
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
internal const val KNIT_CARD_MIDDLE = 0.53f
internal const val KNIT_POSTER_MIDDLE = 0.42f

/** How wide it is there, in dp. */
internal const val KNIT_CARD_MARK = 128f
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
            canvas.drawColor(if (pureBlack) 0xFF000000.toInt() else 0xFF0C0305.toInt())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            if (!pureBlack) {
                val long = max(size.width, size.height)
                fun glow(x: Float, y: Float, radius: Float, color: Int, strength: Float) {
                    val stops = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)
                    val colors = floatArrayOf(1f, 0.74f, 0.36f, 0.10f, 0f).map { DotGrid.argb(strength * it, color) }.toIntArray()
                    paint.shader = RadialGradient(x, y, radius, colors, stops, Shader.TileMode.CLAMP)
                    canvas.drawPaint(paint)
                }
                glow(size.width * 0.56f, -size.height * 0.04f, long * 0.74f, 0x2C0A12, 0.9f * light)
                glow(size.width * 0.62f, size.height * 0.16f, long * 0.60f, 0x1B060A, 0.9f)
                paint.shader = null
            }
            val grid = scene.grid(size.width, size.height, density)
            grid.each { x, y, color ->
                paint.color = color
                paint.alpha = ((color ushr 24) * light * (if (pureBlack) 0.92f else 1f)).toInt().coerceAtMost(255)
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
        ground = float3(0.0471, 0.0118, 0.0196);
        ground = mix(ground, float3(0.1725, 0.0392, 0.0706), min(1.0, 0.9 * light * glow(at, float2(size.x * 0.56, -size.y * 0.04), across * 0.74)));
        ground = mix(ground, float3(0.1059, 0.0235, 0.0392), 0.9 * glow(at, float2(size.x * 0.62, size.y * 0.16), across * 0.60));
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
            lit = 0.5 * turn * turn * (3.0 - 2.0 * turn) * min(ink.a / 0.24, 1.0);
        }
        if (touch.w > 0.0) {
            float near = clamp(1.0 - length(middle - touch.xy) / touch.z, 0.0, 1.0);
            lit = max(lit, touch.w * near * near * (3.0 - 2.0 * near));
        }
        float cover = clamp(radius - far + 0.5, 0.0, 1.0) * light * mix(1.0, 0.92, black);
        ground = ground * (1.0 - min(1.0, ink.a * cover)) + ink.rgb * cover;
        if (lit > 0.02) {
            float3 warm = mix(float3(0.878, 0.212, 0.306), float3(1.0, 0.851, 0.588), lit);
            float halo = 1.0 - smoothstep(radius, pitch * 0.5, far);
            float core = clamp(radius * (1.0 + 0.25 * lit) - far + 0.5, 0.0, 1.0);
            ground = mix(ground, warm, max(0.85 * lit * core, 0.16 * lit * lit * halo));
        }
    }
    return half4(half3(ground), 1.0);
}
"""
