/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import com.sun.jna.Function
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference

/** What Windows' Personalization settings say: light or dark apps, and the accent colour. */
object WindowsTheme {
    /** HKEY_CURRENT_USER: (HKEY)(LONG)0x80000001, sign-extended to pointer width. */
    private const val HkeyCurrentUser = 0x80000001L.toInt().toLong()
    private const val RrfRtRegDword = 0x00000010

    private interface Advapi32 : Library {
        @Suppress("FunctionName")
        fun RegGetValueW(hkey: Pointer, subKey: WString, value: WString, flags: Int, type: IntByReference?, data: IntByReference, size: IntByReference): Int
    }

    private val advapi: Advapi32? by lazy {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) null
        else runCatching { Native.load("Advapi32", Advapi32::class.java) }.getOrNull()
    }

    private fun dword(subKey: String, value: String): Int? {
        val api = advapi ?: return null
        val data = IntByReference()
        val size = IntByReference(4)
        val hkey = Pointer(HkeyCurrentUser)
        return if (api.RegGetValueW(hkey, WString(subKey), WString(value), RrfRtRegDword, null, data, size) == 0) data.value else null
    }

    /** Apps in light mode. Dark when Windows doesn't say (older builds, or not Windows). */
    fun appsUseLightTheme(): Boolean =
        dword("Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "AppsUseLightTheme") == 1

    /** The taskbar and its flyouts in light mode, a separate switch from the apps'. */
    fun systemUsesLightTheme(): Boolean =
        dword("Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "SystemUsesLightTheme") == 1

    /** The accent colour as 0xRRGGBB, or null. Windows stores it as ABGR. */
    fun accentRgb(): Int? {
        val abgr = dword("Software\\Microsoft\\Windows\\DWM", "AccentColor") ?: return null
        val r = abgr and 0xFF
        val g = (abgr shr 8) and 0xFF
        val b = (abgr shr 16) and 0xFF
        return (r shl 16) or (g shl 8) or b
    }

    /** The Windows build number, which Java's own version string leaves out. */
    val build: Int? by lazy {
        val number = IntByReference()
        runCatching { Function.getFunction("ntdll", "RtlGetNtVersionNumbers").invokeVoid(arrayOf(IntByReference(), IntByReference(), number)) }.getOrNull()
            ?.let { number.value and 0xFFFF }
    }
}
