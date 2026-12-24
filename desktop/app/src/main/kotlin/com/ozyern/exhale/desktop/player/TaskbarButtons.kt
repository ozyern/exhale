/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Function
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import java.awt.image.BufferedImage
import java.util.concurrent.Executors
import javax.swing.SwingUtilities

/**
 * The row of buttons under Exhale's preview when the pointer rests on its taskbar icon.
 *
 * Windows takes the row once per taskbar button, through ITaskbarList3, and afterwards only updates it.
 * The taskbar button itself comes and goes (hidden to the tray, Explorer restarted), and Windows says so
 * with a registered message; that and the presses arrive at the window's own procedure, which is why
 * this sits in front of it.
 */
object TaskbarButtons {
    enum class Action { Shuffle, Previous, PlayPause, Next, Repeat }

    class Face(val action: Action, val tip: String, val enabled: Boolean, val icon: BufferedImage)

    private const val CLSID_TASKBAR_LIST = "56FDF344-FD6D-11D0-958A-006097C9A090"
    private const val IID_TASKBAR_LIST_3 = "EA1AFB91-9E28-4B86-90E9-9E9F8A5EEFAF"
    private const val SLOT_INIT = 3
    private const val SLOT_ADD_BUTTONS = 15
    private const val SLOT_UPDATE_BUTTONS = 16

    private const val GWLP_WNDPROC = -4
    private const val WM_COMMAND = 0x0111
    private const val THBN_CLICKED = 0x1800
    private const val THB_ICON = 0x2
    private const val THB_TOOLTIP = 0x4
    private const val THB_FLAGS = 0x8
    private const val THBF_DISABLED = 0x1
    private const val BUTTON_SIZE = 552L
    private const val TIP_CHARS = 260
    private const val FIRST_ID = 0x4558

    /** COM objects belong to the thread that made them, so everything about the taskbar happens on this one. */
    private val shell = Executors.newSingleThreadExecutor { Thread(it, "exhale-taskbar").apply { isDaemon = true } }

    private var list: Pointer? = null
    private var added = false
    private var faces: List<Face> = emptyList()
    private val icons = HashMap<BufferedImage, Pointer>()

    @Volatile private var window: Pointer? = null

    /** Held for as long as Windows may call it; collected, the next message would jump into nothing. */
    private var procedure: WindowProc? = null
    private var previous: Pointer? = null

    fun attach(handle: Long, onPress: (Action) -> Unit) {
        if (window != null || !System.getProperty("os.name").orEmpty().startsWith("Windows")) return
        val hwnd = Pointer(handle)
        runCatching {
            val created = User32.I.RegisterWindowMessageW(WString("TaskbarButtonCreated"))
            val original = User32.I.GetWindowLongPtrW(hwnd, GWLP_WNDPROC) ?: return
            val ours = object : WindowProc {
                override fun invoke(hWnd: Pointer, message: Int, wParam: Long, lParam: Long): Long {
                    if (message == WM_COMMAND && ((wParam ushr 16) and 0xFFFF).toInt() == THBN_CLICKED) {
                        Action.entries.getOrNull((wParam and 0xFFFF).toInt() - FIRST_ID)?.let { SwingUtilities.invokeLater { onPress(it) } }
                        return 0
                    }
                    if (message == created && created != 0) {
                        shell.execute {
                            added = false
                            push()
                        }
                    }
                    return User32.I.CallWindowProcW(original, hWnd, message, wParam, lParam)
                }
            }
            procedure = ours
            previous = original
            User32.I.SetWindowLongPtrW(hwnd, GWLP_WNDPROC, CallbackReference.getFunctionPointer(ours))
            window = hwnd
        }.onFailure { StreamLog.add("Taskbar buttons unavailable: ${it.message}") }
    }

    fun show(buttons: List<Face>) {
        if (window == null) return
        shell.execute {
            faces = buttons
            push()
        }
    }

    /** Hands the window its own procedure back before it goes. */
    fun detach() {
        val hwnd = window ?: return
        val ours = procedure ?: return
        window = null
        runCatching {
            if (User32.I.GetWindowLongPtrW(hwnd, GWLP_WNDPROC) == CallbackReference.getFunctionPointer(ours)) {
                User32.I.SetWindowLongPtrW(hwnd, GWLP_WNDPROC, previous!!)
            }
        }
    }

    private fun push() {
        val hwnd = window ?: return
        if (faces.isEmpty()) return
        runCatching {
            val taskbar = list ?: connect()?.also { list = it } ?: return
            val row = Memory(BUTTON_SIZE * faces.size).apply { clear() }
            faces.forEachIndexed { index, face ->
                val at = index * BUTTON_SIZE
                row.setInt(at, THB_ICON or THB_TOOLTIP or THB_FLAGS)
                row.setInt(at + 4, FIRST_ID + face.action.ordinal)
                row.setPointer(at + 16, icons.getOrPut(face.icon) { iconOf(face.icon) })
                row.setWideString(at + 24, face.tip.take(TIP_CHARS - 1))
                row.setInt(at + 24 + TIP_CHARS * 2L, if (face.enabled) 0 else THBF_DISABLED)
            }
            val slot = if (added) SLOT_UPDATE_BUTTONS else SLOT_ADD_BUTTONS
            if (call(taskbar, slot, hwnd, faces.size, row) >= 0) added = true
        }.onFailure { StreamLog.add("Taskbar buttons: ${it.message}") }
    }

    private fun connect(): Pointer? {
        Ole32.I.CoInitializeEx(null, 2)
        val out = PointerByReference()
        val hr = Ole32.I.CoCreateInstance(guid(CLSID_TASKBAR_LIST), null, 1, guid(IID_TASKBAR_LIST_3), out)
        val taskbar = out.value
        if (hr < 0 || taskbar == null) return null
        return taskbar.takeIf { call(it, SLOT_INIT) >= 0 }
    }

    internal fun call(target: Pointer, slot: Int, vararg args: Any?): Int =
        Function.getFunction(target.getPointer(0).getPointer(slot.toLong() * Native.POINTER_SIZE)).invokeInt(arrayOf<Any?>(target, *args))

    private fun iconOf(image: BufferedImage): Pointer {
        val w = image.width
        val h = image.height
        val colour = Memory(w * h * 4L).apply { write(0, image.getRGB(0, 0, w, h, null, 0, w), 0, w * h) }
        val mask = Memory(((w + 15) / 16) * 2L * h).apply { clear() }
        val colourBits = Gdi32.I.CreateBitmap(w, h, 1, 32, colour)
        val maskBits = Gdi32.I.CreateBitmap(w, h, 1, 1, mask)
        val info = Memory(32).apply {
            clear()
            setInt(0, 1)
            setPointer(16, maskBits)
            setPointer(24, colourBits)
        }
        return User32.I.CreateIconIndirect(info).also {
            Gdi32.I.DeleteObject(colourBits)
            Gdi32.I.DeleteObject(maskBits)
        }
    }

    internal fun guid(text: String): Memory {
        val hex = text.replace("-", "")
        return Memory(16).apply {
            setInt(0, hex.substring(0, 8).toLong(16).toInt())
            setShort(4, hex.substring(8, 12).toInt(16).toShort())
            setShort(6, hex.substring(12, 16).toInt(16).toShort())
            for (i in 0 until 8) setByte(8L + i, hex.substring(16 + i * 2, 18 + i * 2).toInt(16).toByte())
        }
    }

    interface WindowProc : Callback {
        fun invoke(hWnd: Pointer, message: Int, wParam: Long, lParam: Long): Long
    }

    @Suppress("FunctionName")
    private interface User32 : Library {
        fun RegisterWindowMessageW(name: WString): Int
        fun GetWindowLongPtrW(hWnd: Pointer, index: Int): Pointer?
        fun SetWindowLongPtrW(hWnd: Pointer, index: Int, value: Pointer): Pointer?
        fun CallWindowProcW(previous: Pointer, hWnd: Pointer, message: Int, wParam: Long, lParam: Long): Long
        fun CreateIconIndirect(info: Pointer): Pointer

        companion object {
            val I: User32 by lazy { Native.load("user32", User32::class.java) }
        }
    }

    @Suppress("FunctionName")
    private interface Gdi32 : Library {
        fun CreateBitmap(width: Int, height: Int, planes: Int, bits: Int, data: Pointer): Pointer
        fun DeleteObject(handle: Pointer): Boolean

        companion object {
            val I: Gdi32 by lazy { Native.load("gdi32", Gdi32::class.java) }
        }
    }

    @Suppress("FunctionName")
    internal interface Ole32 : Library {
        fun CoInitializeEx(reserved: Pointer?, model: Int): Int
        fun CoUninitialize()
        fun CoCreateInstance(clsid: Pointer, outer: Pointer?, context: Int, iid: Pointer, out: PointerByReference): Int

        companion object {
            val I: Ole32 by lazy { Native.load("ole32", Ole32::class.java) }
        }
    }
}
