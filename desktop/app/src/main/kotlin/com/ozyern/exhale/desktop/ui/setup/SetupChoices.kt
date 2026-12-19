/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.setup

import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.data.ThemeDefault
import com.ozyern.exhale.desktop.data.ThemeDoomsday
import com.ozyern.exhale.desktop.data.StreamSource
import com.ozyern.exhale.desktop.player.LosslessKind
import com.ozyern.exhale.desktop.player.LosslessLibrary
import com.ozyern.exhale.desktop.player.LosslessSource

/** The steps of first-run setup, in order. */
enum class SetupStep { Welcome, Sources, Audio, Look, Connect, Finishing }

/** How much sound a song gets, as one choice over the settings that decide it. */
enum class PlaybackQuality(val title: String, val detail: String) {
    Lossless("Lossless", "FLAC whenever one of your lossless sources has the song"),
    High("High", "The best compressed stream: 256 kbps where YouTube Music has it, 320 kbps on JioSaavn"),
    Balanced("Balanced", "Smaller streams that start quickly and save data on a slow connection"),
}

/**
 * Everything first-run setup can change, read from the saved settings when it opens and written back
 * in one [AppSettings.update] when it finishes, so a setup closed partway changes nothing.
 */
data class SetupChoices(
    /** Sources in the order a song is looked for, each with whether it is used at all. */
    val sources: List<Pair<StreamSource, Boolean>>,
    val quality: PlaybackQuality,
    val audioOutput: String,
    val exclusiveAudio: Boolean,
    val dolbyPassthrough: Boolean,
    val doomsday: Boolean,
    val pureBlack: Boolean,
    val liquidGlass: Boolean,
    val glassIntensity: Float,
    val animatedBackground: Boolean,
    val closeToTray: Boolean,
    /** Music folders picked during setup, added as lossless sources when it finishes. */
    val newFolders: List<String> = emptyList(),
) {
    fun moved(source: StreamSource, by: Int): SetupChoices {
        val from = sources.indexOfFirst { it.first == source }
        val to = (from + by).coerceIn(0, sources.lastIndex)
        if (from < 0 || from == to) return this
        val list = sources.toMutableList()
        list.add(to, list.removeAt(from))
        return copy(sources = list)
    }

    /** Lossless as a source and Lossless as the quality are one switch, seen from two steps. */
    fun toggled(source: StreamSource): SetupChoices {
        val next = copy(sources = sources.map { (s, on) -> s to if (s == source) !on else on })
        if (source != StreamSource.LOSSLESS) return next
        return when {
            next.enabled(StreamSource.LOSSLESS) -> next.copy(quality = PlaybackQuality.Lossless)
            quality == PlaybackQuality.Lossless -> next.copy(quality = PlaybackQuality.High)
            else -> next
        }
    }

    fun withQuality(value: PlaybackQuality): SetupChoices = copy(
        quality = value,
        sources = sources.map { (s, on) -> s to if (s == StreamSource.LOSSLESS) value == PlaybackQuality.Lossless else on },
    )

    fun enabled(source: StreamSource): Boolean = sources.firstOrNull { it.first == source }?.second == true

    /** These choices over [base]; settings setup doesn't show are kept as they are. */
    fun applyTo(base: Settings): Settings {
        return base.copy(
            sourceOrder = sources.joinToString(",") { it.first.name },
            preferLossless = enabled(StreamSource.LOSSLESS),
            saavnStreaming = enabled(StreamSource.SAAVN),
            // YouTube Music switched off: JioSaavn-or-nothing, as Android's setting of the same name.
            saavnFallbackToYouTube = enabled(StreamSource.YOUTUBE),
            saavnMaxKbps = if (quality == PlaybackQuality.Balanced) 160 else 320,
            audioQuality = if (quality == PlaybackQuality.Balanced) "HIGH" else "MAX",
            audioOutput = audioOutput,
            exclusiveAudio = exclusiveAudio,
            dolbyPassthrough = dolbyPassthrough,
            theme = if (doomsday) ThemeDoomsday else ThemeDefault,
            pureBlack = pureBlack,
            liquidGlass = liquidGlass,
            glassIntensity = glassIntensity,
            animatedBackground = animatedBackground,
            ambientGlow = animatedBackground,
            closeToTray = closeToTray,
            trayIcon = base.trayIcon || closeToTray,
        )
    }

    /** Saves every choice at once and marks setup done. */
    fun commit() {
        AppSettings.update(::applyTo)
        val known = LosslessLibrary.sources.value.filter { it.kind == LosslessKind.FOLDER }.map { it.location.lowercase() }.toSet()
        newFolders.filter { it.lowercase() !in known }.forEach { path ->
            LosslessLibrary.add(LosslessSource(id = LosslessLibrary.newId(), kind = LosslessKind.FOLDER, name = java.io.File(path).name.ifBlank { path }, location = path))
        }
        DesktopPrefs.setupCompleted = true
    }

    companion object {
        fun from(settings: Settings): SetupChoices {
            val order = StreamSource.order(settings.sourceOrder)
            return SetupChoices(
                sources = order.map { source ->
                    source to when (source) {
                        StreamSource.LOSSLESS -> settings.preferLossless
                        StreamSource.SAAVN -> settings.saavnStreaming
                        StreamSource.YOUTUBE -> settings.saavnFallbackToYouTube || !settings.saavnStreaming
                    }
                },
                quality = when {
                    settings.preferLossless -> PlaybackQuality.Lossless
                    settings.audioQuality == "MAX" -> PlaybackQuality.High
                    else -> PlaybackQuality.Balanced
                },
                audioOutput = settings.audioOutput,
                exclusiveAudio = settings.exclusiveAudio,
                dolbyPassthrough = settings.dolbyPassthrough,
                doomsday = settings.doomsday,
                pureBlack = settings.pureBlack,
                liquidGlass = settings.liquidGlass,
                glassIntensity = settings.glassIntensity,
                animatedBackground = settings.animatedBackground,
                closeToTray = settings.closeToTray,
            )
        }
    }
}
