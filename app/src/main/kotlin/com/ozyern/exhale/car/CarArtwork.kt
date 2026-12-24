/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.car

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.ozyern.exhale.ui.utils.resize
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Covers for the car screen, which only loads pictures from content addresses. Every cover has an
 * address of its own, and carries a signature so that the provider only fetches what Exhale offered.
 */
class CarArtworkProvider : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri) = "image/jpeg"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException()
        if (mode != "r") throw FileNotFoundException("Read only")
        val source = CarArtwork.sourceOf(context, uri) ?: throw FileNotFoundException("Unknown cover")
        val file = File(File(context.cacheDir, DIRECTORY).apply { mkdirs() }, "${uri.pathSegments[0]}.jpg")
        if (!file.exists()) fetch(context, source, file)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun fetch(context: Context, source: String, file: File) {
        val request = ImageRequest.Builder(context).data(source).size(SIZE_PX).allowHardware(false).build()
        val image = runBlocking { withTimeoutOrNull(TIMEOUT_MS) { context.imageLoader.execute(request) } }
        val bitmap = (image as? SuccessResult)?.image?.toBitmap() ?: throw FileNotFoundException("Cover unavailable")
        val part = File.createTempFile("cover", ".part", file.parentFile)
        part.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        if (!part.renameTo(file)) part.delete()
        trim(file.parentFile)
    }

    private fun trim(directory: File?) {
        val covers = directory?.listFiles().orEmpty()
        if (covers.size <= MAX_FILES) return
        covers.sortedBy { it.lastModified() }.take(covers.size - MAX_FILES * 3 / 4).forEach { it.delete() }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0

    private companion object {
        const val DIRECTORY = "car_artwork"
        const val SIZE_PX = 512
        const val QUALITY = 90
        const val TIMEOUT_MS = 8_000L
        const val MAX_FILES = 400
    }
}

internal object CarArtwork {
    private const val PREFERENCES = "car_artwork"
    private const val KEY = "key"
    private const val COVER_PX = 512
    private const val FLAGS = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING

    @Volatile
    private var key: ByteArray? = null

    fun uri(context: Context, source: String?): Uri? {
        if (source.isNullOrBlank()) return null
        val sized = source.resize(COVER_PX, COVER_PX)
        return Uri.Builder().scheme("content").authority("${context.packageName}.artwork")
            .appendPath(sign(context, sized))
            .appendPath(Base64.encodeToString(sized.toByteArray(), FLAGS))
            .build()
    }

    fun sourceOf(context: Context, uri: Uri): String? {
        val (signature, encoded) = uri.pathSegments.takeIf { it.size == 2 } ?: return null
        val source = runCatching { String(Base64.decode(encoded, FLAGS)) }.getOrNull() ?: return null
        return source.takeIf { MessageDigest.isEqual(sign(context, it).toByteArray(), signature.toByteArray()) }
    }

    private fun sign(context: Context, source: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key(context), "HmacSHA256")) }
        return mac.doFinal(source.toByteArray()).take(16).joinToString("") { "%02x".format(it) }
    }

    private fun key(context: Context): ByteArray = key ?: synchronized(this) {
        key ?: run {
            val store = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            val known = store.getString(KEY, null)?.let { Base64.decode(it, FLAGS) }
            val made = known ?: ByteArray(32).also {
                SecureRandom().nextBytes(it)
                store.edit().putString(KEY, Base64.encodeToString(it, FLAGS)).apply()
            }
            made.also { key = it }
        }
    }
}
