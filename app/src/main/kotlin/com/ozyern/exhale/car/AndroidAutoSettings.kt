/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.car

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings

/** The way to Android Auto's own settings, the only place where Exhale can be allowed on the car screen. */
internal object AndroidAutoSettings {
    fun isAvailable(context: Context): Boolean = try {
        context.packageManager.getApplicationInfo(CarCallers.PROJECTION, 0).enabled
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Falls back to the app info page, whose "Additional settings in the app" leads to the same screen. */
    fun open(context: Context): Boolean =
        context.tryStart(Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(CarCallers.PROJECTION)) ||
            context.tryStart(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", CarCallers.PROJECTION, null)),
            )

    fun openStore(context: Context): Boolean =
        context.tryStart(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${CarCallers.PROJECTION}"))) ||
            context.tryStart(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${CarCallers.PROJECTION}")),
            )

    private fun Context.tryStart(intent: Intent): Boolean = try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
