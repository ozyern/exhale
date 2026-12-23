/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.data.ThemeDoomsday
import com.ozyern.exhale.desktop.data.ThemeFruitcake

/**
 * A theme with a world of its own, as on the Android app: its colours, a film over the glass, and a
 * painted ground behind every page. One accent marks what is active; a metal fills the quiet roles.
 */
@Immutable
class Signature(
    val id: String,
    val name: String,
    val tagline: String,
    /** The accent palette the scheme's remaining roles come from. */
    val basePalette: String,
    val accent: Color,
    val accentDeep: Color,
    val onAccent: Color,
    val container: Color,
    val text: Color,
    val textSecondary: Color,
    val metal: Color,
    val track: Color,
    val control: Color,
    val controlLight: Color,
    val canvas: Color,
    val surface: Color,
    val surfaceRaised: Color,
    /** Tinted over every pane of glass. */
    val film: Color,
    /** A group of settings rows over the painted ground. */
    val plate: Color,
    val rimLit: Color,
    val rimReturn: Color,
    /** What answers the light at the far corner of a pane on pure black. */
    val blackReturn: Color = rimReturn,
    /** Whether the glass's own edge is lit warm as well, fully in [rimLit] and [blackReturn] on pure black. */
    val warmGlass: Boolean = false,
    /** The light half of a settings glyph; the quiet half is [accentDeep]. */
    val glyphLight: Color,
    /** Turns the coloured settings artwork into the theme's own metal. */
    val artworkTone: ColorFilter,
    /** Cover colours for the glass samples in setup, and the page they lie on. */
    val sampleColours: List<Color>,
    val sampleGround: Color,
    /** The colour the immersive stage's edge beams take when tinted, and that switch's name. */
    val beams: Color,
    val beamsName: String,
    val ground: @Composable (pureBlack: Boolean, modifier: Modifier, paused: Boolean, dim: Float) -> Unit,
)

val DoomsdaySignature = Signature(
    id = ThemeDoomsday,
    name = "Doomsday",
    tagline = "Candlelit hall, emerald and steel",
    basePalette = "emerald_green",
    accent = Doomsday.Emerald,
    accentDeep = Doomsday.EmeraldDeep,
    onAccent = Doomsday.OnEmerald,
    container = Doomsday.Forest,
    text = Doomsday.Text,
    textSecondary = Doomsday.TextSecondary,
    metal = Doomsday.Steel,
    track = Doomsday.Track,
    control = Doomsday.Gunmetal,
    controlLight = Doomsday.GunmetalLight,
    canvas = Doomsday.Canvas,
    surface = Doomsday.Surface,
    surfaceRaised = Doomsday.SurfaceRaised,
    film = Doomsday.Gunmetal.copy(alpha = 0.08f),
    plate = Doomsday.Gunmetal.copy(alpha = 0.62f),
    rimLit = Color.White,
    rimReturn = Doomsday.Steel,
    glyphLight = Color(0xFFE6ECE9),
    // The artwork's reds and blues carry its light, so those two become the brightness of the steel.
    artworkTone = ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                0.90f, 0f, 0.90f, 0f, 0f,
                0.93f, 0f, 0.93f, 0f, 0f,
                0.91f, 0f, 0.91f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    ),
    sampleColours = listOf(Color(0xFFE0A24A), Color(0xFF1F8A5B), Color(0xFF8FA3A0), Color(0xFF7A4A1E)),
    sampleGround = Color(0xFF0D0B08),
    beams = Color(0.58f, 1f, 0.78f),
    beamsName = "Emerald beams",
    ground = { pureBlack, modifier, paused, dim -> DoomsdayBackdrop(pureBlack, modifier, paused, dim) },
)

val FruitcakeSignature = Signature(
    id = ThemeFruitcake,
    name = "Fruitcake",
    tagline = "Knitted snowflakes on cranberry velvet",
    basePalette = "crimson_red",
    accent = Fruitcake.Cranberry,
    accentDeep = Fruitcake.CranberryCore,
    onAccent = Fruitcake.OnCranberry,
    container = Fruitcake.CranberryDeep,
    text = Fruitcake.Text,
    textSecondary = Fruitcake.TextSecondary,
    metal = Fruitcake.Spice,
    track = Fruitcake.Track,
    control = Fruitcake.Cocoa,
    controlLight = Fruitcake.CocoaLight,
    canvas = Fruitcake.Canvas,
    surface = Fruitcake.Surface,
    surfaceRaised = Fruitcake.SurfaceRaised,
    film = Color(0xFF2A1013).copy(alpha = 0.10f),
    plate = Color(0xFF241014).copy(alpha = 0.66f),
    rimLit = Fruitcake.Champagne,
    rimReturn = Fruitcake.Amber,
    blackReturn = Fruitcake.Cranberry,
    warmGlass = true,
    glyphLight = Fruitcake.Flash,
    // The artwork's light, cast in champagne instead of its own colours.
    artworkTone = ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                0.97f, 0f, 0.97f, 0f, 0f,
                0.87f, 0f, 0.87f, 0f, 0f,
                0.76f, 0f, 0.76f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    ),
    sampleColours = listOf(Fruitcake.CranberryCore, Fruitcake.Amber, Fruitcake.CitronDeep, Fruitcake.Flash),
    sampleGround = Fruitcake.Canvas,
    beams = Color(1f, 0.64f, 0.62f),
    beamsName = "Cranberry beams",
    ground = { pureBlack, modifier, paused, dim -> FruitcakeBackdrop(pureBlack, modifier, dim, paused) },
)

val Signatures = listOf(DoomsdaySignature, FruitcakeSignature)

/** The signature theme these settings wear, or null for Exhale's own look. */
val Settings.signature: Signature? get() = Signatures.firstOrNull { it.id == theme }
