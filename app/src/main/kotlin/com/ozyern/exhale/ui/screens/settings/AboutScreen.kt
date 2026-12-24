/**
 * Exhale Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.ozyern.exhale.BuildConfig
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.component.OppoSans
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.ozyern.exhale.ui.component.IosSettingsGroup
import com.ozyern.exhale.ui.component.IosSettingsItem
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.utils.UpdateMorphId
import com.ozyern.exhale.ui.utils.safeOpenUri
import com.ozyern.exhale.ui.utils.sharedArtworkSource
import com.ozyern.exhale.viewmodels.UpdateViewModel
import org.koin.androidx.compose.koinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.runtime.mutableStateOf
import com.ozyern.exhale.ui.component.ExhaleBreathingEgg

/** The release this build is, as the About page and Software update page both name it. */
internal val exhaleBuildFlavor: String
    get() = if (BuildConfig.CAST_AVAILABLE) "gms" else "foss"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    onBack: (() -> Unit)? = null,
    updateViewModel: UpdateViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { updateViewModel.check() }

    val unknown = stringResource(R.string.unknown)
    val installedOn = remember {
        runCatching {
            val installed = context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
            SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(installed))
        }.getOrDefault(unknown)
    }
    val device = remember { deviceName() }
    val android = remember { "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})" }
    val buildLine = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · ${BuildConfig.BUILD_TYPE}"
    val copiedText = stringResource(R.string.exhale_about_build_info_copied)

    val copyBuildInfo = {
        val info = buildString {
            appendLine("Exhale $buildLine")
            appendLine("${BuildConfig.ARCHITECTURE} · $exhaleBuildFlavor · ${context.packageName} · ${BuildConfig.GIT_COMMIT}")
            appendLine("Android $android")
            append(device)
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Exhale build info", info))
        Toast.makeText(context, copiedText, Toast.LENGTH_SHORT).show()
    }

    val glass = rememberAboutGlass()
    var showEasterEgg by remember { mutableStateOf(false) }
    if (showEasterEgg) {
        ExhaleBreathingEgg(onDismiss = { showEasterEgg = false })
    }

    SettingsPage(
        navController = navController,
        title = stringResource(R.string.about),
        onBack = { onBack?.invoke() ?: navController.navigateUp() },
        horizontalPadding = 16.dp,
        largeTitle = if (glass == null) {
            settingsLargeTitle(stringResource(R.string.about), 16.dp)
        } else {
            {
                Text(
                    stringResource(R.string.about),
                    style = IosTheme.typography.largeTitle,
                    color = IosTheme.colors.label,
                    modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 16.dp),
                )
            }
        },
    ) {
        if (glass != null) {
            AboutHero(
                update = updateState,
                onOpen = { navController.navigate("update") },
                onCheck = { updateViewModel.check(manual = true) },
                onSecretUnlocked = { showEasterEgg = true },
                glass = glass,
                modifier = Modifier.sharedArtworkSource(UpdateMorphId, UpdateMorphId),
            )
            Spacer(Modifier.height(12.dp))
        } else {
            Spacer(Modifier.height(8.dp))
            // Beside the landscape sidebar the card is a wide banner over the page, as a tablet's
            // About page has it; on its own it stays the square card.
            val inPane = LocalSettingsPane.current
            AboutReleaseCard(
                status = updateStatusText(updateState),
                onClick = { navController.navigate("update") },
                onSecretUnlocked = { showEasterEgg = true },
                aspectRatio = if (inPane) AboutBannerAspect else 1f,
                modifier = (if (inPane) Modifier.fillMaxWidth()
                    else Modifier.widthIn(max = 520.dp).align(Alignment.CenterHorizontally))
                    .sharedArtworkSource(UpdateMorphId, UpdateMorphId),
            )
            Spacer(Modifier.height(16.dp))
        }

        AboutBento(navController, onCopyBuildInfo = copyBuildInfo)
        Spacer(Modifier.height(16.dp))

        IosSettingsGroup(
            items = listOf(
                IosSettingsItem(
                    title = { AboutRowTitle(stringResource(R.string.exhale_about_view_changelog)) },
                    onClick = { navController.navigate("settings/changelog") },
                ),
                IosSettingsItem(
                    title = { AboutRowTitle(stringResource(R.string.about_debug_logs)) },
                    onClick = { navController.navigate("settings/content/advanced") },
                ),
                IosSettingsItem(
                    title = { AboutRowTitle(stringResource(R.string.setup_replay)) },
                    description = { AboutRowSubtitle(stringResource(R.string.setup_replay_desc)) },
                    onClick = {
                        context.startActivity(
                            Intent(context, com.ozyern.exhale.WelcomeActivity::class.java)
                                .putExtra("FORCE_SHOW", true),
                        )
                    },
                ),
            ),
        )
        Spacer(Modifier.height(16.dp))

        IosSettingsGroup(
            items = listOf(
                IosSettingsItem(
                    title = { AboutRowTitle("Exhale") },
                    description = { AboutRowSubtitle(buildLine) },
                ),
                IosSettingsItem(title = { AboutSpec(stringResource(R.string.exhale_about_package), context.packageName) }),
                IosSettingsItem(title = { AboutSpec(stringResource(R.string.exhale_about_android), android) }),
                IosSettingsItem(title = { AboutSpec(stringResource(R.string.exhale_about_device), device) }),
                IosSettingsItem(title = { AboutSpec(stringResource(R.string.exhale_about_installed_on), installedOn) }),
                IosSettingsItem(
                    title = { AboutRowTitle(stringResource(R.string.exhale_about_copy_build_info)) },
                    onClick = copyBuildInfo,
                ),
            ),
        )
        Spacer(Modifier.height(16.dp))

        IosSettingsGroup(
            items = listOf(
                IosSettingsItem(
                    title = { AboutRowTitle("ozyern") },
                    description = { AboutRowSubtitle(stringResource(R.string.exhale_about_lead_developer)) },
                    onClick = { uriHandler.safeOpenUri(context, "https://github.com/ozyern") },
                ),
                IosSettingsItem(
                    title = { AboutRowTitle(stringResource(R.string.exhale_about_source)) },
                    description = { AboutRowSubtitle(stringResource(R.string.exhale_about_source_desc)) },
                    onClick = { uriHandler.safeOpenUri(context, "https://github.com/ozyern/exhale") },
                ),
                IosSettingsItem(
                    title = { AboutRowTitle(stringResource(R.string.exhale_about_license)) },
                    description = { AboutRowSubtitle(stringResource(R.string.exhale_about_license_desc), maxLines = Int.MAX_VALUE) },
                    onClick = { uriHandler.safeOpenUri(context, "https://github.com/ozyern/exhale/blob/master/LICENSE") },
                ),
            ),
        )
        Spacer((if (glass != null) Modifier.navigationBarsPadding() else Modifier).height(32.dp))
    }
}

// Exhale's About rows, lettered as the display face build lettered them.
@Composable
private fun AboutRowTitle(text: String) =
    Text(text, fontFamily = OppoSans, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)

@Composable
private fun AboutRowSubtitle(text: String, maxLines: Int = 1) =
    Text(text, fontFamily = OppoSans, fontSize = 14.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

/** A spec line: the label small and grey, the value under it in bold. */
@Composable
private fun AboutSpec(label: String, value: String) {
    Column {
        Text(label, fontFamily = OppoSans, fontSize = 14.sp, color = IosTheme.colors.secondaryLabel)
        Spacer(Modifier.height(2.dp))
        Text(value, fontFamily = OppoSans, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun deviceName(): String {
    val maker = Build.MANUFACTURER.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    return if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "$maker ${Build.MODEL}"
}
