package com.ozyern.exhale.ui.component

import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.ui.ios.compat.Text
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val RowsShown = 5
private const val DegreesPerRow = 24f

/**
 * A drum of [count] labels that turns under the finger, ticks as each passes the middle and always
 * rests on one. [onSelect] follows the row in the middle while it turns.
 */
@Composable
fun WheelPicker(
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    rowHeight: Dp = 34.dp,
    label: (Int) -> String,
) {
    val state = rememberLazyListState(selected)
    val haptics = LocalHapticFeedback.current
    val select by rememberUpdatedState(onSelect)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val centred by remember(state, count) {
        derivedStateOf {
            val info = state.layoutInfo
            val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2f - middle) }?.index ?: selected
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { centred }.distinctUntilChanged().drop(1).collect {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            select(it)
        }
    }
    LazyColumn(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state),
        contentPadding = PaddingValues(vertical = rowHeight * (RowsShown / 2)),
        modifier = modifier
            .height(rowHeight * RowsShown)
            .semantics {
                stateDescription = label(centred)
                progressBarRangeInfo = ProgressBarRangeInfo(centred.toFloat(), 0f..(count - 1).toFloat(), (count - 2).coerceAtLeast(0))
                setProgress { target ->
                    scope.launch { state.animateScrollToItem(target.roundToInt().coerceIn(0, count - 1)) }
                    true
                }
            },
    ) {
        items(count, key = { it }) { index ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(rowHeight)
                    .graphicsLayer {
                        val info = state.layoutInfo
                        val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return@graphicsLayer
                        val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                        val rows = (item.offset + item.size / 2f - middle) / item.size
                        val turn = (rows * DegreesPerRow).coerceIn(-85f, 85f)
                        val radians = Math.toRadians(turn.toDouble())
                        // Rolls the flat list onto a drum whose surface moves one row per step at the middle.
                        val radius = item.size / Math.toRadians(DegreesPerRow.toDouble()).toFloat()
                        translationY = sin(radians).toFloat() * radius - rows * item.size
                        transformOrigin = TransformOrigin.Center
                        rotationX = -turn
                        cameraDistance = 14f
                        val facing = cos(radians).toFloat()
                        alpha = if (abs(rows) < 0.5f) 1f else (facing * 0.62f).coerceIn(0f, 1f)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(index),
                    style = popupStyle(TextStyle(
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = (-0.3).sp,
                        textAlign = TextAlign.Center,
                        fontFeatureSettings = "tnum",
                    )),
                    maxLines = 1,
                )
            }
        }
    }
}
