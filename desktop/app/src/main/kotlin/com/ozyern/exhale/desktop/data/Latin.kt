/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.data

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import java.util.concurrent.ConcurrentHashMap

/**
 * Titles in other scripts spelled in Latin letters, so "annyeong" finds 안녕. Windows ships ICU, which
 * already knows how; on a build without it the title is left as it is.
 */
object Latin {
    private val spelled = ConcurrentHashMap<String, String>()

    private val icu: Icu? by lazy { runCatching { Native.load("icu", Icu::class.java) }.getOrNull() }

    private val transliterator: Pointer? by lazy {
        val id = "Any-Latin; Latin-ASCII".toCharArray()
        val status = IntByReference()
        icu?.utrans_openU(id, id.size, Forward, null, 0, null, status)?.takeIf { status.value <= 0 }
    }

    fun isLatin(text: String): Boolean = text.none { it.isLetter() && it.code >= FirstOtherScript }

    /** [title] as a Latin keyboard would type it, or [title] itself when it already is. */
    fun of(title: String): String = if (isLatin(title)) title else spelled.getOrPut(title) { spell(title) ?: title }

    @Synchronized
    private fun spell(title: String): String? {
        val api = icu ?: return null
        val engine = transliterator ?: return null
        val room = title.length * 8 + 16
        val text = Memory(room * 2L)
        text.write(0, title.toCharArray(), 0, title.length)
        val length = IntByReference(title.length)
        val limit = IntByReference(title.length)
        val status = IntByReference()
        api.utrans_transUChars(engine, text, length, room, 0, limit, status)
        return if (status.value <= 0) String(text.getCharArray(0, length.value)) else null
    }

    @Suppress("FunctionName", "LongParameterList")
    private interface Icu : Library {
        fun utrans_openU(id: CharArray, idLength: Int, direction: Int, rules: CharArray?, rulesLength: Int, error: Pointer?, status: IntByReference): Pointer?
        fun utrans_transUChars(engine: Pointer, text: Pointer, length: IntByReference, capacity: Int, start: Int, limit: IntByReference, status: IntByReference)
    }

    private const val Forward = 0
    private const val FirstOtherScript = 0x0370
}
