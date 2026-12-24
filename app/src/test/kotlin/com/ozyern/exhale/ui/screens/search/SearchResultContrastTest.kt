/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.search

import androidx.compose.ui.graphics.Color
import com.ozyern.exhale.ui.theme.AppleTokens
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchResultContrastTest {
    @Test
    fun aBrightCoverKeepsLightTextOnTheDarkPage() {
        for (cover in listOf(Color(0xFFF7C83A), Color.White, Color(0xFFFFD6E8), Color(0xFF1F2D6B), Color.Black)) {
            for (page in listOf(Color.Black, Color(0xFF0B0F0D), Color(0xFF1C1C1E))) {
                assertTrue("$cover on $page", AppleTokens.prefersLightContent(shadedHero(cover, page)))
            }
        }
    }
}
