/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.car

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import java.security.MessageDigest

/** Decides which apps may browse the library through the exported service. */
@OptIn(UnstableApi::class)
internal object CarCallers {
    private const val PROJECTION = "com.google.android.projection.gearhead"

    /** Not always preinstalled, so known by the certificates they are published with. */
    private val COMPANIONS = setOf(
        PROJECTION,
        "com.google.android.googlequicksearchbox",
        "com.google.android.apps.googleassistant",
        "com.google.android.carassistant",
        "com.google.android.wearable.app",
        "com.google.android.apps.automotive.templates.host",
    )
    private val CERTIFICATES = setOf(
        "fdb00c43dbde8b51cb312aa81d3b5fa17713adb94b28f598d77f8eb89daceedf",
        "70811a3eacfd2e83e18da9bfede52df16ce91f2e69a44d21f18ab66991130771",
        "1975b2f17177bc89a5dff31f9e64a6cae281a53dc1d1d59b1d147fe1c82afa00",
        "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83",
    )

    fun isCar(controller: MediaSession.ControllerInfo) = controller.packageName == PROJECTION

    /**
     * Anyone may play, pause and skip: phone makers' game bars and control panels are often hidden from
     * other apps, so they cannot be recognised, and turning them away leaves their buttons dead.
     * Only [isTrusted] callers may read the library; the rest see its empty root, without which a
     * panel that connects as a media browser is refused the session altogether.
     */
    fun sessionCommands(trusted: Boolean, granted: SessionCommands): SessionCommands =
        if (trusted) granted
        else MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
            .add(SessionCommand.COMMAND_CODE_LIBRARY_GET_LIBRARY_ROOT)
            .build()

    fun isTrusted(context: Context, controller: MediaSession.ControllerInfo): Boolean =
        controller.isTrusted ||
            // Before Android 9 a controller cannot be named, but it had to be handed the session's token.
            controller.packageName == MediaSession.ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME ||
            isTrusted(context, controller.packageName, controller.uid)

    fun isTrusted(context: Context, packageName: String, uid: Int): Boolean {
        if (uid == Process.myUid() || uid == Process.SYSTEM_UID || packageName == context.packageName) return true
        val packages = context.packageManager
        val app = try {
            packages.getApplicationInfo(packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return false
        }
        if (uid >= 0 && app.uid != uid) return false
        if (app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) return true
        return packageName in COMPANIONS && certificates(packages, packageName).any { it in CERTIFICATES }
    }

    @Suppress("DEPRECATION")
    private fun certificates(packages: PackageManager, packageName: String): List<String> = runCatching {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packages.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        } else {
            packages.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures
        }
        signatures.orEmpty().map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }.getOrDefault(emptyList())
}
