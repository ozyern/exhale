/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.screens.settings

import com.ozyern.exhale.ui.component.settingsGlyph
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.ozyern.exhale.BuildConfig
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.AskBeforeReplacingQueueKey
import com.ozyern.exhale.constants.AudioNormalizationKey
import com.ozyern.exhale.constants.AudioQuality
import com.ozyern.exhale.constants.AudioQualityKey
import com.ozyern.exhale.constants.AutoDjMixingEnabledKey
import com.ozyern.exhale.constants.AutoDownloadOnLikeKey
import com.ozyern.exhale.constants.AutoSkipNextOnErrorKey
import com.ozyern.exhale.constants.CrossfadeEnabledKey
import com.ozyern.exhale.constants.EnableGoogleCastKey
import com.ozyern.exhale.constants.KeepScreenOn
import com.ozyern.exhale.constants.PauseOnMute
import com.ozyern.exhale.constants.PeakProtectionKey
import com.ozyern.exhale.constants.PersistentQueueKey
import com.ozyern.exhale.constants.RememberShuffleAndRepeatKey
import com.ozyern.exhale.constants.ResumeOnBluetoothConnectKey
import com.ozyern.exhale.constants.SimilarContent
import com.ozyern.exhale.constants.SkipSilenceKey
import com.ozyern.exhale.ui.component.EnumDialog
import com.ozyern.exhale.ui.component.IosSettingsGroup
import com.ozyern.exhale.ui.component.IosSettingsItem
import com.ozyern.exhale.ui.ios.compat.Switch
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val (audioQuality, onAudioQualityChange) = rememberEnumPreference(
        AudioQualityKey,
        defaultValue = AudioQuality.AUTO
    )
    val (crossfadeEnabled) = rememberPreference(
        CrossfadeEnabledKey,
        defaultValue = false
    )
    val (autoDjMixingEnabled) = rememberPreference(
        AutoDjMixingEnabledKey,
        defaultValue = false
    )
    val (persistentQueue, onPersistentQueueChange) = rememberPreference(
        PersistentQueueKey,
        defaultValue = true
    )
    val (skipSilence, onSkipSilenceChange) = rememberPreference(
        SkipSilenceKey,
        defaultValue = false
    )
    // 8D, from Exhale master: on/off here and in the queue's toggles, with its speed and width.
    val (eightD, onEightDChange) = rememberPreference(com.ozyern.exhale.constants.EightDEnabledKey, false)
    val (eightDAuto, onEightDAutoChange) = rememberPreference(com.ozyern.exhale.constants.EightDAutoHeadphonesKey, false)
    val (eightDSpeed, onEightDSpeedChange) = rememberPreference(
        com.ozyern.exhale.constants.EightDRotationHzKey,
        com.ozyern.exhale.playback.EightDAudioProcessor.DEFAULT_ROTATION_HZ,
    )
    val (eightDDepth, onEightDDepthChange) = rememberPreference(
        com.ozyern.exhale.constants.EightDDepthKey,
        com.ozyern.exhale.playback.EightDAudioProcessor.DEFAULT_DEPTH,
    )
    val (audioNormalization, onAudioNormalizationChange) = rememberPreference(
        AudioNormalizationKey,
        defaultValue = true
    )
    val (peakProtection, onPeakProtectionChange) = rememberPreference(
        PeakProtectionKey,
        defaultValue = true
    )

    val (enableGoogleCast, onEnableGoogleCastChange) = rememberPreference(
        key = EnableGoogleCastKey,
        defaultValue = true
    )

    val (autoDownloadOnLike, onAutoDownloadOnLikeChange) = rememberPreference(
        AutoDownloadOnLikeKey,
        defaultValue = false
    )
    val (saveDownloadsToMusic, onSaveDownloadsToMusicChange) = rememberPreference(
        com.ozyern.exhale.constants.SaveDownloadsToMusicFolderKey,
        defaultValue = true
    )
    val (similarContentEnabled, similarContentEnabledChange) = rememberPreference(
        key = SimilarContent,
        defaultValue = true
    )
    val (autoSkipNextOnError, onAutoSkipNextOnErrorChange) = rememberPreference(
        AutoSkipNextOnErrorKey,
        defaultValue = false
    )
    val (rememberShuffleAndRepeat, onRememberShuffleAndRepeatChange) = rememberPreference(
        RememberShuffleAndRepeatKey,
        defaultValue = true
    )
    val (askBeforeReplacingQueue, onAskBeforeReplacingQueueChange) = rememberPreference(
        AskBeforeReplacingQueueKey,
        defaultValue = false
    )
    val (pauseOnMute, onPauseOnMuteChange) = rememberPreference(
        PauseOnMute,
        defaultValue = false
    )
    val (resumeOnBluetoothConnect, onResumeOnBluetoothConnectChange) = rememberPreference(
        ResumeOnBluetoothConnectKey,
        defaultValue = false
    )
    val (keepScreenOn, onKeepScreenOnChange) = rememberPreference(
        KeepScreenOn,
        defaultValue = false
    )
    val (premiumAudio, onPremiumAudioChange) = rememberPreference(
        com.ozyern.exhale.constants.PremiumAudioKey,
        defaultValue = false
    )
    val (innerTubeCookie) = rememberPreference(com.ozyern.exhale.constants.InnerTubeCookieKey, "")
    val (showLyricPreview, onShowLyricPreviewChange) = rememberPreference(
        com.ozyern.exhale.constants.ShowLyricPreviewKey,
        defaultValue = true
    )
    val (motionCovers, onMotionCoversChange) = rememberPreference(
        com.ozyern.exhale.constants.MotionCoversKey,
        defaultValue = true
    )
    val (showBestPart, onShowBestPartChange) = rememberPreference(
        com.ozyern.exhale.constants.ShowBestPartKey,
        defaultValue = true
    )
    val (showTotalDuration, onShowTotalDurationChange) = rememberPreference(
        com.ozyern.exhale.constants.ShowTotalDurationKey,
        defaultValue = false
    )
    var showAudioQualityDialog by remember {
        mutableStateOf(false)
    }

    if (showAudioQualityDialog) {
        EnumDialog(
            onDismiss = { showAudioQualityDialog = false },
            onSelect = {
                onAudioQualityChange(it)
                showAudioQualityDialog = false
            },
            title = stringResource(R.string.audio_quality),
            current = audioQuality,
            values = AudioQuality.values().toList(),
            valueText = {
                when (it) {
                    AudioQuality.AUTO -> stringResource(R.string.audio_quality_auto)
                    AudioQuality.HIGH -> stringResource(R.string.audio_quality_high)
                    AudioQuality.LOW -> stringResource(R.string.audio_quality_low)
                }
            }
        )
    }

    SettingsLazyPage(
        navController = navController,
        title = stringResource(R.string.player_and_audio),
        horizontalPadding = 16.dp,
    ) {
        item(key = "player_settings_content") {
            Column {
                IosSettingsGroup(
                    title = "Sound",
                    items = buildList {
                        add(IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_quality),
                            title = { Text(stringResource(R.string.audio_quality)) },
                            description = {
                                Text(
                                    when (audioQuality) {
                                        AudioQuality.AUTO -> stringResource(R.string.audio_quality_auto)
                                        AudioQuality.HIGH -> stringResource(R.string.audio_quality_high)
                                        AudioQuality.LOW -> stringResource(R.string.audio_quality_low)
                                    }
                                )
                            },
                            onClick = { showAudioQualityDialog = true }
                        ))
                        // Only a signed-in account can be offered Premium's stream.
                        if (innerTubeCookie.isNotBlank()) {
                            add(IosSettingsItem(
                                icon = settingsGlyph(R.drawable.glyph_gem),
                                title = { Text(stringResource(R.string.premium_audio)) },
                                description = { Text(stringResource(R.string.premium_audio_desc)) },
                                trailingContent = {
                                    Switch(
                                        checked = premiumAudio,
                                        onCheckedChange = onPremiumAudioChange
                                    )
                                },
                                onClick = { onPremiumAudioChange(!premiumAudio) }
                            ))
                        }
                        add(IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_level),
                            title = { Text(stringResource(R.string.audio_normalization)) },
                            trailingContent = {
                                Switch(
                                    checked = audioNormalization,
                                    onCheckedChange = onAudioNormalizationChange
                                )
                            },
                            onClick = { onAudioNormalizationChange(!audioNormalization) }
                        ))
                        add(IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_level),
                            title = { Text(stringResource(R.string.peak_protection)) },
                            description = { Text(stringResource(R.string.peak_protection_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = peakProtection,
                                    onCheckedChange = onPeakProtectionChange
                                )
                            },
                            onClick = { onPeakProtectionChange(!peakProtection) }
                        ))
                        add(IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_silence),
                            title = { Text(stringResource(R.string.skip_silence)) },
                            description = { Text(stringResource(R.string.skip_silence_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = skipSilence,
                                    onCheckedChange = onSkipSilenceChange
                                )
                            },
                            onClick = { onSkipSilenceChange(!skipSilence) }
                        ))
                        add(IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_spatial),
                            title = { Text(stringResource(R.string.queue_8d_audio)) },
                            description = { Text(stringResource(R.string.eight_d_audio_desc)) },
                            trailingContent = {
                                Switch(checked = eightD, onCheckedChange = onEightDChange)
                            },
                            onClick = { onEightDChange(!eightD) }
                        ))
                        add(IosSettingsItem(
                            title = { Text(stringResource(R.string.eight_d_auto_headphones)) },
                            description = { Text(stringResource(R.string.eight_d_auto_headphones_desc)) },
                            trailingContent = {
                                Switch(checked = eightDAuto, onCheckedChange = onEightDAutoChange)
                            },
                            onClick = { onEightDAutoChange(!eightDAuto) }
                        ))
                        if (eightD) {
                            val lap = 1f / eightDSpeed.coerceAtLeast(0.01f)
                            add(IosSettingsItem(
                                title = { Text("Speed") },
                                description = {
                                    Column {
                                        Text("One lap every ${"%.0f".format(lap)} s")
                                        com.ozyern.exhale.ui.ios.compat.Slider(
                                            value = eightDSpeed,
                                            onValueChange = onEightDSpeedChange,
                                            valueRange = com.ozyern.exhale.playback.EightDAudioProcessor.MIN_ROTATION_HZ..
                                                com.ozyern.exhale.playback.EightDAudioProcessor.MAX_ROTATION_HZ,
                                        )
                                    }
                                },
                            ))
                            add(IosSettingsItem(
                                title = { Text("Width") },
                                description = {
                                    Column {
                                        Text("${(eightDDepth * 100).toInt()}%")
                                        com.ozyern.exhale.ui.ios.compat.Slider(
                                            value = eightDDepth,
                                            onValueChange = onEightDDepthChange,
                                            valueRange = 0.3f..1f,
                                        )
                                    }
                                },
                            ))
                        }
                        add(IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_mixer),
                            title = { Text(stringResource(R.string.exhale_equalizer)) },
                            description = { Text(stringResource(R.string.exhale_equalizer_desc)) },
                            onClick = { navController.navigate("settings/equalizer") }
                        ))
                    }
                )

                Spacer(modifier = Modifier.height(27.dp))

                IosSettingsGroup(
                    title = "Transitions & output",
                    items = buildList {
                        add(IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_crossfade),
                            title = { Text(stringResource(R.string.song_transitions)) },
                            description = {
                                Text(
                                    stringResource(
                                        when {
                                            !crossfadeEnabled -> R.string.transition_off
                                            autoDjMixingEnabled -> R.string.transition_automix
                                            else -> R.string.crossfade
                                        }
                                    )
                                )
                            },
                            onClick = { navController.navigate("settings/song_transitions") }
                        ))
                        // Only show Cast setting in GMS builds (not in F-Droid/FOSS)
                        if (BuildConfig.CAST_AVAILABLE) {
                            add(IosSettingsItem(
                                icon = settingsGlyph(R.drawable.glyph_cast),
                                title = { Text(stringResource(R.string.google_cast)) },
                                description = { Text(stringResource(R.string.google_cast_description)) },
                                trailingContent = {
                                    Switch(
                                        checked = enableGoogleCast,
                                        onCheckedChange = onEnableGoogleCastChange
                                    )
                                },
                                onClick = { onEnableGoogleCastChange(!enableGoogleCast) }
                            ))
                        }
                    }
                )

                Spacer(modifier = Modifier.height(27.dp))

                IosSettingsGroup(
                    title = "Queue & autoplay",
                    items = listOf(
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_queue_keep),
                            title = { Text(stringResource(R.string.persistent_queue)) },
                            description = { Text(stringResource(R.string.persistent_queue_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = persistentQueue,
                                    onCheckedChange = onPersistentQueueChange
                                )
                            },
                            onClick = { onPersistentQueueChange(!persistentQueue) }
                        ),
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_similar),
                            title = { Text(stringResource(R.string.enable_similar_content)) },
                            description = { Text(stringResource(R.string.similar_content_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = similarContentEnabled,
                                    onCheckedChange = similarContentEnabledChange
                                )
                            },
                            onClick = { similarContentEnabledChange(!similarContentEnabled) }
                        ),
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_shuffle),
                            title = { Text(stringResource(R.string.remember_shuffle_and_repeat)) },
                            description = { Text(stringResource(R.string.remember_shuffle_and_repeat_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = rememberShuffleAndRepeat,
                                    onCheckedChange = onRememberShuffleAndRepeatChange
                                )
                            },
                            onClick = { onRememberShuffleAndRepeatChange(!rememberShuffleAndRepeat) }
                        ),
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_queue_ask),
                            title = { Text(stringResource(R.string.ask_before_replacing_queue)) },
                            description = { Text(stringResource(R.string.ask_before_replacing_queue_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = askBeforeReplacingQueue,
                                    onCheckedChange = onAskBeforeReplacingQueueChange
                                )
                            },
                            onClick = { onAskBeforeReplacingQueueChange(!askBeforeReplacingQueue) }
                        ),
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_skip),
                            title = { Text(stringResource(R.string.auto_skip_next_on_error)) },
                            description = { Text(stringResource(R.string.auto_skip_next_on_error_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = autoSkipNextOnError,
                                    onCheckedChange = onAutoSkipNextOnErrorChange
                                )
                            },
                            onClick = { onAutoSkipNextOnErrorChange(!autoSkipNextOnError) }
                        )
                    )
                )

                Spacer(modifier = Modifier.height(27.dp))

                IosSettingsGroup(
                    title = "Downloads",
                    items = listOf(
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_heart),
                            title = { Text(stringResource(R.string.auto_download_on_like)) },
                            description = { Text(stringResource(R.string.auto_download_on_like_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = autoDownloadOnLike,
                                    onCheckedChange = onAutoDownloadOnLikeChange
                                )
                            },
                            onClick = { onAutoDownloadOnLikeChange(!autoDownloadOnLike) }
                        ),
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_save_to),
                            title = { Text(stringResource(R.string.save_downloads_to_music)) },
                            description = { Text(stringResource(R.string.save_downloads_to_music_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = saveDownloadsToMusic,
                                    onCheckedChange = onSaveDownloadsToMusicChange
                                )
                            },
                            onClick = { onSaveDownloadsToMusicChange(!saveDownloadsToMusic) }
                        )
                    )
                )

                Spacer(modifier = Modifier.height(27.dp))

                IosSettingsGroup(
                    title = "Local music",
                    items = buildList {
                        add(IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_scan),
                            title = { Text(stringResource(R.string.scan_local_files)) },
                            description = { Text(stringResource(R.string.scan_local_files_desc)) },
                            onClick = { navController.navigate("settings/scan_music") }
                        ))
                    }
                )

                Spacer(modifier = Modifier.height(27.dp))

                IosSettingsGroup(
                    title = "Behaviour",
                    items = listOf(
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_mute_pause),
                            title = { Text(stringResource(R.string.pause_music_when_media_is_muted)) },
                            trailingContent = {
                                Switch(
                                    checked = pauseOnMute,
                                    onCheckedChange = onPauseOnMuteChange
                                )
                            },
                            onClick = { onPauseOnMuteChange(!pauseOnMute) }
                        ),
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_bluetooth),
                            title = { Text(stringResource(R.string.resume_on_bluetooth_connect)) },
                            trailingContent = {
                                Switch(
                                    checked = resumeOnBluetoothConnect,
                                    onCheckedChange = onResumeOnBluetoothConnectChange
                                )
                            },
                            onClick = { onResumeOnBluetoothConnectChange(!resumeOnBluetoothConnect) }
                        ),
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_screen_on),
                            title = { Text(stringResource(R.string.keep_screen_on_when_player_is_expanded)) },
                            trailingContent = {
                                Switch(
                                    checked = keepScreenOn,
                                    onCheckedChange = onKeepScreenOnChange
                                )
                            },
                            onClick = { onKeepScreenOnChange(!keepScreenOn) }
                        ),
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_duration),
                            title = { Text(stringResource(R.string.show_total_duration)) },
                            description = { Text(stringResource(R.string.show_total_duration_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = showTotalDuration,
                                    onCheckedChange = onShowTotalDurationChange
                                )
                            },
                            onClick = { onShowTotalDurationChange(!showTotalDuration) }
                        ),
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_best_part),
                            title = { Text(stringResource(R.string.show_best_part)) },
                            description = { Text(stringResource(R.string.show_best_part_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = showBestPart,
                                    onCheckedChange = onShowBestPartChange
                                )
                            },
                            onClick = { onShowBestPartChange(!showBestPart) }
                        ),
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_lyrics),
                            title = { Text(stringResource(R.string.show_lyric_preview)) },
                            description = { Text(stringResource(R.string.show_lyric_preview_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = showLyricPreview,
                                    onCheckedChange = onShowLyricPreviewChange
                                )
                            },
                            onClick = { onShowLyricPreviewChange(!showLyricPreview) }
                        ),
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_motion),
                            title = { Text(stringResource(R.string.motion_covers)) },
                            description = { Text(stringResource(R.string.motion_covers_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = motionCovers,
                                    onCheckedChange = onMotionCoversChange
                                )
                            },
                            onClick = { onMotionCoversChange(!motionCovers) }
                        )
                    )
                )

                Spacer(modifier = Modifier.height(27.dp))

                IosSettingsGroup(
                    title = stringResource(R.string.advanced),
                    items = listOf(
                        IosSettingsItem(
                            icon = settingsGlyph(R.drawable.glyph_advanced),
                            title = { Text(stringResource(R.string.advanced)) },
                            description = { Text(stringResource(R.string.advanced_settings_desc)) },
                            onClick = { navController.navigate("settings/player/advanced") }
                        )
                    )
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
