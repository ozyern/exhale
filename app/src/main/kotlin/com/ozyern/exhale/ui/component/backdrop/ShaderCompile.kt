/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component.backdrop

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import timber.log.Timber

/**
 * [source] compiled, or null where the device's graphics driver refuses it. A refusal throws from
 * the constructor, so every caller has to have something plainer to draw.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun compileShader(source: String): RuntimeShader? =
    runCatching { RuntimeShader(source) }
        .onFailure { Timber.w(it, "Shader did not compile on this device") }
        .getOrNull()
