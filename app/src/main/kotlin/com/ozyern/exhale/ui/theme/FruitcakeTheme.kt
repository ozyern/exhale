/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.theme

import com.ozyern.exhale.R
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import com.ozyern.exhale.ui.component.FruitcakeBackdrop
import com.ozyern.exhale.ui.component.GlassMetal

/**
 * Fruitcake: a knitted winter night in cranberry velvet. Cranberry marks what is active, champagne
 * and ivory carry the light, and candied citron turns up only as a glint.
 */
object Fruitcake {
    /** Stored in [com.ozyern.exhale.constants.AppThemeKey]. */
    const val Id = "fruitcake"

    /** The accent on a dark page: buttons, the selected tab, the seek bar's fill. */
    val Cranberry = Color(0xFFE85464)
    val CranberryCore = Color(0xFFC92838)
    val CranberryDeep = Color(0xFF4A1219)

    val Amber = Color(0xFFD68C45)
    val Flash = Color(0xFFF7DFC2)
    val Champagne = Color(0xFFF3D49B)
    val Crimson = Color(0xFFE0566A)
    val Citron = Color(0xFF4BA670)
    val CitronDeep = Color(0xFF2D7A4E)
    /** The cold note in the glass's lit edge, a breath of frost against all the warmth. */
    val Frost = Color(0xFFE8EEF6)

    val Canvas = Color(0xFF21050C)
    val CanvasRaised = Color(0xFF2E0811)
    val CanvasFoot = Color(0xFF160408)
    val Surface = Color(0xFF2E0B14)
    val SurfaceRaised = Color(0xFF3A101B)

    val Cocoa = Color(0xFF24100F)
    val CocoaLight = Color(0xFF341A1A)
    /** Amber taken down to a quiet metal for fills and separators. */
    val Spice = Color(0xFFB08F74)
    val Track = Color(0xFF3D2226)

    val Text = Color(0xFFF8EEE6)
    val TextSecondary = Color(0xFFB9A096)
    /** On a cranberry fill, where white falls short of a readable contrast. */
    val OnCranberry = Color(0xFF1C0508)

    /** A cranberry film, champagne on the lit edge, crimson where the light comes back. */
    val Glass = GlassMetal(
        film = Color(0xFF2A1013),
        lit = Color(0xFFFFE9C4),
        shade = Color(0xFFF08A90),
        filmAlpha = 0.10f,
        taper = 3f,
        glint = 1.15f,
        vibrancy = 0.8f,
    )
}

val FruitcakeSignature = SignatureTheme(
    id = Fruitcake.Id,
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
    glass = Fruitcake.Glass,
    plate = Color(0xFF35101A).copy(alpha = 0.76f),
    oledPlate = Color(0xFF120709),
    rimLit = Fruitcake.Champagne,
    pillRim = Color(0xFFFFE8D6).copy(alpha = 0.16f),
    rimReturn = Fruitcake.Crimson,
    glyphLight = Fruitcake.Flash,
    // The artwork's light, cast in champagne instead of its own colours.
    artworkTone = ColorMatrix(
        floatArrayOf(
            0.97f, 0f, 0.97f, 0f, 0f,
            0.87f, 0f, 0.87f, 0f, 0f,
            0.76f, 0f, 0.76f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
    beams = Color(1f, 0.64f, 0.62f),
    beamsName = R.string.immersive_cranberry,
    beamsDetail = R.string.immersive_cranberry_desc,
    avatarGround = listOf(Color(0xFF9A4A52), Color(0xFF2A1013)),
    ground = { pureBlack, modifier, dim -> FruitcakeBackdrop(pureBlack = pureBlack, modifier = modifier, dim = dim) },
)
