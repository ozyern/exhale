/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.lyrics.providers

import java.text.Normalizer

/** The shared lyrics code's Unicode decomposition, for the Windows build (its expect/actual is not compiled in here). */
internal fun String.decomposeCanonical(): String = Normalizer.normalize(this, Normalizer.Form.NFD)
