/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.setup

import com.ozyern.exhale.desktop.data.DesktopPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether first-run setup shows, kept apart from the screen itself so that deciding costs nothing:
 * the setup screen's classes are only loaded when this says it is wanted.
 */
object SetupLaunch {
    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open.asStateFlow()

    /** Light or dark for the setup screen when `--setup=light` or `--setup=dark` asks; null follows Windows. */
    @Volatile var lightOverride: Boolean? = null
        private set

    /**
     * Reads the command line (`--setup`, `--setup=light`, `--setup=dark`) and the saved state. Someone
     * who used the app before setup existed has already chosen everything it asks, so it is marked done.
     */
    fun decide(args: Array<String>) {
        val flag = args.firstOrNull { it == "--setup" || it.startsWith("--setup=") }
        lightOverride = when (flag?.substringAfter('=', "")) {
            "light" -> true
            "dark" -> false
            else -> null
        }
        if (!DesktopPrefs.setupCompleted && DesktopPrefs.onboardingCompleted) DesktopPrefs.setupCompleted = true
        _open.value = flag != null || !DesktopPrefs.setupCompleted
    }

    /** Settings → Run setup again. */
    fun reopen() {
        _open.value = true
    }

    fun close() {
        _open.value = false
    }
}
