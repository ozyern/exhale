/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference

/**
 * Exhale's own line in Windows' Settings → Display → Graphics: "Power saving", the integrated chip. Exhale
 * already asks for that chip by name for everything it draws and decodes (see Main.kt), so this takes no
 * restart to matter; it holds for whatever a driver or a library opens on its own. A choice already made
 * there for Exhale is left alone.
 */
object GpuPreference {
    @Suppress("FunctionName")
    private interface Advapi32 : Library {
        fun RegGetValueW(hkey: Pointer, subKey: WString, value: WString, flags: Int, type: IntByReference?, data: Pointer?, size: IntByReference?): Int
        fun RegSetKeyValueW(hkey: Pointer, subKey: WString, value: WString, type: Int, data: WString, size: Int): Int
    }

    private const val Key = "Software\\Microsoft\\DirectX\\UserGpuPreferences"
    private const val PowerSaving = "GpuPreference=1;"
    private const val RrfRtRegSz = 0x2
    private const val RegSz = 1

    fun save() {
        if (System.getProperty("skiko.directx.gpu.priority") != "integrated") return
        runCatching {
            // The packaged app only: run from an IDE this would be java.exe's line, not Exhale's.
            val exe = ProcessHandle.current().info().command().orElse(null)?.takeIf { it.endsWith("\\Exhale.exe", ignoreCase = true) } ?: return
            val api = Native.load("Advapi32", Advapi32::class.java)
            val user = Pointer(0x80000001L.toInt().toLong())
            if (api.RegGetValueW(user, WString(Key), WString(exe), RrfRtRegSz, null, null, null) == 0) return
            api.RegSetKeyValueW(user, WString(Key), WString(exe), RegSz, WString(PowerSaving), (PowerSaving.length + 1) * 2)
        }
    }
}
