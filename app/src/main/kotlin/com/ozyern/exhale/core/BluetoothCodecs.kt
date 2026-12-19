/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 *
 * Reading the negotiated codec is adapted from BitChord's BluetoothAudioTracker (Apache-2.0).
 */

package com.ozyern.exhale.core

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** The codec the headphones are on and the ones they could be on, as Android names them. */
data class BluetoothCodecs(val current: String, val selectable: List<String>) {

    /** A high-resolution codec on offer while a basic one is in use, or null when nothing is lost. */
    val better: String?
        get() = if (rank(current) > 0) null else selectable.filter { rank(it) > 0 }.maxByOrNull(::rank)

    private fun rank(name: String): Int {
        val codec = name.lowercase()
        return when {
            "lossless" in codec -> 5
            "ldac" in codec -> 4
            "lhdc" in codec -> 3
            "ssc" in codec || "uhq" in codec -> 3
            "adaptive" in codec -> 2
            "aptx hd" in codec || "aptx-hd" in codec -> 1
            else -> 0
        }
    }
}

object BluetoothCodecStatus {
    private const val ACTION_CHANGED = "android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED"

    /**
     * Follows the connected headphones' codec, null while there are none or the phone won't say: some
     * keep it to the system, and then nothing is guessed.
     */
    fun watch(context: Context): Flow<BluetoothCodecs?> = callbackFlow {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (!allowed || adapter == null) {
            trySend(null)
            awaitClose {}
            return@callbackFlow
        }
        var a2dp: BluetoothA2dp? = null
        fun refresh() {
            trySend(a2dp?.let(::read))
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }
        val filter = IntentFilter(ACTION_CHANGED).apply { addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                a2dp = proxy as? BluetoothA2dp
                refresh()
            }

            override fun onServiceDisconnected(profile: Int) {
                a2dp = null
                refresh()
            }
        }
        adapter.getProfileProxy(context, listener, BluetoothProfile.A2DP)
        awaitClose {
            context.unregisterReceiver(receiver)
            a2dp?.let { adapter.closeProfileProxy(BluetoothProfile.A2DP, it) }
        }
    }

    // Public from Android 13 on, and the same methods under the hood before that.
    private fun read(a2dp: BluetoothA2dp): BluetoothCodecs? = runCatching {
        val device = a2dp.connectedDevices.firstOrNull() ?: return null
        val status = a2dp.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java).invoke(a2dp, device) ?: return null
        val current = status.javaClass.getMethod("getCodecConfig").invoke(status) ?: return null
        val selectable = when (val offered = status.javaClass.getMethod("getCodecsSelectableCapabilities").invoke(status)) {
            is Array<*> -> offered.toList()
            is Collection<*> -> offered.toList()
            else -> emptyList()
        }
        BluetoothCodecs(nameOf(current) ?: return null, selectable.mapNotNull { it?.let(::nameOf) }.distinct())
    }.getOrNull()

    private fun nameOf(config: Any): String? {
        fun read(method: String): Any? = runCatching { config.javaClass.getMethod(method).invoke(config) }.getOrNull()
        (read("getCodecName") as? String)?.takeIf { it.isNotBlank() }?.let { return it }
        return when (read("getCodecType") as? Int) {
            0 -> "SBC"
            1 -> "AAC"
            2 -> "aptX"
            3 -> "aptX HD"
            4 -> "LDAC"
            5 -> "LC3"
            6 -> "Opus"
            else -> null
        }
    }

    /** Developer options hold the only codec switch an app may point at; About phone turns them on. */
    fun openCodecSetting(context: Context) {
        val developer = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0
        }.getOrDefault(false)
        val page = if (developer) Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS else Settings.ACTION_DEVICE_INFO_SETTINGS
        runCatching { context.startActivity(Intent(page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
