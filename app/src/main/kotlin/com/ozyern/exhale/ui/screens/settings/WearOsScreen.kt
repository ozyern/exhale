/*
 * Exhale Project (2026)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.ui.screens.settings

import com.ozyern.exhale.ui.component.settingsGlyph
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.component.IosSettingsGroup
import com.ozyern.exhale.ui.component.IosSettingsItem
import com.ozyern.exhale.ui.ios.compat.OutlinedTextField
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.wear.WatchAppStatus
import com.ozyern.exhale.wear.WatchEntry
import com.ozyern.exhale.wear.WatchInstaller
import com.ozyern.exhale.wear.WatchPairingState
import com.ozyern.exhale.wear.WatchUpdateState

/**
 * Settings → Exhale for Wear OS: every watch paired with this phone, whether it has this phone's
 * build of Exhale, and the one action that makes it so. Install switches the page to the steps
 * for a first install; Back steps out of those before it leaves the page.
 */
@Composable
fun WearOsScreen(navController: NavController) {
    val context = LocalContext.current
    val watches by WatchInstaller.watches.collectAsStateWithLifecycle()
    val update by WatchInstaller.update.collectAsStateWithLifecycle()
    var installingNode by rememberSaveable { mutableStateOf<String?>(null) }
    var installingName by rememberSaveable { mutableStateOf("") }
    val available = WatchInstaller.available(context)

    LaunchedEffect(Unit) { WatchInstaller.refresh(context) }
    BackHandler(enabled = installingNode != null) { installingNode = null }

    SettingsPage(
        navController = navController,
        title = if (installingNode != null) "Install on your watch" else "Exhale for Wear OS",
        onBack = { if (installingNode != null) installingNode = null else navController.navigateUp() },
        horizontalPadding = 16.dp,
    ) {
        if (!available) {
            Explainer(
                "This build of Exhale doesn't carry the watch app. The watch talks to the phone through " +
                    "Google Play services, so it comes with the Play services build of Exhale.",
            )
            return@SettingsPage
        }

        val node = installingNode
        if (node != null) {
            InstallSteps(nodeId = node, watchName = installingName, onDone = { installingNode = null })
            return@SettingsPage
        }

        Explainer(
            "Now playing, controls and lyrics on your wrist. Exhale puts its watch app on your watch " +
                "itself, no computer needed, and keeps it up to date from here.",
        )
        Spacer(Modifier.height(12.dp))
        val list = watches
        IosSettingsGroup(
            title = "Your watches",
            items = when {
                list == null -> listOf(
                    IosSettingsItem(icon = settingsGlyph(R.drawable.glyph_watch), title = { Text("Looking for watches…") }),
                )
                list.isEmpty() -> listOf(
                    IosSettingsItem(
                        icon = settingsGlyph(R.drawable.glyph_watch),
                        title = { Text("No watch connected") },
                        description = { Text("Pair a Wear OS watch with this phone in its companion app first.") },
                    ),
                )
                else -> list.map { watch ->
                    watchItem(
                        watch = watch,
                        update = update,
                        onInstall = {
                            installingName = watch.name
                            installingNode = watch.nodeId
                        },
                        onUpdate = { WatchInstaller.sendUpdate(context, watch.nodeId) },
                    )
                }
            },
        )
    }
}

@Composable
private fun watchItem(
    watch: WatchEntry,
    update: WatchUpdateState,
    onInstall: () -> Unit,
    onUpdate: () -> Unit,
): IosSettingsItem {
    val mine = when (update) {
        is WatchUpdateState.Sending -> update.nodeId == watch.nodeId
        is WatchUpdateState.Sent -> update.nodeId == watch.nodeId
        is WatchUpdateState.Failed -> update.nodeId == watch.nodeId
        WatchUpdateState.Idle -> false
    }
    val subtitle = when {
        mine && update is WatchUpdateState.Sending -> "Sending to your watch…"
        mine && update is WatchUpdateState.Sent && watch.status != WatchAppStatus.UP_TO_DATE ->
            "Sent. Finish on your watch if it asks."
        mine && update is WatchUpdateState.Failed -> "Couldn't send the update (${update.reason})"
        else -> when (watch.status) {
            WatchAppStatus.CHECKING -> "Checking…"
            WatchAppStatus.NOT_INSTALLED -> "Exhale isn't on this watch"
            WatchAppStatus.UP_TO_DATE -> "Up to date" + watch.versionName?.let { " · $it" }.orEmpty()
            WatchAppStatus.UPDATE_AVAILABLE -> "Update available"
        }
    }
    val action: Pair<String, () -> Unit>? = when {
        mine && update is WatchUpdateState.Sending -> null
        watch.status == WatchAppStatus.NOT_INSTALLED -> "Install" to onInstall
        watch.status == WatchAppStatus.UPDATE_AVAILABLE -> "Update" to onUpdate
        else -> null
    }
    return IosSettingsItem(
        icon = settingsGlyph(R.drawable.glyph_watch),
        title = { Text(watch.name) },
        description = { Text(subtitle) },
        trailingContent = action?.let { (label, _) -> { Text(label, color = IosTheme.colors.systemBlue) } },
        onClick = action?.second,
    )
}

/**
 * The first install: what to switch on on the watch, and the six digits. Finding the watch on the
 * Wi-Fi, pairing, installing and opening it are done here, as `adb pair` and `adb install` would.
 */
@Composable
private fun InstallSteps(nodeId: String, watchName: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val state by WatchInstaller.pairing.collectAsStateWithLifecycle()
    var code by rememberSaveable { mutableStateOf("") }

    DisposableEffect(Unit) {
        WatchInstaller.startPairing(context)
        onDispose { WatchInstaller.stopPairing() }
    }

    IosSettingsGroup(
        title = watchName,
        items = listOf(
            "Connect your watch to the same Wi-Fi as this phone.",
            "Turn on Developer options on the watch: Settings → System → About → Versions, then tap " +
                "Build number seven times. (Galaxy Watch: About watch → Software information → Software version, five times.)",
            "In Developer options, turn on ADB debugging and Wireless debugging.",
            "Tap Pair new device, then type the six-digit code the watch shows below.",
        ).mapIndexed { index, step ->
            IosSettingsItem(title = { Text("${index + 1}.  $step") })
        },
    )
    Spacer(Modifier.height(16.dp))

    val busy = state is WatchPairingState.Pairing || state is WatchPairingState.Installing
    val installed = state is WatchPairingState.Installed
    Explainer(statusText(state))
    if (!installed && state !is WatchPairingState.Unsupported) {
        OutlinedTextField(
            value = code,
            onValueChange = { typed -> code = typed.filter(Char::isDigit).take(6) },
            singleLine = true,
            enabled = !busy,
            placeholder = { Text("Pairing code") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(12.dp))
    }
    val ready = code.length == 6 && !busy && (state is WatchPairingState.Found || state is WatchPairingState.Failed)
    IosSettingsGroup(
        items = listOf(
            IosSettingsItem(
                icon = settingsGlyph(if (installed) R.drawable.glyph_check else R.drawable.glyph_import),
                title = { Text(if (installed) "Done" else if (busy) "Installing…" else "Install") },
                enabled = ready || installed,
                onClick = { if (installed) onDone() else WatchInstaller.pairAndInstall(context, nodeId, code) },
            ),
        ),
    )
}

private fun statusText(state: WatchPairingState): String = when (state) {
    WatchPairingState.Idle, WatchPairingState.Searching -> "Looking for your watch on the Wi-Fi…"
    is WatchPairingState.Found -> "Found your watch. Enter the code it shows."
    WatchPairingState.Pairing -> "Pairing…"
    WatchPairingState.Installing -> "Installing Exhale on your watch…"
    WatchPairingState.Installed -> "Installed. You can turn Wireless debugging off again."
    WatchPairingState.Unsupported -> "Installing on a watch needs Android 11 or later on this phone."
    is WatchPairingState.Failed -> "That didn't work (${state.reason}). Check the code and try again."
}

@Composable
private fun Explainer(text: String) {
    Text(
        text = text,
        style = IosTheme.typography.body,
        color = IosTheme.colors.secondaryLabel,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
    )
}
