/*
 * Exhale Project (2026)
 * Licensed Under GPL-3.0 | see git history for contributors
 * Includes GPL-3.0 code from a third-party project; see NOTICE.
 */

package com.ozyern.exhale.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.ozyern.exhale.wearlink.WearLink
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * What the phone's "Exhale for Wear OS" settings need from the watch: which build is installed,
 * and a way to put a newer one on without a computer.
 *
 * The phone carries the watch APK built with it and sends it over a Wearable channel; this hands it
 * to the platform installer. The first update after an ADB install needs the wearer's yes (Exhale is
 * not yet the installer of record), and a background app may not open that prompt, so it waits for
 * the app to be on screen and is offered as a notification as well.
 */
object SelfUpdate {
    private const val TAG = "ExhaleWear"
    private const val CHANNEL = "updates"
    private const val NOTIFICATION_ID = 2

    /** The installer's prompt, waiting for the app to be on screen to show it. */
    val pendingConfirm = MutableStateFlow<Intent?>(null)

    /** Answers the phone's info request. Blocking: runs on the listener's thread. */
    fun publishInfo(context: Context) {
        val app = context.applicationContext
        val info = runCatching { app.packageManager.getPackageInfo(app.packageName, 0) }.getOrNull() ?: return
        val keys = WearLink.Keys
        val request = PutDataMapRequest.create(WearLink.WATCH_INFO_PATH).apply {
            dataMap.putLong(keys.VERSION_CODE, info.longVersionCode)
            dataMap.putString(keys.VERSION_NAME, info.versionName.orEmpty())
            dataMap.putString(keys.APK_SHA256, apkHash(app, info.lastUpdateTime))
            // Always a change, so asking twice still answers.
            dataMap.putLong(keys.ANSWERED_AT_MS, System.currentTimeMillis())
        }
        runCatching {
            Tasks.await(Wearable.getDataClient(app).putDataItem(request.asPutDataRequest().setUrgent()), 10, TimeUnit.SECONDS)
        }.onFailure { Log.w(TAG, "could not answer the phone", it) }
    }

    /** SHA-256 of the installed APK, worked out once per install. */
    private fun apkHash(context: Context, installedAt: Long): String {
        val prefs = context.getSharedPreferences("self_update", Context.MODE_PRIVATE)
        if (prefs.getLong("hashed_at", -1) == installedAt) prefs.getString("hash", null)?.let { return it }
        val digest = MessageDigest.getInstance("SHA-256")
        File(context.applicationInfo.sourceDir).inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        prefs.edit().putLong("hashed_at", installedAt).putString("hash", hash).apply()
        return hash
    }

    private fun incoming(context: Context) = File(context.cacheDir, "update/Exhale.apk")

    /**
     * A newer APK arriving. Play services is handed the file to fill rather than this process
     * reading the stream: a watch freezes a background app seconds after waking it, sooner than a
     * few megabytes cross Bluetooth. Play services says when it is done ([onReceived]).
     */
    fun receive(context: Context, channel: ChannelClient.Channel) {
        val app = context.applicationContext
        val file = incoming(app).apply {
            parentFile?.mkdirs()
            delete()
        }
        runCatching {
            Tasks.await(Wearable.getChannelClient(app).receiveFile(channel, Uri.fromFile(file), false), 30, TimeUnit.SECONDS)
        }.onFailure { Log.w(TAG, "could not start receiving the update", it) }
    }

    /** The transfer [receive] started has ended: a complete file goes to the installer. */
    fun onReceived(context: Context, closeReason: Int) {
        val app = context.applicationContext
        val file = incoming(app)
        if (closeReason != ChannelClient.ChannelCallback.CLOSE_REASON_NORMAL || !file.exists()) {
            Log.w(TAG, "update transfer ended early ($closeReason)")
            file.delete()
            return
        }
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            // Silent when allowed: once Exhale is its own installer of record.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        var sessionId = -1
        try {
            sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out, 64 * 1024) }
                    session.fsync(out)
                }
                val result = PendingIntent.getBroadcast(
                    app,
                    sessionId,
                    Intent(app, InstallResultReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(result.intentSender)
            }
        } catch (error: Exception) {
            Log.w(TAG, "could not install the update", error)
            if (sessionId >= 0) runCatching { installer.abandonSession(sessionId) }
        } finally {
            file.delete()
        }
    }

    /** The installer needs the wearer's yes: held for the app, and offered as a notification too. */
    internal fun askToConfirm(context: Context, confirm: Intent) {
        pendingConfirm.value = confirm
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.update_channel), NotificationManager.IMPORTANCE_HIGH),
        )
        val tap = PendingIntent.getActivity(
            context,
            0,
            Intent(confirm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.exhale_notification)
            .setContentTitle(context.getString(R.string.update_ready))
            .setContentText(context.getString(R.string.update_tap))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    internal fun done(context: Context) {
        pendingConfirm.value = null
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}

/** The installer's answer for a [SelfUpdate] session. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                confirm?.let { SelfUpdate.askToConfirm(context, it) }
            }
            PackageInstaller.STATUS_SUCCESS -> SelfUpdate.done(context)
            else -> Log.w("ExhaleWear", "update failed: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        }
    }
}
