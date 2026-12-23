/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.screens.settings

import com.ozyern.exhale.ui.component.settingsGlyph
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.StudioLyricsBlurKey
import com.ozyern.exhale.constants.LyricsGlowEffectKey
import com.ozyern.exhale.constants.FlamingoBrightSingingWordsKey
import com.ozyern.exhale.constants.FlamingoWordSwellKey
import com.ozyern.exhale.constants.FlamingoGlowColorKey
import com.ozyern.exhale.constants.LyricsStandardBlurKey
import com.ozyern.exhale.ui.component.IosSettingsGroup
import com.ozyern.exhale.ui.component.IosSettingsItem
import com.ozyern.exhale.ui.ios.compat.Switch
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.lyricsflow.immersive.StageStyle
import com.ozyern.exhale.utils.rememberPreference
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.constants.LyricsAnimationStyle
import com.ozyern.exhale.constants.LyricsAnimationStyleKey
import com.ozyern.exhale.ui.component.EnumDialog
import com.ozyern.exhale.ui.component.ColorPickerDialog
import com.ozyern.exhale.ui.component.lyricsStyleLabel
import androidx.compose.runtime.saveable.rememberSaveable

/** Lyrics look: glow and the two blur modes. Kept apart from the animation style and text layout. */
@Composable
fun LyricsSettingsScreen(navController: NavController) {
    val (animationStyle, selectAnimationStyle) = rememberEnumPreference(LyricsAnimationStyleKey, com.ozyern.exhale.constants.DefaultLyricsAnimationStyle)
    var showStyleDialog by rememberSaveable { mutableStateOf(false) }
    if (showStyleDialog) {
        EnumDialog(
            onDismiss = { showStyleDialog = false },
            onSelect = { selectAnimationStyle(it); showStyleDialog = false },
            title = stringResource(R.string.lyrics_animation_style),
            current = animationStyle,
            values = LyricsAnimationStyle.entries,
            valueText = { lyricsStyleLabel(it) },
        )
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val credentials = remember(context) { context.getSharedPreferences("lyrics_credentials", android.content.Context.MODE_PRIVATE) }
    var paxKey by remember { mutableStateOf(credentials.getString("paxsenix_api_key", "").orEmpty()) }
    val (glow, onGlowChange) = rememberPreference(LyricsGlowEffectKey, defaultValue = true)
    val (brightSingingWords, onBrightSingingWordsChange) = rememberPreference(FlamingoBrightSingingWordsKey, defaultValue = true)
    val (wordSwell, onWordSwellChange) = rememberPreference(FlamingoWordSwellKey, defaultValue = true)
    val (glowColorInt, onGlowColorChange) = rememberPreference(FlamingoGlowColorKey, defaultValue = Color.White.toArgb())
    val glowColor = Color(glowColorInt)
    var showGlowColorPicker by rememberSaveable { mutableStateOf(false) }
    val (appleBlur, onAppleBlurChange) = rememberPreference(StudioLyricsBlurKey, defaultValue = true)
    val (standardBlur, onStandardBlurChange) = rememberPreference(LyricsStandardBlurKey, defaultValue = false)

    if (showGlowColorPicker) {
        ColorPickerDialog(
            initialColor = glowColor,
            title = stringResource(R.string.flamingo_glow_color),
            onDismiss = { showGlowColorPicker = false },
            onConfirm = {
                onGlowColorChange(it.toArgb())
                showGlowColorPicker = false
            },
            defaultColor = Color.White,
            onReset = {
                onGlowColorChange(Color.White.toArgb())
                showGlowColorPicker = false
            },
        )
    }

    SettingsPage(navController = navController, title = stringResource(R.string.lyrics), horizontalPadding = 16.dp) {
        IosSettingsGroup(title = stringResource(R.string.lyrics_animation_style), items = listOf(
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_lyrics_center),
                title = { Text(lyricsStyleLabel(animationStyle)) },
                description = { Text(stringResource(R.string.lyrics_centered_scroll_description)) },
                onClick = { showStyleDialog = true },
            ),
        ))
        LyricsFontSettings()
        if (animationStyle == LyricsAnimationStyle.FLAMINGO) {
            IosSettingsGroup(title = stringResource(R.string.lyrics_style_flamingo), items = listOf(
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_bright),
                    title = { Text(stringResource(R.string.flamingo_bright_singing_words)) },
                    description = { Text(stringResource(R.string.flamingo_bright_singing_words_desc)) },
                    trailingContent = { Switch(checked = brightSingingWords, onCheckedChange = onBrightSingingWordsChange) },
                    onClick = { onBrightSingingWordsChange(!brightSingingWords) },
                ),
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_swell),
                    title = { Text(stringResource(R.string.flamingo_word_swell)) },
                    description = { Text(stringResource(R.string.flamingo_word_swell_desc)) },
                    trailingContent = { Switch(checked = wordSwell, onCheckedChange = onWordSwellChange) },
                    onClick = { onWordSwellChange(!wordSwell) },
                ),
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_drop),
                    title = { Text(stringResource(R.string.flamingo_glow_color)) },
                    description = { Text(stringResource(R.string.flamingo_glow_color_desc)) },
                    trailingContent = {
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(glowColor)
                                .border(1.dp, Color.Gray, CircleShape),
                        )
                    },
                    onClick = { showGlowColorPicker = true },
                ),
            ))
        }
        var stageBeams by rememberPreference(com.ozyern.exhale.constants.ImmersiveBeamsKey, defaultValue = true)
        var stageEmerald by rememberPreference(com.ozyern.exhale.constants.ImmersiveEmeraldKey, defaultValue = true)
        var stageClock by rememberPreference(com.ozyern.exhale.constants.ImmersiveClockKey, defaultValue = true)
        var stageIcons by rememberPreference(com.ozyern.exhale.constants.ImmersiveWordIconsKey, defaultValue = true)
        var stageCalm by rememberPreference(com.ozyern.exhale.constants.ImmersiveCalmKey, defaultValue = false)
        var stageStyleId by rememberPreference(com.ozyern.exhale.constants.ImmersiveStyleKey, defaultValue = StageStyle.Tunnel.id)
        val stageStyle = StageStyle.of(stageStyleId)
        val inTunnel = stageStyle == StageStyle.Tunnel
        var showStageStyles by rememberSaveable { mutableStateOf(false) }
        if (showStageStyles) {
            EnumDialog(
                onDismiss = { showStageStyles = false },
                onSelect = { stageStyleId = it.id; showStageStyles = false },
                title = stringResource(R.string.immersive_style),
                current = stageStyle,
                values = StageStyle.entries,
                valueText = { stringResource(it.label) },
            )
        }
        val signature = com.ozyern.exhale.ui.theme.LocalSignature.current
        IosSettingsGroup(title = stringResource(R.string.immersive_lyrics), items = listOfNotNull(
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_palette),
                title = { Text(stringResource(R.string.immersive_style)) },
                description = { Text(stringResource(stageStyle.label)) },
                onClick = { showStageStyles = true },
            ),
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_ring),
                title = { Text(stringResource(R.string.immersive_beams)) },
                description = { Text(stringResource(R.string.immersive_beams_desc)) },
                trailingContent = { Switch(checked = stageBeams, onCheckedChange = { stageBeams = it }) },
                onClick = { stageBeams = !stageBeams },
            ).takeIf { inTunnel },
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_gem),
                title = { Text(stringResource(signature?.beamsName ?: R.string.immersive_emerald)) },
                description = { Text(stringResource(signature?.beamsDetail ?: R.string.immersive_emerald_desc)) },
                trailingContent = { Switch(checked = stageEmerald, onCheckedChange = { stageEmerald = it }) },
                onClick = { stageEmerald = !stageEmerald },
            ).takeIf { inTunnel && signature != null && stageBeams },
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_timer),
                title = { Text(stringResource(R.string.immersive_clock)) },
                description = { Text(stringResource(R.string.immersive_clock_desc)) },
                trailingContent = { Switch(checked = stageClock, onCheckedChange = { stageClock = it }) },
                onClick = { stageClock = !stageClock },
            ).takeIf { stageStyle.keepsClock },
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_heart),
                title = { Text(stringResource(R.string.immersive_icons)) },
                description = { Text(stringResource(R.string.immersive_icons_desc)) },
                trailingContent = { Switch(checked = stageIcons, onCheckedChange = { stageIcons = it }) },
                onClick = { stageIcons = !stageIcons },
            ).takeIf { inTunnel },
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_motion),
                title = { Text(stringResource(R.string.immersive_calm)) },
                description = { Text(stringResource(R.string.immersive_calm_desc)) },
                trailingContent = { Switch(checked = stageCalm, onCheckedChange = { stageCalm = it }) },
                onClick = { stageCalm = !stageCalm },
            ),
        ))
        val (onMediaCard, setOnMediaCard) = rememberPreference(com.ozyern.exhale.constants.LyricsOnMediaCardKey, defaultValue = true)
        val (liveSpace, setLiveSpace) = rememberPreference(com.ozyern.exhale.constants.EnableLockScreenLyricsKey, defaultValue = true)
        val (overlay, setOverlay) = rememberPreference(com.ozyern.exhale.constants.LockScreenLyricsOverlayKey, defaultValue = true)
        val lockContext = androidx.compose.ui.platform.LocalContext.current
        IosSettingsGroup(title = "Lyrics outside the app", items = listOf(
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_lock),
                title = { Text("Lyrics on the lock-screen music card") },
                description = { Text("The line being sung shows on the media card in place of the artist") },
                trailingContent = { Switch(checked = onMediaCard, onCheckedChange = setOnMediaCard) },
                onClick = { setOnMediaCard(!onMediaCard) },
            ),
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_live),
                title = { Text("Live Space lyrics on the lock screen") },
                description = { Text("Publishes the whole song's timed lyrics for the lock-screen lyric page and the Live Alert capsule") },
                trailingContent = { Switch(checked = liveSpace, onCheckedChange = setLiveSpace) },
                onClick = { setLiveSpace(!liveSpace) },
            ),
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_phone_lock),
                title = { Text("Lyrics screen over the lock screen") },
                description = { Text(if (com.ozyern.exhale.playback.LockScreenLyrics.canShow(lockContext)) "Shown when the screen turns off while music plays" else "Needs \"Display over other apps\" — tap to allow") },
                trailingContent = { Switch(checked = overlay, onCheckedChange = setOverlay) },
                onClick = {
                    if (!com.ozyern.exhale.playback.LockScreenLyrics.canShow(lockContext)) {
                        runCatching {
                            lockContext.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:" + lockContext.packageName),
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    } else setOverlay(!overlay)
                },
            ),
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_eye),
                title = { Text("Preview the lock-screen lyrics") },
                onClick = { com.ozyern.exhale.playback.LockScreenLyrics.preview(lockContext) },
            ),
        ))
        IosSettingsGroup(title = "Lyrics sources", items = listOf(
            IosSettingsItem(
                icon = settingsGlyph(R.drawable.glyph_priority),
                title = { Text("Provider order and availability") },
                description = { Text("Drag to reorder sources and enable or disable each provider") },
                onClick = { navController.navigate("settings/content/advanced") },
            ),
        ))
        com.ozyern.exhale.ui.ios.compat.OutlinedTextField(
            value = paxKey,
            onValueChange = {
                paxKey = it
                credentials.edit().putString("paxsenix_api_key", it.trim()).apply()
            },
            label = { Text("PaxSenix API key") },
            supportingText = { Text("Used by PaxSenix Spotify and Musixmatch sources") },
            singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
        )
        IosSettingsGroup(
            title = "Lyrics effects",
            items = listOf(
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_highlight),
                    title = { Text(stringResource(R.string.lyrics_glow_effect)) },
                    description = { Text(stringResource(R.string.lyrics_glow_effect_desc)) },
                    trailingContent = { Switch(checked = glow, onCheckedChange = onGlowChange) },
                    onClick = { onGlowChange(!glow) },
                ),
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_blur),
                    title = { Text(stringResource(R.string.studio_lyrics_blur)) },
                    description = { Text(stringResource(R.string.studio_lyrics_blur_desc)) },
                    trailingContent = { Switch(checked = appleBlur, onCheckedChange = onAppleBlurChange) },
                    onClick = { onAppleBlurChange(!appleBlur) },
                ),
                IosSettingsItem(
                    icon = settingsGlyph(R.drawable.glyph_blur),
                    title = { Text(stringResource(R.string.standard_lyrics_blur)) },
                    description = { Text(stringResource(R.string.studio_lyrics_blur_desc)) },
                    trailingContent = { Switch(checked = standardBlur, onCheckedChange = onStandardBlurChange) },
                    onClick = { onStandardBlurChange(!standardBlur) },
                ),
            ),
        )
        Spacer(Modifier.height(32.dp))
    }
}
