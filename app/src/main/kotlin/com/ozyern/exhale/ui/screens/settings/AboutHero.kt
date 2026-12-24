/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.BuildConfig
import com.ozyern.exhale.R
import com.ozyern.exhale.core.updater.UpdatePhase
import com.ozyern.exhale.core.updater.UpdateUiState
import com.ozyern.exhale.ui.component.OppoSans
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.theme.Doomsday
import com.ozyern.exhale.ui.theme.Fruitcake
import com.ozyern.exhale.ui.theme.LocalSignature
import com.ozyern.exhale.ui.utils.Motion
import com.ozyern.exhale.ui.utils.bounceClick
import com.ozyern.exhale.utils.AppIcon
import com.ozyern.exhale.utils.rememberArtworkIcon
import kotlinx.coroutines.delay
import java.util.Locale

/** Taps on the card's hidden side that open the breathing egg. */
private const val SecretTapCount = 7

private val HeroShape = RoundedCornerShape(32.dp)
private val PillShape = RoundedCornerShape(50)

/** From this width the emblem stands beside the name instead of over it. */
private val WideCard = 480.dp

private val EmblemSize = 110.dp
private val StageSize = 156.dp

/**
 * The card at the head of About: the emblem of the icon in use, lit on dark glass, over the name, the
 * edition and whether this is the newest Exhale. Tapping it opens Software update.
 *
 * Held, it turns over to graphite and confetti. Each tap there throws another handful, the seventh
 * opens [com.ozyern.exhale.ui.component.ExhaleBreathingEgg], and holding again brings the release back.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AboutHero(
    update: UpdateUiState,
    onOpen: () -> Unit,
    onCheck: () -> Unit,
    onSecretUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var flipped by remember { mutableStateOf(false) }
    var taps by remember { mutableIntStateOf(0) }
    var burst by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    var size by remember { mutableStateOf(Size.Zero) }
    // Where the card is held, from -1 to 1 each way out of its middle.
    var held by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(interaction) {
        interaction.interactions.collect {
            when (it) {
                is PressInteraction.Press -> held = Offset(
                    (it.pressPosition.x / size.width.coerceAtLeast(1f) * 2f - 1f).coerceIn(-1f, 1f),
                    (it.pressPosition.y / size.height.coerceAtLeast(1f) * 2f - 1f).coerceIn(-1f, 1f),
                )
                is PressInteraction.Release, is PressInteraction.Cancel -> held = null
            }
        }
    }
    val press = animateFloatAsState(
        targetValue = if (held != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Motion.PressStiffness),
        label = "aboutHeroPress",
    )
    val leanX = animateFloatAsState(held?.x ?: 0f, spring(dampingRatio = 0.6f, stiffness = 260f), label = "aboutHeroLeanX")
    val leanY = animateFloatAsState(held?.y ?: 0f, spring(dampingRatio = 0.6f, stiffness = 260f), label = "aboutHeroLeanY")

    // A pause between taps starts the count again.
    LaunchedEffect(taps) {
        if (taps in 1 until SecretTapCount) {
            delay(2_500)
            taps = 0
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .onSizeChanged { size = Size(it.width.toFloat(), it.height.toFloat()) }
            .graphicsLayer {
                scaleX = 1f - 0.02f * press.value
                scaleY = scaleX
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    if (flipped) {
                        burst++
                        taps++
                        if (taps >= SecretTapCount) {
                            taps = 0
                            onSecretUnlocked()
                        }
                    } else {
                        onOpen()
                    }
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    flipped = !flipped
                    burst = 0
                    taps = 0
                },
            ),
    ) {
        ReleaseFace(
            update = update,
            pillEnabled = !flipped,
            onPill = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (update.enabled && update.release == null) onCheck() else onOpen()
            },
            lean = { Offset(leanX.value, leanY.value) },
            modifier = if (flipped) Modifier.clearAndSetSemantics {} else Modifier,
        )
        AnimatedVisibility(
            visible = flipped,
            enter = fadeIn(tween(260)) + scaleIn(tween(320), initialScale = 0.97f),
            exit = fadeOut(tween(200)),
            modifier = Modifier.matchParentSize(),
        ) {
            AboutConfettiEgg(
                tagline = stringResource(R.string.about_tagline).replace(", ", ",\n"),
                burst = burst,
                modifier = Modifier.fillMaxSize().clip(HeroShape),
            )
        }
    }
}

@Composable
private fun ReleaseFace(
    update: UpdateUiState,
    pillEnabled: Boolean,
    onPill: () -> Unit,
    lean: () -> Offset,
    modifier: Modifier = Modifier,
) {
    val glass = rememberAboutGlass()
    val emblem = Emblem.of(rememberArtworkIcon())

    // Once per visit: coming back from Software update the card is already lit.
    var lit by rememberSaveable { mutableStateOf(false) }
    val light = remember { Animatable(if (lit) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (lit) return@LaunchedEffect
        lit = true
        light.animateTo(1f, tween(durationMillis = 1400, delayMillis = 120, easing = CubicBezierEasing(0.3f, 0f, 0.2f, 1f)))
    }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .aboutPane(HeroShape, glass.card, glass.rim, glass.rimFar)
            .cornerDots(glass.motif)
            .sweep { light.value },
    ) {
        if (maxWidth >= WideCard) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(32.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 28.dp),
            ) {
                EmblemStage(emblem, { light.value }, lean)
                Column(Modifier.weight(1f)) {
                    Lockup(glass, centred = false)
                    Spacer(Modifier.height(18.dp))
                    StatusPill(update, glass, pillEnabled, onPill)
                }
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 26.dp),
            ) {
                EmblemStage(emblem, { light.value }, lean)
                Spacer(Modifier.height(20.dp))
                Lockup(glass, centred = true)
                Spacer(Modifier.height(22.dp))
                StatusPill(update, glass, pillEnabled, onPill)
            }
        }
    }
}

/** An icon's mark on its own, and the light it gives off. */
@Immutable
private class Emblem(
    @DrawableRes val mark: Int,
    /** The colour of the light round it, and of the hotter light at its heart. */
    val glow: Color,
    val core: Color,
    /** The picture's width against the mark inside it. */
    val margin: Float = 1f,
) {
    companion object {
        private val Cherry = Emblem(R.drawable.fruitcake_mark, glow = Color(0xFFB81F35), core = Fruitcake.Champagne)
        private val Forged = Emblem(R.drawable.doomsday_mark, glow = Color(0xFF1C9A54), core = Color(0xFFD9D46A))
        private val Neon = Emblem(R.drawable.gtavi_mark, glow = Color(0xFFB02BD0), core = Color(0xFFFFB27A))
        private val Gold = Emblem(R.drawable.splash_logo_gold, glow = Color(0xFFB8780F), core = Color(0xFFFFE2A0), margin = 512f / 372f)

        fun of(icon: AppIcon) = when (icon) {
            AppIcon.FRUITCAKE -> Cherry
            AppIcon.DOOMSDAY -> Forged
            AppIcon.GTAVI -> Neon
            AppIcon.GOLD, AppIcon.YELLOW -> Gold
        }
    }
}

/** The emblem on its stand: light spilling into the glass, a frosted halo, and its shadow beneath it. */
@Composable
private fun EmblemStage(emblem: Emblem, light: () -> Float, lean: () -> Offset) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(StageSize)) {
        Spacer(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    alpha = 0.35f + 0.65f * light()
                    // The light reaches past the stage, where a layer of its own would cut it square.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .drawWithCache {
                    val middle = Offset(size.width / 2f, size.height / 2f)
                    val reach = size.width * 1.02f
                    val ring = size.width / 2f - 1.dp.toPx()
                    val spill = Brush.radialGradient(
                        0f to emblem.glow.copy(alpha = 0.50f),
                        0.28f to emblem.glow.copy(alpha = 0.32f),
                        0.55f to emblem.glow.copy(alpha = 0.12f),
                        0.8f to emblem.glow.copy(alpha = 0.03f),
                        1f to emblem.glow.copy(alpha = 0f),
                        center = middle,
                        radius = reach,
                    )
                    val heart = Brush.radialGradient(
                        0f to emblem.core.copy(alpha = 0.26f),
                        0.5f to emblem.core.copy(alpha = 0.09f),
                        1f to emblem.core.copy(alpha = 0f),
                        center = middle,
                        radius = ring * 0.95f,
                    )
                    val frost = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.055f), Color.White.copy(alpha = 0.01f)))
                    val halo = Brush.linearGradient(
                        0f to emblem.core.copy(alpha = 0.42f),
                        0.5f to Color.White.copy(alpha = 0.06f),
                        1f to emblem.core.copy(alpha = 0.16f),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                    val foot = Offset(middle.x, middle.y + EmblemSize.toPx() * 0.56f)
                    val shade = Brush.radialGradient(
                        0f to Color.Black.copy(alpha = 0.55f),
                        0.6f to Color.Black.copy(alpha = 0.18f),
                        1f to Color.Transparent,
                        center = foot,
                        radius = EmblemSize.toPx() * 0.46f,
                    )
                    val hairline = Stroke(1.dp.toPx())
                    onDrawBehind {
                        drawCircle(spill, reach, middle)
                        drawCircle(frost, ring, middle)
                        drawCircle(heart, ring * 0.95f, middle)
                        drawCircle(halo, ring, middle, style = hairline)
                        scale(1f, 0.2f, pivot = foot) { drawCircle(shade, EmblemSize.toPx() * 0.46f, foot) }
                    }
                },
        )
        Image(
            painter = painterResource(emblem.mark),
            contentDescription = null,
            modifier = Modifier
                .size(EmblemSize * emblem.margin)
                .graphicsLayer {
                    val rise = 0.94f + 0.06f * light()
                    scaleX = rise
                    scaleY = rise
                    alpha = (light() * 2.5f).coerceAtMost(1f)
                    val at = lean()
                    rotationY = at.x * 11f
                    rotationX = -at.y * 11f
                    cameraDistance = 14f
                },
        )
    }
}

@Composable
private fun Lockup(glass: AboutGlass, centred: Boolean) {
    val theme = LocalSignature.current?.id
    val edition = stringResource(
        when (theme) {
            Fruitcake.Id -> R.string.about_edition_fruitcake
            Doomsday.Id -> R.string.about_edition_doomsday
            else -> R.string.about_edition_standard
        },
    )
    val align = if (centred) TextAlign.Center else TextAlign.Start
    Column(horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start) {
        Text(
            "$edition ·\u00A0${BuildConfig.VERSION_NAME}".uppercase(Locale.getDefault()),
            fontFamily = OppoSans,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.16.em,
            color = glass.metal,
            textAlign = align,
            maxLines = 2,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Exhale",
            fontFamily = OppoSans,
            fontSize = 44.sp,
            lineHeight = 50.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.035).em,
            color = Color(0xFFFAF5F0),
            textAlign = align,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            stringResource(R.string.about_tagline),
            fontFamily = OppoSans,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            color = Color(0xFFFAF5F0).copy(alpha = 0.62f),
            textAlign = align,
        )
    }
}

private val PillFill = listOf(Color.White.copy(alpha = 0.115f), Color.White.copy(alpha = 0.07f))

/** Whether this is the newest Exhale. A tap looks again, or opens the update once there is one. */
@Composable
private fun StatusPill(update: UpdateUiState, glass: AboutGlass, enabled: Boolean, onClick: () -> Unit) {
    val text = updateStatusText(update)
    val glyph = when {
        !update.enabled -> R.drawable.glyph_info
        update.phase == UpdatePhase.CHECKING -> null
        update.release != null -> R.drawable.glyph_update
        update.error != null -> R.drawable.glyph_refresh
        else -> R.drawable.glyph_check
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .bounceClick(enabled = enabled && glyph != null, onClick = onClick)
            .aboutPane(PillShape, PillFill, Color(0x57FFF6EA), Color(0x14FFFFFF))
            .heightIn(min = 44.dp),
    ) {
        AnimatedContent(
            targetState = glyph to text,
            transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(140)) },
            contentAlignment = Alignment.Center,
            label = "aboutStatus",
        ) { (icon, label) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 16.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
            ) {
                if (icon == null) {
                    Spinner(glass.metal)
                } else {
                    Image(painterResource(icon), contentDescription = null, colorFilter = ColorFilter.tint(glass.metal), modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(9.dp))
                Text(
                    label,
                    fontFamily = OppoSans,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFFFAF5F0),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Spinner(color: Color) {
    val turn = rememberInfiniteTransition(label = "aboutChecking")
        .animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "aboutCheckingTurn")
    Spacer(
        Modifier
            .size(18.dp)
            .graphicsLayer { rotationZ = turn.value }
            .drawBehind {
                val line = 2.dp.toPx()
                drawArc(
                    color, startAngle = 0f, sweepAngle = 270f, useCenter = false,
                    topLeft = Offset(line, line), size = Size(size.width - 2 * line, size.height - 2 * line),
                    style = Stroke(line, cap = StrokeCap.Round),
                )
            },
    )
}

/** Fine dots in the top right and bottom left corners, gone well before they reach the emblem or the type. */
private fun Modifier.cornerDots(color: Color): Modifier = drawWithCache {
    val pitch = 9.dp.toPx()
    val inset = 13.dp.toPx()
    val reach = 104.dp.toPx()
    val count = (reach / pitch).toInt()
    val corners = listOf(Offset(size.width, 0f) to Offset(-1f, 1f), Offset(0f, size.height) to Offset(1f, -1f)).map { (corner, inward) ->
        val dots = buildList {
            for (i in 0..count) for (j in 0..count) {
                val x = inset + i * pitch
                val y = inset + j * pitch
                if (x * x + y * y < reach * reach) add(Offset(corner.x + inward.x * x, corner.y + inward.y * y))
            }
        }
        dots to Brush.radialGradient(listOf(color.copy(alpha = 0.12f), color.copy(alpha = 0f)), center = corner, radius = reach)
    }
    onDrawBehind {
        corners.forEach { (dots, fade) -> drawPoints(dots, PointMode.Points, fade, strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round) }
    }
}

/** One band of light crossing the glass from corner to corner as [progress] runs to 1, then nothing. */
private fun Modifier.sweep(progress: () -> Float): Modifier = drawWithCache {
    val band = size.minDimension * 0.42f
    onDrawWithContent {
        drawContent()
        val p = progress()
        if (p > 0f && p < 1f) {
            val at = Offset(size.width * (1.6f * p - 0.3f), size.height * (1.6f * p - 0.3f))
            val half = Offset(band / 2f, band / 2f)
            drawRect(
                Brush.linearGradient(
                    0f to Color.Transparent,
                    0.5f to Color.White.copy(alpha = 0.09f),
                    1f to Color.Transparent,
                    start = at - half,
                    end = at + half,
                ),
            )
        }
    }
}

@Composable
internal fun updateStatusText(state: UpdateUiState): String = when {
    !state.enabled -> stringResource(R.string.exhale_about_status_unmanaged)
    state.phase == UpdatePhase.CHECKING -> stringResource(R.string.exhale_about_status_checking)
    state.release != null -> stringResource(R.string.exhale_about_status_available, state.release.version)
    state.error != null -> stringResource(R.string.exhale_about_status_failed)
    else -> stringResource(R.string.exhale_about_status_up_to_date)
}
