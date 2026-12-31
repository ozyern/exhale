/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.theme.LocalSignature

/**
 * A settings icon in the colours of the theme.
 *
 * The icons are solid shapes on a 24 unit grid, details cut out of them, and a second part in
 * a quieter shade of the same colour. Each drawable holds only the two shapes, the main one in pure red and
 * the quiet one in pure blue, and the colours are put in here, so a theme never needs its own drawings.
 */
@Composable
fun settingsGlyph(@DrawableRes id: Int): Painter {
    val drawing = painterResource(id)
    val theme = LocalSignature.current
    val plate = IosTheme.colors.secondarySystemGroupedBackground
    return remember(drawing, id, theme, plate) {
        when {
            id in Artwork -> if (theme != null) FilteredPainter(drawing, ColorFilter.colorMatrix(theme.artworkTone)) else drawing
            theme != null -> FilteredPainter(drawing, duotone(theme.glyphLight, theme.accentDeep))
            else -> {
                val hue = (GlyphHues[id] ?: Hue.Blue).color
                FilteredPainter(drawing, duotone(hue, lerp(plate, hue, 0.6f)))
            }
        }
    }
}

/** The same drawing in one colour, its quiet shape at half strength over [quietOver]. */
@Composable
internal fun rememberDuotone(@DrawableRes id: Int, color: Color, quietOver: Color = IosTheme.colors.secondarySystemGroupedBackground): Painter {
    val drawing = painterResource(id)
    return remember(drawing, color, quietOver) { FilteredPainter(drawing, duotone(color, lerp(quietOver, color, 0.55f))) }
}

private enum class Hue(val color: Color) {
    Blue(Color(0xFF0080FF)),
    Amber(Color(0xFFFFB200)),
    Green(Color(0xFF00BD13)),
    Orange(Color(0xFFFF7700)),
    Red(Color(0xFFEB493D)),
    Gray(Color(0xFFA8A8A8)),
}

/** Root icons that come with colours of their own rather than as two plain shapes. */
private val Artwork = setOf(
    R.drawable.settings_listen_together,
    R.drawable.settings_software_update,
    R.drawable.settings_help_about,
    R.drawable.history_heart,
    R.drawable.stats_book,
)

/** Every glyph that is not blue. */
private val GlyphHues: Map<Int, Hue> = listOf(
    Hue.Amber to intArrayOf(
        R.drawable.glyph_bright, R.drawable.glyph_main_display, R.drawable.glyph_moon, R.drawable.glyph_swell,
        R.drawable.glyph_lyrics, R.drawable.glyph_lines, R.drawable.glyph_lyrics_effects,
        R.drawable.glyph_lyrics_center, R.drawable.glyph_lyrics_scroll, R.drawable.glyph_priority,
        R.drawable.glyph_contrast, R.drawable.glyph_highlight, R.drawable.glyph_spark, R.drawable.glyph_star,
        R.drawable.glyph_heart, R.drawable.glyph_wand, R.drawable.glyph_flame, R.drawable.glyph_explicit,
        R.drawable.glyph_best_part, R.drawable.glyph_system_colors, R.drawable.glyph_thumb,
        R.drawable.glyph_gradient, R.drawable.glyph_presets, R.drawable.glyph_pencil, R.drawable.glyph_toggle,
        R.drawable.glyph_ring, R.drawable.glyph_tap,
    ),
    Hue.Green to intArrayOf(
        R.drawable.glyph_main_sound, R.drawable.glyph_play, R.drawable.glyph_pause, R.drawable.glyph_next,
        R.drawable.glyph_previous, R.drawable.glyph_skip, R.drawable.glyph_player, R.drawable.glyph_volume,
        R.drawable.glyph_mute_pause, R.drawable.glyph_wave, R.drawable.glyph_spatial, R.drawable.glyph_level,
        R.drawable.glyph_silence, R.drawable.glyph_mixer, R.drawable.glyph_echo, R.drawable.glyph_hall,
        R.drawable.glyph_gem, R.drawable.glyph_quality, R.drawable.glyph_bit_perfect, R.drawable.glyph_dj,
        R.drawable.glyph_analyze, R.drawable.glyph_split, R.drawable.glyph_crossfade, R.drawable.glyph_queue,
        R.drawable.glyph_queue_search, R.drawable.glyph_queue_keep, R.drawable.glyph_queue_ask,
        R.drawable.glyph_shuffle, R.drawable.glyph_shuffle_first, R.drawable.glyph_shuffle_keep,
        R.drawable.glyph_repeat, R.drawable.glyph_note, R.drawable.glyph_notes_import, R.drawable.glyph_album,
        R.drawable.glyph_modules, R.drawable.glyph_grid, R.drawable.glyph_grid_dial, R.drawable.glyph_spotify,
        R.drawable.glyph_import, R.drawable.glyph_export, R.drawable.glyph_streams, R.drawable.glyph_percent,
        R.drawable.glyph_duration, R.drawable.glyph_scan, R.drawable.glyph_csv, R.drawable.glyph_pulse,
        R.drawable.glyph_trend, R.drawable.glyph_radio, R.drawable.glyph_library, R.drawable.glyph_save_to,
        R.drawable.glyph_similar, R.drawable.glyph_leaf, R.drawable.glyph_reorder, R.drawable.glyph_home,
        R.drawable.glyph_columns, R.drawable.glyph_columns_home, R.drawable.glyph_density,
        R.drawable.glyph_spacing, R.drawable.glyph_card_height, R.drawable.glyph_image, R.drawable.glyph_video,
        R.drawable.glyph_popup,
    ),
    Hue.Orange to intArrayOf(
        R.drawable.glyph_main_style, R.drawable.glyph_palette, R.drawable.glyph_drop,
        R.drawable.glyph_text_color, R.drawable.glyph_font, R.drawable.glyph_app_icon,
        R.drawable.glyph_dock_melt, R.drawable.glyph_side_panel, R.drawable.glyph_collapse,
        R.drawable.glyph_hero, R.drawable.glyph_hero_black, R.drawable.glyph_canvas, R.drawable.glyph_crop,
        R.drawable.glyph_fit, R.drawable.glyph_overscroll, R.drawable.glyph_swipe_away,
        R.drawable.glyph_haptics, R.drawable.glyph_cache, R.drawable.glyph_buttons, R.drawable.glyph_comment,
        R.drawable.glyph_still, R.drawable.glyph_mic, R.drawable.glyph_slow, R.drawable.glyph_seek,
        R.drawable.glyph_seek_add, R.drawable.glyph_hide_back,
    ),
    Hue.Red to intArrayOf(
        R.drawable.glyph_trash, R.drawable.glyph_clear, R.drawable.glyph_close, R.drawable.glyph_warning,
        R.drawable.glyph_heart_off, R.drawable.glyph_image_off, R.drawable.glyph_search_off,
        R.drawable.glyph_history_clear, R.drawable.glyph_person_block, R.drawable.glyph_folder_off,
        R.drawable.glyph_lastfm, R.drawable.glyph_eye_off,
    ),
    Hue.Gray to intArrayOf(
        R.drawable.glyph_advanced, R.drawable.glyph_sliders, R.drawable.glyph_info, R.drawable.glyph_update,
        R.drawable.glyph_refresh, R.drawable.glyph_restore, R.drawable.glyph_model, R.drawable.glyph_offload,
        R.drawable.glyph_bug, R.drawable.glyph_report, R.drawable.glyph_whats_new, R.drawable.glyph_commit,
        R.drawable.glyph_timer, R.drawable.glyph_live, R.drawable.glyph_phone_lock, R.drawable.glyph_screen_on,
        R.drawable.glyph_watch, R.drawable.glyph_car, R.drawable.glyph_server, R.drawable.glyph_screenshot,
    ),
).flatMap { (hue, ids) -> ids.map { it to hue } }.toMap()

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

private class FilteredPainter(private val drawing: Painter, private val colors: ColorFilter) : Painter() {
    private var alpha = 1f
    private var override: ColorFilter? = null

    override val intrinsicSize: Size get() = drawing.intrinsicSize

    override fun applyAlpha(alpha: Float): Boolean {
        this.alpha = alpha
        return true
    }

    /** A caller's own tint, as on a button, flattens the glyph to one colour. */
    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
        override = colorFilter
        return true
    }

    override fun DrawScope.onDraw() {
        with(drawing) { draw(size, alpha, override ?: colors) }
    }
}
