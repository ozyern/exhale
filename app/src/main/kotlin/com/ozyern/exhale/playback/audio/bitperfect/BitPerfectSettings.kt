package com.ozyern.exhale.playback.audio.bitperfect

import android.os.Build
import androidx.datastore.preferences.core.Preferences
import com.ozyern.exhale.constants.BitPerfectKey
import com.ozyern.exhale.constants.BitPerfectModeKey
import com.ozyern.exhale.constants.ConvertForLimitedDacKey
import com.ozyern.exhale.constants.PreferUsbDacKey
import com.ozyern.exhale.constants.UsbAllowFixedVolumeKey
import kotlinx.coroutines.flow.MutableStateFlow

/** How a lossless track reaches a DAC unmixed. See [BitPerfectOutput]. */
enum class BitPerfectMode {
    OFF,

    /** Exhale's own USB Audio Class driver: any Android version, volume set on the DAC itself. */
    USB_DIRECT,

    /** An AAudio exclusive stream to a built-in DAC, for digital audio players and wired jacks. */
    DAP_EXCLUSIVE,

    /** Android 14's bit-perfect mixer for a USB DAC. */
    USB_ANDROID,
    ;

    val isSupported: Boolean get() = this != USB_ANDROID || Build.VERSION.SDK_INT >= 34
}

/** The stored choices, held in memory because the playback thread asks for them on every format. */
internal object BitPerfectSettings {
    val bitPerfectMode = MutableStateFlow(BitPerfectMode.OFF)
    val preferUsbDac = MutableStateFlow(false)

    /** Direct USB may play to a DAC whose volume can't be set: full scale, after a warning. */
    val usbAllowFixedVolume = MutableStateFlow(false)

    /** A track the DAC can't take is converted to its best format instead of going to the mixer. */
    val convertForLimitedDac = MutableStateFlow(false)

    fun read(preferences: Preferences) {
        bitPerfectMode.value = modeOf(preferences[BitPerfectModeKey], preferences[BitPerfectKey] == true)
        preferUsbDac.value = preferences[PreferUsbDacKey] ?: false
        usbAllowFixedVolume.value = preferences[UsbAllowFixedVolumeKey] ?: false
        convertForLimitedDac.value = preferences[ConvertForLimitedDacKey] ?: false
    }

    /** Before there were modes, the Bit Perfect switch asked Android 14's mixer by itself. */
    internal fun modeOf(stored: String?, legacySwitch: Boolean, sdk: Int = Build.VERSION.SDK_INT): BitPerfectMode =
        BitPerfectMode.entries.firstOrNull { it.name == stored }
            ?: if (legacySwitch && sdk >= 34) BitPerfectMode.USB_ANDROID else BitPerfectMode.OFF
}
