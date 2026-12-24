/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.settings

import com.ozyern.exhale.desktop.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SettingsPagesTest {
    private val all = categories(Settings(), {}, {}, {}, {})
    private val sections = arrange(all, Settings())
    private val pages = sections.flatMap { it.panes }
    private val items = pages.flatMap { page -> page.groups.flatMap { it.items } }

    @Test
    fun everySettingHasExactlyOnePage() {
        for (item in all.flatMap { it.groups }.flatMap { it.items }) {
            assertEquals(item.title, 1, items.count { it !is LinkItem && it.title == item.title && it.key == item.key && it::class == item::class })
        }
    }

    @Test
    fun everyPageCanBeReached() {
        val links = items.filterIsInstance<LinkItem>().map { it.page }.toSet()
        val listed = sections.listed.flatMap { it.panes }.map { it.id }
        assertEquals(8, listed.size)
        for (page in pages) {
            assertEquals("${page.id} is in no list and behind no row", true, page.id in listed || page.id in links || page.id in setOf("account", "updates"))
            assertEquals(true, rootOf(page.id) in listed + "account")
        }
        links.forEach { link -> assertNotNull(link, pages.find { it.id == link }) }
    }

    @Test
    fun everyIconIsOneOfTheAndroidAppsOwn() {
        for (item in items.filter { it.icon != null }) {
            val glyph = rowGlyph(item.key, item.title)
            assertNotNull("${item.title} has no glyph", glyph)
            if (!glyph!!.startsWith("settings_")) assertNotNull("glyph_$glyph is missing", javaClass.getResource("/glyphs/glyph_$glyph.xml"))
        }
        sections.listed.flatMap { it.panes }.forEach { assertNotNull(it.id, categoryGlyph(it.id)) }
    }
}
