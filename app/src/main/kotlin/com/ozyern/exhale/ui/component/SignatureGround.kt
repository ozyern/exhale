/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.theme.LocalSignature

/**
 * The signature theme's painted ground for a page painted in [pageColor], drawn only when that is the
 * theme's own background, plain or grouped: a page tinted by its artwork, or a colour the user picked,
 * stays as it is.
 */
@Composable
fun SignatureGround(pageColor: Color, modifier: Modifier = Modifier) {
    if (!standsOnSignature(pageColor)) return
    LocalSignature.current?.ground?.invoke(pageColor == Color.Black, modifier.fillMaxSize(), 1f)
}

@Composable
internal fun standsOnSignature(pageColor: Color): Boolean {
    // Read whatever the theme: the scheme is remembered, and the compiler puts no group around a read that
    // `&&` may skip, so switching theme moved every value the caller had remembered after this one.
    val plain = AppTheme.colorScheme.background
    val grouped = IosTheme.colors.systemGroupedBackground
    return LocalSignature.current != null && (pageColor == plain || pageColor == grouped)
}
