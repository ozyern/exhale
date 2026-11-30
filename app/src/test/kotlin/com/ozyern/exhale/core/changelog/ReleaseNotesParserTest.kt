package com.ozyern.exhale.core.changelog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReleaseNotesParserTest {

    private val sample = """
        # Exhale 9.9.9

        _Released November 30, 2026_

        The intro, over
        two lines.

        ### Added

        **Lead.** Body of the
        paragraph.

        **Also new**

        - First bullet that
          wraps.
        - Second bullet.

        ### Empty

        ### Fixed
        - Straight after the heading.
    """.trimIndent()

    @Test
    fun `reads date, intro, groups and block kinds`() {
        val notes = ReleaseNotesParser.parse("9.9.9", sample)
        assertEquals("November 30, 2026", notes.date)
        assertEquals("The intro, over two lines.", notes.intro)
        assertEquals(listOf("Added", "Fixed"), notes.groups.map { it.title })

        val added = notes.groups[0].blocks
        assertEquals(NotesBlock.Paragraph("**Lead.** Body of the paragraph."), added[0])
        assertEquals(NotesBlock.Heading("Also new"), added[1])
        assertEquals(NotesBlock.Bullet("First bullet that wraps."), added[2])
        assertEquals(NotesBlock.Bullet("Second bullet."), added[3])
        assertEquals(listOf(NotesBlock.Bullet("Straight after the heading.")), notes.groups[1].blocks)
    }

    @Test
    fun `every bundled version parses into notes`() {
        val dir = listOf("src/main/assets/changelogs", "app/src/main/assets/changelogs").map(::File).first { it.isDirectory }
        val files = dir.listFiles { f -> f.extension == "md" }.orEmpty()
        assertTrue("no bundled notes found", files.isNotEmpty())
        for (file in files) {
            val notes = ReleaseNotesParser.parse(file.nameWithoutExtension, file.readText())
            assertNotNull("${file.name} has no date", notes.date)
            assertNotNull("${file.name} has no intro", notes.intro)
            assertTrue("${file.name} has no groups", notes.groups.isNotEmpty())
            notes.groups.forEach { assertTrue("${file.name}/${it.title} is empty", it.blocks.isNotEmpty()) }
        }
    }

    @Test
    fun `versions sort numerically`() {
        val sorted = listOf("1.0.506", "1.0.1000", "1.0.601").sortedWith { a, b -> ReleaseNotesSource.compareVersions(b, a) }
        assertEquals(listOf("1.0.1000", "1.0.601", "1.0.506"), sorted)
    }
}
