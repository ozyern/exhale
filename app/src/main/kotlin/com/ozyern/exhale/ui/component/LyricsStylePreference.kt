/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import com.ozyern.exhale.constants.DefaultEspressoLyricsStyle
import com.ozyern.exhale.constants.DefaultLyricsAnimationStyle
import com.ozyern.exhale.constants.EspressoLyricsStyleKey
import com.ozyern.exhale.constants.LyricsAnimationStyle
import com.ozyern.exhale.constants.LyricsAnimationStyleKey
import com.ozyern.exhale.constants.PlayerArtworkStyle
import com.ozyern.exhale.constants.PlayerArtworkStyleKey
import com.ozyern.exhale.constants.UseStudioPlayerKey
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference

/** The lyrics style of the player in use. */
@Composable
fun rememberLyricsStyle(): MutableState<LyricsAnimationStyle> {
    val studio by rememberPreference(UseStudioPlayerKey, true)
    val artwork by rememberEnumPreference(PlayerArtworkStyleKey, PlayerArtworkStyle.CARD)
    val espresso = !studio && artwork == PlayerArtworkStyle.VINYL
    return rememberEnumPreference(
        if (espresso) EspressoLyricsStyleKey else LyricsAnimationStyleKey,
        if (espresso) DefaultEspressoLyricsStyle else DefaultLyricsAnimationStyle,
    )
}
