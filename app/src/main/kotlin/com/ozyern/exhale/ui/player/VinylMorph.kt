/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import com.ozyern.exhale.R
import kotlin.math.roundToInt

/** The open player's page. The sheet carries it, so where a thing comes to rest is measured from here. */
@Stable
internal class PlayerPage {
    var sheet: LayoutCoordinates? = null

    fun restOf(item: LayoutCoordinates): Rect? =
        sheet?.takeIf { it.isAttached }?.localBoundingBoxOf(item, clipBounds = false)
}

/** What the docking overlay needs to draw the turntable's record itself, read while it draws. */
@Stable
internal class RecordMorph(
    val angle: State<Float>,
    /** 1 with the stylus in the groove, 0 with the arm parked. */
    val lowered: State<Float>,
) {
    var artwork by mutableStateOf<Any?>(null)
    var pressing by mutableStateOf<Int?>(null)
    var finish by mutableStateOf(SilverFinish)
    var progress: () -> Float = { 0f }
    var glow: () -> Color = { Color.Transparent }

    /** 0 on the turntable, 1 shrunk into a page's header. */
    var docked: () -> Float = { 0f }
}

/** Each moving part of the record's flight, as a function of how open the player is. */
internal object RecordFlight {
    /** The disc's radius over the label's. It opens out only once the cover is a circle, so no corner crosses it. */
    fun disc(fraction: Float): Float = lerp(DISC_HIDDEN, 1f / VINYL_LABEL, smooth((fraction - DISC_FROM) / (1f - DISC_FROM)))

    fun discShown(fraction: Float): Float = smooth((fraction - DISC_FROM) / 0.08f)

    /** How round the cover has become: the dock's own corners at 0, the label's circle at 1. */
    fun round(fraction: Float): Float = smooth(fraction / DISC_FROM)

    /** How far the cover has turned to meet the record under it. */
    fun turned(fraction: Float): Float = smooth((fraction - 0.12f) / 0.7f)

    /** The arm belongs to the settled turntable: first to go on the way down, last to arrive. */
    fun armShown(fraction: Float): Float = smooth((fraction - ARM_FROM) / (1f - ARM_FROM)).let { it * it }

    /** The arm reaches the groove as the sheet settles, and is first to leave it on the way down. */
    fun armLowered(fraction: Float): Float = smooth((fraction - 0.78f) / 0.22f)

    /** A pressing's photograph has its own label, so the cover gives way to it on landing. */
    fun photoLabel(fraction: Float): Float = smooth((fraction - 0.68f) / 0.3f)

    private const val DISC_HIDDEN = 0.86f
    private const val DISC_FROM = 0.65f
    private const val ARM_FROM = 0.72f

    private fun smooth(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/** Follows an angle that wraps at 360, so a turn read part of the way through never jumps back. */
internal class Unwound {
    private var last = Float.NaN
    private var total = 0f

    fun at(angle: Float): Float {
        if (last.isNaN()) {
            total = if (angle > 180f) angle - 360f else angle
        } else {
            var step = (angle - last) % 360f
            if (step > 180f) step -= 360f
            if (step < -180f) step += 360f
            total += step
        }
        last = angle
        return total
    }
}

/**
 * Where a rising cover is at [fraction]: between the dock's cover and its place on the page, which
 * itself rides part of the way with the sheet, as far as it can and never pass the dock.
 */
internal fun riseWindow(dock: Rect, target: Rect, fraction: Float): Rect {
    val aim = target.translate(0f, (1f - fraction) * (dock.top - target.top).coerceAtLeast(0f))
    return Rect(
        lerp(dock.left, aim.left, fraction),
        lerp(dock.top, aim.top, fraction),
        lerp(dock.right, aim.right, fraction),
        lerp(dock.bottom, aim.bottom, fraction),
    )
}

/** Marks a record of the player's: the dock's cover flies to its label. Goes on a box the disc's size. */
@Composable
internal fun Modifier.recordMorphTarget(record: RecordMorph, page: PlayerPage): Modifier {
    DisposableEffect(record) { onDispose { fullArtworkSlot.release(record) } }
    return onGloballyPositioned {
        if (!it.isAttached) return@onGloballyPositioned
        val disc = page.restOf(it) ?: return@onGloballyPositioned
        if (disc.width <= 0f) return@onGloballyPositioned
        val label = disc.width * VINYL_LABEL / 2f
        fullArtworkSlot.report(
            record,
            MorphArtTarget(
                rect = Rect(disc.center, label),
                radiusPx = label,
                videoPoster = false,
                record = record,
            ),
        )
    }
}

/**
 * The record on its way between the dock and the turntable: the dock's cover grows, turns and rounds
 * into the label while the disc opens out from behind it, and the arm comes over as it settles. The
 * page hides its own turntable meanwhile, and at the top the two are the same picture.
 */
@Composable
internal fun RecordMorphOverlay(
    mini: MorphArtTarget,
    target: Rect,
    record: RecordMorph,
    flying: Boolean,
    progress: () -> Float,
) {
    val unwound = remember(flying) { Unwound() }
    val turn = { unwound.at(record.angle.value) * RecordFlight.turned(progress()) }
    // The label's size over its size on the page.
    val grown = { fraction: Float -> riseWindow(dockCover(mini), target, fraction).width / target.width }
    Box(
        Modifier
            .layout { measurable, _ ->
                val side = (target.width / VINYL_LABEL).roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(side, side))
                layout(0, 0) {
                    placeable.place(
                        (target.center.x - side / 2f).roundToInt(),
                        (target.center.y - side / 2f).roundToInt(),
                    )
                }
            }
            .graphicsLayer {
                val fraction = progress()
                if (fraction <= 0f || fraction >= 1f || !PlayerMorph.active) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val window = riseWindow(dockCover(mini), target, fraction)
                translationX = window.center.x - target.center.x
                translationY = window.center.y - target.center.y
            },
    ) {
        Spacer(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val fraction = progress()
                    val size = grown(fraction) * RecordFlight.disc(fraction) * VINYL_LABEL
                    scaleX = size
                    scaleY = size
                    alpha = RecordFlight.armShown(fraction) * (1f - record.docked())
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .drawWithCache {
                    val ground = RecordGround(center(size.width, size.height), size.minDimension / 2f, record.glow())
                    onDrawBehind { with(ground) { draw() } }
                },
        )
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val fraction = progress()
                val size = grown(fraction) * RecordFlight.disc(fraction) * VINYL_LABEL
                scaleX = size
                scaleY = size
                alpha = RecordFlight.discShown(fraction)
            },
        ) {
            Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = turn() }) {
                Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                    val photo = record.pressing
                    if (photo != null) {
                        Image(painterResource(photo), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    } else {
                        Spacer(Modifier.fillMaxSize().drawBehind { drawVinylDisc() })
                    }
                }
            }
            VinylSheen(record.finish)
        }
        AsyncImage(
            // Known size and the page's own bitmap to start from, so the first frame has the cover.
            model = coil3.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                .data(record.artwork)
                .size(coil3.size.Size.ORIGINAL)
                .placeholderMemoryCacheKey(record.artwork as? String)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            error = painterResource(R.drawable.exhale_logo),
            fallback = painterResource(R.drawable.exhale_logo),
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxSize(VINYL_LABEL)
                .graphicsLayer {
                    val fraction = progress()
                    val size = grown(fraction)
                    scaleX = size
                    scaleY = size
                    rotationZ = turn()
                    alpha = if (record.pressing != null) 1f - RecordFlight.photoLabel(fraction) else 1f
                    val half = this.size.minDimension / 2f
                    val corner = lerp(mini.radiusPx / size.coerceAtLeast(0.01f), half, RecordFlight.round(fraction))
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(corner.coerceIn(0f, half))
                    clip = true
                },
        )
        if (record.pressing == null) {
            Spacer(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val fraction = progress()
                        val size = grown(fraction)
                        scaleX = size
                        scaleY = size
                        alpha = RecordFlight.photoLabel(fraction)
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .drawBehind { drawVinylLabel(record.finish) },
            )
        }
        Spacer(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val fraction = progress()
                    val size = grown(fraction)
                    scaleX = size
                    scaleY = size
                    alpha = RecordFlight.photoLabel(fraction)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .drawWithCache {
                    val spindle = Spindle(center(size.width, size.height), size.minDimension / 2f, record.finish)
                    onDrawBehind { with(spindle) { draw() } }
                },
        )
        Spacer(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val fraction = progress()
                    val shown = RecordFlight.armShown(fraction)
                    val size = grown(fraction) * lerp(0.96f, 1f, shown)
                    scaleX = size
                    scaleY = size
                    alpha = shown * (1f - record.docked())
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .drawWithCache {
                    val r = size.minDimension / 2f
                    val centre = center(size.width, size.height)
                    val arm = Tonearm(r, record.finish)
                    onDrawBehind {
                        val down = record.lowered.value * RecordFlight.armLowered(progress())
                        with(arm) { drawAt(centre, down, record.progress()) }
                    }
                },
        )
    }
}

private fun center(width: Float, height: Float) = Offset(width / 2f, height / 2f)

private fun dockCover(mini: MorphArtTarget): Rect = mini.rect.translate(0f, -PlayerMorph.pullLift)
