/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Vendored so the library ships as source with this app (binary AARs compiled
 * against older Compose broke at runtime) and to add a backdrop resolution
 * scale for cheaper effect rendering. KMP expect/actual declarations were
 * merged into this single Android source set. Package renamed accordingly.
 */
package com.ozyern.exhale.ui.component.backdrop

import org.intellij.lang.annotations.Language

sealed interface RuntimeShaderCache {

    /** Null where the shader does not compile; the effect is then left out. */
    fun obtainRuntimeShader(key: String, @Language("AGSL") string: String): RuntimeShader?
}

internal class RuntimeShaderCacheImpl : RuntimeShaderCache {

    private val runtimeShaders = mutableMapOf<String, RuntimeShader?>()

    override fun obtainRuntimeShader(key: String, string: String): RuntimeShader? {
        // A refusal is remembered too, so it is not compiled again every frame.
        if (key !in runtimeShaders) runtimeShaders[key] = RuntimeShader(string)
        return runtimeShaders[key]
    }

    fun clear() {
        runtimeShaders.clear()
    }
}
