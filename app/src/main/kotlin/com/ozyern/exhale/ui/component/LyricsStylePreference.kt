/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import com.ozyern.exhale.constants.DefaultLyricsAnimationStyle
import com.ozyern.exhale.constants.LyricsAnimationStyle
import com.ozyern.exhale.constants.LyricsAnimationStyleKey
import com.ozyern.exhale.utils.rememberEnumPreference

/** The lyrics style, the same one in every player. */
@Composable
fun rememberLyricsStyle(): MutableState<LyricsAnimationStyle> =
    rememberEnumPreference(LyricsAnimationStyleKey, DefaultLyricsAnimationStyle)
