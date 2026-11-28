/*
 * Exhale Project (2026)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wear

import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.ozyern.exhale.wearlink.WearLink

/**
 * Woken by Play services only when the phone's Settings ask something of the watch: which build is
 * installed, or here is a newer one. Never runs otherwise, so it costs the watch nothing at rest.
 */
class PhoneRequestListener : WearableListenerService() {

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path == WearLink.WATCH_INFO_REQUEST_PATH) SelfUpdate.publishInfo(this)
    }

    override fun onChannelOpened(channel: ChannelClient.Channel) {
        if (channel.path == WearLink.APK_PATH) SelfUpdate.receive(this, channel)
    }

    override fun onInputClosed(channel: ChannelClient.Channel, closeReason: Int, appSpecificErrorCode: Int) {
        if (channel.path == WearLink.APK_PATH) SelfUpdate.onReceived(this, closeReason)
    }
}
