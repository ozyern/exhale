package com.ozyern.exhale.ui.component

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The platform's elevation shadow can hang the render thread; see `Modifier.shadow` in SoftShadow.kt. */
class ElevationShadowTest {

    @Test
    fun `no screen casts a platform elevation shadow`() {
        val root = listOf(File("src/main/kotlin"), File("app/src/main/kotlin")).first { it.isDirectory }
        val sources = root.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(sources.isNotEmpty())
        val offenders = sources.filter { "androidx.compose.ui.draw.shadow" in it.readText() }.map { it.name }
        assertEquals(emptyList<String>(), offenders)
    }
}
