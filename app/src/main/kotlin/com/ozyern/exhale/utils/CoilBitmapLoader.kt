/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import coil3.imageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.future
import java.io.IOException

class CoilBitmapLoader(
    private val context: Context,
    private val scope: CoroutineScope,
) : BitmapLoader {
    
    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        scope.future(Dispatchers.IO) {
            BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IOException("Artwork bytes could not be decoded")
        }

    /**
     * The cover for exactly [uri], or a failure. A blank picture handed back in its place would be kept by
     * the system as this song's artwork; without one it falls back to the app's own icon.
     */
    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        scope.future(Dispatchers.IO) {
            val request = ImageRequest.Builder(context)
                .data(uri)
                .size(SIZE_PX)
                .allowHardware(false)
                .build()
            when (val result = context.imageLoader.execute(request)) {
                is ErrorResult -> throw IOException("Artwork unavailable", result.throwable)
                // A copy: the system may recycle what it is given, and the original stays in the image cache.
                is SuccessResult -> result.image.toBitmap().copy(Bitmap.Config.ARGB_8888, false)
                    ?: throw IOException("Artwork could not be copied")
            }
        }

    private companion object {
        /** What the lock screen draws at; a larger one only slows the hand-over to the system. */
        const val SIZE_PX = 720
    }
}
