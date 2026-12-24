/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.data.StreamSource
import com.ozyern.exhale.desktop.ui.setup.GlassChoice
import com.ozyern.exhale.desktop.ui.setup.PlaybackQuality
import com.ozyern.exhale.desktop.ui.setup.SetupChoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupChoicesTest {
    @Test
    fun choicesBecomeSettings() {
        val base = Settings()
        val picked = SetupChoices.from(base)
            .moved(StreamSource.YOUTUBE, -2)
            .toggled(StreamSource.SAAVN)
            .withQuality(PlaybackQuality.Balanced)
            .copy(audioOutput = "wasapi/{x}", liquidGlass = false, closeToTray = true)
        val out = picked.applyTo(base)
        assertEquals("YOUTUBE,LOSSLESS,SAAVN", out.sourceOrder)
        assertFalse(out.saavnStreaming)
        assertFalse("Balanced turns lossless off", out.preferLossless)
        assertEquals(160, out.saavnMaxKbps)
        assertEquals("HIGH", out.audioQuality)
        assertEquals("wasapi/{x}", out.audioOutput)
        assertFalse(out.liquidGlass)
        assertTrue(out.closeToTray && out.trayIcon)
        // Read back, setup opens on what was saved.
        val again = SetupChoices.from(out)
        assertEquals(picked.sources.map { it.first }, again.sources.map { it.first })
        assertEquals(PlaybackQuality.Balanced, again.quality)
    }

    @Test
    fun losslessSourceAndQualityStayInStep() {
        val c = SetupChoices.from(Settings())
        assertEquals(PlaybackQuality.Lossless, c.quality)
        val off = c.toggled(StreamSource.LOSSLESS)
        assertEquals(PlaybackQuality.High, off.quality)
        assertTrue(off.withQuality(PlaybackQuality.Lossless).enabled(StreamSource.LOSSLESS))
    }

    @Test
    fun unknownOrderIsRepaired() {
        assertEquals("SAAVN,LOSSLESS,YOUTUBE", StreamSource.normalize("SAAVN,bogus,SAAVN"))
    }

    @Test
    fun glassPickedByHandWinsOverLiteGraphics() {
        val c = SetupChoices.from(Settings())
        assertEquals(GlassChoice.Liquid, c.glass(detectedLite = false))
        assertEquals("Auto graphics draws still panels on this PC", GlassChoice.Solid, c.glass(detectedLite = true))
        assertEquals("Left alone, graphics stays on Auto", "AUTO", c.applyTo(Settings()).graphics)
        val tinted = c.withGlass(GlassChoice.Tinted, detectedLite = true)
        assertEquals(GlassChoice.Tinted, tinted.glass(detectedLite = true))
        assertEquals("FULL", tinted.applyTo(Settings()).graphics)
        assertEquals(1f, tinted.applyTo(Settings()).glassIntensity)
        assertFalse(c.withGlass(GlassChoice.Solid, detectedLite = false).applyTo(Settings()).liquidGlass)
    }
}
