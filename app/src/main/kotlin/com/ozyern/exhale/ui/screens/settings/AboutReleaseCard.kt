/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.R
import com.ozyern.exhale.core.updater.UpdateUiState
import com.ozyern.exhale.core.updater.UpdatePhase
import com.ozyern.exhale.ui.component.ExhaleBreathingEgg
import com.ozyern.exhale.ui.component.ExhaleGlowWordmark
import com.ozyern.exhale.ui.component.FruitcakeCard
import com.ozyern.exhale.ui.component.OppoSans
import com.ozyern.exhale.ui.component.frostedGlass
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.utils.Motion
import com.ozyern.exhale.utils.AppIcon
import com.ozyern.exhale.utils.rememberArtworkIcon
import kotlinx.coroutines.delay

/** Taps on the card's hidden side that open the breathing egg. Android's version-tap egg wants seven too. */
private const val SecretTapCount = 7

/**
 * The square card at the head of About. Tapping it opens Software update.
 *
 * It is also the easter egg, as on master: hold it and it turns over to graphite, confetti falls and
 * piles up and the tagline comes up behind it; each tap there throws another handful, and the
 * seventh opens [com.ozyern.exhale.ui.component.ExhaleBreathingEgg]. Hold again for the release card.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AboutReleaseCard(
    status: String,
    onClick: () -> Unit,
    onSecretUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
    aspectRatio: Float = 1f,
) {
    var flipped by remember { mutableStateOf(false) }
    var taps by remember { mutableIntStateOf(0) }
    var burst by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Motion.PressStiffness),
        label = "aboutHeroPress",
    )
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
            .aspectRatio(aspectRatio)
            .graphicsLayer {
                scaleX = press
                scaleY = press
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    if (flipped) {
                        burst++
                        val next = taps + 1
                        if (next >= SecretTapCount) {
                            taps = 0
                            onSecretUnlocked()
                        } else {
                            taps = next
                        }
                    } else {
                        onClick()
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
        AnimatedContent(
            targetState = flipped,
            transitionSpec = {
                (fadeIn(tween(260)) + scaleIn(tween(320), initialScale = 0.97f)) togetherWith
                    fadeOut(tween(200))
            },
            label = "aboutEgg",
            modifier = Modifier.fillMaxSize(),
        ) { hidden ->
            if (!hidden) {
                AboutReleaseFace(status = status, modifier = Modifier.fillMaxSize())
            } else {
                AboutConfettiEgg(
                    tagline = stringResource(R.string.about_tagline).replace(", ", ",\n"),
                    burst = burst,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)),
                )
            }
        }
    }
}

/**
 * The card's front: Exhale's artwork, the drawn wordmark and the version, and a frosted pill saying
 * whether this is the newest Exhale. It lights up as the page opens, the artwork sweeping in from
 * the lower left.
 */
@Composable
private fun AboutReleaseFace(status: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(30.dp)
    // Once per visit: coming back from Software update the card lands already lit.
    var revealed by rememberSaveable { mutableStateOf(false) }
    val reveal = remember { Animatable(if (revealed) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (revealed) return@LaunchedEffect
        revealed = true
        delay(120)
        reveal.animateTo(1f, tween(durationMillis = 1500, easing = CubicBezierEasing(0.33f, 0f, 0.2f, 1f)))
    }
    Box(
        modifier
            .clip(shape)
            .background(Color(0xFF0B0A22))
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape),
    ) {
        val art = rememberLayerBackdrop()
        Box(Modifier.matchParentSize().layerBackdrop(art)) {
            val lit = Modifier
                .matchParentSize()
                .graphicsLayer {
                    val p = reveal.value
                    val zoom = 1.14f - 0.14f * p
                    scaleX = zoom
                    scaleY = zoom
                    alpha = 0.25f + 0.75f * p
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    val p = reveal.value
                    if (p < 1f) {
                        val lead = (p * 1.4f).coerceIn(0.002f, 1f)
                        val tail = (p * 1.4f - 0.4f).coerceIn(0f, lead - 0.001f)
                        drawRect(
                            brush = Brush.linearGradient(
                                0f to Color.Black,
                                tail to Color.Black,
                                lead to Color.Transparent,
                                1f to Color.Transparent,
                                start = Offset(0f, size.height),
                                end = Offset(size.width, 0f),
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                }
            val icon = rememberArtworkIcon()
            if (icon == AppIcon.FRUITCAKE) {
                FruitcakeCard(lit)
            } else {
                Image(
                    painter = painterResource(icon.aboutCardRes),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = lit,
                )
            }
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(0f to Color.Transparent, 0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f)),
                ),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 22.dp),
        ) {
            // Over the artwork's emblem rather than across it.
            ExhaleGlowWordmark(fontSize = 40.sp)
            Spacer(Modifier.weight(1f))
            val pillShape = RoundedCornerShape(50)
            AnimatedContent(
                targetState = status,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "aboutStatus",
            ) { text ->
                Text(
                    text,
                    fontFamily = OppoSans,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .frostedGlass(art, pillShape, tint = Color.White.copy(alpha = 0.13f), blur = 16.dp, rim = 0.32f)
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/** The About banner's width to height beside the landscape sidebar. */
internal const val AboutBannerAspect = 2.6f

@Composable
internal fun updateStatusText(state: UpdateUiState): String = when {
    !state.enabled -> stringResource(R.string.exhale_about_status_unmanaged)
    state.phase == UpdatePhase.CHECKING -> stringResource(R.string.exhale_about_status_checking)
    state.release != null -> stringResource(R.string.exhale_about_status_available, state.release.version)
    state.error != null -> stringResource(R.string.exhale_about_status_failed)
    else -> stringResource(R.string.exhale_about_status_up_to_date)
}
