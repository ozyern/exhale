/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.loadXmlImageVector
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.ui.Doomsday
import java.util.concurrent.ConcurrentHashMap
import org.xml.sax.InputSource

/**
 * The ColorOS 17 settings icons, read from the Android app's own drawings (the build copies them in). A
 * drawing is two shapes, the main one in pure red and a quieter one in pure blue, and the theme's
 * colours are put in here.
 */
@Composable
internal fun SettingsGlyph(name: String, size: Dp = 26.dp) {
    val density = LocalDensity.current
    val doomsday = LocalSettings.current.doomsday
    if (name.startsWith("settings_")) {
        Image(Artwork.of(name), contentDescription = null, colorFilter = if (doomsday) InSteel else null, modifier = Modifier.size(size))
        return
    }
    val vector = remember(name) { Glyphs.of(name, density) }
    val filter = remember(name, doomsday) {
        if (doomsday) {
            duotone(Platinum, Doomsday.EmeraldDeep)
        } else {
            val hue = hueOf(name)
            duotone(hue, lerp(SettingsStyle.CardFill, hue, 0.6f))
        }
    }
    Image(rememberVectorPainter(vector), contentDescription = null, colorFilter = filter, modifier = Modifier.size(size))
}

private object Glyphs {
    private val cache = ConcurrentHashMap<String, ImageVector>()

    fun of(name: String, density: Density): ImageVector = cache.getOrPut(name) {
        javaClass.getResourceAsStream("/glyphs/glyph_$name.xml")!!.use { loadXmlImageVector(InputSource(it), density) }
    }
}

/** Pictures shared with the Android app, decoded once. */
internal object Artwork {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    fun of(name: String): ImageBitmap = cache.getOrPut(name) {
        val stream = javaClass.getResourceAsStream("/artwork/$name.webp") ?: javaClass.getResourceAsStream("/artwork/$name.png")
        stream!!.use { org.jetbrains.skia.Image.makeFromEncoded(it.readAllBytes()).toComposeImageBitmap() }
    }
}

/** A settings page's icon: the Android app's for the same place. */
internal fun categoryGlyph(id: String): String? = when (id) {
    "account" -> "main_accounts"
    "appearance" -> "main_style"
    "audio" -> "main_sound"
    "lyrics" -> "main_display"
    "sources" -> "library"
    "connect" -> "devices"
    "performance" -> "advanced"
    "shortcuts" -> "controls"
    "about" -> "settings_help_about"
    else -> null
}

/** A row's icon, by the setting it changes, or by its title where it changes none. */
internal fun rowGlyph(key: String?, title: String): String? = key?.let { KeyGlyphs[it] } ?: TitleGlyphs[title]

private val KeyGlyphs = mapOf(
    "dynamic_theme" to "system_colors", "pure_black" to "moon", "ui_scale" to "density",
    "default_tab" to "home", "grid_size" to "grid", "artwork_corner" to "corner",
    "graphics" to "model", "liquid_glass" to "glass", "glass_intensity" to "opacity",
    "animated_background" to "canvas", "motion_covers" to "video", "gradient_progress" to "gradient", "ambient_glow" to "bright",
    "card_tilt" to "depth", "player_background" to "bg", "reduced_motion" to "motion",
    "audio_quality" to "quality", "audio_codec" to "wave", "stream_client" to "server",
    "prefer_lossless" to "gem", "saavn_streaming" to "streams", "saavn_max_kbps" to "level",
    "saavn_fallback_youtube" to "swap", "source_order" to "reorder", "video_quality" to "image",
    "hq_resampler" to "analyze", "exclusive_audio" to "bit_perfect", "dolby_passthrough" to "hall",
    "normalization" to "volume", "skip_silence" to "silence", "song_mix" to "dj", "crossfade_seconds" to "crossfade",
    "playback_speed" to "pulse", "sound_preset" to "presets", "eight_d" to "spatial", "eight_d_rate" to "timer",
    "equalizer_enabled" to "mixer", "spatial_audio" to "spatial",
    "persistent_queue" to "queue_keep", "auto_skip_on_error" to "skip", "remember_volume" to "volume",
    "seek_step_seconds" to "seek", "media_keys" to "buttons", "tray_icon" to "mini_player", "close_to_tray" to "popup",
    "lyrics_style" to "lyrics_effects", "lyrics_text_size" to "font", "lyrics_line_spacing" to "spacing",
    "lyrics_align" to "lyrics_center", "lyrics_click_to_seek" to "tap", "lyrics_auto_scroll" to "lyrics_scroll",
    "lyrics_offset_ms" to "sync", "preload_lyrics" to "cloud_down", "lyrics_side" to "side_panel", "lyrics_view" to "fullscreen",
    "content_language" to "language", "content_country" to "compass", "hide_explicit" to "explicit", "hide_videos" to "image_off",
    "proxy_enabled" to "proxy", "proxy_type" to "nodes", "proxy_url" to "link",
    "pause_history" to "history_pause", "pause_search_history" to "search_off", "image_cache_mb" to "cache",
    "discord_enabled" to "discord", "discord_show_paused" to "pause", "lastfm_enabled" to "lastfm",
    "scrobble_percent" to "percent", "scrobble_max_delay" to "timer", "scrobble_min_duration" to "duration",
    "listenbrainz_enabled" to "trend", "check_updates" to "update",
    "video_fill" to "crop", "video_glow" to "bright", "video_captions" to "lyrics",
    "stage_beams" to "spark", "stage_emerald" to "palette", "stage_clock" to "timer", "stage_icons" to "heart",
    "stage_fullscreen" to "fullscreen", "stage_calm" to "slow",
    "prefer_integrated" to "leaf", "shed_memory" to "offload",
)

private val TitleGlyphs = mapOf(
    "Use my account for Home" to "home",
    "Your Music Taste" to "thumb",
    "Replay App Setup" to "wand",
    "Clear listen history" to "history_clear",
    "Google Cloud Sync" to "cloud",
    "Sync automatically" to "sync",
    "Export Sound Chem" to "export",
    "Import Sound Chem" to "import",
    "Clear search history" to "search_off",
    "Home sections" to "reorder",
    "Music videos" to "video",
    "Lyrics sources" to "cloud_down",
    "Language, region and filters" to "language",
    "Software Update" to "settings_software_update",
    "Connected devices" to "devices",
    "Listen Together" to "settings_listen_together",
    "Backup and Sound Chem" to "cloud",
    "Integrations" to "nodes",
    "Privacy" to "main_privacy",
    "Put every shortcut back" to "restore",
)

private val Platinum = Color(0xFFE6ECE9)

private val Amber = setOf(
    "bright", "main_display", "moon", "swell", "lyrics", "lines", "lyrics_effects", "lyrics_center", "lyrics_scroll", "priority",
    "contrast", "highlight", "spark", "star", "heart", "wand", "flame", "explicit", "best_part", "system_colors", "thumb",
    "gradient", "presets", "pencil", "toggle", "ring", "tap",
)
private val Green = setOf(
    "main_sound", "play", "pause", "next", "previous", "skip", "player", "volume", "mute_pause", "wave", "spatial", "level",
    "silence", "mixer", "echo", "hall", "gem", "quality", "bit_perfect", "dj", "analyze", "split", "crossfade", "queue",
    "queue_search", "queue_keep", "queue_ask", "shuffle", "repeat", "note", "album", "modules", "grid", "grid_dial", "spotify",
    "import", "export", "streams", "percent", "duration", "scan", "csv", "pulse", "trend", "radio", "library", "save_to",
    "similar", "leaf", "reorder", "home", "columns", "density", "spacing", "card_height", "image", "video", "popup",
)
private val Orange = setOf(
    "main_style", "palette", "drop", "text_color", "font", "app_icon", "dock_melt", "side_panel", "collapse", "hero", "canvas",
    "crop", "fit", "overscroll", "haptics", "cache", "buttons", "comment", "still", "mic", "slow", "seek", "seek_add", "hide_back",
)
private val Red = setOf(
    "trash", "clear", "close", "warning", "heart_off", "image_off", "search_off", "history_clear", "person_block", "folder_off",
    "lastfm", "eye_off",
)
private val Gray = setOf(
    "advanced", "sliders", "info", "update", "refresh", "restore", "model", "offload", "bug", "report", "whats_new", "commit",
    "timer", "live", "watch", "server", "screenshot",
)

private fun hueOf(name: String): Color = when (name) {
    in Amber -> Color(0xFFFFB200)
    in Green -> Color(0xFF00BD13)
    in Orange -> Color(0xFFFF7700)
    in Red -> Color(0xFFEB493D)
    in Gray -> Color(0xFFA8A8A8)
    else -> Color(0xFF0080FF)
}

private fun duotone(main: Color, quiet: Color) = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            main.red, 0f, quiet.red, 0f, 0f,
            main.green, 0f, quiet.green, 0f, 0f,
            main.blue, 0f, quiet.blue, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** The artwork icons' reds and blues carry the light, so those two become the brightness of the steel. */
private val InSteel = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0.90f, 0f, 0.90f, 0f, 0f,
            0.93f, 0f, 0.93f, 0f, 0f,
            0.91f, 0f, 0.91f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)
