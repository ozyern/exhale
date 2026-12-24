/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.settings

import com.ozyern.exhale.desktop.ui.signature
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.ozyern.exhale.desktop.appIcon
import com.ozyern.exhale.desktop.data.AppInfo
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.AppStorage
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.data.ReleaseInfo
import com.ozyern.exhale.desktop.data.SystemShell
import com.ozyern.exhale.desktop.data.UpdateChecker
import com.ozyern.exhale.desktop.data.UpdateDownload
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.feedIntro
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.graphics.lerp as lerpColor

private enum class UpdateStatus { Checking, UpToDate, Available, Failed }

private enum class UpdatePreview(val status: UpdateStatus) {
    Checking(UpdateStatus.Checking),
    UpToDate(UpdateStatus.UpToDate),
    Available(UpdateStatus.Available),
    Downloading(UpdateStatus.Available),
    Verifying(UpdateStatus.Available),
    Ready(UpdateStatus.Available),
    Failed(UpdateStatus.Failed),
}

private const val PreviewTaps = 5

private fun percent(download: UpdateDownload.Downloading): Int =
    if (download.total > 0) (download.bytes * 100 / download.total).toInt().coerceIn(0, 100) else 0

/** This page's colours, from the theme's. */
private data class UpdatePalette(
    val accent: Color,
    val onAccent: Color,
    val green: Color,
    val sheet: Color,
    val label: Color = SettingsStyle.Label,
    val secondary: Color = SettingsStyle.SecondaryLabel,
    val tertiary: Color = Color(0x66EBEBF5),
    val separator: Color = SettingsStyle.Separator,
    val buttonFill: Color = Color.White.copy(alpha = 0.11f),
    val red: Color = Color(0xFFFF453A),
    val scrim: Color = Color.Black.copy(alpha = 0.46f),
    val track: Color = Color.White.copy(alpha = 0.10f),
    val hover: Color = Color.White.copy(alpha = 0.04f),
)

private val LocalPalette = compositionLocalOf { UpdatePalette(Color.White, Color.Black, Color.White, Color.Black) }

@Composable
private fun updateText(size: Float, weight: FontWeight = FontWeight.Normal): TextStyle =
    MaterialTheme.typography.bodyMedium.copy(fontSize = size.sp, fontWeight = weight, lineHeight = (size * 1.38f).sp, letterSpacing = 0.sp)

/**
 * Software Update: the release on its picture, one clear status and what to do about it, the automatic
 * check, and the releases before it with their notes. Behind it is the one checker: newer Windows
 * releases on GitHub, downloaded, checked against their published SHA-256, and handed to the installer.
 */
@Composable
internal fun UpdatesPage(progress: () -> Float) {
    val scope = rememberCoroutineScope()
    val settings = LocalSettings.current
    val scheme = MaterialTheme.colorScheme
    val theme = settings.signature
    val look = if (theme != null) {
        UpdatePalette(theme.accent, theme.onAccent, theme.accent, if (settings.pureBlack) SettingsStyle.CardOnBlack else theme.control)
    } else {
        UpdatePalette(scheme.primary, scheme.onPrimary, Color(0xFF30D158), if (settings.pureBlack) SettingsStyle.CardOnBlack else Color(0xFF232326))
    }
    val available by UpdateChecker.available.collectAsState()
    val lastChecked by UpdateChecker.lastChecked.collectAsState()
    val download by UpdateChecker.download.collectAsState()
    var releases by remember { mutableStateOf<List<ReleaseInfo>?>(null) }
    var checking by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var notesFor by remember { mutableStateOf<ReleaseInfo?>(null) }

    fun check() {
        if (checking) return
        checking = true
        failure = null
        scope.launch {
            UpdateChecker.releases()
                .onSuccess { list ->
                    releases = list
                    UpdateChecker.available.value = list.firstOrNull()?.takeIf { UpdateChecker.isNewer(it.tag) }
                }
                .onFailure { failure = it.message ?: "GitHub couldn't be reached." }
            checking = false
        }
    }
    LaunchedEffect(Unit) { check() }

    // Tapping the version steps through every state the page can be in, with nothing really downloaded.
    var preview by remember { mutableStateOf<UpdatePreview?>(null) }
    var badgeTaps by remember { mutableIntStateOf(0) }
    val sample = remember(releases) { releases?.firstOrNull() ?: ReleaseInfo("v${AppInfo.VERSION}", null, AppInfo.RELEASES_URL) }
    fun step() {
        badgeTaps++
        if (preview != null || badgeTaps >= PreviewTaps) {
            preview = UpdatePreview.entries.getOrNull((preview?.ordinal ?: -1) + 1)
            if (preview == null) badgeTaps = 0
        }
    }

    val update = preview?.let { sample.takeIf { _ -> it >= UpdatePreview.Available && it != UpdatePreview.Failed } } ?: available.takeIf { preview == null }
    val shownDownload = when (preview) {
        null -> download
        UpdatePreview.Downloading -> UpdateDownload.Downloading(sample, 61_000_000, 98_000_000, 7_400_000)
        UpdatePreview.Verifying -> UpdateDownload.Verifying(sample)
        UpdatePreview.Ready -> UpdateDownload.Ready(sample, java.io.File(""), verified = true)
        else -> UpdateDownload.Idle
    }
    val status = preview?.status ?: when {
        checking -> UpdateStatus.Checking
        update != null -> UpdateStatus.Available
        failure != null -> UpdateStatus.Failed
        releases != null -> UpdateStatus.UpToDate
        else -> UpdateStatus.Checking
    }
    val installed = releases?.firstOrNull { it.tag.trimStart('v', 'V') == AppInfo.VERSION }

    CompositionLocalProvider(LocalPalette provides look) {
        Column(Modifier.widthIn(max = 780.dp).fillMaxWidth().padding(top = 6.dp)) {
            val progressNow = shownDownload.takeIf { update != null }
            ReleaseHero(
                title = if (update != null && status == UpdateStatus.Available) "Exhale ${update.version()}" else "Software Update",
                status = when {
                    status == UpdateStatus.Checking -> "Checking for updates"
                    status == UpdateStatus.Failed -> "Couldn't reach GitHub"
                    status == UpdateStatus.UpToDate -> "Exhale is up to date"
                    progressNow is UpdateDownload.Downloading -> "Downloading, ${percent(progressNow)}%"
                    progressNow is UpdateDownload.Verifying -> "Checking the download"
                    progressNow is UpdateDownload.Ready -> "Ready to install"
                    else -> "A new version is available"
                },
                badge = preview?.let { "Preview: ${it.name}" } ?: "Version ${AppInfo.VERSION}",
                tall = true,
                ring = when {
                    status == UpdateStatus.Checking || progressNow is UpdateDownload.Verifying -> HeroRing.Sweep
                    status == UpdateStatus.Failed -> HeroRing.Broken
                    progressNow is UpdateDownload.Downloading -> HeroRing.Part(percent(progressNow) / 100f)
                    status == UpdateStatus.UpToDate || progressNow is UpdateDownload.Ready -> HeroRing.Whole
                    else -> HeroRing.None
                },
                onBadge = ::step,
            )
            Spacer(Modifier.height(16.dp))

            UpdateGroup(Modifier.feedIntro(0.6f, progress)) {
                StatusBlock(
                    status = status,
                    update = update,
                    installed = installed,
                    failure = failure ?: "Check your connection and try again.",
                    download = shownDownload,
                    onInstall = { file -> if (preview != null) true.also { step() } else UpdateChecker.install(file) },
                    onCheck = { if (preview != null) step() else check() },
                    onDownload = { release -> if (preview != null) step() else downloadJob = scope.launch { UpdateChecker.downloadInstaller(release) } },
                    onCancel = { downloadJob?.cancel() },
                    onNotes = { notesFor = it },
                )
            }
            Footnote("Exhale checks github.com/ozyern/exhale for Windows releases. Updates install to your user folder, so no administrator password is needed, and your library and settings stay as they are.")

            Spacer(Modifier.height(22.dp))
            UpdateGroup(Modifier.feedIntro(1.2f, progress)) {
                UpdateRow(
                    title = "Check for updates automatically",
                    subtitle = "Look for a new version each time Exhale opens.",
                    trailing = { GlassSwitch(settings.checkUpdates, { value -> AppSettings.update { it.copy(checkUpdates = value) } }, look.accent) },
                )
                UpdateSeparator()
                UpdateRow(title = "Update channel", trailing = { Text("Stable", style = updateText(13.5f), color = look.secondary) })
                UpdateSeparator()
                UpdateRow(
                    title = "Last checked",
                    subtitle = relativeCheck(lastChecked),
                    trailing = { UpdateButton(if (checking) "Checking…" else "Check now", enabled = !checking, onClick = ::check) },
                )
            }

            Spacer(Modifier.height(26.dp))
            UpdateSectionLabel("Earlier releases", Modifier.feedIntro(1.8f, progress))
            UpdateGroup(Modifier.feedIntro(1.8f, progress)) {
                HistoryRows(releases, onOpen = { notesFor = it })
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.padding(start = 4.dp).feedIntro(2.2f, progress)) {
                UpdateLink("All releases on GitHub…") { SystemShell.open(AppInfo.RELEASES_URL) }
            }
        }

        notesFor?.let { release ->
            NotesSheet(
                release = release,
                isUpdate = release.tag == update?.tag,
                isInstalled = release.tag.trimStart('v', 'V') == AppInfo.VERSION,
                onDismiss = { notesFor = null },
            )
        }
    }
}

private fun relativeCheck(at: Long?): String {
    if (at == null) return "Not checked yet"
    val minutes = (System.currentTimeMillis() - at) / 60_000L
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${minutes / 60} hr ago"
        else -> DateTimeFormatter.ofPattern("d MMM 'at' HH:mm", Locale.getDefault()).format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
    }
}

private fun releaseDate(at: Instant?): String? =
    at?.let { DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault()).format(it.atZone(ZoneId.systemDefault())) }

private fun ReleaseInfo.version(): String = tag.trimStart('v', 'V')

/** The app, where it stands, and the one thing to do about it. */
@Composable
private fun StatusBlock(
    status: UpdateStatus,
    update: ReleaseInfo?,
    installed: ReleaseInfo?,
    failure: String?,
    download: UpdateDownload,
    onInstall: (java.io.File) -> Boolean,
    onCheck: () -> Unit,
    onDownload: (ReleaseInfo) -> Unit,
    onCancel: () -> Unit,
    onNotes: (ReleaseInfo) -> Unit,
) {
    val look = LocalPalette.current
    val state = when {
        update == null -> UpdateDownload.Idle
        download is UpdateDownload.Downloading && download.release.tag == update.tag -> download
        download is UpdateDownload.Verifying && download.release.tag == update.tag -> download
        download is UpdateDownload.Ready && download.release.tag == update.tag -> download
        download is UpdateDownload.Failed && download.release.tag == update.tag -> download
        else -> UpdateDownload.Idle
    }
    var failedToStart by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIconTile(62.dp)
        Spacer(Modifier.width(16.dp))
        AnimatedContent(
            targetState = status,
            transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(120)) },
            modifier = Modifier.weight(1f),
            label = "update_update_status",
        ) { shown ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                when (shown) {
                    UpdateStatus.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                        UpdateSpinner(15.dp, look.secondary)
                        Spacer(Modifier.width(10.dp))
                        Text("Checking for updates…", style = updateText(14f), color = look.label)
                    }
                    UpdateStatus.UpToDate -> {
                        Text("Exhale is up to date", style = updateText(15f, FontWeight.SemiBold), color = look.label)
                        Text("Exhale ${AppInfo.VERSION} (${AppInfo.commit})", style = updateText(12.5f), color = look.secondary)
                        installed?.let { UpdateLink("What's new") { onNotes(it) } }
                    }
                    UpdateStatus.Failed -> {
                        Text("Unable to check for updates", style = updateText(15f, FontWeight.SemiBold), color = look.label)
                        Text(failure.orEmpty(), style = updateText(12.5f), color = look.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    UpdateStatus.Available -> update?.let { release ->
                        Text("Exhale ${release.version()}", style = updateText(15f, FontWeight.SemiBold), color = look.label)
                        Text(
                            listOfNotNull(release.installer?.let { AppStorage.format(it.size) }, releaseDate(release.publishedAt)).joinToString(" — "),
                            style = updateText(12.5f),
                            color = look.secondary,
                        )
                        UpdateLink("What's new") { onNotes(release) }
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        when {
            status == UpdateStatus.Failed -> UpdateButton("Try again", onClick = onCheck)
            status == UpdateStatus.Available && update != null -> when (state) {
                UpdateDownload.Idle -> UpdateButton("Update now", primary = true) { onDownload(update) }
                is UpdateDownload.Failed -> UpdateButton("Try again", primary = true) { onDownload(update) }
                is UpdateDownload.Ready -> UpdateButton("Restart now", primary = true) { failedToStart = !onInstall(state.file) }
                else -> Unit
            }
            else -> Unit
        }
    }

    // Download progress sits under the status, with what is left of it.
    if (status == UpdateStatus.Available) {
        when (state) {
            is UpdateDownload.Downloading -> {
                UpdateSeparator(inset = 0.dp)
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
                    val fraction = if (state.total > 0) (state.bytes.toFloat() / state.total).coerceIn(0f, 1f) else 0f
                    Text("Downloading Exhale ${state.release.version()}…", style = updateText(13.5f), color = look.label)
                    Spacer(Modifier.height(9.dp))
                    UpdateProgressBar(fraction)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val remaining = if (state.bytesPerSecond > 0 && state.total > 0) (state.total - state.bytes) / state.bytesPerSecond else null
                        Text(
                            buildString {
                                append("${AppStorage.format(state.bytes)} of ${AppStorage.format(state.total)}")
                                remaining?.let {
                                    append(" — ")
                                    append(if (it < 60) "About $it seconds remaining" else "About ${(it + 30) / 60} minutes remaining")
                                }
                            },
                            style = updateText(12.5f),
                            color = look.secondary,
                            modifier = Modifier.weight(1f),
                        )
                        UpdateButton("Cancel", onClick = onCancel)
                    }
                }
            }
            is UpdateDownload.Verifying -> {
                UpdateSeparator(inset = 0.dp)
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    UpdateSpinner(14.dp, look.secondary)
                    Spacer(Modifier.width(10.dp))
                    Text("Verifying the download against its published checksum…", style = updateText(13.5f), color = look.label)
                }
            }
            is UpdateDownload.Ready -> {
                UpdateSeparator(inset = 0.dp)
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(NavIcons.Check, contentDescription = null, tint = look.green, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (state.verified) "Downloaded and verified. Exhale will close while the installer runs." else "Downloaded. Exhale will close while the installer runs.",
                            style = updateText(13.5f),
                            color = look.label,
                        )
                    }
                    if (failedToStart) {
                        Spacer(Modifier.height(6.dp))
                        Text("Windows wouldn't start the installer. Try again, or run it from GitHub.", style = updateText(12.5f), color = look.red)
                    }
                }
            }
            is UpdateDownload.Failed -> {
                UpdateSeparator(inset = 0.dp)
                Text(state.message, style = updateText(13f), color = look.red, modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp))
            }
            UpdateDownload.Idle -> Unit
        }
    }
}

@Composable
private fun HistoryRows(releases: List<ReleaseInfo>?, onOpen: (ReleaseInfo) -> Unit) {
    val look = LocalPalette.current
    when {
        releases == null -> UpdateRow(title = "Loading release history…", trailing = { UpdateSpinner(14.dp, look.secondary) })
        releases.isEmpty() -> UpdateRow(title = "No Windows releases have been published yet.")
        else -> releases.take(8).forEachIndexed { index, release ->
            if (index > 0) UpdateSeparator()
            val current = release.version() == AppInfo.VERSION
            UpdateRow(
                title = "Exhale ${release.version()}",
                subtitle = releaseDate(release.publishedAt),
                onClick = { onOpen(release) },
                trailing = {
                    if (current) {
                        Icon(NavIcons.Check, contentDescription = null, tint = look.green, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Installed", style = updateText(12.5f), color = look.secondary)
                        Spacer(Modifier.width(10.dp))
                    }
                    Icon(NavIcons.ChevronRight, contentDescription = null, tint = look.tertiary, modifier = Modifier.size(16.dp))
                },
            )
        }
    }
}

/** The app icon on its tile. */
@Composable
private fun AppIconTile(size: Dp) {
    val shape = RoundedCornerShape(size * 0.23f)
    Box(Modifier.size(size).shadow(size * 0.09f, shape).clip(shape).background(Color(0xFF141116)), contentAlignment = Alignment.Center) {
        Image(appIcon, contentDescription = "Exhale", modifier = Modifier.size(size * 0.86f).clip(CircleShape))
    }
}

@Composable
private fun UpdateGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .animateContentSize(spring(dampingRatio = 1f, stiffness = 500f))
            .settingsGroup(),
        content = content,
    )
}

@Composable
private fun UpdateRow(
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val look = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .background(if (hovered) look.hover else Color.Transparent)
                        .hoverable(interaction)
                        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .heightIn(min = SettingsStyle.RowHeight)
            .padding(horizontal = SettingsStyle.RowPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = updateText(15f), color = look.label)
            subtitle?.let { Text(it, style = updateText(12.5f), color = look.secondary) }
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Composable
private fun UpdateSeparator(inset: Dp = SettingsStyle.RowPadding) {
    Box(Modifier.padding(horizontal = inset).fillMaxWidth().height(1.dp).background(LocalPalette.current.separator))
}

@Composable
private fun UpdateSectionLabel(text: String, modifier: Modifier = Modifier) {
    SectionLabel(text, modifier)
}

@Composable
private fun Footnote(text: String) {
    Text(text, style = updateText(12f), color = LocalPalette.current.tertiary, modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp))
}

@Composable
private fun UpdateLink(text: String, onClick: () -> Unit) {
    val look = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Text(
        text,
        style = updateText(12.5f).copy(textDecoration = if (hovered) TextDecoration.Underline else TextDecoration.None),
        color = look.accent,
        modifier = Modifier
            .padding(top = 2.dp)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    )
}

/** A pill: the accent for the thing to do, a quiet plate otherwise. */
@Composable
private fun UpdateButton(text: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val look = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .elasticPress(interaction)
            .clip(CircleShape)
            .background(if (primary) look.accent else look.buttonFill)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .heightIn(min = 34.dp)
            .padding(horizontal = 18.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = updateText(13f, FontWeight.Medium), color = if (primary) look.onAccent else look.label, maxLines = 1)
    }
}

@Composable
private fun UpdateProgressBar(fraction: Float) {
    val look = LocalPalette.current
    val shown by animateFloatAsState(fraction, spring(dampingRatio = 1f, stiffness = 200f), label = "update_progress")
    Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(look.track)) {
        Box(Modifier.fillMaxWidth(shown).height(5.dp).clip(CircleShape).background(look.accent))
    }
}

/** The twelve-spoke activity indicator. The spokes step rather than spin, as the real one does. */
@Composable
private fun UpdateSpinner(size: Dp, color: Color) {
    val step = rememberInfiniteTransition(label = "update_spinner").animateFloat(
        initialValue = 0f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(tween(1_000, easing = LinearEasing)),
        label = "update_spinner_step",
    )
    Canvas(Modifier.size(size)) {
        val lead = step.value.toInt() % 12
        val outer = this.size.minDimension / 2f
        val inner = outer * 0.48f
        val stroke = outer * 0.19f
        for (i in 0 until 12) {
            val age = ((lead - i) % 12 + 12) % 12
            val angle = (i * 30f - 90f) * (PI.toFloat() / 180f)
            drawLine(
                color = color.copy(alpha = color.alpha * (1f - age / 12f * 0.82f)),
                start = Offset(center.x + cos(angle) * inner, center.y + sin(angle) * inner),
                end = Offset(center.x + cos(angle) * (outer - stroke / 2f), center.y + sin(angle) * (outer - stroke / 2f)),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** Covers the whole window, so the sheet can dim everything behind it. */
private object WholeWindow : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset = IntOffset.Zero
}

/** A version's notes in a sheet over the window, with Done as the default button. Esc or a click outside closes it. */
@Composable
private fun NotesSheet(release: ReleaseInfo, isUpdate: Boolean, isInstalled: Boolean, onDismiss: () -> Unit) {
    val look = LocalPalette.current
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 420f)) }
    val shape = RoundedCornerShape(14.dp)

    Popup(
        popupPositionProvider = WholeWindow,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
        onKeyEvent = {
            if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                onDismiss()
                true
            } else {
                false
            }
        },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }
                .background(look.scrim)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth(0.9f)
                    .heightIn(max = 660.dp)
                    .graphicsLayer {
                        val a = appear.value
                        val s = 0.94f + 0.06f * a
                        scaleX = s
                        scaleY = s
                        translationY = (1f - a) * (-18).dp.toPx()
                    }
                    .shadow(30.dp, shape)
                    .clip(shape)
                    .background(look.sheet)
                    .border(0.5.dp, look.separator, shape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIconTile(46.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                isUpdate -> "What's New in Exhale ${release.version()}"
                                else -> "Exhale ${release.version()}"
                            },
                            style = updateText(16f, FontWeight.SemiBold),
                            color = look.label,
                        )
                        Text(
                            listOfNotNull(releaseDate(release.publishedAt), if (isInstalled) "Installed on this PC" else null).joinToString(" — "),
                            style = updateText(12.5f),
                            color = look.secondary,
                        )
                    }
                }
                UpdateSeparator(inset = 0.dp)
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                ) {
                    if (release.notes.isBlank()) {
                        Text("No release notes were published with this version.", style = updateText(13.5f), color = look.secondary)
                    } else {
                        MarkdownText(release.notes)
                    }
                }
                UpdateSeparator(inset = 0.dp)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UpdateButton("View on GitHub") { SystemShell.open(release.url) }
                    Spacer(Modifier.width(8.dp))
                    UpdateButton("Done", primary = true, onClick = onDismiss)
                }
            }
        }
    }
}

/** The release notes' Markdown: headings, bullet lists, bold, code and links. */
@Composable
private fun MarkdownText(markdown: String) {
    val look = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        markdown.lines().forEach { raw ->
            val line = raw.trimEnd()
            val trimmed = line.trimStart()
            when {
                trimmed.isEmpty() -> Spacer(Modifier.height(4.dp))
                trimmed.startsWith("### ") -> Text(inline(trimmed.removePrefix("### "), look.accent), style = updateText(14f, FontWeight.SemiBold), color = look.label, modifier = Modifier.padding(top = 8.dp))
                trimmed.startsWith("## ") -> Text(inline(trimmed.removePrefix("## "), look.accent), style = updateText(15f, FontWeight.Bold), color = look.label, modifier = Modifier.padding(top = 10.dp))
                trimmed.startsWith("# ") -> Text(inline(trimmed.removePrefix("# "), look.accent), style = updateText(17f, FontWeight.Bold), color = look.label, modifier = Modifier.padding(top = 10.dp))
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    val indent = (line.length - trimmed.length) / 2
                    Row(Modifier.padding(start = (indent * 18).dp)) {
                        Text("•", style = updateText(13.5f, FontWeight.Bold), color = look.secondary, modifier = Modifier.width(16.dp))
                        Text(inline(trimmed.drop(2), look.accent), style = updateText(13.5f), color = look.label)
                    }
                }
                else -> Text(inline(trimmed, look.accent), style = updateText(13.5f), color = look.label)
            }
        }
    }
}

private val InlineMarkdown = Regex("""\*\*(.+?)\*\*|`([^`]+)`|\[([^\]]+)]\(([^)]+)\)""")

private fun inline(text: String, accent: Color): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    InlineMarkdown.findAll(text).forEach { match ->
        append(text.substring(cursor, match.range.first))
        val (bold, code, linkText) = match.destructured
        when {
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold) }
            code.isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = accent.copy(alpha = 0.12f))) { append(code) }
            linkText.isNotEmpty() -> withStyle(SpanStyle(color = accent)) { append(linkText) }
        }
        cursor = match.range.last + 1
    }
    append(text.substring(cursor))
}
