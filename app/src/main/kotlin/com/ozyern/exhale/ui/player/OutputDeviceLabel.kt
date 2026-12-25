/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.player

import androidx.compose.ui.text.font.FontWeight
import com.ozyern.exhale.ui.player.controls.LocalPlayerChrome
import com.ozyern.exhale.ui.player.controls.PlainFace
import com.ozyern.exhale.ui.player.controls.additiveChrome
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.R
import com.ozyern.exhale.core.AudioDeviceType
import com.ozyern.exhale.playback.PlayerConnection

/**
 * One quiet line naming where the sound is going ("Bluetooth – Buds Pro"), kept live by
 * [rememberActiveAudioOutput]. On a USB DAC playing a Hi-Res stream it adds the stream's
 * resolution, but only when the DAC lists that rate as supported, so a rate Android has to
 * resample is never presented as what reaches the DAC.
 */
@Composable
fun OutputDeviceLabel(
    playerConnection: PlayerConnection,
    color: Color,
    onOpenInAppPicker: () -> Unit,
    modifier: Modifier = Modifier,
    /** The device's name alone, small and in one tone, blended into the page behind it. */
    quiet: Boolean = false,
) {
    val context = LocalContext.current
    val output by rememberActiveAudioOutput()
    val format = rememberLiveAudioFormat(playerConnection)
    val prefix = output?.type?.let { outputPrefix(it) }
    val name = output?.name ?: stringResource(R.string.phone_speaker)
    val usb = output?.type == AudioDeviceType.USB_HEADSET
    val sampleRate = format?.sampleRate?.takeIf { it > 0 }
    val bitDepth = pcmBitDepth(format?.pcmEncoding)
    val dacRates = remember(output, usb) { if (usb) usbOutputSampleRates(context) else null }
    val resolution = if (usb && sampleRate != null && isHiRes(sampleRate, bitDepth) &&
        dacRates != null && (dacRates.isEmpty() || sampleRate in dacRates)
    ) {
        listOfNotNull(bitDepth?.let { "$it-bit" }, formatKhz(sampleRate)).joinToString("/")
    } else null

    val chrome = quiet && LocalPlayerChrome.current
    val label = buildAnnotatedString {
        if (quiet) {
            withStyle(SpanStyle(color = color.copy(alpha = if (chrome) 0.40f else 0.55f))) {
                append(name)
                if (resolution != null) { append(" · "); append(resolution) }
            }
            return@buildAnnotatedString
        }
        if (prefix != null) {
            withStyle(SpanStyle(color = color.copy(alpha = 0.42f))) { append(prefix); append(" – ") }
        }
        withStyle(SpanStyle(color = color.copy(alpha = 0.68f))) { append(name) }
        if (resolution != null) {
            withStyle(SpanStyle(color = color.copy(alpha = 0.42f))) { append(" · "); append(resolution) }
        }
    }
    val description = stringResource(R.string.output_device_label, label.text)
    Text(
        text = label,
        fontFamily = if (quiet) PlainFace else null,
        fontSize = if (quiet) 11.sp else 12.sp,
        fontWeight = if (quiet) FontWeight.Medium else null,
        lineHeight = 16.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = modifier
            .semantics { contentDescription = description }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
            ) {
                if (!openSystemOutputSwitcher(context)) onOpenInAppPicker()
            }
            .padding(vertical = 2.dp)
            .additiveChrome(chrome),
    )
}

@Composable
private fun outputPrefix(type: AudioDeviceType): String? = when (type) {
    AudioDeviceType.USB_HEADSET -> stringResource(R.string.output_prefix_usb)
    AudioDeviceType.BLUETOOTH -> stringResource(R.string.output_prefix_bluetooth)
    AudioDeviceType.HDMI -> stringResource(R.string.output_prefix_hdmi)
    // The wired name already says "Wired headphones"; a speaker needs no prefix either.
    AudioDeviceType.WIRED_HEADPHONES,
    AudioDeviceType.PHONE_SPEAKER,
    AudioDeviceType.EXTERNAL_SPEAKER -> null
}

/** Rates the connected USB output accepts; empty means it takes any rate. */
private fun usbOutputSampleRates(context: Context): Set<Int>? {
    val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val device = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
        it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
    } ?: return null
    return device.sampleRates.toSet()
}

/**
 * The system's own output picker: the media output switcher on Android 14+, the media output
 * panel on 11–13. False where neither exists, so the caller can show Exhale's picker instead.
 */
internal fun openSystemOutputSwitcher(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        if (MediaRouter2.getInstance(context).showSystemOutputSwitcher()) return true
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val panel = Intent("com.android.settings.panel.action.MEDIA_OUTPUT")
            .putExtra("com.android.settings.panel.extra.PACKAGE_NAME", context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(panel)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
    return false
}

