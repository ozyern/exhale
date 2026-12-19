package com.ozyern.exhale.ui.component

import com.ozyern.exhale.ui.theme.holdTouches
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import kotlinx.coroutines.launch

private const val SheetScrim = 0.5f

/**
 * A tall sheet with a grabber, risen from the bottom over the page. It follows a drag on its header,
 * or on its content once that is scrolled to the top, and leaves when flung or pulled past a quarter.
 *
 * @param header the 50dp toolbar under the grabber
 * @param fraction how much of the height below the status bar it fills
 */
@Composable
fun PageSheet(
    onDismissRequest: () -> Unit,
    header: @Composable BoxScope.(close: () -> Unit) -> Unit,
    fraction: Float = 1f,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    HostedOverlay(onDismissRequest) { open, onClosed, dismiss ->
        val colors = IosTheme.colors
        val scope = rememberCoroutineScope()
        // 1 is fully below the screen, 0 at rest.
        val offset = remember { Animatable(1f) }
        var travel by remember { mutableFloatStateOf(1f) }
        LaunchedEffect(open) {
            if (open) {
                offset.animateTo(0f, spring(dampingRatio = 1f, stiffness = 380f))
            } else {
                offset.animateTo(1f, spring(dampingRatio = 1f, stiffness = 700f, visibilityThreshold = 0.004f))
                onClosed()
            }
        }
        fun drag(delta: Float) {
            scope.launch { offset.snapTo((offset.value + delta / travel).coerceAtLeast(0f)) }
        }
        suspend fun settle(velocity: Float) {
            if (velocity > 1800f || (offset.value > 0.25f && velocity > -600f)) {
                dismiss()
            } else {
                offset.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 420f), velocity / travel)
            }
        }
        val scroll = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y >= 0f || offset.value <= 0f) return Offset.Zero
                    val used = available.y.coerceAtLeast(-offset.value * travel)
                    drag(used)
                    return Offset(0f, used)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                    drag(available.y)
                    return Offset(0f, available.y)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (offset.value <= 0f) return Velocity.Zero
                    settle(available.y)
                    return available
                }
            }
        }
        BackHandler(enabled = open, onBack = dismiss)
        Column(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black, alpha = SheetScrim * (1f - offset.value).coerceIn(0f, 1f)) }
                .pointerInput(open) { detectTapGestures { if (open) dismiss() } },
        ) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.safeDrawing))
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(maxHeight * fraction - 10.dp)
                        .onSizeChanged { travel = it.height.toFloat().coerceAtLeast(1f) }
                        .graphicsLayer { translationY = offset.value * travel }
                        .clip(ContinuousRoundedRectangle(topStart = 38.dp, topEnd = 38.dp, bottomEnd = 0.dp, bottomStart = 0.dp))
                        .background(if (colors.isDark) Color.Black else colors.systemGroupedBackground)
                        .holdTouches()
                        .nestedScroll(scroll)
                        .imePadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .draggable(
                                state = rememberDraggableState { drag(it) },
                                orientation = Orientation.Vertical,
                                onDragStopped = { settle(it) },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.padding(top = 6.dp).size(36.dp, 5.dp).background(colors.label.copy(alpha = 0.28f), CircleShape))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)
                                .height(50.dp),
                        ) { header(dismiss) }
                    }
                    content(dismiss)
                }
            }
        }
    }
}

/** The round button a sheet's toolbar carries at either end. */
@Composable
fun SheetButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fill: Color = IosTheme.colors.tertiarySystemFill,
    size: Dp = 50.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.94f else 1f, spring(0.6f, 700f), label = "sheetButton")
    Box(
        modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(fill)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
