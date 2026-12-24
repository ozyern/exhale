package com.ozyern.exhale.ui.screens.settings

import com.ozyern.exhale.constants.PlayerArtworkStyle
import com.ozyern.exhale.constants.PlayerBackgroundStyle
import com.ozyern.exhale.constants.PlayerLook
import com.ozyern.exhale.ui.player.PlayerDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerDesignTest {
    @Test
    fun `applying a design makes it the one in use, whatever was picked before`() {
        for (design in PlayerDesign.entries) for (chosen in PlayerBackgroundStyle.entries) {
            val artwork = when (design) {
                PlayerDesign.VINYL -> PlayerArtworkStyle.VINYL
                PlayerDesign.CLOVER -> PlayerArtworkStyle.CLOVER
                else -> PlayerArtworkStyle.CARD
            }
            assertEquals(design, designInUse(design == PlayerDesign.STUDIO_V2, backgroundFor(design, chosen), artwork))
        }
    }

    @Test
    fun `every design has something to adjust`() {
        for (design in PlayerDesign.entries) for (look in PlayerLook.entries) assertTrue(toolsFor(design, look).isNotEmpty())
        assertTrue(DesignTool.Backdrop !in toolsFor(PlayerDesign.STUDIO_V2, PlayerLook.HERO))
        assertTrue(DesignTool.Backdrop in toolsFor(PlayerDesign.STUDIO_V2, PlayerLook.SQUARED))
    }
}
