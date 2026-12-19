/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.ui.component.OppoSans
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.pageChromeGlass
import com.ozyern.exhale.ui.component.glass.touchGlow
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.utils.ExhaleMotion
import com.ozyern.exhale.ui.utils.bounceClick

internal val SetupInset = 30.dp
internal val SetupCardRadius = 28.dp

/** One page pushing the other aside: quick off the mark and a long, soft landing. */
internal fun <T> setupPageSpring() = spring<T>(dampingRatio = 1f, stiffness = 230f)

/** A glass capsule with a label: Skip, Get Started, Finish. [tint] lends it the theme's accent. */
@Composable
internal fun SetupPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = true,
    tint: Color = Color.Transparent,
) {
    val film by animateColorAsState(tint, ExhaleMotion.settle(), label = "setupPillTint")
    Box(
        modifier
            .height(if (large) 56.dp else 44.dp)
            .bounceClick(onClick = onClick)
            .pageChromeGlass(CircleShape)
            .clip(CircleShape)
            .drawBehind { if (film.alpha > 0f) drawRect(film) }
            .padding(horizontal = if (large) 24.dp else 13.dp)
            .semantics { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontFamily = OppoSans, fontSize = if (large) 20.sp else 16.sp, color = AppTheme.colorScheme.onBackground, maxLines = 1)
    }
}

/** A pane of glass holding a group of rows. */
@Composable
internal fun SetupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .pageChromeGlass(RoundedCornerShape(SetupCardRadius), glow = false)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        content = content,
    )
}

@Composable
internal fun SetupDivider() = Box(
    Modifier.fillMaxWidth().height(0.5.dp).background(AppTheme.colorScheme.onBackground.copy(alpha = 0.14f)),
)

@Composable
internal fun SetupRow(
    title: String,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.bounceClick(onClick = onClick) else Modifier)
            .heightIn(min = 48.dp)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 14.dp)) {
            Text(title, fontFamily = OppoSans, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, color = AppTheme.colorScheme.onBackground)
            if (detail != null) {
                Text(detail, fontFamily = OppoSans, fontSize = 13.sp, lineHeight = 16.sp, color = AppTheme.colorScheme.onBackground.copy(alpha = 0.6f))
            }
        }
        trailing()
    }
}

@Composable
internal fun SetupLabel(text: String, modifier: Modifier = Modifier) = Text(
    text,
    fontFamily = OppoSans,
    fontSize = 15.sp,
    fontWeight = FontWeight.SemiBold,
    color = AppTheme.colorScheme.onBackground.copy(alpha = 0.65f),
    modifier = modifier,
)

/** Choices on one track; the filled capsule slides to the chosen one. */
@Composable
internal fun SetupSegments(options: List<String>, chosen: Int, onChoose: (Int) -> Unit, modifier: Modifier = Modifier) {
    val ink = AppTheme.colorScheme.onBackground
    val paper = AppTheme.colorScheme.background
    val at by animateFloatAsState(chosen.toFloat(), ExhaleMotion.settle(), label = "setupSegment")
    Row(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .border(1.dp, ink.copy(alpha = 0.28f), CircleShape)
            .padding(3.dp)
            .drawBehind {
                val width = size.width / options.size
                drawRoundRect(
                    Brush.verticalGradient(listOf(ink.copy(alpha = 0.82f), ink)),
                    topLeft = Offset(at * width, 0f),
                    size = Size(width, size.height),
                    cornerRadius = CornerRadius(size.height / 2f),
                )
            },
    ) {
        options.forEachIndexed { index, option ->
            val on = index == chosen
            val tint by animateColorAsState(if (on) paper else ink, ExhaleMotion.crisp(), label = "setupSegmentInk")
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .bounceClick { if (!on) onChoose(index) }
                    .semantics {
                        selected = on
                        role = Role.RadioButton
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    option,
                    fontFamily = OppoSans,
                    fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = tint,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** A colour scheme drawn small: its ground, three bars in its colours and its name. The chosen one is ringed. */
@Composable
internal fun SchemeCard(
    label: String,
    ground: Color,
    ink: Color,
    bars: List<Color>,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(SetupCardRadius)
    val on by animateFloatAsState(if (chosen) 1f else 0f, ExhaleMotion.settle(), label = "setupSchemeRing")
    val ring = AppTheme.colorScheme.onBackground
    Box(
        modifier
            .height(92.dp)
            .bounceClick(onClick = onClick)
            .clip(shape)
            .background(ground)
            .touchGlow(shape)
            .border(1.dp, ink.copy(alpha = 0.14f), shape)
            .drawBehind {
                if (on <= 0.01f) return@drawBehind
                val line = 3.dp.toPx() * on.coerceAtMost(1f)
                drawRoundRect(
                    ring,
                    topLeft = Offset(line / 2f, line / 2f),
                    size = Size(size.width - line, size.height - line),
                    cornerRadius = CornerRadius(SetupCardRadius.toPx() - line / 2f),
                    style = Stroke(line),
                )
            }
            .semantics {
                selected = chosen
                role = Role.RadioButton
            }
            .padding(13.dp)
            .drawBehind {
                val width = 12.dp.toPx()
                listOf(14.dp, 24.dp, 11.dp).forEachIndexed { index, height ->
                    drawRoundRect(
                        bars[index],
                        topLeft = Offset(index * (width + 4.dp.toPx()), 38.dp.toPx() - height.toPx()),
                        size = Size(width, height.toPx()),
                        cornerRadius = CornerRadius(3.dp.toPx()),
                    )
                }
            },
    ) {
        Text(
            label,
            fontFamily = OppoSans,
            fontSize = 13.sp,
            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
            color = ink,
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomStart),
        )
        Box(
            Modifier.align(Alignment.TopEnd).graphicsLayer {
                alpha = on.coerceIn(0f, 1f)
                scaleX = on
                scaleY = on
            },
        ) { SymbolIcon(symbol = sf("checkmark.circle.fill"), contentDescription = null, size = 16.dp, tint = ink) }
    }
}

/** Group [index] of a page that fills in from the top as [arrival] runs from 0 to 1. */
internal fun Modifier.setupArrival(index: Int, arrival: () -> Float): Modifier = graphicsLayer {
    val own = ((arrival() * (ARRIVAL_GROUPS + 2f) - index) / 2f).coerceIn(0f, 1f)
    alpha = own
    scaleX = 0.88f + 0.12f * own
    scaleY = scaleX
    translationY = (1f - own) * 18.dp.toPx()
}

private const val ARRIVAL_GROUPS = 7
