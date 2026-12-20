/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.soundchem

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import com.ozyern.exhale.BuildConfig
import com.ozyern.exhale.R
import com.ozyern.exhale.connect.soundchem.ChemSignedOutException
import com.ozyern.exhale.connect.soundchem.ChemTokens
import com.ozyern.exhale.connect.soundchem.DRIVE_APPDATA_SCOPE
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

private val Request: AuthorizationRequest = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_APPDATA_SCOPE))).build()

/**
 * Access to the listener's Drive folder from Google Play services, which holds the account and renews
 * the access by itself: Exhale keeps no token of its own.
 */
internal object GoogleAccess {
    /** Google knows the app by its name and signature; the id is here to say that a client was made for it. */
    val isConfigured: Boolean get() = BuildConfig.GOOGLE_ANDROID_CLIENT_ID.isNotEmpty()

    @Volatile private var lastToken: String? = null

    fun tokens(context: Context) = ChemTokens { renew ->
        val client = Identity.getAuthorizationClient(context)
        try {
            if (renew) lastToken?.let { Tasks.await(client.clearToken(ClearTokenRequest.builder().setToken(it).build()), 20, TimeUnit.SECONDS) }
            val result = Tasks.await(client.authorize(Request), 30, TimeUnit.SECONDS)
            // It wants to ask the listener something, which only a tap on the card may start.
            if (result.hasResolution()) throw ChemSignedOutException("Google wants a new sign-in")
            result.accessToken?.also { lastToken = it } ?: throw IOException("Google sent no access")
        } catch (e: ExecutionException) {
            throw IOException(e.cause?.message, e)
        } catch (e: TimeoutException) {
            throw IOException("Google Play services didn't answer", e)
        }
    }

    fun signOut(context: Context) {
        val token = lastToken ?: return
        lastToken = null
        runCatching { Tasks.await(Identity.getAuthorizationClient(context).clearToken(ClearTokenRequest.builder().setToken(token).build()), 10, TimeUnit.SECONDS) }
    }
}

/** Starts the sign-in. [onEnd] gets what went wrong in words, or null when it went through. */
@Composable
internal fun rememberGoogleSignIn(onEnd: (String?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val end by rememberUpdatedState(onEnd)

    fun finish(result: AuthorizationResult) {
        if (result.accessToken == null) return end("Google sent no access")
        SoundChemCloud.signedIn()
        end(null)
    }

    fun fail(e: ApiException) = end(if (e.statusCode == CommonStatusCodes.CANCELED) context.getString(R.string.sound_chem_cancelled) else "Google: ${e.message}")

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { answer ->
        try {
            finish(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(answer.data))
        } catch (e: ApiException) {
            fail(e)
        }
    }
    return {
        scope.launch {
            try {
                val result = Identity.getAuthorizationClient(context).authorize(Request).await()
                val question = result.pendingIntent.takeIf { result.hasResolution() }
                if (question != null) consent.launch(IntentSenderRequest.Builder(question.intentSender).build()) else finish(result)
            } catch (e: ApiException) {
                fail(e)
            }
        }
    }
}
