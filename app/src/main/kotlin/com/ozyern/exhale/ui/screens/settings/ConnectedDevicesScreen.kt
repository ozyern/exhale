/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

import com.ozyern.exhale.ui.component.settingsGlyph
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import com.ozyern.exhale.ui.ios.compat.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.ozyern.exhale.R
import com.ozyern.exhale.connect.Beacon
import com.ozyern.exhale.connect.ConnectAction
import com.ozyern.exhale.connect.ConnectMessage
import com.ozyern.exhale.connect.ConnectStatus
import com.ozyern.exhale.phoneconnect.PhoneConnect
import com.ozyern.exhale.ui.component.IosSettingsGroup
import com.ozyern.exhale.ui.component.IosSettingsItem
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import kotlinx.coroutines.launch

/**
 * Settings → Connected devices: pair once with Exhale for Windows on the same Wi-Fi, after which
 * the phone reconnects by itself. While connected, the PC can be controlled from here and what
 * plays on the phone can be handed to it.
 */
@Composable
fun ConnectedDevicesScreen(navController: NavController) {
    val status by PhoneConnect.status.collectAsStateWithLifecycle()
    val devices by PhoneConnect.devices.collectAsStateWithLifecycle()
    val pc by PhoneConnect.pc.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var searching by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<Beacon>?>(null) }
    var pairingWith by remember { mutableStateOf<Beacon?>(null) }
    var code by remember { mutableStateOf("") }
    var pairing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var typedAddress by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { PhoneConnect.nudge() }

    fun runSearch() {
        searching = true
        message = null
        scope.launch {
            found = PhoneConnect.discover()
            searching = false
            if (found.isNullOrEmpty()) {
                message = "No PC answered. Make sure Exhale is open on the PC and both are on the same Wi-Fi — " +
                    "or type the PC's address below (it's shown on the PC under Settings → Connected devices)."
            }
        }
    }

    // Newer Android asks before an app may reach other devices on the Wi-Fi.
    val localNetwork = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { runSearch() }
    val context = androidx.compose.ui.platform.LocalContext.current
    fun search() {
        val needsAsking = android.os.Build.VERSION.SDK_INT >= 37 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (needsAsking) localNetwork.launch(LOCAL_NETWORK_PERMISSION) else runSearch()
    }

    fun searchAt(address: String) {
        if (address.isBlank()) return
        searching = true
        message = null
        scope.launch {
            val answers = PhoneConnect.discoverAt(address)
            searching = false
            if (answers.isEmpty()) {
                message = "Nothing answered at $address. Check the address on the PC and that Exhale is open there."
            } else {
                found = answers
                if (answers.size == 1) { pairingWith = answers.first(); code = "" }
            }
        }
    }

    SettingsPage(navController = navController, title = "Connected devices", horizontalPadding = 16.dp) {
        Text(
            text = "Pair once with Exhale for Windows on the same Wi-Fi. After that they connect by themselves: control one from the other, and hand a song over to carry on there.",
            style = IosTheme.typography.body,
            color = IosTheme.colors.secondaryLabel,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(12.dp))

        val statusText = when (val s = status) {
            is ConnectStatus.Connected -> "Connected to ${s.peer.name}"
            ConnectStatus.Searching -> "Looking for your PC on this Wi-Fi…"
            ConnectStatus.Unpaired -> "Not paired with a PC yet"
        }
        IosSettingsGroup(
            items = listOfNotNull(
                IosSettingsItem(
                    icon = settingsGlyph(if (status is ConnectStatus.Connected) R.drawable.glyph_devices else R.drawable.glyph_devices),
                    title = { Text(statusText) },
                ),
                // Drops the link and finds the PC again at once, without waiting out the backoff.
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_refresh),
                    title = { Text("Reconnect") },
                    description = { Text("Connects to your PC again now, if the two have fallen out of step.") },
                    onClick = {
                        PhoneConnect.reconnect()
                        message = null
                    },
                ).takeIf { status !is ConnectStatus.Unpaired },
            ),
        )

        // The PC's remote, while connected.
        val now: ConnectMessage.NowPlaying? = pc
        if (status is ConnectStatus.Connected) {
            Spacer(Modifier.height(16.dp))
            val track = now?.track
            IosSettingsGroup(
                title = "On your PC",
                items = listOfNotNull(
                    IosSettingsItem(
                        icon = settingsGlyph(R.drawable.glyph_note),
                        title = { Text(track?.title ?: "Nothing playing") },
                        description = track?.let { { Text(it.artists) } },
                    ),
                    track?.let {
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_previous),
                            title = { Text("Previous") },
                            onClick = { PhoneConnect.commandPc(ConnectAction.PREVIOUS) },
                        )
                    },
                    track?.let {
                        IosSettingsItem(
                            icon = settingsGlyph(if (now?.playing == true) R.drawable.glyph_pause else R.drawable.glyph_play),
                            title = { Text(if (now?.playing == true) "Pause" else "Play") },
                            onClick = { PhoneConnect.commandPc(ConnectAction.TOGGLE) },
                        )
                    },
                    track?.let {
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_next),
                            title = { Text("Next") },
                            onClick = { PhoneConnect.commandPc(ConnectAction.NEXT) },
                        )
                    },
                    track?.let {
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_devices),
                            title = { Text("Play here") },
                            description = { Text("Carries on with what the PC is playing on this phone, and pauses the PC.") },
                            onClick = {
                                message = if (PhoneConnect.takeOverFromPc()) null else "The player is still starting. Try again in a moment."
                            },
                        )
                    },
                    IosSettingsItem(
                        icon = settingsGlyph(R.drawable.glyph_cast),
                        title = { Text("Continue on PC") },
                        description = { Text("Plays what's on this phone on the PC, from where it is, and pauses here.") },
                        onClick = {
                            message = if (PhoneConnect.handOffToPc()) null else "Nothing is playing on the phone to hand over."
                        },
                    ),
                ),
            )
        }

        // Pairing: find the PC, then type the code it shows.
        Spacer(Modifier.height(16.dp))
        val target = pairingWith
        if (target == null) {
            IosSettingsGroup(
                title = "Pair with a PC",
                items = buildList {
                    add(
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_refresh),
                            title = { Text(if (searching) "Looking…" else "Find PCs on this Wi-Fi") },
                            description = { Text("On the PC: Settings → Connected devices → Pair.") },
                            enabled = !searching,
                            onClick = ::search,
                        ),
                    )
                    add(
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_link),
                            title = {
                                OutlinedTextField(
                                    value = typedAddress,
                                    onValueChange = { typedAddress = it.filter { c -> c.isDigit() || c == '.' }.take(15) },
                                    singleLine = true,
                                    placeholder = { Text("PC address, e.g. 192.168.1.20") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            },
                            description = { Text("Or connect by address: shown on the PC under Connected devices.") },
                            trailingContent = { Text("Go", color = IosTheme.colors.systemBlue) },
                            enabled = !searching && typedAddress.count { it == '.' } == 3,
                            onClick = { searchAt(typedAddress) },
                        ),
                    )
                    found.orEmpty().forEach { beacon ->
                        add(
                            IosSettingsItem(
                                icon = settingsGlyph(R.drawable.glyph_link),
                                title = { Text(beacon.name) },
                                description = { Text(beacon.host) },
                                onClick = { pairingWith = beacon; code = ""; message = null },
                            ),
                        )
                    }
                },
            )
        } else {
            Text(
                text = "Enter the code shown on ${target.name}",
                style = IosTheme.typography.headline,
                color = IosTheme.colors.label,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter(Char::isDigit).take(6) },
                singleLine = true,
                placeholder = { Text("123 456") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(12.dp))
            IosSettingsGroup(
                items = listOf(
                    IosSettingsItem(
                        icon = settingsGlyph(R.drawable.glyph_link),
                        title = { Text(if (pairing) "Pairing…" else "Pair") },
                        enabled = code.length == 6 && !pairing,
                        onClick = {
                            pairing = true
                            scope.launch {
                                val reason = PhoneConnect.pair(target, code)
                                pairing = false
                                message = when (reason) {
                                    null -> { pairingWith = null; found = null; "Paired with ${target.name}. They'll connect by themselves from now on." }
                                    ConnectMessage.Rejected.Reason.WRONG_CODE -> "That code didn't match. Check the PC and try again."
                                    ConnectMessage.Rejected.Reason.NOT_PAIRING -> "The PC isn't pairing right now. Press Pair on the PC to show a new code."
                                    ConnectMessage.Rejected.Reason.VERSION -> "Update Exhale on the phone and the PC to the same version."
                                    else -> "Couldn't pair. Try again."
                                }
                            }
                        },
                    ),
                    IosSettingsItem(
                        icon = settingsGlyph(R.drawable.glyph_close),
                        title = { Text("Cancel") },
                        onClick = { pairingWith = null; code = "" },
                    ),
                ),
            )
        }

        message?.let {
            Text(
                text = it,
                style = IosTheme.typography.footnote,
                color = IosTheme.colors.secondaryLabel,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
        }

        if (devices.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            IosSettingsGroup(
                title = "Paired PCs",
                items = devices.sortedByDescending { it.pairedAtMs }.map { device ->
                    val online = (status as? ConnectStatus.Connected)?.peer?.id == device.id
                    IosSettingsItem(
                        icon = settingsGlyph(R.drawable.glyph_devices),
                        title = { Text(device.name) },
                        description = { Text(if (online) "Connected" else "Connects by itself on the same Wi-Fi") },
                        trailingContent = {
                            Text(
                                "Forget",
                                color = IosTheme.colors.systemRed,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        },
                        onClick = { PhoneConnect.forget(device.id) },
                    )
                },
            )
        }
    }
}

/** Android's runtime permission for reaching other devices on the local network. */
private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
