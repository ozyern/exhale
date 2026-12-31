/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavController
import com.ozyern.exhale.R
import com.ozyern.exhale.car.AndroidAutoSettings
import com.ozyern.exhale.ui.component.IosSettingsGroup
import com.ozyern.exhale.ui.component.IosSettingsItem
import com.ozyern.exhale.ui.component.settingsGlyph
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.foundation.IosTheme

/** Settings → Android Auto: the one-time steps that let the car show Exhale, and the way to them. */
@Composable
fun AndroidAutoScreen(navController: NavController) {
    val context = LocalContext.current
    var available by remember { mutableStateOf(AndroidAutoSettings.isAvailable(context)) }
    LifecycleResumeEffect(context) {
        available = AndroidAutoSettings.isAvailable(context)
        onPauseOrDispose { }
    }
    val open = { opened: Boolean ->
        if (!opened) Toast.makeText(context, R.string.android_auto_open_failed, Toast.LENGTH_LONG).show()
    }

    SettingsPage(
        navController = navController,
        title = stringResource(R.string.android_auto_title),
        horizontalPadding = 16.dp,
    ) {
        Text(
            text = stringResource(R.string.android_auto_intro),
            style = IosTheme.typography.body,
            color = IosTheme.colors.secondaryLabel,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(12.dp))
        if (!available) {
            IosSettingsGroup(
                items = listOf(
                    IosSettingsItem(
                        icon = settingsGlyph(R.drawable.glyph_car),
                        title = { Text(stringResource(R.string.android_auto_get)) },
                        description = { Text(stringResource(R.string.android_auto_get_desc)) },
                        onClick = { open(AndroidAutoSettings.openStore(context)) },
                    ),
                ),
            )
            return@SettingsPage
        }
        IosSettingsGroup(
            title = stringResource(R.string.android_auto_steps),
            items = listOf(
                R.string.android_auto_step_version,
                R.string.android_auto_step_unknown_sources,
                R.string.android_auto_step_launcher,
                R.string.android_auto_step_reconnect,
            ).mapIndexed { index, step ->
                IosSettingsItem(title = { Text("${index + 1}.  ${stringResource(step)}") })
            },
        )
        Spacer(Modifier.height(16.dp))
        IosSettingsGroup(
            items = listOf(
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_car),
                    title = { Text(stringResource(R.string.android_auto_open_settings)) },
                    onClick = { open(AndroidAutoSettings.open(context)) },
                ),
            ),
        )
    }
}
