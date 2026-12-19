/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.utils

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.player.rememberScreenCornerRadius

/**
 * The way back from a page that did not grow out of a tile (those return to it: ContainerTransform).
 *
 * The page lifts into a card under the finger, leaning away from the edge the swipe came from, and
 * the one beneath settles into place. Navigation seeks the whole thing, so a drag, a release and a
 * change of mind all run over the same frames. The card stays solid for as long as a finger usually
 * holds it: crossfading the two pages instead left both see-through for the length of the drag.
 */
object BackMotion {
    const val Millis = 320

    /** A back swipe is under way, as opposed to a button or a tab that pops. */
    var swiping = false
        private set

    /** Which way the leaving page goes: right for a swipe from the left edge or a button, else left. */
    var side = 1f
        private set

    /** The back-stack entry giving way. */
    var leaving by mutableStateOf<String?>(null)

    fun follow(state: NavigationEventTransitionState) {
        swiping = state is NavigationEventTransitionState.InProgress
        if (state is NavigationEventTransitionState.InProgress) {
            side = if (state.latestEvent.swipeEdge == NavigationEvent.EDGE_RIGHT) -1f else 1f
        }
    }

    fun pop(entryId: String?) {
        if (!swiping) side = 1f
        leaving = entryId
    }

    /** How far the page has lifted off: done well before it starts to go. */
    fun lift(p: Float): Float = 1f - (1f - (p / 0.8f).coerceIn(0f, 1f)).let { it * it }

    /** How far it has gone. */
    fun away(p: Float): Float = ((p - 0.55f) / 0.45f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
}

/** Keeps [BackMotion] told which edge a swipe comes from. One per navigation host. */
@Composable
fun TrackBackSwipes() {
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher ?: return
    LaunchedEffect(dispatcher) { dispatcher.transitionState.collect(BackMotion::follow) }
}

/** Either side of a pop: the page leaving as a card, or the one it uncovers. */
@Composable
fun Modifier.backPage(entryId: String): Modifier {
    val transition = LocalNavAnimatedVisibilityScope.current?.transition ?: return this
    val leaving = BackMotion.leaving
    val goes = leaving == entryId && transition.targetState == EnterExitState.PostExit
    val comes = leaving != null && leaving != entryId && transition.currentState == EnterExitState.PreEnter
    // A swipe let go of early runs back over the same frames, so the part is kept until it is played out.
    val part = remember { intArrayOf(0) }
    when {
        goes -> part[0] = 1
        comes -> part[0] = 2
        !transition.isRunning -> part[0] = 0
    }
    if (part[0] == 0) return this
    val isLeaving = part[0] == 1
    val progress by transition.animateFloat(
        transitionSpec = { tween(BackMotion.Millis, easing = LinearEasing) },
        label = "backPage",
    ) { state ->
        when {
            isLeaving -> if (state == EnterExitState.PostExit) 1f else 0f
            else -> if (state == EnterExitState.Visible) 1f else 0f
        }
    }
    if (!isLeaving) {
        return graphicsLayer {
            // From a little over full size down to it: smaller would show bare ground around its edges.
            val scale = lerp(UNDER_SCALE, 1f, BackMotion.lift(progress))
            scaleX = scale
            scaleY = scale
        }.drawWithContent {
            drawContent()
            drawRect(Color.Black, alpha = UNDER_DIM * (1f - BackMotion.away(progress)) * (1f - progress))
        }
    }
    val corner = rememberScreenCornerRadius().coerceAtLeast(24.dp)
    val cardShape = remember(corner) { ContinuousRoundedRectangle(corner) }
    return graphicsLayer {
        val lift = BackMotion.lift(progress)
        val away = BackMotion.away(progress)
        val scale = lerp(1f, CARD_SCALE, lift)
        scaleX = scale
        scaleY = scale
        translationX = BackMotion.side * size.width * (CARD_LEAN * lift + CARD_LEAVE * away)
        alpha = 1f - away
        shape = cardShape
        clip = progress > 0f
    }.background(AppTheme.colorScheme.background)
}

private const val CARD_SCALE = 0.9f
private const val CARD_LEAN = 0.035f
private const val CARD_LEAVE = 0.3f
private const val UNDER_SCALE = 1.05f
private const val UNDER_DIM = 0.4f
