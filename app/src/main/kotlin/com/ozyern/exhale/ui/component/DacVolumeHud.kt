package com.ozyern.exhale.ui.component

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ozyern.exhale.phoneconnect.OutputVolume
import com.ozyern.exhale.ui.utils.ExhaleMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

private class VolumePress(val direction: Int, val atLimit: Boolean)

private val presses = MutableSharedFlow<VolumePress>(extraBufferCapacity = 8)

/**
 * Turns a volume key into a step of the PC's or the DAC's own volume while the sound is there: Android's
 * music volume no longer reaches it. Returns whether the key was taken.
 */
fun handleDacVolumeKey(event: KeyEvent): Boolean {
    val direction = when (event.keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> 1
        KeyEvent.KEYCODE_VOLUME_DOWN -> -1
        else -> return false
    }
    if (OutputVolume.level.value == null) return false
    if (event.action == KeyEvent.ACTION_DOWN) {
        presses.tryEmit(VolumePress(direction, atLimit = !OutputVolume.step(direction)))
    }
    return true
}

/**
 * The volume of the PC or DAC in use, beside the volume keys: a slim glass capsule that springs out on a key press,
 * stretches past either end, and widens into a slider under a finger. [suppressed] while the full
 * player, with a volume bar of its own, is open.
 */
@Composable
fun DacVolumeHud(suppressed: Boolean) {
    val level by OutputVolume.level.collectAsStateWithLifecycle()
    val current = level ?: return
    val scope = rememberCoroutineScope()
    var press by remember { mutableStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var stretchFromTop by remember { mutableStateOf(false) }
    val shown = remember { Animatable(0f) }
    val stretch = remember { Animatable(1f) }
    var wanted by remember { mutableFloatStateOf(0f) }
    val fill = animateFloatAsState(current, spring(0.82f, 520f), label = "dacLevel")
    val width by animateDpAsState(if (dragging) WideWidth else SlimWidth, ExhaleMotion.settle(), label = "dacWidth")

    LaunchedEffect(Unit) {
        presses.collect {
            press++
            if (it.atLimit) {
                stretchFromTop = it.direction < 0
                scope.launch { stretch.animateTo(1f, spring(0.42f, 380f), initialVelocity = 2.4f) }
            }
        }
    }
    LaunchedEffect(press, dragging) {
        if (press == 0) return@LaunchedEffect
        shown.animateTo(1f, spring(0.72f, 420f))
        if (!dragging) {
            delay(LINGER_MS)
            shown.animateTo(0f, ExhaleMotion.settle())
        }
    }
    if (suppressed || press == 0) return

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(bottom = 180.dp, end = 10.dp)
                .graphicsLayer {
                    translationX = (1f - shown.value) * (WideWidth + 20.dp).toPx()
                    scaleY = stretch.value
                    scaleX = 1f - (stretch.value - 1f) * 1.2f
                    transformOrigin = TransformOrigin(0.5f, if (stretchFromTop) 0f else 1f)
                }
                .height(Height)
                .width(width)
                .pageChromeGlass(Capsule)
                .clip(Capsule)
                .drawBehind {
                    val top = size.height * (1f - fill.value.coerceIn(0f, 1f))
                    drawRect(Color.White.copy(alpha = 0.92f), Offset(0f, top), Size(size.width, size.height - top))
                }
                .pointerInput(Unit) {
                    val release = {
                        dragging = false
                        scope.launch { stretch.animateTo(1f, spring(0.42f, 380f)) }
                        Unit
                    }
                    detectVerticalDragGestures(
                        onDragStart = { wanted = OutputVolume.level.value ?: 0f; dragging = true },
                        onDragEnd = release,
                        onDragCancel = release,
                    ) { change, amount ->
                        change.consume()
                        wanted -= amount / size.height
                        OutputVolume.set(wanted.coerceIn(0f, 1f))
                        val over = maxOf(wanted - 1f, -wanted, 0f)
                        stretchFromTop = wanted < 0f
                        scope.launch { stretch.snapTo(1f + minOf(0.12f, over * 0.35f)) }
                    }
                },
        ) {
            if (width > SlimWidth + 18.dp) {
                SymbolIcon(
                    symbol = if (current > 0f) sf("speaker.wave.3.fill") else sf("speaker.slash.fill"),
                    contentDescription = null,
                    size = 20.dp,
                    variableValue = current,
                    tint = if (current > 0.12f) Color(0xFF3A3A3C) else Color.White,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                )
            }
        }
    }
}

private val Capsule = RoundedCornerShape(percent = 50)
private val Height = 156.dp
private val SlimWidth = 14.dp
private val WideWidth = 50.dp
private const val LINGER_MS = 1500L
