/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.UnderArtGlow
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.theme.Doomsday
import com.ozyern.exhale.ui.theme.Fruitcake
import com.ozyern.exhale.ui.theme.LocalSignature
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import androidx.compose.ui.util.lerp

/** The metal and trim a turntable wears. */
@Immutable
internal data class VinylFinish(val accent: Color, val light: Color, val metal: Color, val shade: Color)

internal val SilverFinish = VinylFinish(Color(0xFFC9CED6), Color(0xFFF4F6F9), Color(0xFF9DA3AD), Color(0xFF3B3F47))
internal val EspressoFinish = VinylFinish(Color(0xFFD2AA5E), Color(0xFFF7EBD3), Color(0xFFB08A4A), Color(0xFF3E2C18))
internal val FruitcakeFinish = VinylFinish(Color(0xFFE0566B), Color(0xFFF8E6C8), Color(0xFFCDA978), Color(0xFF4A1620))
internal val DoomsdayFinish = VinylFinish(Color(0xFF3FC28A), Color(0xFFEAD9A0), Color(0xFFB49A5A), Color(0xFF12382A))

private val EspressoLookTint = Color(0xFF7A4B2A)

/** The finish that goes with the theme being worn. */
@Composable
internal fun rememberVinylFinish(): VinylFinish = when (LocalSignature.current?.id) {
    Fruitcake.Id -> FruitcakeFinish
    Doomsday.Id -> DoomsdayFinish
    else -> if (IosTheme.tint == EspressoLookTint) EspressoFinish else SilverFinish
}

/** How strongly a record lights the ground behind it. */
internal fun vinylGlow(level: UnderArtGlow): Float = when (level) {
    UnderArtGlow.OFF -> 0f
    UnderArtGlow.SOFT -> 0.6f
    UnderArtGlow.VIVID -> 1f
}

/** The label's share of the record. */
internal const val VINYL_LABEL = 0.40f

/** The stage's half width and height in record radii: room for the arm at rest and the shadow. */
private const val STAGE_HALF_WIDTH = 1.24f
private const val STAGE_HALF_HEIGHT = 1.14f

/** The record sits this far left of centre, to balance the arm. */
private const val RECORD_SHIFT = -0.09f

/**
 * A record on its turntable: the disc and its label turn, the light across it stands still, and the
 * arm rides the groove as far as the song has got. It fits itself to the space it is given.
 */
@Composable
internal fun VinylStage(
    artwork: Any?,
    trackKey: Any?,
    /** 0..1 through the song; read while drawing. */
    progress: () -> Float,
    playing: Boolean,
    visible: Boolean,
    finish: VinylFinish,
    modifier: Modifier = Modifier,
    /** A photograph of the song's real record, where there is one. */
    pressing: Int? = null,
    /** The light behind the record; its alpha is its strength. */
    glow: () -> Color = { finish.accent },
    /** Its own motor, for a preview that must not turn the player's record. */
    ownPlatter: Boolean = false,
    /** The player's own turntable: the dock's cover flies to its label, and it stands aside meanwhile. */
    dockPage: PlayerPage? = null,
    /** Room kept clear either side of the turntable. */
    gutter: Dp = 0.dp,
    /** 0 on the turntable, 1 shrunk into [headerPlace], in this stage's own pixels. Read while drawing. */
    inHeader: () -> Float = { 0f },
    headerPlace: Rect = Rect.Zero,
    onSwipe: ((forward: Boolean) -> Unit)? = null,
) {
    val angle = rememberPlatterAngle(playing, visible, ownPlatter)
    // The arm lifts clear while one record leaves and the next lands.
    var changing by remember { mutableStateOf(false) }
    var landed by remember { mutableStateOf(trackKey) }
    LaunchedEffect(trackKey) {
        if (landed != trackKey) {
            landed = trackKey
            changing = true
            delay(ARM_CHANGE_MS)
        }
        changing = false
    }
    val lowered = animateFloatAsState(
        if (playing && !changing) 1f else 0f,
        spring(dampingRatio = 0.86f, stiffness = 46f, visibilityThreshold = 0.0005f),
        label = "tonearm",
    )
    val record = if (dockPage != null) remember(angle, lowered) { RecordMorph(angle, lowered) } else null
    if (record != null) SideEffect {
        record.artwork = artwork
        record.pressing = pressing
        record.finish = finish
        record.progress = progress
        record.glow = glow
        record.docked = inHeader
    }
    val pull = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val swipe by rememberUpdatedState(onSwipe)
    var forward by remember { mutableStateOf(true) }

    BoxWithConstraints(
        if (record == null) modifier else modifier.graphicsLayer { alpha = if (PlayerMorph.active && PlayerMorph.rise) 0f else 1f },
    ) {
        val radius = min(((maxWidth - gutter * 2) / 2).value / STAGE_HALF_WIDTH, (maxHeight / 2).value / STAGE_HALF_HEIGHT).coerceAtLeast(1f).dp
        val shift = radius * RECORD_SHIFT
        // What belongs to the turntable rather than the record stays behind as the record leaves it.
        val table = Modifier.graphicsLayer {
            alpha = PageMorph.stageShown(inHeader())
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
        Spacer(
            Modifier.fillMaxSize().then(table).drawWithCache {
                // Read here, so the colour fading from one song to the next only redraws.
                val ground = RecordGround(Offset(size.width / 2f + shift.toPx(), size.height / 2f), radius.toPx(), glow())
                onDrawBehind { with(ground) { draw() } }
            },
        )
        AnimatedContent(
            targetState = Triple(trackKey, artwork, pressing),
            contentKey = { it.first },
            transitionSpec = {
                val side = if (forward) 1 else -1
                val glide = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.86f, stiffness = 210f)
                (slideInHorizontally(glide) { it * side / 2 } + fadeIn(tween(280)) + scaleIn(tween(360), 0.9f)) togetherWith
                    (slideOutHorizontally(glide) { -it * side / 2 } + fadeOut(tween(220)) + scaleOut(tween(300), 0.9f)) using
                    androidx.compose.animation.SizeTransform(clip = false)
            },
            contentAlignment = Alignment.Center,
            label = "record",
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = shift)
                .size(radius * 2)
                .graphicsLayer {
                    val away = inHeader()
                    if (away <= 0f) return@graphicsLayer
                    val stage = Offset(constraints.maxWidth / 2f + shift.toPx(), constraints.maxHeight / 2f)
                    // It fades out where it stands and in where it goes, and is never seen on the way.
                    val header = PageMorph.headerRecordShown(away)
                    if (header > 0f) {
                        val scale = headerPlace.width / size.width * lerp(PageMorph.STAGE_SCALE, 1f, header)
                        scaleX = scale
                        scaleY = scale
                        translationX = headerPlace.center.x - stage.x
                        translationY = headerPlace.center.y - stage.y
                        alpha = header
                    } else {
                        val shown = PageMorph.stageShown(away)
                        val scale = lerp(PageMorph.STAGE_SCALE, 1f, shown)
                        scaleX = scale
                        scaleY = scale
                        alpha = shown
                    }
                }
                .then(if (record != null && dockPage != null) Modifier.recordMorphTarget(record, dockPage) else Modifier)
                .graphicsLayer { translationX = pull.value }
                .then(
                    if (onSwipe == null) Modifier else Modifier.pointerInput(Unit) {
                        val tracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = { tracker.resetTracking() },
                            onDragCancel = { scope.launch { pull.animateTo(0f, RecordHome) } },
                            onDragEnd = {
                                val speed = tracker.calculateVelocity().x
                                val at = pull.value
                                val thrown = abs(speed) > 520.dp.toPx() && speed * at > 0f
                                if (abs(at) > size.width * 0.26f || thrown) {
                                    forward = at < 0f
                                    swipe?.invoke(at < 0f)
                                }
                                scope.launch { pull.animateTo(0f, RecordHome, speed) }
                            },
                        ) { change, amount ->
                            tracker.addPointerInputChange(change)
                            change.consume()
                            scope.launch { pull.snapTo(pull.value + amount) }
                        }
                    },
                ),
        ) { (_, art, photo) ->
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle.value }) {
                    // Drawn once into its own texture; a frame of spinning only turns the texture.
                    Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                        if (photo != null) {
                            Image(painterResource(photo), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        } else {
                            Spacer(Modifier.fillMaxSize().drawBehind { drawVinylDisc() })
                            AsyncImage(
                                model = art,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                placeholder = painterResource(R.drawable.exhale_logo),
                                error = painterResource(R.drawable.exhale_logo),
                                fallback = painterResource(R.drawable.exhale_logo),
                                modifier = Modifier.align(Alignment.Center).fillMaxSize(VINYL_LABEL).clip(CircleShape),
                            )
                            Spacer(Modifier.fillMaxSize().drawBehind { drawVinylLabel(finish) })
                        }
                    }
                }
                VinylSheen(finish)
                Spacer(
                    Modifier.fillMaxSize().drawWithCache {
                        val spindle = Spindle(Offset(size.width / 2f, size.height / 2f), size.minDimension / 2f, finish)
                        onDrawBehind { with(spindle) { draw() } }
                    },
                )
            }
        }
        Spacer(
            Modifier.fillMaxSize().graphicsLayer {
                alpha = PageMorph.armShown(inHeader())
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }.drawWithCache {
                val centre = Offset(size.width / 2f + shift.toPx(), size.height / 2f)
                val arm = Tonearm(radius.toPx(), finish)
                onDrawBehind { with(arm) { drawAt(centre, lowered.value * PageMorph.armShown(inHeader()), progress()) } }
            },
        )
    }
}

/** The light behind the record and the shadow under it. */
internal class RecordGround(private val centre: Offset, private val r: Float, light: Color) {
    private val halo = Brush.radialGradient(
        0f to light.copy(alpha = 0.64f * light.alpha),
        0.62f to light.copy(alpha = 0.38f * light.alpha),
        1f to Color.Transparent,
        center = centre,
        radius = r * 1.34f,
    )
    private val near = shadow(1.07f, 0.62f)
    private val far = shadow(1.22f, 0.40f)

    private fun shadow(reach: Float, strength: Float) = Brush.radialGradient(
        0f to Color.Black.copy(alpha = strength),
        1f / reach to Color.Black.copy(alpha = strength * 0.86f),
        1f to Color.Transparent,
        center = Offset(centre.x, centre.y + r * 0.05f),
        radius = r * reach,
    )

    fun DrawScope.draw() {
        drawCircle(halo, r * 1.34f, centre)
        drawCircle(far, r * 1.22f, Offset(centre.x, centre.y + r * 0.05f))
        drawCircle(near, r * 1.07f, Offset(centre.x, centre.y + r * 0.05f))
    }
}

private const val ARM_CHANGE_MS = 460L
private val RecordHome = spring<Float>(dampingRatio = 0.72f, stiffness = 320f, visibilityThreshold = 0.5f)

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
            drawCircle(Color.White.copy(alpha = if (ring % 3 == 0) 0.075f else 0.036f), r * at, c, style = fine)
        }
        at += if (gap) 0.014f else 0.0052f
        ring++
    }
    // The run-out is smooth and polished, with one locked groove.
    val wax = label + 0.036f
    drawCircle(Color(0xFF1C1C22), r * wax, c, style = Stroke(r * 0.066f))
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
    drawCircle(
        Brush.radialGradient(0.8f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f), center = c, radius = edge),
        edge,
        c,
    )
    drawCircle(finish.accent.copy(alpha = 0.85f), edge, c, style = Stroke(r * 0.010f))
    drawCircle(Color.Black.copy(alpha = 0.5f), edge + r * 0.011f, c, style = Stroke(r * 0.012f))
    drawCircle(finish.shade, r * 0.052f, c)
    drawCircle(finish.metal.copy(alpha = 0.9f), r * 0.052f, c, style = Stroke(r * 0.007f))
    drawCircle(Color.Black, r * 0.024f, c)
}

/** The light on the grooves: two opposing fans from a lamp that does not move with the record. */
@Composable
internal fun VinylSheen(finish: VinylFinish) {
    val lit = remember(finish) { lerp(Color.White, finish.light, 0.45f) }
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { GrooveLight() }.getOrNull() else null
    }
    Spacer(
        Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f
                val light = if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runCatching { shader.brush(c, r, lit) }.getOrNull()
                } else null
                if (light != null) {
                    onDrawBehind { drawCircle(light, r, c) }
                } else {
                    val fans = Brush.sweepGradient(*FanStops.map { (at, a) -> at to lit.copy(alpha = a) }.toTypedArray(), center = c)
                    val fall = Brush.radialGradient(
                        VINYL_LABEL to Color.Transparent,
                        VINYL_LABEL + 0.05f to Color.Black,
                        0.92f to Color.Black,
                        1f to Color.Transparent,
                        center = c,
                        radius = r,
                    )
                    onDrawBehind {
                        drawCircle(fans, r, c)
                        drawCircle(fall, r, c, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                    }
                }
            },
    )
}

/** Round the record from three o'clock: a bright fan at the top left and its opposite. */
private val FanStops = listOf(
    0f to 0f, 0.06f to 0f, 0.105f to 0.07f, 0.14f to 0.26f, 0.175f to 0.07f, 0.22f to 0f,
    0.56f to 0f, 0.605f to 0.08f, 0.64f to 0.32f, 0.675f to 0.08f, 0.72f to 0f, 1f to 0f,
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class GrooveLight {
    private val shader = RuntimeShader(GROOVE_LIGHT)

    fun brush(centre: Offset, radius: Float, tint: Color): Brush {
        shader.setFloatUniform("centre", centre.x, centre.y)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("label", VINYL_LABEL)
        shader.setFloatUniform("tint", tint.red, tint.green, tint.blue)
        return ShaderBrush(shader)
    }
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

/** The pin through the middle of the record, in its recessed ring. It is lit by the room, so it does not turn. */
internal class Spindle(private val centre: Offset, private val r: Float, private val finish: VinylFinish) {
    private val ring = metalSweep(finish, centre)
    private val pin = Brush.radialGradient(
        0f to finish.light,
        0.45f to finish.metal,
        1f to finish.shade,
        center = centre - Offset(r * 0.007f, r * 0.007f),
        radius = r * 0.024f,
    )

    fun DrawScope.draw() {
        drawCircle(Color.Black.copy(alpha = 0.35f), r * 0.054f, centre + Offset(0f, r * 0.004f))
        drawCircle(ring, r * 0.050f, centre)
        drawCircle(lerp(finish.shade, Color.Black, 0.7f), r * 0.040f, centre)
        drawCircle(Color.Black, r * 0.027f, centre)
        drawCircle(pin, r * 0.019f, centre)
    }
}

/** Radially brushed metal: light and dark spokes round [centre], brightest towards the lamp. */
private fun metalSweep(finish: VinylFinish, centre: Offset): Brush {
    val soft = lerp(finish.metal, finish.shade, 0.45f)
    return Brush.sweepGradient(
        0f to finish.metal, 0.08f to soft, 0.17f to finish.metal, 0.27f to finish.shade, 0.38f to soft,
        0.50f to finish.metal, 0.58f to soft, 0.64f to finish.light, 0.71f to finish.metal, 0.82f to finish.shade,
        0.92f to soft, 1f to finish.metal,
        center = centre,
    )
}

/**
 * The arm, built once for a record's size and turned about its pivot: a tapered tube with a
 * counterweight behind it and, at the end, a headshell turned in towards the groove.
 */
internal class Tonearm(private val r: Float, private val finish: VinylFinish) {
    private val length = ArmGeometry.LENGTH * r

    /** Where the tube meets the headshell. The headshell turns about the stylus, which stays on the arm's line. */
    private val knee = Offset(
        SHELL * r * sin(Math.toRadians(OFFSET_DEGREES.toDouble())).toFloat(),
        length - SHELL * r * cos(Math.toRadians(OFFSET_DEGREES.toDouble())).toFloat(),
    )
    private val lean = Math.toDegrees(atan2(knee.x, knee.y).toDouble()).toFloat()
    private val reach = hypot(knee.x, knee.y)
    private val matte = lerp(finish.shade, Color.Black, 0.6f)

    private val tube = taper(r * 0.023f, r * 0.0135f, 0f, reach)
    private val shell = Path().apply {
        moveTo(-r * 0.018f, -r * SHELL)
        lineTo(r * 0.018f, -r * SHELL)
        lineTo(r * 0.036f, -r * 0.125f)
        lineTo(r * 0.033f, -r * 0.004f)
        lineTo(-r * 0.033f, -r * 0.004f)
        lineTo(-r * 0.036f, -r * 0.125f)
        close()
    }
    private val shadow = Path().apply {
        moveTo(0f, -r * 0.16f)
        lineTo(knee.x, knee.y)
        lineTo(0f, length)
    }
    private val tubeMetal = across(r * 0.023f)
    private val shellMetal = across(r * 0.036f)
    private val weightMetal = across(r * 0.058f)
    private val base = metalSweep(finish, Offset.Zero)
    private val baseShadow = Brush.radialGradient(
        0.55f to Color.Black.copy(alpha = 0.55f),
        1f to Color.Transparent,
        center = Offset(r * 0.010f, r * 0.024f),
        radius = r * 0.19f,
    )
    private val cap = Brush.linearGradient(
        listOf(finish.light, finish.metal, finish.shade),
        start = Offset(-r * 0.045f, -r * 0.045f),
        end = Offset(r * 0.045f, r * 0.045f),
    )

    private fun taper(from: Float, to: Float, top: Float, bottom: Float) = Path().apply {
        moveTo(-from, top)
        lineTo(from, top)
        lineTo(to, bottom)
        lineTo(-to, bottom)
        close()
    }

    /** A round bar's light: a bright line left of the middle, falling away to both edges. */
    private fun across(half: Float) = Brush.horizontalGradient(
        0f to finish.shade,
        0.22f to finish.metal,
        0.38f to finish.light,
        0.56f to finish.metal,
        1f to lerp(finish.shade, Color.Black, 0.25f),
        startX = -half,
        endX = half,
    )

    /** The arm over a record at [centre]: parked at 0 [down], in the groove at 1. */
    fun DrawScope.drawAt(centre: Offset, down: Float, progress: Float) {
        val pivot = Offset(centre.x + ArmGeometry.PIVOT_X * r, centre.y + ArmGeometry.PIVOT_Y * r)
        val at = ArmGeometry.playing(progress)
        draw(pivot, ArmGeometry.REST_DEGREES + (at - ArmGeometry.REST_DEGREES) * down, 1f - down)
    }

    /** [lift] 0 with the stylus down, 1 raised: the shadow falls further from a raised arm, and softer. */
    fun DrawScope.draw(pivot: Offset, degrees: Float, lift: Float) {
        val raised = lift.coerceIn(0f, 1.2f)
        val fall = r * (0.022f + 0.045f * raised)
        translate(pivot.x + fall * 0.55f, pivot.y + fall) {
            rotate(degrees - 90f, Offset.Zero) {
                for (layer in 0..3) {
                    drawPath(
                        shadow,
                        Color.Black.copy(alpha = 0.15f - 0.03f * raised),
                        style = Stroke(r * (0.026f + (0.016f + 0.012f * raised) * layer), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }
        // The base stays put; the arm turns on it.
        translate(pivot.x, pivot.y) {
            drawCircle(baseShadow, r * 0.19f, Offset(r * 0.010f, r * 0.024f))
            drawCircle(matte, r * 0.138f, Offset.Zero)
            drawCircle(base, r * 0.130f, Offset.Zero)
            drawCircle(matte.copy(alpha = 0.75f), r * 0.101f, Offset.Zero, style = Stroke(r * 0.007f))
            drawCircle(finish.light.copy(alpha = 0.35f), r * 0.096f, Offset.Zero, style = Stroke(r * 0.003f))
            catchlight(r * 0.134f)
            rotate(degrees - 90f, Offset.Zero) {
                rotate(-lean, Offset.Zero) {
                    drawRect(tubeMetal, Offset(-r * 0.018f, -r * 0.15f), Size(r * 0.036f, r * 0.15f))
                    drawRoundRect(weightMetal, Offset(-r * 0.058f, -r * 0.215f), Size(r * 0.116f, r * 0.092f), CornerRadius(r * 0.014f))
                    for (line in 0..2) {
                        val y = -r * (0.192f - 0.022f * line)
                        drawLine(matte.copy(alpha = 0.55f), Offset(-r * 0.056f, y), Offset(r * 0.056f, y), r * 0.005f)
                    }
                    drawPath(tube, tubeMetal)
                    drawRoundRect(shellMetal, Offset(-r * 0.024f, reach - r * 0.030f), Size(r * 0.048f, r * 0.030f), CornerRadius(r * 0.006f))
                }
                rotate(OFFSET_DEGREES, Offset(0f, length)) {
                    translate(0f, length) {
                        // The finger lift, then the shell, then the cartridge hanging under its end.
                        drawLine(finish.metal, Offset(r * 0.034f, -r * 0.095f), Offset(r * 0.066f, -r * 0.078f), r * 0.009f, StrokeCap.Round)
                        drawPath(shell, shellMetal)
                        drawRoundRect(matte, Offset(-r * 0.026f, -r * 0.088f), Size(r * 0.052f, r * 0.078f), CornerRadius(r * 0.007f))
                        drawLine(finish.accent, Offset(-r * 0.026f, -r * 0.026f), Offset(r * 0.026f, -r * 0.026f), r * 0.007f)
                        drawLine(Color.White.copy(alpha = 0.22f), Offset(-r * 0.020f, -r * 0.082f), Offset(-r * 0.020f, -r * 0.034f), r * 0.004f)
                        drawCircle(finish.light, r * 0.0055f, Offset(-r * 0.012f, -r * 0.108f))
                        drawCircle(finish.light, r * 0.0055f, Offset(r * 0.012f, -r * 0.108f))
                        drawLine(finish.light, Offset(0f, -r * 0.006f), Offset(0f, r * 0.010f), r * 0.007f, StrokeCap.Round)
                    }
                }
            }
            drawCircle(Color.Black.copy(alpha = 0.35f), r * 0.056f, Offset(r * 0.003f, r * 0.007f))
            drawCircle(cap, r * 0.050f, Offset.Zero)
            drawCircle(matte, r * 0.018f, Offset.Zero)
            catchlight(r * 0.049f)
        }
    }

    /** A hairline of lamp light on the upper left of a turned edge. */
    private fun DrawScope.catchlight(radius: Float) = drawArc(
        Color.White.copy(alpha = 0.75f),
        startAngle = 200f,
        sweepAngle = 58f,
        useCenter = false,
        topLeft = Offset(-radius, -radius),
        size = Size(radius * 2f, radius * 2f),
        style = Stroke(1.dp.toPx() / 2f, cap = StrokeCap.Round),
    )

    private inline fun DrawScope.translate(x: Float, y: Float, block: DrawScope.() -> Unit) {
        drawContext.transform.translate(x, y)
        block()
        drawContext.transform.translate(-x, -y)
    }

    private companion object {
        /** The headshell's length in record radii, and how far it turns in. */
        const val SHELL = 0.19f
        const val OFFSET_DEGREES = 21f
    }
}
