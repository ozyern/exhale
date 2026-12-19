/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.utils

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import com.ozyern.exhale.ui.screens.Screens

/**
 * How one page gives way to another.
 *
 * Tabs swap outright: the bar is the navigation and carries its own movement, so a fade between
 * two of them only reads as a stutter; back swaps them too, since the title and the bar stand still. A page opened from a tile grows out of that tile as a card,
 * the way ColorOS opens a widget into its app (see ContainerTransform), and shrinks back into it.
 * Every other page crossfades in, quickly, so the app answers the tap rather than performing at it,
 * and goes back as a card under the finger ([BackMotion]).
 */
object PageMotion {
    const val FadeMillis = 180

    private val tabRoutes: Set<String> by lazy { Screens.MainRoutes + Screens.Explore.route }

    private fun isTabSwap(from: String?, to: String?) = from in tabRoutes && to in tabRoutes

    /** A tile was tapped to open [route]: the page grows out of it as a card (ContainerTransform). */
    private fun grows(route: String?) = isMorphRoute(route) && isArtworkMorph()

    fun enter(from: String?, to: String?): EnterTransition = when {
        isTabSwap(from, to) -> EnterTransition.None
        // The card brings the page in itself.
        grows(to) -> EnterTransition.None
        else -> fadeIn(ExhaleMotion.crisp())
    }

    fun exit(from: String?, to: String?): ExitTransition {
        // Going forward: no page is closing, so a page left under the new one never shrinks.
        ContainerReturn.closingEntry = null
        BackMotion.leaving = null
        return exitFor(from, to)
    }

    private fun exitFor(from: String?, to: String?): ExitTransition = when {
        isTabSwap(from, to) -> ExitTransition.None
        // The page the card grows over dims behind it.
        grows(to) -> fadeOut(tween(ContainerMillis), targetAlpha = ContainerDim)
        else -> fadeOut(ExhaleMotion.crisp())
    }

    /** [closing] is the back-stack id of the page being popped. */
    fun popEnter(from: String?, to: String?, closing: String? = null): EnterTransition = when {
        isTabSwap(from, to) -> EnterTransition.None
        isMorphRoute(from) && ContainerReturn.targetFor(closing) != null -> fadeIn(tween(ContainerMillis), initialAlpha = ContainerDim)
        grows(from) -> fadeIn(tween(ContainerMillis), initialAlpha = ContainerDim)
        // Solid from the start: it lies under the card (see BackMotion).
        else -> EnterTransition.None
    }

    /**
     * [closing] is the back-stack id of the page being popped. Chosen as the pop starts, button or
     * gesture, so this is where the page learns it is closing (see ContainerReturn.closingEntry).
     */
    fun popExit(from: String?, to: String?, closing: String? = null): ExitTransition = when {
        isTabSwap(from, to) -> {
            BackMotion.leaving = null
            ExitTransition.None
        }
        // Held on screen while the page shrinks into its tile (containerReturnPage draws it, in the
        // overlay), wherever that tile was when it was tapped.
        isMorphRoute(from) && ContainerReturn.targetFor(closing) != null -> {
            BackMotion.leaving = null
            ContainerReturn.closingEntry = closing
            fadeOut(tween(ContainerMillis), targetAlpha = 0.999f)
        }
        // Held on screen while backPage draws it leaving.
        else -> {
            BackMotion.pop(closing)
            fadeOut(tween(BackMotion.Millis), targetAlpha = 0.999f)
        }
    }

    /** How dark the page under a growing card gets; the blur behind it does the rest (ContainerTransform). */
    private const val ContainerDim = 0.6f
}
