/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.ozyern.exhale.ui.component.GlassMetal
import com.ozyern.exhale.ui.ios.foundation.IosColors
import com.ozyern.exhale.ui.ios.foundation.darkIosColors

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

/** Whether the Doomsday theme dresses everything below. */
val LocalDoomsday = staticCompositionLocalOf { false }

fun doomsdayColors(pureBlack: Boolean): IosColors {
    val canvas = if (pureBlack) Color.Black else Doomsday.CanvasTop
    return darkIosColors(Doomsday.Emerald).copy(
        label = Doomsday.Text,
        secondaryLabel = Doomsday.TextSecondary,
        tertiaryLabel = Doomsday.TextSecondary.copy(alpha = 0.62f),
        quaternaryLabel = Doomsday.TextSecondary.copy(alpha = 0.36f),
        placeholderText = Doomsday.TextSecondary.copy(alpha = 0.62f),
        systemFill = Doomsday.Steel.copy(alpha = 0.30f),
        secondarySystemFill = Doomsday.Steel.copy(alpha = 0.24f),
        tertiarySystemFill = Doomsday.Steel.copy(alpha = 0.18f),
        quaternarySystemFill = Doomsday.Steel.copy(alpha = 0.12f),
        systemGreen = Doomsday.Emerald,
        systemMint = Doomsday.Emerald,
        systemTeal = Doomsday.Emerald,
        systemCyan = Doomsday.Emerald,
        systemBlue = Doomsday.Emerald,
        systemIndigo = Doomsday.Steel,
        systemPurple = Doomsday.Steel,
        systemPink = Doomsday.Steel,
        systemGray = Doomsday.Steel,
        // The tracks of switches and sliders at rest.
        systemGray5 = Doomsday.Track,
        separator = Doomsday.Steel.copy(alpha = 0.22f),
        opaqueSeparator = Doomsday.GunmetalLight,
        systemBackground = canvas,
        systemGroupedBackground = canvas,
        secondarySystemBackground = Doomsday.Surface,
        secondarySystemGroupedBackground = Doomsday.Surface,
        tertiarySystemBackground = Doomsday.SurfaceRaised,
        tertiarySystemGroupedBackground = Doomsday.SurfaceRaised,
    )
}

/** Steel for the quiet roles the accent would otherwise fill, so emerald marks only what is active. */
fun ColorScheme.forged(): ColorScheme = copy(
    onPrimary = Doomsday.OnEmerald,
    primaryContainer = Doomsday.Forest,
    onPrimaryContainer = Doomsday.Text,
    secondary = Doomsday.TextSecondary,
    onSecondary = Doomsday.OnEmerald,
    tertiary = Doomsday.Steel,
    onTertiary = Doomsday.OnEmerald,
    surfaceTint = Doomsday.Steel,
)
