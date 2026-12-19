/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.screens.settings

import androidx.compose.foundation.layout.size
import com.ozyern.exhale.ui.component.SettingsGlyph
import com.ozyern.exhale.ui.component.settingsGlyph
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.EnableSaavnStreamingKey
import com.ozyern.exhale.constants.ForceSelectedQualityKey
import com.ozyern.exhale.constants.SaavnAudioQuality
import com.ozyern.exhale.constants.SaavnAudioQualityKey
import com.ozyern.exhale.constants.SaavnFallbackToYouTubeKey
import com.ozyern.exhale.ui.component.IosSettingsGroup
import com.ozyern.exhale.ui.component.IosSettingsItem
import com.ozyern.exhale.ui.ios.compat.Switch
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JioSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val (saavnEnabled, onSaavnEnabledChange) = rememberPreference(
        EnableSaavnStreamingKey,
        defaultValue = true
    )
    val (saavnQuality, onSaavnQualityChange) = rememberEnumPreference(
        SaavnAudioQualityKey,
        defaultValue = SaavnAudioQuality.QUALITY_320
    )
    val (fallbackToYouTube, onFallbackToYouTubeChange) = rememberPreference(
        SaavnFallbackToYouTubeKey,
        defaultValue = true
    )
    val (preferArchiveFlac, onPreferArchiveFlacChange) = rememberPreference(
        com.ozyern.exhale.constants.PreferArchiveFlacKey,
        defaultValue = true
    )
    val (tidalToken, _) = rememberPreference(com.ozyern.exhale.constants.TidalAccessTokenKey, defaultValue = "")
    val (tidalName, _) = rememberPreference(com.ozyern.exhale.constants.TidalAccountNameKey, defaultValue = "")
    val (tidalCountry, _) = rememberPreference(com.ozyern.exhale.constants.TidalCountryCodeKey, defaultValue = "")
    val tidalLastResult by com.ozyern.exhale.utils.tidal.TidalAccount.lastResult.collectAsStateWithLifecycle()
    val (preferTidal, onPreferTidalChange) = rememberPreference(com.ozyern.exhale.constants.PreferTidalKey, defaultValue = true)
    val tidalSignedIn = tidalToken.isNotBlank()
    val tidalScope = androidx.compose.runtime.rememberCoroutineScope()
    val tidalContext = androidx.compose.ui.platform.LocalContext.current
    var showTidalTokenDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var tidalTokenBusy by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val (forceSelectedQuality, onForceSelectedQualityChange) = rememberPreference(
        ForceSelectedQualityKey,
        defaultValue = false
    )

    if (showTidalTokenDialog) {
        com.ozyern.exhale.ui.component.TextFieldDialog(
            title = { Text("TIDAL token") },
            placeholder = { Text("Paste your refresh token") },
            singleLine = false,
            maxLines = 6,
            isInputValid = { it.trim().length >= 20 },
            onDone = { token ->
                tidalTokenBusy = true
                tidalScope.launch {
                    val name = com.ozyern.exhale.utils.tidal.TidalAccount.signInWithToken(tidalContext, token)
                    tidalTokenBusy = false
                    android.widget.Toast.makeText(
                        tidalContext,
                        if (name != null) "Signed in to TIDAL as $name" else com.ozyern.exhale.utils.tidal.TidalAccount.lastSignInProblem() + ". Try Sign in to TIDAL instead.",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            },
            onDismiss = { showTidalTokenDialog = false },
        )
    }

    SettingsPage(
        navController = navController,
        title = stringResource(R.string.jiosaavn_settings),
        pageColor = AppTheme.colorScheme.background,
        horizontalPadding = 16.dp,
    ) {
        Text(
            text = stringResource(R.string.enable_saavn_streaming_desc),
            style = AppTheme.typography.bodyMedium,
            color = AppTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 24.dp, top = 16.dp)
        )

        IosSettingsGroup(
            items = listOf(
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_streams),
                    title = { Text(stringResource(R.string.enable_saavn_streaming)) },
                    trailingContent = { Switch(checked = saavnEnabled, onCheckedChange = onSaavnEnabledChange) },
                    onClick = { onSaavnEnabledChange(!saavnEnabled) },
                ),
            ),
        )

        Spacer(modifier = Modifier.height(24.dp))

        IosSettingsGroup(
            title = "Lossless",
            items = listOf(
                IosSettingsItem(
                    title = { Text("Prefer FLAC from the Internet Archive") },
                    description = { Text("When a song has a FLAC copy on the Internet Archive, play that first, before JioSaavn or YouTube.") },
                    trailingContent = { Switch(checked = preferArchiveFlac, onCheckedChange = onPreferArchiveFlacChange) },
                    onClick = { onPreferArchiveFlacChange(!preferArchiveFlac) },
                ),
            ),
        )

        Spacer(modifier = Modifier.height(24.dp))

        IosSettingsGroup(
            title = "TIDAL",
            items = buildList {
                if (tidalSignedIn) {
                    add(
                        IosSettingsItem(
                            title = { Text("Signed in as ${tidalName.ifBlank { "TIDAL" }}") },
                            description = {
                                Text(
                                    (if (tidalCountry.isNotBlank()) "Account region: $tidalCountry. " else "") +
                                        "Tap to sign out of TIDAL on this phone.",
                                )
                            },
                            onClick = { tidalScope.launch { com.ozyern.exhale.utils.tidal.TidalAccount.signOut(tidalContext) } },
                        ),
                    )
                    add(
                        IosSettingsItem(
                            title = { Text("Prefer TIDAL") },
                            description = { Text("Play songs lossless from your TIDAL account first, ahead of JioSaavn and YouTube Music.") },
                            trailingContent = { Switch(checked = preferTidal, onCheckedChange = onPreferTidalChange) },
                            onClick = { onPreferTidalChange(!preferTidal) },
                        ),
                    )
                    // Why the last song did or did not play lossless, so a skip is never a mystery.
                    tidalLastResult?.let { result ->
                        add(
                            IosSettingsItem(
                                title = { Text("Last song") },
                                description = { Text(result) },
                            ),
                        )
                    }
                } else {
                    add(
                        IosSettingsItem(
                            title = { Text("Sign in to TIDAL") },
                            description = { Text("Stream lossless FLAC from your own TIDAL subscription. Your login stays on this phone.") },
                            onClick = { navController.navigate("settings/player/tidal/login") },
                        ),
                    )
                    add(
                        IosSettingsItem(
                            title = { Text(if (tidalTokenBusy) "Checking token…" else "Sign in with token") },
                            description = { Text("Paste a TIDAL refresh token (or access token). It is checked with TIDAL and kept on this phone only.") },
                            enabled = !tidalTokenBusy,
                            onClick = { showTidalTokenDialog = true },
                        ),
                    )
                }
            },
        )

        Spacer(modifier = Modifier.height(24.dp))

        IosSettingsGroup(
            title = stringResource(R.string.saavn_audio_quality),
            items = listOf(
                IosSettingsItem(
                    selected = saavnQuality == SaavnAudioQuality.QUALITY_320,
                    title = { Text(SaavnAudioQuality.QUALITY_320.toLabel()) },
                    enabled = saavnEnabled,
                    onClick = { onSaavnQualityChange(SaavnAudioQuality.QUALITY_320) }
                ),
                IosSettingsItem(
                    selected = saavnQuality == SaavnAudioQuality.QUALITY_160,
                    title = { Text(SaavnAudioQuality.QUALITY_160.toLabel()) },
                    enabled = saavnEnabled,
                    onClick = { onSaavnQualityChange(SaavnAudioQuality.QUALITY_160) }
                ),
                IosSettingsItem(
                    selected = saavnQuality == SaavnAudioQuality.QUALITY_96,
                    title = { Text(SaavnAudioQuality.QUALITY_96.toLabel()) },
                    enabled = saavnEnabled,
                    onClick = { onSaavnQualityChange(SaavnAudioQuality.QUALITY_96) }
                )
            )
        )

        Spacer(modifier = Modifier.height(24.dp))

        IosSettingsGroup(
            items = listOf(
                IosSettingsItem(
                    title = { Text(stringResource(R.string.saavn_fallback_to_youtube)) },
                    description = { Text(stringResource(R.string.saavn_fallback_to_youtube_desc)) },
                    enabled = saavnEnabled,
                    trailingContent = {
                        Switch(
                            checked = fallbackToYouTube,
                            enabled = saavnEnabled,
                            onCheckedChange = onFallbackToYouTubeChange,
                        )
                    },
                    onClick = { onFallbackToYouTubeChange(!fallbackToYouTube) }
                ),
                IosSettingsItem(
                    title = { Text(stringResource(R.string.force_selected_quality)) },
                    description = { Text(stringResource(R.string.force_selected_quality_desc)) },
                    enabled = saavnEnabled,
                    trailingContent = {
                        Switch(
                            checked = forceSelectedQuality,
                            enabled = saavnEnabled,
                            onCheckedChange = onForceSelectedQualityChange,
                        )
                    },
                    onClick = { onForceSelectedQualityChange(!forceSelectedQuality) }
                ),
            )
        )

        Row(
            modifier = Modifier.padding(top = 24.dp),
            verticalAlignment = Alignment.Top
        ) {
            SettingsGlyph(settingsGlyph(R.drawable.glyph_info), Modifier.padding(end = 10.dp).size(22.dp))
            Text(
                text = stringResource(R.string.jiosaavn_beta_info),
                style = AppTheme.typography.bodyMedium,
                color = AppTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(36.dp))
    
    }
}
