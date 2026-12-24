/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.ui.OptionsMenu
import com.ozyern.exhale.desktop.ui.OptionsMenuRow
import com.ozyern.exhale.desktop.ui.glass.LiquidToggle
import kotlin.math.roundToInt

/** The app's liquid glass toggle, at the size a settings row gives it. */
@Composable
internal fun GlassSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, accent: Color, modifier: Modifier = Modifier, enabled: Boolean = true) {
    LiquidToggle(
        checked = checked,
        onCheckedChange = onCheckedChange,
        accent = accent,
        enabled = enabled,
        modifier = modifier.graphicsLayer {
            scaleX = 0.82f
            scaleY = 0.82f
        },
    )
}

/**
 * The settings slider: a thick pill filled with light up to the value, brightest at its head. Press
 * anywhere on it, drag, or turn the wheel over it; [steps] snaps, and [onValueChangeFinished] is called
 * when a change is let go of.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PillSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    accent: Color,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: () -> Unit = {},
) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var held by remember { mutableStateOf(false) }
    val lift = animateFloatAsState(if (held) 1f else if (hovered) 0.4f else 0f, spring(0.7f, 500f), label = "slider_lift")
    val shown = animateFloatAsState(value, if (held) spring(1f, 3_000f) else spring(0.9f, 500f), label = "slider_value")
    val span = valueRange.endInclusive - valueRange.start
    fun snap(v: Float): Float {
        val clamped = v.coerceIn(valueRange)
        if (steps <= 0) return clamped
        val step = span / (steps + 1)
        return (valueRange.start + ((clamped - valueRange.start) / step).roundToInt() * step).coerceIn(valueRange)
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(30.dp)
            .hoverable(interaction)
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val turned = event.changes.first().scrollDelta.y
                // Only once it is being used: a page scrolled past must not move what is under the pointer.
                if (!held || turned == 0f) return@onPointerEvent
                event.changes.forEach { it.consume() }
                change(snap(current - turned * if (steps > 0) span / (steps + 1) else span * 0.02f))
            }
            .pointerInput(valueRange, steps) {
                val radius = TrackHeight.toPx() / 2f
                fun at(x: Float) = snap(valueRange.start + ((x - radius) / (size.width - 2 * radius)).coerceIn(0f, 1f) * span)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    held = true
                    change(at(down.position.x))
                    horizontalDrag(down.id) {
                        it.consume()
                        change(at(it.position.x))
                    }
                    held = false
                    finished()
                }
            },
    ) {
        val height = TrackHeight.toPx() + 4.dp.toPx() * lift.value
        val top = (size.height - height) / 2f
        val round = CornerRadius(height / 2f)
        val fraction = ((shown.value - valueRange.start) / span).coerceIn(0f, 1f)
        val head = height / 2f + (size.width - height) * fraction
        drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(0f, top), Size(size.width, height), round)
        val light = lerp(accent, Color.White, 0.35f)
        drawRoundRect(
            Brush.horizontalGradient(0f to accent.copy(alpha = 0.55f), 0.7f to accent, 1f to light, startX = 0f, endX = head + height / 2f),
            Offset(0f, top),
            Size(head + height / 2f, height),
            round,
        )
        // The light the head leaves on the track ahead of it.
        val reach = height * (1.6f + lift.value)
        drawCircle(
            Brush.radialGradient(listOf(light.copy(alpha = 0.22f + 0.20f * lift.value), Color.Transparent), center = Offset(head, size.height / 2f), radius = reach),
            radius = reach,
            center = Offset(head, size.height / 2f),
        )
        drawCircle(Color.White, radius = height / 2f - 3.5.dp.toPx(), center = Offset(head, size.height / 2f))
    }
}

private val TrackHeight = 20.dp

/** What is chosen, and the menu of everything that could be. [open] is the row's, so all of it opens the menu. */
@Composable
internal fun ChoicePicker(item: ChoiceItem, open: Boolean, onOpen: (Boolean) -> Unit) {
    Box {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.options.firstOrNull { it.first == item.selected }?.second ?: item.selected,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = SettingsStyle.SecondaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 260.dp),
            )
            Spacer(Modifier.width(5.dp))
            Icon(UpDownIcon, contentDescription = null, tint = SettingsStyle.SecondaryLabel.copy(alpha = 0.55f), modifier = Modifier.size(15.dp))
        }
        OptionsMenu(expanded = open, onDismiss = { onOpen(false) }) {
            item.options.forEach { (value, label) ->
                OptionsMenuRow(label, checked = value == item.selected) {
                    onOpen(false)
                    item.onSelect(value)
                }
            }
        }
    }
}

/** The small plate a value or a state is written on. */
@Composable
internal fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) = Text(
    text,
    fontSize = 11.5.sp,
    lineHeight = 15.sp,
    fontWeight = FontWeight.SemiBold,
    color = color,
    maxLines = 1,
    modifier = modifier.clip(CircleShape).background(color.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 3.dp),
)

/** Gives a little under a press and springs back. Drawn, so nothing is laid out or composed again. */
@Composable
internal fun Modifier.elasticPress(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val press = animateFloatAsState(if (pressed) 1f else 0f, if (pressed) tween(90) else spring(0.45f, 480f), label = "press")
    return graphicsLayer {
        scaleX = 1f - 0.018f * press.value
        scaleY = scaleX
    }
}
