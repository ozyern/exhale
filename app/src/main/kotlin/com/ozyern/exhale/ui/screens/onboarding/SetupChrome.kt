/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.ui.screens.onboarding

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.ui.component.OppoSans
import com.ozyern.exhale.ui.ios.compat.AppTheme
import kotlin.math.cos
import kotlin.math.sin

/*
 * The setup's ColorOS 17 look, after what reviewers describe of it: translucent glass with a thin
 * glowing rim over a soft luminous backdrop, OPPO Sans titles centred under a glass icon badge, a
 * floating glass bar at the thumb's resting place for the controls, and "Living Flow" motion that
 * stretches and settles on a spring rather than easing to a stop.
 */

/** Spring for presses and page moves: a little give, then settles ("stretch and bounce"). */
internal fun <T> setupSpring() = spring<T>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)

/** The luminous backdrop: three slow glows in the setup's colours drifting behind everything. */
@Composable
fun SetupBackdrop(modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    val base = if (dark) Color(0xFF07070C) else Color(0xFFF4F4F8)
    val glows = remember(dark) {
        listOf(
            Color(0xFF2E6BFF).copy(alpha = if (dark) 0.34f else 0.22f),
            Color(0xFF9B2BD9).copy(alpha = if (dark) 0.28f else 0.16f),
            Color(0xFFFA2D48).copy(alpha = if (dark) 0.24f else 0.14f),
        )
    }
    // Read only while drawing, so the drift redraws the backdrop without recomposing the pages.
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) withInfiniteAnimationFrameMillis { clock.floatValue = it / 1000f }
    }
    Box(
        modifier
            .fillMaxSize()
            .background(base)
            .drawWithCache {
                // One gradient per glow, built once per size and centred on the origin; each frame
                // only moves it. Building three full-screen shaders every frame, forever, was a
                // steady cost under every page and its transitions.
                val r = size.maxDimension * 0.62f
                val brushes = glows.map { Brush.radialGradient(listOf(it, Color.Transparent), center = Offset.Zero, radius = r) }
                onDrawBehind {
                    val t = clock.floatValue
                    val cx = floatArrayOf(
                        size.width * (0.18f + 0.06f * sin(t * 0.21f)),
                        size.width * (0.86f + 0.05f * cos(t * 0.19f)),
                        size.width * (0.40f + 0.07f * sin(t * 0.13f)),
                    )
                    val cy = floatArrayOf(
                        size.height * (0.16f + 0.04f * cos(t * 0.17f)),
                        size.height * (0.42f + 0.05f * sin(t * 0.23f)),
                        size.height * (0.94f + 0.03f * cos(t * 0.29f)),
                    )
                    for (i in brushes.indices) {
                        translate(cx[i], cy[i]) { drawCircle(brushes[i], radius = r, center = Offset.Zero) }
                    }
                }
            },
    )
}

/**
 * Translucent glass with a thin rim, brighter along the top: ColorOS 17's cards and bars. Light
 * mode frosts with more white (a faint white over a pale backdrop would not read as glass).
 */
fun Modifier.setupGlass(shape: Shape, strong: Boolean = false): Modifier = composed {
    val dark = isSystemInDarkTheme()
    val fill = if (dark) Color.White.copy(alpha = if (strong) 0.14f else 0.08f) else Color.White.copy(alpha = if (strong) 0.78f else 0.62f)
    val rimTop = if (dark) Color.White.copy(alpha = 0.34f) else Color.White
    val rimBottom = if (dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
    clip(shape)
        .background(fill, shape)
        .border(width = 1.dp, brush = Brush.verticalGradient(listOf(rimTop, rimBottom)), shape = shape)
}

/** A page's header: a glass badge with its glyph, then the title and its line, centred. */
@Composable
fun SetupHeader(icon: Painter, accent: Color, title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(76.dp)
                .drawBehind {
                    // The glyph's own glow under the glass.
                    drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.45f), Color.Transparent)), radius = size.minDimension * 0.9f)
                }
                .setupGlass(RoundedCornerShape(24.dp), strong = true),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(22.dp))
        Text(
            title,
            fontFamily = OppoSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            textAlign = TextAlign.Center,
            color = AppTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            subtitle,
            fontFamily = OppoSans,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center,
            color = AppTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

/**
 * The floating glass bar at the foot: a round Back (hidden on the first page), the page dots, and
 * the wide Next pill. Presses give on a spring.
 */
@Composable
fun SetupBottomBar(
    pageCount: Int,
    currentPage: Int,
    nextLabel: String,
    backLabel: String,
    nextEnabled: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit,
    backIcon: Painter,
    modifier: Modifier = Modifier,
) {
    val accent = AppTheme.colorScheme.primary
    val showBack = currentPage > 0
    val backWidth by animateDpAsState(if (showBack) 56.dp else 0.dp, setupSpring(), label = "setupBackWidth")
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(pageCount) { index ->
                val selected = index == currentPage
                val width by animateDpAsState(if (selected) 22.dp else 7.dp, setupSpring(), label = "setupDot")
                Box(
                    Modifier
                        .height(7.dp)
                        .width(width)
                        .clip(CircleShape)
                        .background(if (selected) accent else AppTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                .setupGlass(RoundedCornerShape(36.dp))
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (backWidth > 0.5.dp) {
                SpringyBox(
                    onClick = onBack,
                    modifier = Modifier.width(backWidth).fillMaxHeight().setupGlass(CircleShape, strong = true),
                ) {
                    Icon(backIcon, contentDescription = backLabel, tint = AppTheme.colorScheme.onBackground, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(8.dp * (backWidth / 56.dp)))
            }
            val nextAlpha by animateFloatAsState(if (nextEnabled) 1f else 0.45f, setupSpring(), label = "setupNextAlpha")
            SpringyBox(
                onClick = { if (nextEnabled) onNext() },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .graphicsLayer { alpha = nextAlpha }
                    .drawBehind {
                        // The pill glows a little into the glass around it.
                        drawRoundRect(
                            Brush.verticalGradient(listOf(accent.copy(alpha = 0.0f), accent.copy(alpha = 0.35f))),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                            topLeft = Offset(0f, 6.dp.toPx()),
                        )
                    }
                    .clip(CircleShape)
                    .background(accent),
            ) {
                Text(nextLabel, fontFamily = OppoSans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = AppTheme.colorScheme.onPrimary)
            }
        }
    }
}

/** A pressable area that gives under the finger and springs back. */
@Composable
private fun SpringyBox(onClick: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, setupSpring(), label = "setupPress")
    Box(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Glass cards in a group: the first and last rounded fully, the ones between only slightly. */
fun setupCardShape(index: Int, count: Int, outer: Dp = 24.dp, inner: Dp = 8.dp): Shape = when {
    count <= 1 -> RoundedCornerShape(outer)
    index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
    index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
    else -> RoundedCornerShape(inner)
}
