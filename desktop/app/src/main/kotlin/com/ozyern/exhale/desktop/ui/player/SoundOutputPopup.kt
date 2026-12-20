/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ozyern.exhale.desktop.integrations.DesktopConnect
import com.ozyern.exhale.desktop.player.AudioOutputStatus
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.desktop.ui.EqualizerBars
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.OptionsIcons
import com.ozyern.exhale.desktop.ui.glass.pageGlass
import com.ozyern.exhale.desktop.ui.outputIcon
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The glyph of the output in use: headphones, a DAC, a screen or plain speakers. */
@Composable
internal fun rememberOutputIcon(player: DesktopPlayer): ImageVector {
    val name by player.chosenOutputName.collectAsState()
    return outputIcon(name.orEmpty())
}

/**
 * Sound Output, over its button: what's playing, then every way out of the PC. The one in use is a white
 * pill filled to the volume — drag along it to change that — and the paired phone is one more place to
 * play while Exhale Connect has it.
 */
@Composable
internal fun BoxScope.SoundOutputPopup(player: DesktopPlayer, state: PlayerState, metrics: StageMetrics, open: Boolean) {
    val motion = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (open && motion.value < OpensAt) motion.snapTo(OpensAt)
        motion.animateTo(if (open) 1f else 0f, spring(if (open) 0.78f else 1f, 480f))
    }
    val gone by remember { derivedStateOf { motion.value <= 0.01f } }
    if (!open && gone) return
    val song = state.current ?: return
    var current by remember { mutableStateOf(player.currentAudioOutput()) }
    val outputs by produceState(player.knownOutputs, open) {
        if (!open) return@produceState
        current = player.currentAudioOutput()
        value = withContext(Dispatchers.IO) { player.audioOutputs() }
    }
    val phones by DesktopConnect.connected.collectAsState()
    val paired by DesktopConnect.devices.collectAsState()
    val mirrored by player.remoteDevice.collectAsState()
    val opened by AudioOutputStatus.state.collectAsState()

    val button = maxOf(metrics.u(56), 46.dp)
    val width = 300.dp
    val left = (metrics.inset + button / 2 - 112.dp).coerceAtLeast(16.dp)
    val caret = metrics.inset + button / 2 - left
    val rise = metrics.height - metrics.fromFoot(1028) + button / 2 + 4.dp

    Column(
        Modifier
            .align(Alignment.BottomStart)
            .padding(start = left, bottom = rise)
            .width(width)
            .graphicsLayer {
                // Open, it is there whole from the first frame and only grows the last of the way.
                val shown = if (open) motion.value.coerceAtLeast(OpensAt) else motion.value
                alpha = (shown / OpensAt).coerceIn(0f, 1f)
                val s = 0.82f + 0.18f * shown
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(caret.toPx() / size.width, 1f)
            },
    ) {
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .pageGlass(shape, tintAlpha = 0.30f)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.06f))
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    song.thumbnail.resizedThumbnail(160),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(47.dp).clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(song.title, style = stageType(14.sp, FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (song.explicit) {
                            Spacer(Modifier.width(5.dp))
                            ExplicitBadge(13.dp, Color.White, Color.Black)
                        }
                    }
                    Text(song.artists.joinToString { it.name }, style = stageType(12.5.sp, FontWeight.Normal), color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (state.isPlaying) {
                    Spacer(Modifier.width(10.dp))
                    EqualizerBars(Color.White.copy(alpha = 0.75f), Modifier.size(18.dp))
                }
            }
            if (outputs.isEmpty()) {
                Text("No outputs found", style = stageType(13.sp, FontWeight.Medium), color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(8.dp))
            }
            outputs.forEach { output ->
                if (output.name == current && mirrored == null) {
                    // The format is what the driver opened, not what was asked of it.
                    val detail = opened?.let { out ->
                        listOfNotNull(out.sampleRate?.let { "${"%.1f".format(it / 1000.0).removeSuffix(".0")} kHz" }, "Exclusive".takeIf { out.exclusive }).joinToString(" · ")
                    }
                    ActiveOutput(output.description, detail, outputIcon(output.description), state.volume / 100f) { player.setVolume((it * 100).roundToInt()) }
                } else {
                    OutputRow(output.description, outputIcon(output.description)) {
                        player.setAudioOutput(output.name)
                        current = output.name
                    }
                }
            }
            paired.filter { it.id in phones }.forEach { phone ->
                OutputRow(if (mirrored != null) "${phone.name} · playing" else phone.name, OptionsIcons.Phone) {
                    if (mirrored != null) DesktopConnect.takeOverFromPhone() else DesktopConnect.handOffToPhone(phone.id)
                }
            }
        }
        Canvas(Modifier.offset(x = caret - 11.dp).size(22.dp, 9.dp)) {
            val w = size.width
            val h = size.height
            drawPath(
                Path().apply {
                    moveTo(0f, 0f)
                    cubicTo(w * 0.26f, 0f, w * 0.36f, h, w * 0.5f, h)
                    cubicTo(w * 0.64f, h, w * 0.74f, 0f, w, 0f)
                    close()
                },
                Color.White.copy(alpha = 0.22f),
            )
        }
    }
}

/** How far along its spring the popup is in the first frame it is drawn. */
private const val OpensAt = 0.55f

private val RowHeight = 39.dp

@Composable
private fun OutputRow(name: String, icon: ImageVector, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val click by rememberUpdatedState(onClick)
    Box(
        Modifier
            .fillMaxWidth()
            .height(RowHeight)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (hovered) 0.2f else 0.11f))
            .hoverable(interaction)
            .pointerInput(Unit) { detectTapGestures { click() } },
    ) {
        OutputLabel(name, null, icon, Color.White, ticked = false)
    }
}

/** The output in use. Its white is the volume, so its words are dark on the white and light past it. */
@Composable
private fun ActiveOutput(name: String, detail: String?, icon: ImageVector, volume: Float, onVolume: (Float) -> Unit) {
    val change by rememberUpdatedState(onVolume)
    Box(
        Modifier
            .fillMaxWidth()
            .height(RowHeight)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.26f))
            .pointerInput(Unit) { detectTapGestures { change((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { event, _ ->
                    event.consume()
                    change((event.position.x / size.width).coerceIn(0f, 1f))
                }
            },
    ) {
        val level = volume.coerceIn(0f, 1f)
        OutputLabel(name, detail, icon, Color.White, ticked = true)
        Box(
            Modifier.fillMaxSize().drawWithContent {
                clipRect(right = size.width * level) { this@drawWithContent.drawContent() }
            }.background(Color(0xFFF6F5F4)),
        ) {
            OutputLabel(name, detail, icon, Color(0xFF151413), ticked = true)
        }
    }
}

@Composable
private fun OutputLabel(name: String, detail: String?, icon: ImageVector, ink: Color, ticked: Boolean) {
    Row(Modifier.fillMaxSize().padding(start = 13.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        OutputWords(name, detail, ink)
        if (ticked) {
            Spacer(Modifier.width(8.dp))
            Icon(NavIcons.Check, "In use", tint = ink, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun RowScope.OutputWords(name: String, detail: String?, ink: Color) {
    Text(name, style = stageType(13.5.sp, FontWeight.SemiBold), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    if (!detail.isNullOrBlank()) {
        Spacer(Modifier.width(8.dp))
        Text(detail, style = stageType(11.sp, FontWeight.Medium), color = ink.copy(alpha = 0.55f), maxLines = 1)
    }
}
