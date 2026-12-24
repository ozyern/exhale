/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Function
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Compiled shaders, kept between launches.
 *
 * Skia writes a small program for every kind of thing it draws and, on Direct3D, has Windows compile it
 * from source the first time it's needed in each run, with nowhere to keep the result. That was over a
 * second of every launch, and the hitch the first time a page, a menu or the player opened. The result
 * doesn't depend on the graphics chip, only on the source, so here it is looked up by the source first:
 * in the set that ships with the app, then in what this PC has added since.
 *
 * Skia finds the compiler by name while running, so the one change is what that name leads to, inside
 * this process only. Anything unexpected, at any step, and Skia gets Windows' own compiler as before.
 */
object ShaderCache {
    private val known = ConcurrentHashMap<Key, ByteArray>()
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "exhale-shaders").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val file = File(System.getenv("LOCALAPPDATA")?.let(::File) ?: File(System.getProperty("user.home")), "Exhale/shaders.bin")

    /** Held for good: Skia keeps the address, and a collected callback would take the process down. */
    private var compile: Compile? = null
    private var lookup: Lookup? = null

    private data class Key(val a: Long, val b: Long)

    private fun interface Compile : Callback {
        fun invoke(
            source: Pointer?, length: Long, name: Pointer?, defines: Pointer?, include: Pointer?, entry: Pointer?,
            target: Pointer?, flags: Int, effectFlags: Int, code: Pointer?, errors: Pointer?,
        ): Int
    }

    private fun interface Lookup : Callback {
        fun invoke(module: Pointer?, name: Pointer?): Pointer?
    }

    /** Right after Skia's library has loaded and before it draws. */
    fun install() {
        if (System.getProperty("skiko.renderApi") != "DIRECT3D" || Native.POINTER_SIZE != 8) return
        System.getProperty("compose.application.resources.dir")?.let { read(File(it, "shaders.bin")) }
        // Skia changed how it writes its programs often enough that old ones pile up; start over then.
        if (file.length() > MaxBytes) file.delete()
        read(file)

        val compiler = NativeLibrary.getInstance("d3dcompiler_47")
        val original = compiler.getFunction("D3DCompile")
        val makeBlob = compiler.getFunction("D3DCreateBlob")
        val replacement = Compile { source, length, name, defines, include, entry, target, flags, effectFlags, code, errors ->
            fun ask() = original.invokeInt(arrayOf(source, length, name, defines, include, entry, target, flags, effectFlags, code, errors))
            // A program that pulls in others isn't decided by its own text alone.
            if (source == null || code == null || defines != null || include != null || length !in 1..MaxSource) return@Compile ask()
            val key = runCatching { key(source.getByteArray(0, length.toInt()), entry, target, flags, effectFlags) }.getOrNull() ?: return@Compile ask()
            known[key]?.let { saved ->
                val blob = PointerByReference()
                if (makeBlob.invokeInt(arrayOf(saved.size.toLong(), blob)) >= 0) {
                    blob.value.method(GetBufferPointer).invokePointer(arrayOf(blob.value)).write(0, saved, 0, saved.size)
                    errors?.setPointer(0, null)
                    code.setPointer(0, blob.value)
                    return@Compile 0
                }
            }
            val result = ask()
            if (result >= 0) runCatching {
                val blob = code.getPointer(0)
                val size = blob.method(GetBufferSize).invokeLong(arrayOf(blob))
                keep(key, blob.method(GetBufferPointer).invokePointer(arrayOf(blob)).getByteArray(0, size.toInt()))
            }
            result
        }
        compile = replacement
        val address = CallbackReference.getFunctionPointer(replacement)

        val kernel = NativeLibrary.getInstance("kernel32")
        val skia = kernel.getFunction("GetModuleHandleW").invokePointer(arrayOf(com.sun.jna.WString("skiko-windows-x64.dll"))) ?: return
        val slot = importSlot(skia, "KERNEL32.dll", "GetProcAddress") ?: return
        val realLookup = Function.getFunction(slot.getPointer(0))
        val asked = Lookup { module, name ->
            // Below 64K it isn't a name but a number.
            val isCompile = name != null && Pointer.nativeValue(name) > 0xFFFF && name.getString(0) == "D3DCompile"
            if (isCompile) address else realLookup.invokePointer(arrayOf(module, name))
        }
        lookup = asked
        val before = IntByReference()
        val protect = kernel.getFunction("VirtualProtect")
        if (protect.invokeInt(arrayOf(slot, 8L, ReadWrite, before)) == 0) return
        slot.setPointer(0, CallbackReference.getFunctionPointer(asked))
        protect.invokeInt(arrayOf(slot, 8L, before.value, before))
    }

    /** Where [module] keeps the address of [name] from [library]: its own import table, as Windows filled it in. */
    private fun importSlot(module: Pointer, library: String, name: String): Pointer? {
        val header = module.getInt(0x3C).toLong()
        if (module.getInt(header) != 0x4550) return null
        var entry = module.getInt(header + 24 + 112 + 8).toLong()
        while (module.getInt(entry + 12) != 0) {
            if (module.getString(module.getInt(entry + 12).toLong()).equals(library, ignoreCase = true)) {
                val names = module.getInt(entry).toLong()
                val addresses = module.getInt(entry + 16).toLong()
                var i = 0L
                while (true) {
                    val at = module.getLong(names + i * 8)
                    if (at == 0L) break
                    if (at > 0 && module.getString(at + 2) == name) return module.share(addresses + i * 8)
                    i++
                }
            }
            entry += 20
        }
        return null
    }

    private fun key(source: ByteArray, entry: Pointer?, target: Pointer?, flags: Int, effectFlags: Int): Key {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(source)
        digest.update("\u0000${entry?.getString(0)}\u0000${target?.getString(0)}\u0000$flags\u0000$effectFlags".toByteArray())
        return ByteBuffer.wrap(digest.digest()).let { Key(it.long, it.long) }
    }

    /** A compiled shader says so itself: its mark, and its own length. */
    private fun whole(bytes: ByteArray): Boolean =
        bytes.size > 32 && bytes[0] == 'D'.code.toByte() && bytes[1] == 'X'.code.toByte() && bytes[2] == 'B'.code.toByte() && bytes[3] == 'C'.code.toByte() &&
            ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(24) == bytes.size

    private fun keep(key: Key, bytes: ByteArray) {
        if (!whole(bytes) || known.putIfAbsent(key, bytes) != null) return
        writer.execute {
            runCatching {
                // One append, so a launch that ends partway leaves at most a torn last entry, which read() drops.
                val record = ByteArrayOutputStream(bytes.size + 20)
                DataOutputStream(record).apply { writeLong(key.a); writeLong(key.b); writeInt(bytes.size); write(bytes) }
                file.parentFile.mkdirs()
                java.io.FileOutputStream(file, true).use { it.write(record.toByteArray()) }
            }
        }
    }

    private fun read(from: File) {
        if (!from.isFile) return
        var good = 0L
        runCatching {
            DataInputStream(from.inputStream().buffered(1 shl 16)).use { input ->
                while (true) {
                    val key = Key(input.readLong(), input.readLong())
                    val size = input.readInt()
                    if (size !in 33..MaxSource) break
                    val bytes = ByteArray(size).also(input::readFully)
                    if (!whole(bytes)) break
                    known[key] = bytes
                    good += 20 + size
                }
            }
        }
        // Cut a damaged tail off, or everything added after it would be unreadable.
        if (from == file && good < from.length()) runCatching { java.io.RandomAccessFile(from, "rw").use { it.setLength(good) } }
    }

    private fun Pointer.method(index: Int): Function = Function.getFunction(getPointer(0).getPointer(index * 8L))

    private const val GetBufferPointer = 3
    private const val GetBufferSize = 4
    private const val ReadWrite = 4
    private const val MaxSource = 4 * 1024 * 1024
    private const val MaxBytes = 24L * 1024 * 1024
}
