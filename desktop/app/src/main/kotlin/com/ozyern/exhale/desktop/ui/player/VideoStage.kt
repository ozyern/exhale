/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntRect
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import kotlin.math.roundToInt

/**
 * Where the open player wants the picture, in the window's own pixels — null when there is no open
 * player to show it in, which is not the same as no longer watching. The surface itself lives at the
 * root of the app ([VideoSurfaceHost]), so folding the player away leaves the picture playing instead
 * of tearing down the window mpv draws into and starting the song again.
 */
object VideoSlot {
    val rect = mutableStateOf<IntRect?>(null)

    /** The whole of the player the picture sits in, black and all: what the controls are laid out across. */
    val stage = mutableStateOf<IntRect?>(null)

    /** Where the picture last sat in the open player: where it glides from, into the dock, as the player closes. */
    val lastOpen = mutableStateOf<IntRect?>(null)
}

/**
 * The player, watching rather than listening: a space kept for the picture, which the host fills.
 *
 * mpv paints into an operating-system window of its own, which sits above everything Exhale draws and
 * cannot be clipped, scaled or folded into the morph that collapses the player. So this holds no
 * surface itself. It measures where the picture belongs — all of it, edge to edge, or the whole stage
 * when it is to fill it — and publishes that.
 */
@Composable
fun VideoStage(state: PlayerState, player: DesktopPlayer, modifier: Modifier = Modifier) {
    state.current ?: return
    val aspect by player.videoAspect.collectAsState()
    val settings = LocalSettings.current

    // The picture is only placed while the player is all the way open: on the way up or down the morph
    // is mid-flight, and a window that cannot be clipped has no business being in it.
    val open = LocalPlayerReveal.current() > 0.995f

    DisposableEffect(Unit) {
        onDispose {
            VideoSlot.rect.value = null
            VideoSlot.stage.value = null
        }
    }

    BoxWithConstraints(
        modifier.background(Color.Black).onGloballyPositioned { VideoSlot.stage.value = if (open) it.pixels() else null },
        contentAlignment = Alignment.Center,
    ) {
        if (open && settings.videoGlow && !settings.videoFill && !settings.pureBlack && !Graphics.lite) {
            VideoGlow(state.isPlaying, Modifier.fillMaxSize())
        }
        val shape = aspect.coerceIn(0.4f, 3.5f)
        // Sized outright rather than by fitting one edge and hoping the other follows: an aspect
        // taken off the width overflows whenever the height is the tighter of the two.
        val room = maxHeight.takeIf { it.value.isFinite() && it.value > 0f } ?: (maxWidth / shape)
        val width = minOf(maxWidth, room * shape)
        Box(
            (if (settings.videoFill) Modifier.fillMaxSize() else Modifier.size(width, width / shape))
                .onGloballyPositioned {
                    val rect = it.pixels()
                    VideoSlot.rect.value = if (open) rect else null
                    if (open) VideoSlot.lastOpen.value = rect
                },
        )
    }
}

private fun LayoutCoordinates.pixels(): IntRect = boundsInRoot().let {
    IntRect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt())
}
