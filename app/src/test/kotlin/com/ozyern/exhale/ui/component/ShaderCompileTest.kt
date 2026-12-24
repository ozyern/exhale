/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import android.graphics.RuntimeShader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Puts every shader in the app through Android's own compiler. One it refuses is left out while the app runs,
 * so its glass would go missing without a word. SDK 35 is the oldest the test runtime carries a full compiler for.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class ShaderCompileTest {
    /** The glow under the cover has never compiled, and the player is drawn without it. */
    private val knownRefused = setOf("UnderArtGlow.kt")

    private class Source(val file: String, val code: String)

    /** Every shader as written in the sources, with the constants of its own file filled in. */
    private fun shaders(): List<Source> {
        val quoted = Regex("(\\w+)\\s*(?::\\s*\\w+)?\\s*=\\s*\"\"\"(.*?)\"\"\"", RegexOption.DOT_MATCHES_ALL)
        val number = Regex("const val (\\w+)\\s*(?::\\s*\\w+)?\\s*=\\s*([\\d.]+)f?\\b")
        val reference = Regex("\\$\\{?(\\w+)\\}?")
        return File("src/main/kotlin").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val text = file.readText()
            if (" main(" !in text) return@flatMap emptyList()
            val parts = quoted.findAll(text).associate { it.groupValues[1] to it.groupValues[2] } +
                number.findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
            Regex("\"\"\"(.*?)\"\"\"", RegexOption.DOT_MATCHES_ALL).findAll(text)
                .map { it.groupValues[1] }.filter { "half4 main(" in it || "float4 main(" in it || "vec4 main(" in it }
                .map { raw ->
                    var code = raw
                    repeat(4) { code = reference.replace(code) { m -> parts[m.groupValues[1]] ?: m.value } }
                    Source(file.name, code.replace("AXIS", "float2(1.0, 0.0)").replace("TAPS", "18"))
                }.toList()
        }.toList()
    }

    private fun refusal(code: String): String? = runCatching { RuntimeShader(code) }.exceptionOrNull()?.toString()

    @Test
    fun `every shader compiles`() {
        val all = shaders()
        assertTrue("only ${all.size} shaders found", all.size >= 15)
        assertTrue(all.any { it.file == "LiquidDroplet.kt" })
        assertEquals(emptyList<String>(), all.filter { it.file !in knownRefused }.mapNotNull { s -> refusal(s.code)?.let { "${s.file}: $it" } })
    }

    @Test
    fun `the compiler here refuses what a phone refuses`() {
        val droplet = shaders().single { it.file == "LiquidDroplet.kt" }.code
        assertTrue(refusal(droplet.replace("fallen", "cast")) != null)
    }
}
