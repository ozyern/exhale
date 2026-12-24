/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A shader that names something with a reserved word does not compile, and its glass is silently left out. */
class ShaderNamesTest {
    private val reserved = (
        "asm attribute cast class common enum extern external filter fixed goto hvec2 hvec3 hvec4 input " +
            "interface invariant long namespace noinline output packed partition precision public resource " +
            "sampler1D sampler2D sampler3D samplerCube short sizeof static superp switch template this " +
            "typedef union unsigned using varying volatile"
        ).split(' ').toSet()
    private val declaration = Regex("""\b(?:float|half|int|bool|shader)[234]?(?:x[234])?\s+(\w+)""")

    @Test
    fun `no shader names anything with a reserved word`() {
        val shaders = File("src/main/kotlin").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            Regex("\"\"\"(.*?)\"\"\"", RegexOption.DOT_MATCHES_ALL).findAll(file.readText())
                .map { it.groupValues[1] }
                .filter { "uniform " in it || "half4 main" in it }
                .map { file.name to it }
        }.toList()
        assertTrue("no shaders found", shaders.any { it.first == "LiquidDroplet.kt" })
        val bad = shaders.flatMap { (file, source) ->
            declaration.findAll(source.replace(Regex("//.*"), "")).map { it.groupValues[1] }.filter { it in reserved }.map { "$file: $it" }
        }
        assertEquals(emptyList<String>(), bad)
    }
}
