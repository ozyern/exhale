/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.theme

import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import com.ozyern.exhale.ui.component.GlassMetal
import com.ozyern.exhale.ui.ios.foundation.IosColors
import com.ozyern.exhale.ui.ios.foundation.darkIosColors

/**
 * A whole-app theme with a world of its own: its colours, its glass, and a painted ground that hangs
 * behind every page. Night themes only; each keeps one accent for what is active and a metal for the
 * quiet roles the accent would otherwise fill.
 */
@Immutable
class SignatureTheme(
    /** Stored in [com.ozyern.exhale.constants.AppThemeKey]. */
    val id: String,
    val accent: Color,
    /** The accent a step down, for glyphs and fills that sit on the page rather than glow on it. */
    val accentDeep: Color,
    /** Text on an accent fill. */
    val onAccent: Color,
    val container: Color,
    val text: Color,
    val textSecondary: Color,
    /** The quiet colour: fills, separators, inactive glyphs. */
    val metal: Color,
    /** Switch and slider tracks at rest. */
    val track: Color,
    /** The body of segmented controls and other raised chrome. */
    val control: Color,
    val controlLight: Color,
    val canvas: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val glass: GlassMetal,
    /** A grouped settings card over the painted ground, and the same card on pure black. */
    val plate: Color,
    val oledPlate: Color,
    /** A card's hairline: lit at the top left, [metal] along the sides, [rimReturn] at the bottom right. */
    val rimLit: Color,
    /** The hairline round a pill that lies straight on the ground, or null for the usual one. */
    val pillRim: Color? = null,
    val rimReturn: Color,
    /** The light half of a settings glyph; the quiet half is [accentDeep]. */
    val glyphLight: Color,
    /** Turns the coloured settings artwork into the theme's own metal. */
    val artworkTone: ColorMatrix,
    /** The colour the immersive lyrics stage's beams take when tinted, and that setting's name and description. */
    val beams: Color,
    @StringRes val beamsName: Int,
    @StringRes val beamsDetail: Int,
    /** A profile picture's plate, top to bottom, before one has loaded. */
    val avatarGround: List<Color>,
    /** The painted ground: [dim] 1 behind lists, near 0 where the picture is the subject. */
    val ground: @Composable (pureBlack: Boolean, modifier: Modifier, dim: Float) -> Unit,
)

/** The signature theme dressing everything below, or null for Exhale's own look. */
val LocalSignature = staticCompositionLocalOf<SignatureTheme?> { null }

object SignatureThemes {
    val all: List<SignatureTheme> get() = listOf(DoomsdaySignature, FruitcakeSignature)

    fun byId(id: String?): SignatureTheme? = all.firstOrNull { it.id == id }
}

fun signatureColors(theme: SignatureTheme, pureBlack: Boolean): IosColors {
    val canvas = if (pureBlack) Color.Black else theme.canvas
    return darkIosColors(theme.accent).copy(
        label = theme.text,
        secondaryLabel = theme.textSecondary,
        tertiaryLabel = theme.textSecondary.copy(alpha = 0.62f),
        quaternaryLabel = theme.textSecondary.copy(alpha = 0.36f),
        placeholderText = theme.textSecondary.copy(alpha = 0.62f),
        systemFill = theme.metal.copy(alpha = 0.30f),
        secondarySystemFill = theme.metal.copy(alpha = 0.24f),
        tertiarySystemFill = theme.metal.copy(alpha = 0.18f),
        quaternarySystemFill = theme.metal.copy(alpha = 0.12f),
        systemGreen = theme.accent,
        systemMint = theme.accent,
        systemTeal = theme.accent,
        systemCyan = theme.accent,
        systemBlue = theme.accent,
        systemIndigo = theme.metal,
        systemPurple = theme.metal,
        systemPink = theme.metal,
        systemGray = theme.metal,
        systemGray5 = theme.track,
        separator = theme.metal.copy(alpha = 0.22f),
        opaqueSeparator = theme.controlLight,
        systemBackground = canvas,
        systemGroupedBackground = canvas,
        secondarySystemBackground = theme.surface,
        secondarySystemGroupedBackground = theme.surface,
        tertiarySystemBackground = theme.surfaceRaised,
        tertiarySystemGroupedBackground = theme.surfaceRaised,
    )
}

/** The metal for the quiet roles the accent would otherwise fill, so the accent marks only what is active. */
fun ColorScheme.signed(theme: SignatureTheme): ColorScheme = copy(
    onPrimary = theme.onAccent,
    primaryContainer = theme.container,
    onPrimaryContainer = theme.text,
    secondary = theme.textSecondary,
    onSecondary = theme.onAccent,
    tertiary = theme.metal,
    onTertiary = theme.onAccent,
    surfaceTint = theme.metal,
)
