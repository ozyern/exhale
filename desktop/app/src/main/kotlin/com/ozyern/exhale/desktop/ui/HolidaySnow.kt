/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.data.SnowFestive
import com.ozyern.exhale.desktop.data.SnowOff
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintStrokeCap

/**
 * Snow falling over the Fruitcake ground and behind all that is on it. It is told where the pointer goes
 * but never takes anything from it.
 */
object HolidaySnow {
    internal val field = SnowField()

    /** Counts the steps taken; what is drawn from [field] reads it to be drawn again. */
    internal var step by mutableIntStateOf(0)

    internal var falling = false

    /** Whether there are sparks in the air. */
    internal var sparking by mutableStateOf(false)

    internal val pointer: Offset? get() = HolidaySnow.field.pointer

    /** Counts the pointer's moves, for what waits for one. */
    internal var stirs by mutableIntStateOf(0)
        private set

    fun pointerAt(position: Offset?) {
        if (position == field.pointer) return
        field.pointer = position
        stirs++
    }

    /** A few warm sparks off the top edge of [from], in the window's own pixels. */
    fun sparkle(from: Rect, count: Int = 16) {
        if (!falling) return
        field.sparkle(from, count)
        sparking = true
    }
}

/** Follows the pointer over the whole window for [HolidaySnow] without consuming what it does. */
fun Modifier.stirsSnow(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            HolidaySnow.pointerAt(event.changes.firstOrNull()?.position?.takeIf { event.type != PointerEventType.Exit })
        }
    }
}

/** Whether there is snow at all: the Fruitcake theme's, unless it is switched off or motion is kept down. */
@Composable
fun snowing(): Boolean {
    val settings = LocalSettings.current
    return settings.signature === FruitcakeSignature && settings.holidaySnow != SnowOff && !settings.reducedMotion && !Graphics.lite && !Bench.off("snow")
}

/** [covered] while something hides the pages: the clock stops with the first frame nobody would see. */
@Composable
fun SnowLayer(covered: Boolean, modifier: Modifier = Modifier) {
    if (!snowing() || covered) {
        LaunchedEffect(Unit) { HolidaySnow.falling = false }
        return
    }
    val festive = LocalSettings.current.holidaySnow == SnowFestive
    val focused = LocalWindowInfo.current.isWindowFocused || Bench.aside != null
    val window = LocalWindowAway.current
    LaunchedEffect(focused, festive) {
        HolidaySnow.falling = focused
        if (!focused) return@LaunchedEffect
        var last = System.nanoTime()
        while (true) {
            window.awaitBack()
            delay(BackgroundTickMs)
            val now = System.nanoTime()
            HolidaySnow.field.advance(((now - last) / 1e9f).coerceAtMost(0.08f))
            last = now
            HolidaySnow.step++
            HolidaySnow.sparking = HolidaySnow.field.sparking
            KnitGround.shimmer(BackgroundTickMs / 1000f)
        }
    }
    // A layer of its own, so a step of the snow redraws the snow and leaves the page's recording alone.
    Canvas(modifier.graphicsLayer { }) {
        HolidaySnow.step
        HolidaySnow.field.fit(size, density, festive)
        drawIntoCanvas { HolidaySnow.field.draw(it.skiaCanvas) }
    }
}

/** The sparks off the player, in front of the page where the snow is behind it. */
@Composable
fun SparkLayer(modifier: Modifier = Modifier) {
    if (!HolidaySnow.sparking) return
    Canvas(modifier.graphicsLayer { }) {
        HolidaySnow.step
        drawIntoCanvas { HolidaySnow.field.drawSparks(it.skiaCanvas) }
    }
}

/** Frost along the top edge of a pane with round ends, light running slowly through it. Drawn over the pane, a layer of its own. */
@Composable
fun FrostRim(modifier: Modifier = Modifier) {
    if (!snowing()) return
    Spacer(
        modifier.graphicsLayer { }.drawBehind {
            HolidaySnow.step
            val turn = HolidaySnow.field.time
            val inset = size.height * 0.36f
            val y = 0.75f * density
            val shine = (turn * 0.055f) % 1f
            val rest = Color(0xFFFFF6EA)
            drawLine(
                Brush.horizontalGradient(0f to Color.Transparent, 0.12f to rest.copy(alpha = 0.26f), 0.5f to rest.copy(alpha = 0.40f), 0.88f to rest.copy(alpha = 0.26f), 1f to Color.Transparent, startX = inset, endX = size.width - inset),
                Offset(inset, y), Offset(size.width - inset, y), 1.dp.toPx(), StrokeCap.Round,
            )
            val at = inset + (size.width - inset * 2f) * (shine * 1.4f - 0.2f)
            val reach = 70.dp.toPx()
            val from = (at - reach).coerceIn(inset, size.width - inset)
            val to = (at + reach).coerceIn(inset, size.width - inset)
            if (to > from) {
                drawLine(
                    Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFF3D49B).copy(alpha = 0.75f), Color.Transparent), startX = at - reach, endX = at + reach),
                    Offset(from, y), Offset(to, y), 1.2.dp.toPx(), StrokeCap.Round,
                )
            }
        },
    )
}

/** The flakes themselves, in the window's pixels: three depths of them, a wind, and the wake of the pointer. */
internal class SnowField {
    private class Flake(random: Random, val depth: Int) {
        var x = random.nextFloat()
        var y = random.nextFloat()
        var pushX = 0f
        var pushY = 0f
        val pace = 0.75f + random.nextFloat() * 0.5f
        val sway = 0.35f + random.nextFloat() * 0.7f
        val phase = random.nextFloat() * 2f * PI.toFloat()
        val size = random.nextFloat()
        val alpha = 0.72f + random.nextFloat() * 0.28f
        val sprite = when {
            depth == 2 -> SnowSprite.Near
            depth == 0 -> SnowSprite.Far
            random.nextFloat() < 0.28f -> SnowSprite.Ember
            else -> SnowSprite.Mid
        }
    }

    private class Spark(val x: Float, val y: Float, val dx: Float, val dy: Float, val life: Float, val size: Float, val gold: Boolean) {
        var age = 0f
    }

    var pointer: Offset? = null
    var time = 0f
        private set

    private var flakes = emptyList<Flake>()
    private val sparks = ArrayDeque<Spark>()
    private var room = Size.Zero
    private var unit = 1f
    private var was: Offset? = null
    private var windX = 0f
    private var handX = 0f
    private var handY = 0f
    private val random = Random(20)
    private val ink = Paint()

    /** The far flakes, by brightness: too small to need a picture each, a whole group goes in one call. */
    private var far = emptyList<List<Flake>>()
    private var farAt = emptyList<FloatArray>()
    private val farInk = Paint().apply { strokeCap = PaintStrokeCap.ROUND; isAntiAlias = true }

    fun fit(size: Size, density: Float, festive: Boolean) {
        room = size
        unit = density
        // As thick on a small window as on a large one.
        val area = size.width * size.height / (density * density) / (1320f * 860f)
        val wanted = ((if (festive) 90 else 46) * area).toInt().coerceIn(24, 180)
        if (flakes.size == wanted) return
        val each = Random(4241)
        // Farthest first, so the near ones pass in front of them.
        flakes = List(wanted) { i -> Flake(each, depth = if (i % 13 == 0) 2 else if (i % 13 % 3 == 1) 1 else 0) }.sortedBy { it.depth }
        far = flakes.filter { it.depth == 0 }.sortedBy { it.alpha }.chunked((wanted / 4).coerceAtLeast(1))
        farAt = far.map { FloatArray(it.size * 2) }
    }

    fun sparkle(from: Rect, count: Int) {
        if (sparks.size > 60) return
        repeat(count) {
            val x = from.left + from.width * (0.06f + 0.88f * random.nextFloat())
            sparks += Spark(
                x, from.top + 2f * unit,
                dx = (random.nextFloat() - 0.5f) * 34f * unit, dy = -(16f + random.nextFloat() * 42f) * unit,
                life = 0.55f + random.nextFloat() * 0.6f, size = (0.7f + random.nextFloat() * 1.1f) * unit, gold = random.nextFloat() < 0.75f,
            )
        }
    }

    fun advance(dt: Float) {
        if (room.width <= 0f || dt <= 0f) return
        time += dt
        windX = (sin(time * 0.23f) * 7f + sin(time * 0.071f + 1.3f) * 5f) * unit
        // The pointer's own speed, smoothed and held to a sensible gust.
        val at = pointer
        val before = was
        val most = 1_400f * unit
        val speedX = if (at != null && before != null) ((at.x - before.x) / dt).coerceIn(-most, most) else 0f
        val speedY = if (at != null && before != null) ((at.y - before.y) / dt).coerceIn(-most, most) else 0f
        was = at
        handX += (speedX - handX) * 0.4f
        handY += (speedY - handY) * 0.4f
        val gust = hypot(handX, handY)
        val reach = 150f * unit
        val settle = exp(-dt * 1.9f)
        for (flake in flakes) {
            val near = 0.55f + flake.depth * 0.45f
            if (at != null && gust > 30f * unit) {
                val dx = flake.x * room.width - at.x
                val dy = flake.y * room.height - at.y
                val far = hypot(dx, dy)
                if (far < reach && far > 1f) {
                    val pull = (1f - far / reach).let { it * it } * near * dt * 5f
                    // Carried along, parted to either side, and turned about the pointer.
                    flake.pushX += (handX * 0.30f + dx / far * gust * 0.34f - dy / far * gust * 0.22f) * pull
                    flake.pushY += (handY * 0.30f + dy / far * gust * 0.34f + dx / far * gust * 0.22f) * pull
                }
            }
            flake.pushX *= settle
            flake.pushY *= settle
            val fall = (9f + flake.depth * 11f) * flake.pace * unit
            val drift = windX * near + sin(time * flake.sway + flake.phase) * (5f + flake.depth * 5f) * unit
            flake.x += (drift + flake.pushX) * dt / room.width
            flake.y += (fall + flake.pushY) * dt / room.height
            if (flake.y > 1.03f) { flake.y = -0.03f; flake.x = random.nextFloat() } else if (flake.y < -0.06f) flake.y = 1.02f
            if (flake.x > 1.03f) flake.x = -0.03f else if (flake.x < -0.03f) flake.x = 1.03f
        }
        sparks.forEach { it.age += dt }
        while (sparks.isNotEmpty() && sparks.first().age > 1.2f) sparks.removeFirst()
    }

    val sparking: Boolean get() = sparks.isNotEmpty()

    fun draw(canvas: org.jetbrains.skia.Canvas) {
        for (group in far.indices) {
            val at = farAt[group]
            far[group].forEachIndexed { i, flake ->
                at[i * 2] = flake.x * room.width
                at[i * 2 + 1] = flake.y * room.height
            }
            val glint = 0.88f + 0.12f * sin(time * 0.9f + group * 2f)
            farInk.color = Velvet.argb(0.74f * far[group].first().alpha * glint, 0xFFFAF4)
            farInk.strokeWidth = (2.3f + 0.45f * group) * unit
            canvas.drawPoints(at, farInk)
        }
        for (flake in flakes) {
            if (flake.depth == 0) continue
            val radius = when (flake.depth) {
                1 -> 7f + flake.size * 5f
                else -> 11f + flake.size * 9f
            }
            // A flake catches the light as it turns.
            val glint = 0.88f + 0.12f * sin(time * (0.7f + flake.sway) + flake.phase * 2f)
            val depth = if (flake.depth == 1) 0.96f else 0.32f
            ink.alpha = (255f * depth * flake.alpha * glint).toInt()
            flake.sprite.stamp(canvas, flake.x * room.width, flake.y * room.height, radius * unit, ink)
        }
    }

    fun drawSparks(canvas: org.jetbrains.skia.Canvas) {
        for (spark in sparks) {
            val t = spark.age / spark.life
            if (t >= 1f) continue
            val slow = 1f - (1f - t) * (1f - t)
            ink.alpha = (255f * sin(t * PI.toFloat()).coerceIn(0f, 1f)).toInt()
            (if (spark.gold) SnowSprite.Ember else SnowSprite.Mid).stamp(
                canvas,
                spark.x + spark.dx * slow * spark.life, spark.y + spark.dy * slow * spark.life + 10f * unit * t * t,
                spark.size * (4.2f + 0.9f * cos(t * 9f)), ink,
            )
        }
    }
}
