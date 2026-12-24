/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberDialogState
import com.ozyern.exhale.desktop.lyrics.Lyrics
import com.ozyern.exhale.desktop.lyrics.LyricsParser
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.CoverInk
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.glass.GlassHost
import java.awt.Cursor
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.image.BufferedImage
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The whole player around a picture at [surface] on the screen, in the same units. */
private fun stageAround(surface: Rectangle): Rectangle {
    val picture = VideoSlot.rect.value ?: return surface
    val stage = VideoSlot.stage.value ?: return surface
    if (picture.width <= 0) return surface
    val unit = surface.width / picture.width.toDouble()
    return Rectangle(
        (surface.x - (picture.left - stage.left) * unit).roundToInt(),
        (surface.y - (picture.top - stage.top) * unit).roundToInt(),
        (stage.width * unit).roundToInt(),
        (stage.height * unit).roundToInt(),
    )
}

/**
 * The controls, in a window of their own.
 *
 * mpv paints the picture into an operating-system window that sits above everything Exhale draws, so
 * a control drawn in the app is a control the picture swallows. The only thing that can be above that
 * window is another window — so this is one: borderless, transparent, owned by the main window so it
 * rides with it, and laid exactly over the picture. Inside it the player behaves the way a video
 * player should: the chrome fades in when the pointer moves and leaves again a few still seconds
 * later, the picture underneath untouched the whole time.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun VideoControlsOverlay(surface: State<Rectangle?>, state: PlayerState, player: DesktopPlayer, onClose: () -> Unit) {
    val bounds = remember { derivedStateOf { surface.value?.let(::stageAround) } }
    // Only whether there is a surface is read here. Where it is changes as often as the window moves,
    // and reading that here would recompose the whole overlay every time it did.
    val ready = remember { derivedStateOf { bounds.value.let { it != null && it.width >= 80 && it.height >= 60 } } }
    if (!ready.value) return
    val song = state.current ?: return
    val first = bounds.value ?: return
    val scale = LocalDensity.current.density

    DialogWindow(
        onCloseRequest = {},
        state = rememberDialogState(
            position = WindowPosition.Absolute((first.x / scale).dp, (first.y / scale).dp),
            size = DpSize((first.width / scale).dp, (first.height / scale).dp),
        ),
        undecorated = true,
        transparent = true,
        resizable = false,
        focusable = false,
    ) {
        // A dialog here is document-modal by default, and a modal dialog takes every click in the app
        // it belongs to. Made modeless instead, which needs a hide and a show to take effect.
        LaunchedEffect(window) {
            if (window.isModal) {
                window.isVisible = false
                window.modalityType = java.awt.Dialog.ModalityType.MODELESS
                window.isVisible = true
            }
        }

        // In the toolkit's own coordinates, so the overlay and the surface it covers are measured the
        // same way however the display is scaled. Restated on a beat rather than only when the surface
        // moves: Compose places a dialog from its own state after this, and a still surface would never
        // correct itself against that.
        LaunchedEffect(window) {
            while (true) {
                val place = bounds.value
                if (place != null) {
                    val at = window.bounds
                    if (at.x != place.x || at.y != place.y || at.width != place.width || at.height != place.height) {
                        window.setBounds(place.x, place.y, place.width, place.height)
                    }
                }
                delay(80)
            }
        }

        GlassHost(solid = true) {
            VideoControls(state, song, player, onClose) { shown -> window.cursor = if (shown) Cursor.getDefaultCursor() else BlankCursor }
        }
    }
}

/** A hairline until the pointer nears it, then it thickens and grows a knob. Seeks on release. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun OverlayScrubber(
    progress: Float,
    enabled: Boolean,
    /** Only the timeline has one; the volume slider leaves it at nothing. */
    buffered: Float = 0f,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    preview: ((Float) -> String)? = null,
    /** Where the song is at its best, as a mark on the line. */
    mark: Float? = null,
    onScrub: (Boolean) -> Unit = {},
    /** Follows the pointer as it drags, rather than waiting for it to let go. */
    live: Boolean = false,
    /** Colours for the part already played; white without. */
    ink: CoverInk? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val seek by rememberUpdatedState(onSeek)
    val scrub by rememberUpdatedState(onScrub)
    var width by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    var held by remember { mutableFloatStateOf(0f) }

    val shown = if (dragging) held else progress
    val thickness by animateDpAsState(if (hovered || dragging) 7.dp else 4.dp, spring(dampingRatio = 0.7f, stiffness = 600f), label = "overlay_thickness")
    var pointerAt by remember { mutableFloatStateOf(-1f) }
    val knob by animateDpAsState(if (hovered || dragging) 13.dp else 0.dp, spring(dampingRatio = 0.6f, stiffness = 500f), label = "overlay_knob")

    Box(
        modifier
            .height(22.dp)
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .hoverable(interaction, enabled = enabled)
            .onPointerEvent(PointerEventType.Move) { pointerAt = it.changes.first().position.x / width }
            .onPointerEvent(PointerEventType.Exit) { pointerAt = -1f }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { start ->
                        dragging = true
                        scrub(true)
                        held = (start.x / width).coerceIn(0f, 1f)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        held = (change.position.x / width).coerceIn(0f, 1f)
                        if (live) seek(held)
                    },
                    onDragEnd = {
                        dragging = false
                        scrub(false)
                        seek(held)
                    },
                    onDragCancel = {
                        dragging = false
                        scrub(false)
                    },
                )
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset -> seek((offset.x / width).coerceIn(0f, 1f)) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(thickness).clip(CircleShape).background(Color.White.copy(alpha = 0.26f)))
        // How far the picture has actually been fetched. These streams are served in order, so this is
        // also how far a seek can land and still play — worth seeing before dragging past it.
        val reached by animateFloatAsState(buffered.coerceIn(shown, 1f), tween(320), label = "overlay_buffered")
        if (reached > shown) {
            Box(Modifier.fillMaxWidth(reached).height(thickness).clip(CircleShape).background(Color.White.copy(alpha = 0.34f)))
        }
        Box(
            Modifier.fillMaxWidth(shown).height(thickness).clip(CircleShape)
                .then(if (ink == null) Modifier.background(Color.White) else Modifier.drawBehind { drawRect(ink.brush(width.toFloat())) }),
        )
        if (mark != null) {
            Box(Modifier.graphicsLayer { translationX = width * mark - 2.5.dp.toPx() }.size(5.dp, thickness + 4.dp).clip(CircleShape).background(Color(0xFFFFD60A)))
        }
        if (knob > 0.dp) {
            Box(
                Modifier
                    .graphicsLayer { translationX = (width * shown) - (knob.toPx() / 2f) }
                    .size(knob)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
        // Where a click would land, before committing to it.
        if (preview != null && pointerAt in 0f..1f) {
            val at = pointerAt
            Text(
                preview(at),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier
                    .graphicsLayer { translationX = (width * at) - 26.dp.toPx(); translationY = -26.dp.toPx() }
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.82f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

/** A cursor with nothing in it, for when the chrome has gone and the picture should be alone. */
internal val BlankCursor: Cursor by lazy {
    Toolkit.getDefaultToolkit().createCustomCursor(
        BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB),
        Point(0, 0),
        "blank",
    )
}

/**
 * The words as they're sung, over the picture.
 *
 * A lyrics page can scroll a whole song past; a picture can spare one line. So this shows the line
 * being sung and lights each word as it arrives — the same timings the lyrics page animates, read at
 * subtitle size and weighted to stay legible over whatever happens to be on screen behind it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VideoCaptions(lyrics: Lyrics?, positionMs: Long, modifier: Modifier = Modifier) {
    val synced = lyrics as? Lyrics.Synced ?: return
    val index = LyricsParser.currentIndex(synced.lines, positionMs)
    val line = synced.lines.getOrNull(index)?.takeIf { it.text.isNotBlank() } ?: return

    val glow = Shadow(Color.Black.copy(alpha = 0.72f), Offset(0f, 2f), 12f)
    // Each line arrives rather than replacing the last one in place.
    androidx.compose.animation.AnimatedContent(
        targetState = line,
        transitionSpec = {
            (fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 3 }) togetherWith fadeOut(tween(140))
        },
        modifier = modifier,
        label = "caption",
    ) { shown ->
        FlowRow(
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.Center,
        ) {
            val words = shown.words.filter { it.text.isNotBlank() }
            if (words.isEmpty()) {
                Text(
                    shown.text,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    style = LocalTextStyle.current.copy(shadow = glow),
                )
            } else {
                words.forEach { word ->
                    val sung = when {
                        positionMs >= word.endMs -> 1f
                        positionMs <= word.startMs -> 0f
                        else -> (positionMs - word.startMs).toFloat() / (word.endMs - word.startMs).coerceAtLeast(1L)
                    }
                    // Unsung words are present but recessed, so the line reads whole and the sung part
                    // is unmistakable — the same idea as the lyrics page, at a size that suits a film.
                    val alpha by animateFloatAsState(0.45f + 0.55f * sung, tween(120), label = "caption_word")
                    Text(
                        word.text,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = alpha),
                        style = LocalTextStyle.current.copy(shadow = glow),
                    )
                }
            }
        }
    }
}

internal fun heightTag(height: Int?): String? = when {
    height == null -> null
    height >= 2160 -> "4K"
    height >= 1440 -> "2K"
    height >= 720 -> "HD"
    else -> null
}

internal data class QualityOption(val value: String, val name: String, val note: String?, val tag: String?)

@Composable
internal fun QualityRow(option: QualityOption, selected: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = if (hovered) 0.12f else 0f))
            .hoverable(source)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            if (selected) Icon(NavIcons.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                option.name,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = Color.White.copy(alpha = if (selected) 1f else 0.85f),
            )
            option.note?.let { Text(it, fontSize = 10.sp, color = Color.White.copy(alpha = 0.42f)) }
        }
        option.tag?.let {
            Text(
                it,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.4.sp,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

/** Auto, then every height worth choosing that this video has, sharpest first. */
internal fun qualityOptions(available: List<Int>): List<QualityOption> {
    val best = available.maxOrNull()
    val heights = available.filter { it >= 360 }.sortedDescending().ifEmpty { listOfNotNull(best) }
    return buildList {
        add(QualityOption("AUTO", "Auto", best?.let { "Best available · ${it}p" }, null))
        heights.forEach { height ->
            add(QualityOption(height.toString(), "${height}p", if (height >= 1440) "Slower to seek" else null, heightTag(height)))
        }
    }
}

/** Which row is ticked: Auto, or the sharpest size at or under the ceiling — the one that actually plays. */
internal fun tickedOption(chosen: String, available: List<Int>): String {
    if (chosen == "AUTO") return "AUTO"
    val ceiling = chosen.toIntOrNull() ?: return "AUTO"
    val offered = available.filter { it >= 360 }
    val fit = offered.filter { it <= ceiling }.maxOrNull() ?: offered.minOrNull() ?: return "AUTO"
    return fit.toString()
}
