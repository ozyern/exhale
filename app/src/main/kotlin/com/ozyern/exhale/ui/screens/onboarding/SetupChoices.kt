/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.onboarding

import android.Manifest
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ozyern.exhale.AppIntentRouter
import com.ozyern.exhale.BuildConfig
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.AppBackgroundColorKey
import com.ozyern.exhale.constants.AppLanguageKey
import com.ozyern.exhale.constants.AppTextColorKey
import com.ozyern.exhale.constants.AppThemeKey
import com.ozyern.exhale.constants.AudioQuality
import com.ozyern.exhale.constants.AudioQualityKey
import com.ozyern.exhale.constants.DarkModeKey
import com.ozyern.exhale.constants.DynamicThemeKey
import com.ozyern.exhale.constants.EnableSaavnStreamingKey
import com.ozyern.exhale.constants.LanguageCodeToName
import com.ozyern.exhale.constants.LiquidGlassChromaticAberrationKey
import com.ozyern.exhale.constants.LiquidGlassDepthEffectKey
import com.ozyern.exhale.constants.LiquidGlassGlobalEnabledKey
import com.ozyern.exhale.constants.LiquidGlassIntensityKey
import com.ozyern.exhale.constants.PreferArchiveFlacKey
import com.ozyern.exhale.constants.PureBlackKey
import com.ozyern.exhale.constants.ReduceDynamicBlurKey
import com.ozyern.exhale.constants.SYSTEM_DEFAULT
import com.ozyern.exhale.constants.SelectedThemeColorKey
import com.ozyern.exhale.designsystem.glass.ExhaleGlassTokens
import com.ozyern.exhale.rememberGlassConfigState
import com.ozyern.exhale.ui.component.OppoSans
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.rememberLocalAudioPermission
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Switch
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.screens.settings.DarkMode
import com.ozyern.exhale.ui.screens.settings.GlassIntensitySlider
import com.ozyern.exhale.ui.screens.settings.GlassLivePreview
import com.ozyern.exhale.ui.screens.settings.ThemeChoice
import com.ozyern.exhale.ui.theme.DefaultThemeColor
import com.ozyern.exhale.ui.theme.DoomsdaySignature
import com.ozyern.exhale.ui.theme.FruitcakeSignature
import com.ozyern.exhale.ui.utils.ExhaleMotion
import com.ozyern.exhale.ui.utils.bounceClick
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference

/*
 * The groups on setup's second page. Every control writes the same preference its Settings page
 * does, at once, so the page wears each choice as it is made.
 */

@Composable
internal fun ThemeGroup(look: SetupLook) {
    var mode by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val (dynamic, setDynamic) = rememberPreference(DynamicThemeKey, defaultValue = true)
    val (pureBlack, setPureBlack) = rememberPreference(PureBlackKey, defaultValue = false)
    val (_, setTheme) = rememberPreference(AppThemeKey, defaultValue = "")
    val (_, setPage) = rememberPreference(AppBackgroundColorKey, defaultValue = 0)
    val (_, setInk) = rememberPreference(AppTextColorKey, defaultValue = 0)
    ThemeChoice(
        chosen = look.signature,
        onDefault = { setTheme("") },
        onSignature = { theme ->
            // A night theme with its own ground and text colours.
            mode = DarkMode.ON
            setPage(0)
            setInk(0)
            setTheme(theme.id)
        },
    )
    Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        val ink = AppTheme.colorScheme.onBackground.copy(alpha = 0.62f)
        SymbolIcon(symbol = sf("circle.lefthalf.filled"), contentDescription = null, size = 14.dp, tint = ink)
        Text(
            stringResource(
                when {
                    look.signature === DoomsdaySignature -> R.string.setup_caption_doomsday
                    look.signature === FruitcakeSignature -> R.string.setup_caption_fruitcake
                    dynamic -> R.string.setup_caption_dynamic
                    look.dark -> R.string.setup_caption_dark
                    else -> R.string.setup_caption_light
                },
            ),
            fontFamily = OppoSans,
            fontSize = 14.sp,
            color = ink,
        )
    }
    AnimatedVisibility(
        visible = look.signature == null,
        enter = fadeIn(ExhaleMotion.settle()) + expandVertically(ExhaleMotion.settle()),
        exit = fadeOut(ExhaleMotion.crisp()) + shrinkVertically(ExhaleMotion.settle()),
    ) {
        Schemes(look.dark, dynamic) { night, tinted ->
            mode = if (night) DarkMode.ON else DarkMode.OFF
            setDynamic(tinted)
        }
    }
    SetupCard {
        if (look.signature == null) {
            ToggleRow(R.string.setup_follow_system, R.string.setup_follow_system_desc, mode == DarkMode.AUTO) {
                mode = if (it) DarkMode.AUTO else if (look.dark) DarkMode.ON else DarkMode.OFF
            }
            SetupDivider()
        }
        ToggleRow(R.string.setup_pure_black, R.string.setup_pure_black_desc, pureBlack, setPureBlack)
    }
}

@Composable
private fun Schemes(dark: Boolean, dynamic: Boolean, choose: (night: Boolean, tinted: Boolean) -> Unit) {
    val day = listOf(Color(0xFF434345), Color(0xFFD0D0D4), Color(0xFFD0D0D4))
    val night = listOf(Color(0xFFD6D6D6), Color(0xFF4A4A4A), Color(0xFF4A4A4A))
    val sleeve = listOf(Color(0xFF123A73), Color(0xFF7F92C4), Color(0xFFA9949C))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SchemeCard(stringResource(R.string.setup_appearance_light), Color(0xFFF2F2F7), Color(0xFF1C1C1E), day, !dark && !dynamic, { choose(false, false) }, Modifier.weight(1f))
            SchemeCard(stringResource(R.string.setup_appearance_dark), Color.Black, Color(0xFFEDEDED), night, dark && !dynamic, { choose(true, false) }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SchemeCard(stringResource(R.string.setup_light_dynamic), Color(0xFFC9B9BE), Color(0xFF2B2124), sleeve, !dark && dynamic, { choose(false, true) }, Modifier.weight(1f))
            SchemeCard(stringResource(R.string.setup_dark_dynamic), Color(0xFF41242C), Color(0xFFEFE3E6), sleeve, dark && dynamic, { choose(true, true) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ToggleRow(title: Int, detail: Int?, checked: Boolean, onChange: (Boolean) -> Unit) =
    SetupRow(stringResource(title), detail?.let { stringResource(it) }, onClick = { onChange(!checked) }) {
        Switch(checked = checked, onCheckedChange = onChange)
    }

@Composable
private fun Tick(shown: Boolean) {
    if (shown) SymbolIcon(symbol = sf("checkmark"), contentDescription = null, size = 18.dp, tint = AppTheme.colorScheme.primary, bounceOnEnter = true)
}

@Composable
private fun Caption(text: Int) = Text(
    stringResource(text),
    fontFamily = OppoSans,
    fontSize = 13.sp,
    lineHeight = 17.sp,
    color = AppTheme.colorScheme.onBackground.copy(alpha = 0.6f),
    modifier = Modifier.padding(horizontal = 4.dp, vertical = 9.dp),
)

@Composable
internal fun GlassGroup(dark: Boolean) {
    val (enabled, setEnabled) = rememberPreference(LiquidGlassGlobalEnabledKey, defaultValue = true)
    val (reduceBlur, setReduceBlur) = rememberPreference(ReduceDynamicBlurKey, defaultValue = false)
    val (intensity, setIntensity) = rememberPreference(LiquidGlassIntensityKey, defaultValue = ExhaleGlassTokens.DefaultIntensity)
    val (fringes, setFringes) = rememberPreference(LiquidGlassChromaticAberrationKey, defaultValue = false)
    val (depth, setDepth) = rememberPreference(LiquidGlassDepthEffectKey, defaultValue = false)
    val glass = rememberGlassConfigState(artworkChromeDark = dark).config
    // Setup runs before the player service: the sample falls back to its own gradient.
    CompositionLocalProvider(LocalPlayerConnection provides null) {
        GlassLivePreview(config = glass.copy(intensity = intensity))
    }
    SetupCard {
        GlassIntensitySlider(value = intensity, onValueChange = setIntensity, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
        SetupDivider()
        ToggleRow(R.string.setup_glass_enable, R.string.setup_glass_enable_desc, enabled, setEnabled)
        SetupDivider()
        ToggleRow(R.string.setup_glass_blur, null, !reduceBlur) { setReduceBlur(!it) }
        SetupDivider()
        SetupLabel(stringResource(R.string.setup_glass_quality), Modifier.padding(top = 12.dp, bottom = 8.dp))
        val premium = fringes && depth
        SetupSegments(
            listOf(stringResource(R.string.setup_glass_standard), stringResource(R.string.setup_glass_premium)),
            if (premium) 1 else 0,
            onChoose = {
                setFringes(it == 1)
                setDepth(it == 1)
            },
        )
        Caption(if (premium) R.string.setup_glass_premium_desc else R.string.setup_glass_standard_desc)
    }
}

private val Accents = listOf(
    DefaultThemeColor, Color(0xFF2E7DFF), Color(0xFF30C05A), Color(0xFFFF9500), Color(0xFFAF52DE), Color(0xFFFF2D88), Color(0xFF32ADE6),
)

@Composable
internal fun AccentLanguageGroup(look: SetupLook) {
    val context = LocalContext.current
    val (accent, setAccent) = rememberPreference(SelectedThemeColorKey, defaultValue = DefaultThemeColor.toArgb())
    val (language, setLanguage) = rememberPreference(AppLanguageKey, defaultValue = SYSTEM_DEFAULT)
    val ink = AppTheme.colorScheme.onBackground
    SetupCard {
        // A signature theme brings its own accent.
        if (look.signature == null) {
            SetupRow(stringResource(R.string.setup_accent))
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Accents.forEach { colour ->
                    Box(
                        Modifier.size(32.dp).bounceClick { setAccent(colour.toArgb()) }.clip(CircleShape).background(colour),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (colour.toArgb() == accent) {
                            SymbolIcon(symbol = sf("checkmark"), contentDescription = null, size = 14.dp, tint = Color.White, bounceOnEnter = true)
                        }
                    }
                }
            }
            SetupDivider()
        }
        SetupRow(stringResource(R.string.app_language))
        LazyRow(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf(SYSTEM_DEFAULT) + LanguageCodeToName.keys) { code ->
                val on = code == language
                Text(
                    LanguageCodeToName[code] ?: stringResource(R.string.system_default),
                    fontFamily = OppoSans,
                    fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) AppTheme.colorScheme.background else ink,
                    modifier = Modifier
                        .bounceClick {
                            setLanguage(code)
                            applyAppLanguage(context, code)
                        }
                        .clip(CircleShape)
                        .background(if (on) ink else ink.copy(alpha = 0.10f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** Android 13 and later keep each app's language themselves; before that MainActivity reads the saved one. */
private fun applyAppLanguage(context: Context, code: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    context.getSystemService(LocaleManager::class.java).applicationLocales =
        if (code == SYSTEM_DEFAULT) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(code)
}

@Composable
internal fun SourcesGroup() {
    val (lossless, setLossless) = rememberPreference(PreferArchiveFlacKey, defaultValue = true)
    val (saavn, setSaavn) = rememberPreference(EnableSaavnStreamingKey, defaultValue = true)
    var granted by remember { mutableStateOf(false) }
    val access = rememberLocalAudioPermission { granted = it }
    val local = granted || access.granted
    SetupCard {
        ToggleRow(R.string.setup_source_lossless, R.string.setup_source_lossless_desc, lossless, setLossless)
        SetupDivider()
        ToggleRow(R.string.setup_source_saavn, R.string.setup_source_saavn_desc, saavn, setSaavn)
        SetupDivider()
        SetupRow(stringResource(R.string.setup_source_youtube), stringResource(R.string.setup_source_youtube_desc)) { Tick(true) }
        SetupDivider()
        ToggleRow(R.string.setup_source_local, R.string.setup_source_local_desc, local) { if (!local) access.request() }
    }
}

@Composable
internal fun QualityGroup() {
    var quality by rememberEnumPreference(AudioQualityKey, defaultValue = AudioQuality.AUTO)
    val choices = listOf(
        Triple(AudioQuality.AUTO, R.string.setup_quality_auto, R.string.setup_quality_auto_desc),
        Triple(AudioQuality.HIGH, R.string.setup_quality_high, R.string.setup_quality_high_desc),
        Triple(AudioQuality.LOW, R.string.setup_quality_low, R.string.setup_quality_low_desc),
    )
    // Settings may hold a finer step than these three; it counts as High here.
    val chosen = choices.indexOfFirst { it.first == quality }.takeIf { it >= 0 } ?: 1
    SetupCard {
        Spacer(Modifier.height(8.dp))
        SetupSegments(choices.map { stringResource(it.second) }, chosen, onChoose = { quality = choices[it].first })
        Caption(choices[chosen].third)
    }
}

@Composable
internal fun PermissionsGroup() {
    val context = LocalContext.current
    fun notificationsAllowed() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun unrestricted() = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    fun installsAllowed() = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    var notifications by remember { mutableStateOf(notificationsAllowed()) }
    var battery by remember { mutableStateOf(unrestricted()) }
    var installs by remember { mutableStateOf(BuildConfig.GITHUB_UPDATER_ENABLED && installsAllowed()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifications = notificationsAllowed()
        battery = unrestricted()
        installs = BuildConfig.GITHUB_UPDATER_ENABLED && installsAllowed()
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifications = it }
    fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }
    }
    SetupCard {
        ToggleRow(R.string.perm_notif_title, R.string.perm_notif_desc, notifications) {
            if (notifications || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            } else {
                ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        SetupDivider()
        ToggleRow(R.string.setup_battery, R.string.setup_battery_desc, battery) {
            open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        if (BuildConfig.GITHUB_UPDATER_ENABLED && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            SetupDivider()
            ToggleRow(R.string.perm_install_title, R.string.perm_install_desc, installs) {
                open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
            }
        }
    }
}

/** Things that need a screen of their own: the one picked here opens as setup ends. */
@Composable
internal fun ExtrasGroup(next: String?, onNext: (String?) -> Unit) {
    val extras = listOf(
        Triple(AppIntentRouter.ROUTE_CONNECTED_DEVICES, R.string.setup_connect_title, R.string.setup_connect_desc),
        Triple(AppIntentRouter.ROUTE_SPOTIFY, R.string.setup_import_spotify, R.string.setup_import_spotify_desc),
        Triple(AppIntentRouter.ROUTE_BACKUP, R.string.setup_import_file, R.string.setup_import_file_desc),
    )
    SetupCard {
        extras.forEachIndexed { index, (route, title, detail) ->
            if (index > 0) SetupDivider()
            SetupRow(stringResource(title), stringResource(detail), onClick = { onNext(if (next == route) null else route) }) { Tick(next == route) }
        }
    }
    Caption(R.string.setup_extras_note)
}
