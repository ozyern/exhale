/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.ozyern.exhale.ui.component.GlassMetal
import androidx.compose.ui.graphics.ColorMatrix
import com.ozyern.exhale.ui.component.DoomsdayBackdrop

/**
 * Avengers: Doomsday. Forged gunmetal, brushed steel, and emerald kept for what is active: the
 * selected tab, the seek bar's fill, badges and the faint lower edge of the glass.
 */
object Doomsday {
    /** Stored in [com.ozyern.exhale.constants.AppThemeKey]. */
    const val Id = "doomsday"

    val Emerald = Color(0xFF22D36B)
    val EmeraldDeep = Color(0xFF18B85C)
    val Forest = Color(0xFF0B4F2A)

    val Gunmetal = Color(0xFF1C2120)
    val GunmetalLight = Color(0xFF282F2E)
    val Steel = Color(0xFF8E9A97)

    val Track = Color(0xFF39423F)

    val Text = Color(0xFFF2F6F4)
    val TextSecondary = Color(0xFF9AA6A1)
    /** On an emerald fill, where white falls short of a readable contrast. */
    val OnEmerald = Color(0xFF04140A)

    val CanvasTop = Color(0xFF080502)
    val CanvasFoot = Color(0xFF06140C)
    val Surface = Color(0xFF101915)
    val SurfaceRaised = Color(0xFF16211C)

    /**
     * The glass: a gunmetal film, and an edge that catches steel light at the top left and gives
     * back a little emerald at the bottom right. How much of each shows is the glass slider's call.
     */
    val Glass = GlassMetal(
        film = Gunmetal,
        lit = Color.White,
        shade = Color.White,
        filmAlpha = 0.08f,
        taper = 3f,
        glint = 1.15f,
        vibrancy = 0.75f,
    )
}

/** Whether Doomsday itself is the theme, for what belongs to its picture alone: the embers, the emerald stage. */
val LocalDoomsday = staticCompositionLocalOf { false }

val DoomsdaySignature = SignatureTheme(
    id = Doomsday.Id,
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
    canvas = Doomsday.CanvasTop,
    surface = Doomsday.Surface,
    surfaceRaised = Doomsday.SurfaceRaised,
    glass = Doomsday.Glass,
    plate = Color(0xFF151B19).copy(alpha = 0.70f),
    oledPlate = Color(0xFF0D1210),
    rimLit = Color.White,
    rimReturn = Doomsday.Steel,
    glyphLight = Color(0xFFE6ECE9),
    // The artwork's reds and blues carry its light, so those two become the brightness of the steel.
    artworkTone = ColorMatrix(
        floatArrayOf(
            0.90f, 0f, 0.90f, 0f, 0f,
            0.93f, 0f, 0.93f, 0f, 0f,
            0.91f, 0f, 0.91f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
    avatarGround = listOf(Color(0xFF7C8885), Color(0xFF232B29)),
    ground = { pureBlack, modifier, dim -> DoomsdayBackdrop(pureBlack = pureBlack, modifier = modifier, dim = dim) },
)
