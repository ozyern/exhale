/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.soundchem

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.ozyern.exhale.BuildConfig
import com.ozyern.exhale.R
import com.ozyern.exhale.connect.soundchem.ChemTokens
import com.ozyern.exhale.connect.soundchem.ChemVault
import com.ozyern.exhale.connect.soundchem.GoogleSignIn
import com.ozyern.exhale.connect.soundchem.LoopbackRedirect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Access to the listener's Drive folder by way of their browser, for phones without Google Play services. */
internal object GoogleAccess {
    val isConfigured: Boolean get() = BuildConfig.GOOGLE_DESKTOP_CLIENT_ID.isNotEmpty()

    private var made: GoogleSignIn? = null

    /** The "Desktop app" client: Google takes no browser redirect back to the app from an "Android" one. */
    @Synchronized
    fun google(context: Context): GoogleSignIn = made ?: GoogleSignIn(
        SoundChemCloud.http,
        KeystoreVault(File(context.filesDir, "sound-chem/google.bin")),
        BuildConfig.GOOGLE_DESKTOP_CLIENT_ID,
        BuildConfig.GOOGLE_DESKTOP_CLIENT_SECRET,
    ).also { made = it }

    fun tokens(context: Context) = ChemTokens { renew -> google(context).accessToken(renew) }

    fun signOut(context: Context) = google(context).signOut()
}

/** Starts the sign-in. [onEnd] gets what went wrong in words, or null when it went through. */
@Composable
internal fun rememberGoogleSignIn(onEnd: (String?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val end by rememberUpdatedState(onEnd)
    var waiting by remember { mutableStateOf<LoopbackRedirect?>(null) }
    DisposableEffect(Unit) { onDispose { waiting?.close() } }
    return {
        // Asked again, as after the browser was closed without an answer: the first try is given up.
        waiting?.close()
        scope.launch {
            var mine: LoopbackRedirect? = null
            try {
                val redirect = withContext(Dispatchers.IO) { LoopbackRedirect() }
                mine = redirect
                waiting = redirect
                val google = GoogleAccess.google(context)
                val request = withContext(Dispatchers.IO) { google.begin(redirect.uri) }
                context.startActivity(Intent(Intent.ACTION_VIEW, request.url.toUri()))
                withContext(Dispatchers.IO) { google.finish(request, redirect.await()) }
                SoundChemCloud.signedIn()
                end(null)
            } catch (_: ActivityNotFoundException) {
                end(context.getString(R.string.sound_chem_no_browser))
            } catch (e: IOException) {
                if (waiting === mine) end(e.message)
            } finally {
                mine?.close()
                if (waiting === mine) waiting = null
            }
        }
    }
}

/** A file sealed with a key that never leaves this phone's Keystore. */
private class KeystoreVault(private val file: File) : ChemVault {
    private val key: SecretKey by lazy {
        val store = KeyStore.getInstance(Provider).apply { load(null) }
        store.getKey(Alias, null) as? SecretKey ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, Provider).run {
            init(
                KeyGenParameterSpec.Builder(Alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    override fun load(): ByteArray? {
        if (!file.isFile) return null
        val bytes = file.readBytes()
        return Cipher.getInstance(Scheme).run {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, NonceSize))
            doFinal(bytes, NonceSize, bytes.size - NonceSize)
        }
    }

    override fun save(secret: ByteArray?) {
        if (secret == null) {
            file.delete()
            return
        }
        val cipher = Cipher.getInstance(Scheme).apply { init(Cipher.ENCRYPT_MODE, key) }
        val sealed = cipher.iv + cipher.doFinal(secret)
        file.parentFile?.mkdirs()
        file.writeBytes(sealed)
    }

    private companion object {
        const val Provider = "AndroidKeyStore"
        const val Alias = "exhale_sound_chem"
        const val Scheme = "AES/GCM/NoPadding"
        const val NonceSize = 12
    }
}
