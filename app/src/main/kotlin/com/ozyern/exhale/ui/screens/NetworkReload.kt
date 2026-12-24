/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.utils.NetworkConnectivityObserver

/** What a page that lives online shows while there is no connection. Loads again once there is one. */
@Composable
fun OfflineNotice(modifier: Modifier = Modifier, onReload: () -> Unit) {
    val context = LocalContext.current
    val reload by rememberUpdatedState(onReload)
    var offline by remember { mutableStateOf(false) }
    LaunchedEffect(context) {
        val observer = NetworkConnectivityObserver(context.applicationContext)
        try {
            observer.networkStatus.collect { connected ->
                if (connected && offline) reload()
                offline = !connected
            }
        } finally {
            observer.unregister()
        }
    }
    if (!offline) return
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painterResource(R.drawable.offline),
            contentDescription = null,
            tint = IosTheme.colors.secondaryLabel,
            modifier = Modifier.size(34.dp),
        )
        Text(
            stringResource(R.string.error_no_internet),
            style = IosTheme.typography.body,
            color = IosTheme.colors.secondaryLabel,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
        )
        TextButton(onClick = onReload) { Text(stringResource(R.string.retry)) }
    }
}

@Composable
fun NetworkReload(
    onReload: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(context) {
        val observer = NetworkConnectivityObserver(context.applicationContext)
        var wasOffline = false
        try {
            observer.networkStatus.collect { isConnected ->
                if (isConnected) {
                    if (wasOffline) {
                        onReload()
                    }
                    wasOffline = false
                } else {
                    wasOffline = true
                }
            }
        } finally {
            observer.unregister()
        }
    }
}
