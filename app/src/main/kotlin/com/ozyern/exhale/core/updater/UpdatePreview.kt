/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.core.updater

import com.ozyern.exhale.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween

/**
 * Walks the Software update page through everything an update can look like, without one. Only in
 * builds that aren't releases: a long press on the version moves it on, and past the last state the
 * page is back on the real updater.
 */
class UpdatePreview {
    private val stages = listOf(UpdatePhase.CHECKING, UpdatePhase.IDLE, UpdatePhase.AVAILABLE, UpdatePhase.DOWNLOADING, UpdatePhase.READY)
    private var stage = -1
    private var transfer: Job? = null
    private val mutableState = MutableStateFlow<UpdateUiState?>(null)
    val state = mutableState.asStateFlow()

    fun next(scope: CoroutineScope) = show(if (stage == stages.lastIndex) -1 else stage + 1, scope)

    /** The page's own button, while a made-up update is on screen. */
    fun press(scope: CoroutineScope) {
        when (stages.getOrNull(stage)) {
            UpdatePhase.IDLE -> show(0, scope)
            UpdatePhase.AVAILABLE -> show(stages.indexOf(UpdatePhase.DOWNLOADING), scope)
            UpdatePhase.DOWNLOADING -> show(stages.indexOf(UpdatePhase.AVAILABLE), scope)
            else -> show(-1, scope)
        }
    }

    private fun show(next: Int, scope: CoroutineScope) {
        transfer?.cancel()
        stage = next
        val phase = stages.getOrNull(next)
        mutableState.value = phase?.let {
            UpdateUiState(release = SampleRelease.takeIf { phase != UpdatePhase.CHECKING && phase != UpdatePhase.IDLE }, phase = phase)
        }
        if (phase != UpdatePhase.DOWNLOADING) return
        transfer = scope.launch {
            animate(0f, 1f, animationSpec = tween(DOWNLOAD_MS, easing = LinearEasing)) { value, _ ->
                mutableState.value = mutableState.value?.copy(progress = value)
            }
            show(next + 1, scope)
        }
    }

    companion object {
        val available: Boolean get() = BuildConfig.DEBUG || BuildConfig.BUILD_TYPE == "preview"

        private const val DOWNLOAD_MS = 8_000

        private val SampleRelease = UpdateRelease(
            id = "preview",
            version = "9.9.9",
            publishedAt = "2026-12-19",
            description = "",
            changelog = listOf(
                ChangelogSection("New", listOf("This update is made up, to show how the page looks with one.", "Long press the version again to move on.")),
                ChangelogSection("Fixed", listOf("Nothing: there is nothing to install.")),
            ),
            asset = UpdateAsset("exhale-preview.apk", "", 43_500_000, "", 0, "", emptyList(), 26),
        )
    }
}
