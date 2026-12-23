/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.ui.home.ChromeInsets
import com.ozyern.exhale.desktop.ui.settings.SettingsScreen
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Draws the settings screen to a PNG so a layout can be looked at without driving the real window. */
class SettingsRenderTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun renderSettings() {
        val out = System.getenv("EXHALE_RENDER_DIR") ?: return
        assumeTrue(out.isNotBlank())
        val looks = mapOf(
            "default" to { s: com.ozyern.exhale.desktop.data.Settings -> s.copy(theme = com.ozyern.exhale.desktop.data.ThemeDefault, pureBlack = false) },
            "doomsday" to { s -> s.copy(theme = com.ozyern.exhale.desktop.data.ThemeDoomsday, pureBlack = false) },
            "oled" to { s -> s.copy(theme = com.ozyern.exhale.desktop.data.ThemeDoomsday, pureBlack = true) },
            "fruitcake" to { s -> s.copy(theme = com.ozyern.exhale.desktop.data.ThemeFruitcake, pureBlack = false) },
            "fruitcake-oled" to { s -> s.copy(theme = com.ozyern.exhale.desktop.data.ThemeFruitcake, pureBlack = true) },
        )
        val shots = listOf("default" to "appearance", "doomsday" to "appearance", "oled" to "appearance") +
            listOf("account", "audio", "lyrics", "sources", "connect", "performance", "shortcuts", "about", "updates", "devices", "home_sections").map { "default" to it } +
            listOf("oled" to "performance", "doomsday" to "audio", "doomsday" to "updates", "default" to "search:crossfade") +
            listOf("fruitcake" to "appearance", "fruitcake-oled" to "appearance", "fruitcake" to "audio", "fruitcake" to "updates", "fruitcake" to "about", "fruitcake-oled" to "about")
        for ((look, page) in shots) {
            AppSettings.update(looks.getValue(look))
            val settings = AppSettings.current
            val scene = ImageComposeScene(1320, 900, Density(1f)) {
                CompositionLocalProvider(LocalSettings provides settings) {
                    ExhaleTheme(settings, null) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            Box(Modifier.fillMaxSize()) {
                                settings.signature?.ground?.invoke(settings.pureBlack, Modifier.fillMaxSize(), false, 1f)
                                SettingsScreen(
                                    insets = ChromeInsets(0.dp, 0.dp),
                                    onBack = {},
                                    onSignIn = {},
                                    onEditTaste = {},
                                    onHomeInputsChanged = {},
                                    onDiscordLogin = {},
                                    startPage = page.takeIf { ':' !in it },
                                    startQuery = page.substringAfter(':', ""),
                                )
                            }
                        }
                    }
                }
            }
            // Grounds are worked out off this thread; a moment of real time per frame lets them land.
            repeat(60) {
                scene.render(it * 16_000_000L)
                Thread.sleep(15)
            }
            val image = scene.render(61 * 16_000_000L)
            File(out, "settings-$look-${page.replace(':', '-')}.png").writeBytes(image.encodeToData()!!.bytes)
            scene.close()
        }
    }
}
