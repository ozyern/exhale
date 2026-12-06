/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.lyrics.providers

import java.text.Normalizer

/** The shared lyrics code's Unicode decomposition, for the Windows build (its expect/actual is not compiled in here). */
internal fun String.decomposeCanonical(): String = Normalizer.normalize(this, Normalizer.Form.NFD)
