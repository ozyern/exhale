@file:OptIn(zone.ien.hig.ExperimentalCupertinoApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.ozyern.exhale.core.updater

import android.content.Intent
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.ozyern.exhale.ui.component.LocalMenuState
import com.ozyern.exhale.ui.component.MoreMenuRow
import com.ozyern.exhale.ui.component.glass.specularRim
import com.ozyern.exhale.ui.component.glass.touchGlow
import com.ozyern.exhale.ui.utils.ExhaleMotion
import com.ozyern.exhale.ui.utils.bounceClick
import java.time.Instant
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.ui.component.ColorOsVersionText
import com.ozyern.exhale.ui.component.ExhaleGlowWordmark
import com.ozyern.exhale.ui.component.GlassCircleButton
import com.ozyern.exhale.ui.component.OppoSans
import com.ozyern.exhale.ui.component.UpdateArtwork
import com.ozyern.exhale.ui.component.frostedGlass
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.shape.CircleShape
import com.ozyern.exhale.ui.ios.compat.LocalContentColor
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.koin.androidx.compose.koinViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil3.compose.AsyncImage
import com.ozyern.exhale.BuildConfig
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.utils.MenuItemChrome
import com.ozyern.exhale.ui.utils.additiveChrome
import com.ozyern.exhale.viewmodels.UpdateViewModel
import zone.ien.hig.CupertinoButton
import zone.ien.hig.CupertinoButtonDefaults

/** What the page is showing, whatever the updater's own phase is called. */
private enum class Stage { CHECKING, CURRENT, AVAILABLE, TRANSFER, READY, FAILED, UNMANAGED }

private fun UpdateUiState.stage(): Stage = when {
    !enabled -> Stage.UNMANAGED
    phase == UpdatePhase.CHECKING -> Stage.CHECKING
    release == null -> if (error != null) Stage.FAILED else Stage.CURRENT
    phase == UpdatePhase.READY || phase == UpdatePhase.INSTALLING || phase == UpdatePhase.AWAITING_APPROVAL -> Stage.READY
    UpdatePolicy.isTransfer(phase) -> Stage.TRANSFER
    else -> Stage.AVAILABLE
}

@Composable
fun UpdateScreen(navController: NavHostController, viewModel: UpdateViewModel = koinViewModel()) {
    val real by viewModel.state.collectAsStateWithLifecycle()
    val preview by viewModel.preview.state.collectAsStateWithLifecycle()
    val state = preview ?: real
    val stage = state.stage()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val artwork = rememberLayerBackdrop()
    LaunchedEffect(Unit) { viewModel.check(manual = true) }

    var settled by remember { mutableStateOf(stage) }
    LaunchedEffect(stage) {
        if (settled == Stage.CHECKING && stage != Stage.CHECKING) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        settled = stage
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        UpdateArtwork(artwork)
        val working = stage == Stage.CHECKING || stage == Stage.TRANSFER
        AnimatedVisibility(working, enter = fadeIn(ExhaleMotion.settle()), exit = fadeOut(ExhaleMotion.settle())) { LightSweep() }
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            UpdateHeader(viewModel, artwork, onBack = { navController.navigateUp() })
            // The mark waits under the artwork's emblem while the check runs and rises over it with the answer.
            val rise by animateFloatAsState(if (stage == Stage.CHECKING) 0f else 1f, ExhaleMotion.settle(), label = "updateMarkRise")
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val mark = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            val free = (constraints.maxHeight - mark.height).coerceAtLeast(0)
                            mark.place((constraints.maxWidth - mark.width) / 2, (free * (0.86f - 0.80f * rise)).toInt())
                        }
                    },
            ) {
                UpdateMark(onHold = if (!UpdatePreview.available) null else ({
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.preview.next(scope)
                }))
            }
            UpdateCard(
                state = state,
                stage = stage,
                artwork = artwork,
                onPress = if (preview != null) ({ viewModel.preview.press(scope) }) else null,
                viewModel = viewModel,
                openNotes = { navController.navigate("settings/changelog") },
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun UpdateHeader(viewModel: UpdateViewModel, artwork: LayerBackdrop, onBack: () -> Unit) {
    val context = LocalContext.current
    val menu = LocalMenuState.current
    val pickApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val install = Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK_MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(install) }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlassCircleButton(onClick = onBack, size = 40.dp, modifier = Modifier.frostedGlass(artwork, CircleShape, tint = Color.White.copy(alpha = 0.10f), blur = 14.dp, rim = 0.2f)) {
            SymbolIcon(symbol = sf("chevron.left"), contentDescription = stringResource(R.string.back_content_desc))
        }
        Text(
            stringResource(R.string.exhale_update_title),
            color = Color.White,
            fontFamily = OppoSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        GlassCircleButton(
            onClick = {
                menu.showQuick {
                    var automatic by remember { mutableStateOf(getAutoUpdateCheckSetting(context)) }
                    var prereleases by remember { mutableStateOf(viewModel.includePrereleases) }
                    MoreMenuRow(stringResource(R.string.update_menu_auto), selected = automatic, onClick = {
                        automatic = !automatic
                        saveAutoUpdateCheckSetting(context, automatic)
                    })
                    MoreMenuRow(stringResource(R.string.update_menu_prerelease), selected = prereleases, onClick = {
                        prereleases = !prereleases
                        viewModel.includePrereleases = prereleases
                    })
                    MoreMenuRow(stringResource(R.string.update_menu_local), onClick = {
                        menu.dismiss()
                        pickApk.launch(arrayOf(APK_MIME))
                    })
                }
            },
            size = 40.dp,
            modifier = Modifier.frostedGlass(artwork, CircleShape, tint = Color.White.copy(alpha = 0.10f), blur = 14.dp, rim = 0.2f),
        ) {
            SymbolIcon(symbol = sf("ellipsis"), contentDescription = stringResource(R.string.more_options))
        }
    }
}

private const val APK_MIME = "application/vnd.android.package-archive"

/** The name over its version. Holding the version steps the preview on. */
@Composable
private fun UpdateMark(onHold: (() -> Unit)?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ExhaleGlowWordmark(fontSize = 54.sp)
        ColorOsVersionText(
            BuildConfig.VERSION_NAME,
            fontSize = 18.sp,
            modifier = Modifier
                .padding(top = 8.dp)
                .then(if (onHold == null) Modifier else Modifier.combinedClickable(
                    interactionSource = null,
                    indication = null,
                    onLongClick = onHold,
                    onClick = {},
                ))
                .padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}

/** A soft light crossing the artwork while something is under way. */
@Composable
private fun LightSweep() {
    val at by rememberInfiniteTransition(label = "updateLight").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_600, easing = FastOutSlowInEasing)),
        label = "updateLightAt",
    )
    Canvas(Modifier.fillMaxSize()) {
        val reach = size.width * 0.9f
        val centre = Offset(-reach + (size.width + 2 * reach) * at, size.height * (0.85f - 0.55f * at))
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.20f), Color.Transparent), centre, reach),
            radius = reach,
            center = centre,
            blendMode = BlendMode.Plus,
        )
    }
}

/** One card for every state: it stretches between them and its button stays where it is. */
@Composable
private fun UpdateCard(
    state: UpdateUiState,
    stage: Stage,
    artwork: LayerBackdrop,
    onPress: (() -> Unit)?,
    viewModel: UpdateViewModel,
    openNotes: () -> Unit,
) {
    val context = LocalContext.current
    var showNotes by rememberSaveable { mutableStateOf(false) }
    val release = state.release
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .frostedGlass(artwork, RoundedCornerShape(28.dp), tint = Color(0xFF14121C).copy(alpha = 0.52f))
            .animateContentSize(ExhaleMotion.settle())
            .padding(horizontal = 24.dp, vertical = 22.dp),
    ) {
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                (fadeIn(ExhaleMotion.settle()) + slideInVertically(ExhaleMotion.settle()) { it / 4 }) togetherWith
                    fadeOut(ExhaleMotion.crisp()) using SizeTransform(clip = false) { _, _ -> ExhaleMotion.settle() }
            },
            label = "updateStage",
        ) { shown -> UpdateHeadline(state, shown) }

        AnimatedVisibility(
            visible = release != null && showNotes,
            enter = fadeIn(ExhaleMotion.settle()) + expandVertically(ExhaleMotion.settle()),
            exit = fadeOut(ExhaleMotion.crisp()) + shrinkVertically(ExhaleMotion.settle()),
        ) {
            release?.let { ReleaseNotes(it) }
        }

        val label = when (stage) {
            Stage.CHECKING -> null
            Stage.CURRENT -> R.string.update_check
            Stage.AVAILABLE -> if (state.progress != null) R.string.update_resume else R.string.exhale_update_download
            Stage.TRANSFER -> R.string.update_pause
            Stage.READY -> R.string.exhale_update_install
            Stage.FAILED -> R.string.exhale_update_try_again
            Stage.UNMANAGED -> R.string.exhale_update_highlights
        }
        AnimatedVisibility(
            visible = label != null,
            enter = fadeIn(ExhaleMotion.settle()) + expandVertically(ExhaleMotion.settle()),
            exit = fadeOut(ExhaleMotion.crisp()) + shrinkVertically(ExhaleMotion.settle()),
        ) {
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                UpdatePill(
                    text = label?.let { stringResource(it) }.orEmpty(),
                    progress = state.progress.takeIf { stage == Stage.TRANSFER },
                ) {
                    when {
                        stage == Stage.UNMANAGED -> openNotes()
                        onPress != null -> onPress()
                        stage == Stage.AVAILABLE -> viewModel.download()
                        stage == Stage.TRANSFER -> viewModel.cancel()
                        stage == Stage.READY -> context.startActivity(Intent(context, UpdateInstallActivity::class.java))
                        else -> viewModel.check(manual = true)
                    }
                }
                val second = when {
                    release != null -> if (showNotes) R.string.exhale_update_hide_notes else R.string.update_whats_new
                    stage == Stage.UNMANAGED -> R.string.exhale_update_notes
                    else -> R.string.exhale_about_view_changelog
                }
                UpdatePill(stringResource(second), primary = false) {
                    when {
                        release != null -> showNotes = !showNotes
                        stage == Stage.UNMANAGED -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL)))
                        else -> openNotes()
                    }
                }
            }
        }
    }
}

private const val RELEASES_URL = "https://github.com/ozyern/exhale/releases"

@Composable
private fun UpdateHeadline(state: UpdateUiState, stage: Stage) {
    val context = LocalContext.current
    if (stage == Stage.CHECKING) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.exhale_update_checking), fontFamily = OppoSans, fontSize = 17.sp, color = Color.White, modifier = Modifier.weight(1f))
            CheckingRing()
        }
        return
    }
    val release = state.release
    val title = when (stage) {
        Stage.CURRENT -> stringResource(R.string.exhale_update_up_to_date)
        Stage.FAILED -> stringResource(R.string.exhale_update_failed)
        Stage.UNMANAGED -> stringResource(R.string.exhale_update_unmanaged)
        Stage.READY -> stringResource(R.string.update_ready)
        else -> stringResource(R.string.exhale_update_available, release?.version.orEmpty())
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontFamily = OppoSans, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.weight(1f, fill = false))
            if (stage == Stage.CURRENT) SymbolIcon(symbol = sf("checkmark"), contentDescription = null, size = 17.dp, tint = Color.White, bounceOnEnter = true)
        }
        Spacer(Modifier.height(4.dp))
        val detail = when (stage) {
            Stage.TRANSFER -> transferText(state)
            Stage.AVAILABLE, Stage.READY -> release?.let {
                stringResource(R.string.exhale_update_size_date, megabytes(it.asset.size), it.publishedAt.take(10))
            }
            else -> "Exhale_${BuildConfig.VERSION_NAME}_${BuildConfig.ARCHITECTURE}(${BuildConfig.GIT_COMMIT})"
        }
        Text(detail.orEmpty(), style = TextStyle(fontFamily = OppoSans, fontSize = 15.sp, color = Color.White.copy(alpha = 0.68f), fontFeatureSettings = "tnum"))
        val note = when {
            state.error != null -> stringResource(state.error.messageResource())
            stage == Stage.CURRENT -> remember(state) {
                runCatching { Instant.parse(getLastCheckedTime(context)).toEpochMilli() }.getOrNull()
                    ?.let { DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString() }
            }?.let { stringResource(R.string.update_last_checked, it) }
            else -> null
        }
        note?.let { Text(it, fontFamily = OppoSans, fontSize = 14.sp, color = Color.White.copy(alpha = 0.55f), modifier = Modifier.padding(top = 2.dp)) }
    }
}

private fun megabytes(bytes: Long): String = "%.1f".format(bytes / 1048576.0)

/** "12.3 of 41.5 MB, 3.2 MB/s": the speed is what arrived between the last two reports, smoothed. */
@Composable
private fun transferText(state: UpdateUiState): String {
    val size = state.release?.asset?.size ?: return ""
    val arrived = ((state.progress ?: 0f) * size).toLong()
    var speed by remember(size) { mutableStateOf(0.0) }
    val last = remember(size) { longArrayOf(0L, 0L) }
    LaunchedEffect(arrived) {
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - last[1]
        if (last[1] != 0L && elapsed < MIN_SPEED_SAMPLE_MS) return@LaunchedEffect
        if (last[1] != 0L && arrived > last[0]) {
            val measured = (arrived - last[0]) * 1000.0 / elapsed
            speed = if (speed == 0.0) measured else speed * 0.6 + measured * 0.4
        }
        last[0] = arrived
        last[1] = now
    }
    return when (state.phase) {
        UpdatePhase.QUEUED -> stringResource(R.string.updater_waiting)
        UpdatePhase.VERIFYING -> stringResource(R.string.updater_verifying)
        else -> if (speed > 0) stringResource(R.string.update_transfer_speed, megabytes(arrived), megabytes(size), megabytes(speed.toLong()))
            else stringResource(R.string.update_transfer, megabytes(arrived), megabytes(size))
    }
}

private const val MIN_SPEED_SAMPLE_MS = 400L

@Composable
private fun CheckingRing() {
    val turn by rememberInfiniteTransition(label = "updateRing").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1_000, easing = LinearEasing)),
        label = "updateRingTurn",
    )
    Canvas(Modifier.size(20.dp).graphicsLayer { rotationZ = turn }) {
        drawArc(
            Brush.sweepGradient(listOf(Color.Transparent, Color.White)),
            startAngle = 40f, sweepAngle = 300f, useCenter = false,
            style = Stroke(2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun ReleaseNotes(release: UpdateRelease) {
    Column(Modifier.padding(top = 14.dp).heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            if (release.description.isNotBlank()) {
                Text(release.description, fontFamily = OppoSans, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
            }
            UpdateChangelog(release)
        }
    }
}

/** ColorOS's pair of buttons: a pale one, which fills up as a download runs, and a clear one under it. */
@Composable
private fun UpdatePill(text: String, primary: Boolean = true, progress: Float? = null, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val filling by animateFloatAsState(progress?.coerceIn(0f, 1f) ?: 1f, ExhaleMotion.settle(), label = "updatePillFill")
    Box(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .bounceClick {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            }
            .touchGlow(CircleShape, reach = 0.5f)
            .drawBehind {
                if (!primary) {
                    drawRect(Color.White.copy(alpha = 0.10f))
                } else {
                    if (progress != null) drawRect(Color.White.copy(alpha = 0.22f))
                    drawRect(
                        Brush.verticalGradient(listOf(Color(0xFFD2D2D6), Color(0xFFEDEDEF))),
                        size = size.copy(width = size.width * filling),
                    )
                }
            }
            .then(if (primary) Modifier else Modifier.specularRim(CircleShape, strength = 0.3f))
            .semantics { progress?.let { progressBarRangeInfo = ProgressBarRangeInfo(it, 0f..1f) } },
        contentAlignment = Alignment.Center,
    ) {
        // Black on the pale part and white ahead of it, so the label reads wherever the fill has got to.
        @Composable
        fun Label(color: Color, modifier: Modifier) = Text(
            if (progress != null) "$text  ${(progress * 100).toInt()}%" else text,
            style = TextStyle(fontFamily = OppoSans, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = color, fontFeatureSettings = "tnum", textAlign = TextAlign.Center),
            modifier = modifier.fillMaxWidth(),
        )
        if (!primary) Label(Color.White, Modifier) else {
            if (progress != null) Label(Color.White, Modifier)
            Label(Color(0xFF141414), Modifier.drawWithContent { clipRect(right = size.width * filling) { this@drawWithContent.drawContent() } })
        }
    }
}

@Composable
internal fun UpdateSummary(release: UpdateRelease, compact: Boolean = false) {
    val shape = ContinuousRoundedRectangle(20.dp)
    if (!compact) {
        if (release.imageUrl != null) AsyncImage(model = release.imageUrl, contentDescription = null,
            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).aspectRatio(16f / 9f).clip(shape), contentScale = ContentScale.Fit)
        else Box(Modifier.fillMaxWidth().height(100.dp).clip(shape).background(AppTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            SymbolIcon(symbol = sf("arrow.down.circle"), contentDescription = null, size = 48.dp)
        }
        Spacer(Modifier.height(16.dp))
    }
    val dark = AppTheme.colorScheme.surface.luminance() < 0.5f
    Text(stringResource(R.string.update_to_v, release.version), fontWeight = FontWeight.Bold,
        style = if (compact) AppTheme.typography.titleLarge else AppTheme.typography.headlineSmall,
        modifier = Modifier.semantics { heading() }.additiveChrome(compact && dark, strength = MenuItemChrome))
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.updater_release_details, release.publishedAt.take(10), "%.1f".format(release.asset.size / 1048576.0)),
        style = AppTheme.typography.bodySmall, color = AppTheme.colorScheme.onSurfaceVariant)
    if (release.description.isNotBlank()) {
        Spacer(Modifier.height(12.dp))
        Text(if (compact) release.description.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(220) else release.description,
            style = AppTheme.typography.bodyMedium, maxLines = if (compact) 3 else Int.MAX_VALUE)
    }
}

@Composable
private fun UpdateChangelog(release: UpdateRelease) {
    for (section in release.changelog) {
        Text(section.title, style = AppTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() })
        section.items.forEach { item -> Text("• $item", modifier = Modifier.padding(bottom = 8.dp), style = AppTheme.typography.bodyMedium) }
    }
}

@Composable
internal fun ReleaseLink(release: UpdateRelease) {
    val context = LocalContext.current
    if (release.releaseUrl.isNotBlank()) {
        CupertinoButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.releaseUrl))) },
            colors = CupertinoButtonDefaults.plainButtonColors()) {
            Text(stringResource(R.string.updater_view_release))
        }
    }
}

@Composable
internal fun UpdateStatus(state: UpdateUiState) {
    state.error?.let { Text(stringResource(it.messageResource()), color = AppTheme.colorScheme.error, style = AppTheme.typography.bodyMedium) }
    val label = when (state.phase) {
        UpdatePhase.QUEUED -> stringResource(R.string.updater_waiting)
        UpdatePhase.DOWNLOADING -> state.progress?.let { stringResource(R.string.downloading_percent, (it * 100).toInt()) } ?: stringResource(R.string.downloading_update)
        UpdatePhase.VERIFYING -> stringResource(R.string.updater_verifying)
        UpdatePhase.INSTALLING -> stringResource(R.string.updater_installing)
        UpdatePhase.AWAITING_APPROVAL -> stringResource(R.string.updater_approval)
        UpdatePhase.READY -> stringResource(R.string.update_ready)
        UpdatePhase.INSTALLED -> stringResource(R.string.updater_installed)
        else -> null
    }
    if (label != null) Text(label, style = AppTheme.typography.bodyMedium)
    if (state.phase in setOf(UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING, UpdatePhase.QUEUED)) {
        val progress = state.progress?.coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().height(5.dp).clip(ContinuousRoundedRectangle(3.dp)).background(AppTheme.colorScheme.surfaceContainerHigh)
            .semantics { progressBarRangeInfo = progress?.let { ProgressBarRangeInfo(it, 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate }) {
            if (progress != null) Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(AppTheme.colorScheme.primary))
        }
    }
}

@Composable
internal fun UpdateActions(state: UpdateUiState, onDownload: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val busy = UpdatePolicy.isTransfer(state.phase)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CupertinoButton(onClick = {
            if (state.phase == UpdatePhase.READY) context.startActivity(Intent(context, UpdateInstallActivity::class.java)) else onDownload()
        }, enabled = state.enabled && !busy && state.phase != UpdatePhase.CHECKING && state.phase != UpdatePhase.INSTALLED) {
            Text(stringResource(if (state.phase == UpdatePhase.READY) R.string.install else R.string.update_available))
        }
        if (state.phase in setOf(UpdatePhase.QUEUED, UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING)) {
            CupertinoButton(onClick = onCancel, colors = CupertinoButtonDefaults.plainButtonColors()) { Text(stringResource(R.string.cancel)) }
        }
    }
}

private fun UpdateFailure.messageResource(): Int = when (this) {
    UpdateFailure.NETWORK -> R.string.check_internet_connection
    UpdateFailure.RATE_LIMIT -> R.string.updater_rate_limit
    UpdateFailure.STORAGE -> R.string.updater_storage
    UpdateFailure.VERIFICATION -> R.string.updater_verification_failed
    UpdateFailure.INCOMPATIBLE -> R.string.updater_incompatible
    UpdateFailure.INSTALL_BLOCKED -> R.string.updater_blocked
    UpdateFailure.INSTALL_CANCELLED -> R.string.updater_cancelled
    UpdateFailure.INSTALL_FAILED -> R.string.updater_install_failed
    UpdateFailure.UNAVAILABLE -> R.string.updater_unavailable
    UpdateFailure.METADATA -> R.string.updater_metadata_failed
}
