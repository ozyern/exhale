/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.desktop.data.AppSettings
import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import kotlin.concurrent.thread
import kotlin.math.exp

/**
 * How loud Exhale sounds right now, from Windows' own meter on its stream: what is read is what is being
 * heard, and nothing is put in the way of the sound to read it. It runs only between [start] and [stop].
 */
class SoundLevel {
    /** 0 to 1 against the song's own recent peak, so a low volume moves it as much as a high one. Negative with nothing to hear. */
    @Volatile var value: Float = -1f
        private set

    @Volatile private var running: Thread? = null

    fun start() {
        if (running != null || !System.getProperty("os.name").orEmpty().startsWith("Windows")) return
        val listener = thread(start = false, name = "exhale-sound-level", isDaemon = true) {
            runCatching { listen() }.onFailure { StreamLog.add("Sound level unavailable: ${it.message}") }
            value = -1f
        }
        running = listener
        listener.start()
    }

    fun stop() {
        running = null
    }

    private fun listen() {
        val me = Thread.currentThread()
        val initialised = TaskbarButtons.Ole32.I.CoInitializeEx(null, 0) >= 0
        val peak = Memory(4)
        var meter: Pointer? = null
        var silentSince = 0L
        var ceiling = 0f
        try {
            while (running === me) {
                val now = System.nanoTime()
                val found = meter
                if (found == null) {
                    value = -1f
                    meter = findMeter()
                    silentSince = now
                    if (meter == null) Thread.sleep(700)
                    continue
                }
                val heard = if (TaskbarButtons.call(found, 3, peak) >= 0) peak.getFloat(0) else -1f
                if (heard > 0.0005f) {
                    silentSince = now
                    ceiling = maxOf(heard, ceiling * Decay, 0.002f)
                    value = (heard / ceiling).coerceIn(0f, 1f)
                } else {
                    value = -1f
                    // A new output device, or a stream reopened for another song, has a meter of its own.
                    if (heard < 0f || now - silentSince > 1_500_000_000L) {
                        release(found)
                        meter = null
                    }
                }
                Thread.sleep(15)
            }
        } finally {
            meter?.let(::release)
            if (initialised) TaskbarButtons.Ole32.I.CoUninitialize()
        }
    }

    private fun findMeter(): Pointer? {
        val held = ArrayList<Pointer>()
        fun out(target: Pointer, slot: Int, vararg args: Any?): Pointer? {
            val ref = PointerByReference()
            if (TaskbarButtons.call(target, slot, *args, ref) < 0) return null
            return ref.value?.also { held += it }
        }
        try {
            val ref = PointerByReference()
            if (TaskbarButtons.Ole32.I.CoCreateInstance(TaskbarButtons.guid(DeviceEnumerator), null, 1, TaskbarButtons.guid(IDeviceEnumerator), ref) < 0) return null
            val devices = ref.value?.also { held += it } ?: return null
            val chosen = AppSettings.current.audioOutput.removePrefix("wasapi/").takeIf { it.startsWith("{") }
            val device = chosen?.let { out(devices, 5, WString(it)) } ?: out(devices, 4, 0, 0) ?: return null
            val manager = out(device, 3, TaskbarButtons.guid(ISessionManager), 1, null) ?: return null
            val sessions = out(manager, 5) ?: return null
            val number = Memory(4)
            if (TaskbarButtons.call(sessions, 3, number) < 0) return null
            val us = ProcessHandle.current().pid().toInt()
            for (i in 0 until number.getInt(0)) {
                val session = out(sessions, 4, i) ?: continue
                val control = out(session, 0, TaskbarButtons.guid(ISessionControl)) ?: continue
                val owner = Memory(4)
                if (TaskbarButtons.call(control, 14, owner) < 0 || owner.getInt(0) != us) continue
                return out(session, 0, TaskbarButtons.guid(IMeter))?.also { held -= it }
            }
            return null
        } finally {
            held.asReversed().forEach(::release)
        }
    }

    private fun release(target: Pointer) {
        TaskbarButtons.call(target, 2)
    }

    private companion object {
        /** The peak the song is measured against is forgotten over about eight seconds. */
        val Decay = exp(-0.015f / 8f)

        const val DeviceEnumerator = "BCDE0395-E52F-467C-8E3D-C4579291692E"
        const val IDeviceEnumerator = "A95664D2-9614-4F35-A746-DE8DB63617E6"
        const val ISessionManager = "77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F"
        const val ISessionControl = "BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D"
        const val IMeter = "C02216F6-8C67-4B5B-9D00-D008E73E0064"
    }
}
