package com.ozyern.exhale.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.BitPerfectKey
import com.ozyern.exhale.constants.BitPerfectModeKey
import com.ozyern.exhale.constants.ConvertForLimitedDacKey
import com.ozyern.exhale.constants.PreferUsbDacKey
import com.ozyern.exhale.constants.UsbAllowFixedVolumeKey
import com.ozyern.exhale.playback.audio.bitperfect.BitPerfectMode
import com.ozyern.exhale.playback.audio.bitperfect.BitPerfectOutput
import com.ozyern.exhale.playback.audio.bitperfect.BitPerfectSettings
import com.ozyern.exhale.ui.component.IosSettingsGroup
import com.ozyern.exhale.ui.component.IosSettingsItem
import com.ozyern.exhale.ui.ios.compat.AlertDialog
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Slider
import com.ozyern.exhale.ui.ios.compat.Switch
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.compat.TextButton
import com.ozyern.exhale.utils.rememberPreference
import java.util.Locale

/** Where a lossless track goes when it should reach the DAC exactly as it was recorded. */
@Composable
fun BitPerfectScreen(navController: NavController) {
    val (storedMode, onModeChange) = rememberPreference(BitPerfectModeKey, "")
    val (bypass, onBypassChange) = rememberPreference(BitPerfectKey, false)
    val (preferUsb, onPreferUsbChange) = rememberPreference(PreferUsbDacKey, false)
    val (fixedVolume, onFixedVolumeChange) = rememberPreference(UsbAllowFixedVolumeKey, false)
    val (convert, onConvertChange) = rememberPreference(ConvertForLimitedDacKey, false)
    val mode = BitPerfectSettings.modeOf(storedMode, bypass)
    val status by BitPerfectOutput.status.collectAsStateWithLifecycle()
    val ready by BitPerfectOutput.ready.collectAsStateWithLifecycle()
    val dacVolume by BitPerfectOutput.hardwareVolume.collectAsStateWithLifecycle()
    var confirming by rememberSaveable { mutableStateOf<BitPerfectMode?>(null) }
    var confirmingFixedVolume by rememberSaveable { mutableStateOf(false) }

    confirming?.let { wanted ->
        Confirmation(
            title = stringResource(R.string.bit_perfect_confirm_title),
            message = stringResource(R.string.bit_perfect_confirm_message),
            onDismiss = { confirming = null },
        ) { onModeChange(wanted.name) }
    }
    if (confirmingFixedVolume) {
        Confirmation(
            title = stringResource(R.string.usb_allow_fixed_volume_confirm_title),
            message = stringResource(R.string.usb_allow_fixed_volume_confirm_message),
            onDismiss = { confirmingFixedVolume = false },
        ) { onFixedVolumeChange(true) }
    }

    SettingsLazyPage(
        navController = navController,
        title = stringResource(R.string.bit_perfect_output),
        horizontalPadding = 16.dp,
    ) {
        item(key = "bit_perfect_content") {
            Column {
                IosSettingsGroup(
                    title = stringResource(R.string.bit_perfect_send_to),
                    items = BitPerfectMode.entries.map { option ->
                        val supported = option.isSupported
                        IosSettingsItem(
                            title = { Text(option.label()) },
                            description = { Text(option.description()) },
                            enabled = supported,
                            trailingContent = { if (option == mode) SettingsCheckMark() else Spacer(Modifier.size(24.dp)) },
                            onClick = {
                                if (option != mode) {
                                    if (option == BitPerfectMode.OFF) onModeChange(option.name) else confirming = option
                                }
                            }.takeIf { supported },
                        )
                    },
                )
                SettingsFootnote(stringResource(R.string.bit_perfect_sheet_warning))

                if (mode != BitPerfectMode.OFF) {
                    Spacer(Modifier.height(8.dp))
                    IosSettingsGroup(
                        title = stringResource(R.string.bit_perfect_now),
                        items = buildList {
                            add(
                                IosSettingsItem(
                                    icon = painterResource(R.drawable.graphic_eq),
                                    title = { Text(status.driver ?: stringResource(if (ready) R.string.bit_perfect_ready else R.string.bit_perfect_no_device)) },
                                    description = { Text(status.summary()) },
                                ),
                            )
                            dacVolume?.takeIf { it.available && it.maxDb > it.minDb }?.let { volume ->
                                add(
                                    IosSettingsItem(
                                        title = { Text(stringResource(R.string.dac_volume) + " · " + String.format(Locale.US, "%.1f dB", volume.currentDb)) },
                                        description = {
                                            Column {
                                                Text(stringResource(R.string.dac_volume_subtitle))
                                                Slider(
                                                    value = volume.currentDb.toFloat().coerceIn(volume.minDb.toFloat(), volume.maxDb.toFloat()),
                                                    onValueChange = { BitPerfectOutput.setHardwareVolume(it.toDouble()) },
                                                    valueRange = volume.minDb.toFloat()..volume.maxDb.toFloat(),
                                                )
                                            }
                                        },
                                    ),
                                )
                            }
                        },
                    )
                    Spacer(Modifier.height(16.dp))
                    IosSettingsGroup(
                        items = buildList {
                            add(
                                IosSettingsItem(
                                    title = { Text(stringResource(R.string.convert_for_limited_dac)) },
                                    description = { Text(stringResource(R.string.convert_for_limited_dac_subtitle)) },
                                    trailingContent = { Switch(checked = convert, onCheckedChange = onConvertChange) },
                                    onClick = { onConvertChange(!convert) },
                                ),
                            )
                            if (mode == BitPerfectMode.USB_DIRECT) {
                                val toggle = { on: Boolean -> if (on) confirmingFixedVolume = true else onFixedVolumeChange(false) }
                                add(
                                    IosSettingsItem(
                                        title = { Text(stringResource(R.string.usb_allow_fixed_volume)) },
                                        description = { Text(stringResource(R.string.usb_allow_fixed_volume_subtitle)) },
                                        trailingContent = { Switch(checked = fixedVolume, onCheckedChange = toggle) },
                                        onClick = { toggle(!fixedVolume) },
                                    ),
                                )
                            }
                        },
                    )
                }

                Spacer(Modifier.height(16.dp))
                IosSettingsGroup(
                    items = listOf(
                        IosSettingsItem(
                            title = { Text(stringResource(R.string.prefer_usb_dac)) },
                            description = { Text(stringResource(R.string.prefer_usb_dac_subtitle)) },
                            trailingContent = { Switch(checked = preferUsb, onCheckedChange = onPreferUsbChange) },
                            onClick = { onPreferUsbChange(!preferUsb) },
                        ),
                        IosSettingsItem(
                            title = { Text(stringResource(R.string.audio_bit_perfect)) },
                            description = { Text(stringResource(R.string.audio_bit_perfect_description)) },
                            trailingContent = { Switch(checked = bypass, onCheckedChange = onBypassChange) },
                            onClick = { onBypassChange(!bypass) },
                        ),
                    ),
                )
                if (ready) SettingsFootnote(stringResource(R.string.bit_perfect_bypassed_footer))
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun Confirmation(title: String, message: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) { Text(stringResource(R.string.turn_on)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
internal fun BitPerfectMode.label(): String = stringResource(
    when (this) {
        BitPerfectMode.OFF -> R.string.bit_perfect_mode_off
        BitPerfectMode.USB_DIRECT -> R.string.bit_perfect_mode_usb_direct
        BitPerfectMode.DAP_EXCLUSIVE -> R.string.bit_perfect_mode_dap_exclusive
        BitPerfectMode.USB_ANDROID -> R.string.bit_perfect_mode_usb_android
    },
)

@Composable
private fun BitPerfectMode.description(): String = stringResource(
    when (this) {
        BitPerfectMode.OFF -> R.string.bit_perfect_mode_off_subtitle
        BitPerfectMode.USB_DIRECT -> R.string.bit_perfect_mode_usb_direct_subtitle
        BitPerfectMode.DAP_EXCLUSIVE -> R.string.bit_perfect_mode_dap_exclusive_subtitle
        BitPerfectMode.USB_ANDROID ->
            if (isSupported) R.string.bit_perfect_mode_usb_android_subtitle else R.string.bit_perfect_requires_android_14
    },
)

/** What the output is doing now, which can differ from what was asked of it. */
@Composable
private fun BitPerfectOutput.Status.summary(): String {
    val device = deviceName.orEmpty()
    val rate = String.format(Locale.US, "%.1f", sampleRateHz / 1000.0)
    return when {
        active && dacLimited -> stringResource(R.string.bit_perfect_status_dac_limited, device, rate, outputBits)
        active && !exact -> stringResource(R.string.bit_perfect_status_inexact, device)
        active -> stringResource(R.string.bit_perfect_status_active, device, rate, outputBits)
        fallbackReason != null -> stringResource(R.string.bit_perfect_status_unavailable, fallbackReason)
        else -> stringResource(R.string.bit_perfect_status_waiting)
    }
}

@Composable
internal fun SettingsFootnote(text: String) {
    Text(
        text = text,
        color = AppTheme.colorScheme.onSurfaceVariant,
        style = AppTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
