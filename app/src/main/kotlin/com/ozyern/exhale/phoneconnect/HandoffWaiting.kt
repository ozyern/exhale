/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.phoneconnect

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ozyern.exhale.MainActivity
import com.ozyern.exhale.R
import com.ozyern.exhale.connect.ConnectMessage
import com.ozyern.exhale.playback.MusicService

/**
 * A song the PC handed over while this phone's player was not running. It is kept until the
 * player comes up, which is asked for at once; where Android will not let a background app start
 * playing, a notification does it on the wearer's tap.
 */
internal object HandoffWaiting {
    private const val CHANNEL_ID = "exhale_connect_handoff"
    private const val NOTIFICATION_ID = 0x45C0
    /** A handoff older than this is not played when the player finally comes up: it was missed. */
    private const val KEEP_MS = 10 * 60_000L

    @Volatile private var waiting: Pair<ConnectMessage.Handoff, Long>? = null

    /** Keeps [handoff] and asks for the player; [PhoneConnect.attach] plays it when it arrives. */
    fun hold(context: Context, handoff: ConnectMessage.Handoff, fromName: String?) {
        waiting = handoff to System.currentTimeMillis()
        // A plain start, never a foreground one: a foreground start the service does not answer
        // with a notification of its own within seconds takes the app down. In the background
        // Android refuses it outright, and the notification below is the way in: a tap opens the
        // app, which starts the player, which plays this.
        val started = runCatching { context.startService(Intent(context, MusicService::class.java)) }
            .getOrNull() != null
        if (!started) notify(context, handoff, fromName)
    }

    /** The handoff to play now that the player is up, if one is waiting and still fresh. */
    fun take(context: Context): ConnectMessage.Handoff? {
        val (handoff, at) = waiting ?: return null
        waiting = null
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
        return handoff.takeIf { System.currentTimeMillis() - at < KEEP_MS }
    }

    private fun notify(context: Context, handoff: ConnectMessage.Handoff, fromName: String?) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Songs from your PC", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "A song handed over from Exhale for Windows, waiting to play on this phone"
                },
            )
        }
        val song = handoff.queue.getOrNull(handoff.index) ?: handoff.queue.firstOrNull()
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.exhale_notification)
            .setContentTitle("Continue on this phone")
            .setContentText(listOfNotNull(song?.title, fromName?.let { "from $it" }).joinToString(" · "))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setTimeoutAfter(KEEP_MS)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }
}
