/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.R
import com.ozyern.exhale.connect.soundchem.ChemStatus
import com.ozyern.exhale.soundchem.SoundChemCloud
import com.ozyern.exhale.soundchem.rememberGoogleSignIn
import com.ozyern.exhale.ui.component.IosSettingsGroup
import com.ozyern.exhale.ui.component.IosSettingsItem
import com.ozyern.exhale.ui.component.settingsGlyph
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Switch
import com.ozyern.exhale.ui.ios.compat.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Music Chem's copy in the listener's Google Drive, and the same as a file for those without it. */
@Composable
internal fun SoundChemCloudSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by SoundChemCloud.status.collectAsState()
    var note by remember { mutableStateOf<String?>(null) }
    var signingIn by remember { mutableStateOf(false) }

    val signIn = rememberGoogleSignIn { problem ->
        signingIn = false
        note = problem
    }

    fun work(failure: Int, block: suspend () -> String) {
        scope.launch {
            note = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                context.getString(failure, e.message.orEmpty())
            }
        }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            work(R.string.sound_chem_export_failed) {
                val bytes = SoundChemCloud.export()
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) } }
                context.getString(R.string.sound_chem_exported)
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            work(R.string.sound_chem_import_failed) {
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }
                when (val added = SoundChemCloud.import(bytes)) {
                    null -> context.getString(R.string.sound_chem_import_not_one)
                    0 -> context.getString(R.string.sound_chem_import_nothing_new)
                    else -> context.resources.getQuantityString(R.plurals.sound_chem_imported, added, added)
                }
            }
        }
    }

    IosSettingsGroup(
        title = stringResource(R.string.sound_chem_cloud_group),
        items = buildList {
            add(
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_cloud),
                    title = { Text(stringResource(if (status.signedIn) R.string.sound_chem_cloud else R.string.sound_chem_sign_in)) },
                    description = {
                        Text(
                            when {
                                !SoundChemCloud.isConfigured -> stringResource(R.string.sound_chem_not_configured)
                                signingIn -> stringResource(R.string.sound_chem_signing_in)
                                status.signedIn -> listOfNotNull(status.account, soundChemStatus(status)).joinToString(" · ")
                                status.problem != null -> stringResource(R.string.sound_chem_sign_in_again)
                                else -> stringResource(R.string.sound_chem_cloud_about)
                            },
                        )
                    },
                    enabled = SoundChemCloud.isConfigured,
                    onClick = if (status.signedIn) null else ({
                        note = null
                        signingIn = true
                        signIn()
                    }),
                ),
            )
            if (status.signedIn) {
                add(
                    IosSettingsItem(
                        icon = settingsGlyph(R.drawable.glyph_refresh),
                        title = { Text(stringResource(R.string.sound_chem_sync_now)) },
                        enabled = !status.syncing,
                        onClick = SoundChemCloud::syncNow,
                    ),
                )
                add(
                    IosSettingsItem(
                        icon = settingsGlyph(R.drawable.glyph_sync),
                        title = { Text(stringResource(R.string.sound_chem_auto)) },
                        description = { Text(stringResource(R.string.sound_chem_auto_about)) },
                        trailingContent = { Switch(checked = status.auto, onCheckedChange = SoundChemCloud::setAuto) },
                        onClick = { SoundChemCloud.setAuto(!status.auto) },
                    ),
                )
                add(
                    IosSettingsItem(
                        icon = settingsGlyph(R.drawable.glyph_take_out),
                        title = { Text(stringResource(R.string.sound_chem_sign_out)) },
                        description = { Text(stringResource(R.string.sound_chem_sign_out_about)) },
                        onClick = { scope.launch { SoundChemCloud.signOut() } },
                    ),
                )
            }
            add(
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_export),
                    title = { Text(stringResource(R.string.sound_chem_export)) },
                    onClick = { exporter.launch("exhale-sound-chem.json") },
                ),
            )
            add(
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_import),
                    title = { Text(stringResource(R.string.sound_chem_import)) },
                    description = { Text(stringResource(R.string.sound_chem_import_about)) },
                    // Some file managers hand a .json over as plain bytes.
                    onClick = { importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                ),
            )
        },
    )
    note?.let {
        Text(it, style = AppTheme.typography.bodySmall, color = AppTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
    }
}

/** "Last synced 4 minutes ago", kept current while it is on screen; or what is in the way. */
@Composable
internal fun soundChemStatus(status: ChemStatus): String {
    val now by produceState(System.currentTimeMillis(), status) {
        while (true) {
            value = System.currentTimeMillis()
            delay(30_000)
        }
    }
    return when {
        status.syncing -> stringResource(R.string.sound_chem_syncing)
        status.problem == ChemStatus.Problem.OFFLINE -> stringResource(R.string.sound_chem_offline)
        status.problem != null -> stringResource(R.string.sound_chem_failed)
        status.lastSyncedAt == 0L -> stringResource(R.string.sound_chem_never)
        now - status.lastSyncedAt < DateUtils.MINUTE_IN_MILLIS -> stringResource(R.string.sound_chem_just_now)
        else -> stringResource(
            R.string.sound_chem_last_synced,
            DateUtils.getRelativeTimeSpanString(status.lastSyncedAt, now, DateUtils.MINUTE_IN_MILLIS).toString(),
        )
    }
}
