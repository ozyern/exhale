/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

import android.content.Context
import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.ozyern.exhale.BuildConfig
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.connect.ConnectStatus
import com.ozyern.exhale.constants.EnableSaavnStreamingKey
import com.ozyern.exhale.constants.EnabledModulesKey
import com.ozyern.exhale.constants.PreferArchiveFlacKey
import com.ozyern.exhale.core.getActiveAudioOutput
import com.ozyern.exhale.phoneconnect.PhoneConnect
import com.ozyern.exhale.ui.component.OppoSans
import com.ozyern.exhale.ui.component.SettingsGlyph
import com.ozyern.exhale.ui.component.glass.touchGlow
import com.ozyern.exhale.ui.component.groupedCard
import com.ozyern.exhale.ui.component.rememberDuotone
import com.ozyern.exhale.ui.component.settingsGlyph
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.ui.player.audioQualityLabel
import com.ozyern.exhale.ui.player.rememberLiveAudioFormat
import com.ozyern.exhale.ui.utils.bounceClick
import com.ozyern.exhale.ui.utils.combinedBounceClick
import com.ozyern.exhale.utils.rememberPreference
import com.ozyern.exhale.wear.WatchHandoff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private val TileShape = RoundedCornerShape(24.dp)
private val PlainShape = ContinuousRoundedRectangle(24.dp)
private val TabularFigures = TextStyle(fontFeatureSettings = "tnum")
private val TileGap = 12.dp

/** What this Exhale is and is doing right now, two cards to a row; each opens the page it reports on. */
@Composable
internal fun AboutBento(navController: NavController, onCopyBuildInfo: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TileGap)) {
        BentoRow(0) {
            VersionTile(Modifier.weight(1f).fillMaxHeight(), onCopyBuildInfo) { navController.navigate("settings/changelog") }
            EngineTile(Modifier.weight(1f).fillMaxHeight()) { navController.navigate("settings/bit_perfect") }
        }
        BentoRow(1) {
            SourcesTile(Modifier.weight(1f).fillMaxHeight()) { navController.navigate("settings/player/jio") }
            StorageTile(Modifier.weight(1f).fillMaxHeight()) { navController.navigate("settings/storage") }
        }
        BentoRow(2) {
            ConnectTile(Modifier.weight(1f).fillMaxHeight()) { navController.navigate("settings/connected_devices") }
            BentoTile(
                icon = R.drawable.glyph_model,
                label = stringResource(R.string.about_tile_architecture),
                value = BuildConfig.ARCHITECTURE,
                detail = if (rememberAboutGlass() != null) {
                    stringResource(R.string.about_tile_commit, BuildConfig.GIT_COMMIT)
                } else {
                    "Kotlin ${KotlinVersion.CURRENT}, Compose ${BuildConfig.COMPOSE_VERSION}"
                },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { navController.navigate("settings/commits") }
        }
    }
}

/** Two cards as tall as the taller one, risen into place one row after another the first time. */
@Composable
private fun BentoRow(index: Int, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    var shown by rememberSaveable { mutableStateOf(false) }
    val entry = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (shown) return@LaunchedEffect
        shown = true
        entry.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 320f - 70f * index))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max)
            .graphicsLayer {
                alpha = entry.value.coerceIn(0f, 1f)
                translationY = (1f - entry.value) * (28 + 14 * index).dp.toPx()
            },
        horizontalArrangement = Arrangement.spacedBy(TileGap),
        content = content,
    )
}

@Composable
private fun BentoTile(
    @DrawableRes icon: Int,
    label: String,
    value: String,
    detail: String,
    modifier: Modifier = Modifier,
    extra: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val glass = rememberAboutGlass()
    if (glass == null) {
        PlainTile(icon, label, value, detail, modifier, extra, onClick)
        return
    }
    Column(
        modifier
            .combinedBounceClick(onLongClick = onLongClick, onClick = onClick)
            .touchGlow(TileShape, reach = 0.9f)
            .aboutPane(TileShape, glass.tile, glass.tileRim, glass.tileRimFar)
            .heightIn(min = 156.dp)
            .padding(16.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .aboutPane(CircleShape, listOf(glass.chip, glass.chip), glass.glyph.copy(alpha = 0.26f), glass.glyph.copy(alpha = 0.05f)),
        ) {
            Image(rememberDuotone(icon, glass.glyph), contentDescription = null, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            label, fontFamily = OppoSans, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium,
            color = IosTheme.colors.secondaryLabel, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(
            value, style = TabularFigures, fontFamily = OppoSans, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold,
            letterSpacing = (-0.02).em, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp),
        )
        Text(
            detail, style = TabularFigures, fontFamily = OppoSans, fontSize = 13.sp, lineHeight = 17.sp, color = IosTheme.colors.secondaryLabel,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp),
        )
        extra?.invoke()
    }
}

/** The tile on the theme's own settings plate. */
@Composable
private fun PlainTile(
    @DrawableRes icon: Int,
    label: String,
    value: String,
    detail: String,
    modifier: Modifier,
    extra: (@Composable () -> Unit)?,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .bounceClick(onClick = onClick)
            .touchGlow(PlainShape, reach = 0.9f)
            .groupedCard(PlainShape)
            .heightIn(min = 132.dp)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            SettingsGlyph(settingsGlyph(icon), Modifier.size(20.dp))
            Text(
                label, fontFamily = OppoSans, fontSize = 14.sp, color = IosTheme.colors.secondaryLabel,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.weight(1f).heightIn(min = 14.dp))
        Text(value, fontFamily = OppoSans, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            detail, fontFamily = OppoSans, fontSize = 13.sp, lineHeight = 17.sp, color = IosTheme.colors.secondaryLabel,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp),
        )
        extra?.invoke()
    }
}

@Composable
private fun VersionTile(modifier: Modifier, onCopy: () -> Unit, onClick: () -> Unit) = BentoTile(
    icon = if (rememberAboutGlass() != null) R.drawable.glyph_whats_new else R.drawable.glyph_info,
    label = stringResource(R.string.about_tile_version),
    value = BuildConfig.VERSION_NAME,
    detail = BuildConfig.BUILD_TYPE.replaceFirstChar { it.uppercase() } + " " + exhaleBuildFlavor.uppercase() + (if (rememberAboutGlass() != null) " · " else "\n") +
        stringResource(R.string.about_tile_build, BuildConfig.VERSION_CODE),
    modifier = modifier,
    onLongClick = onCopy,
    onClick = onClick,
)

@Composable
private fun EngineTile(modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val connection = LocalPlayerConnection.current
    val format = rememberLiveAudioFormat(connection)
    val output = remember(format) { getActiveAudioOutput(context)?.name }
    val quality = format?.let {
        audioQualityLabel(it.sampleMimeType, it.codecs, it.averageBitrate.takeIf { rate -> rate > 0 }, it.sampleRate.takeIf { rate -> rate > 0 })
    }
    val rate = format?.sampleRate?.takeIf { it > 0 }?.let { "%.1f kHz".format(it / 1000f).replace(".0 ", " ") }
    BentoTile(
        icon = R.drawable.glyph_wave,
        label = stringResource(R.string.about_tile_engine),
        value = output ?: stringResource(R.string.about_tile_speaker),
        detail = listOfNotNull(quality?.label, rate).joinToString(if (rememberAboutGlass() != null) " · " else ", ").ifEmpty { stringResource(R.string.about_tile_idle) },
        modifier = modifier,
        onClick = onClick,
    )
}

@Composable
private fun SourcesTile(modifier: Modifier, onClick: () -> Unit) {
    val saavn by rememberPreference(EnableSaavnStreamingKey, true)
    val archive by rememberPreference(PreferArchiveFlacKey, true)
    val modules by rememberPreference(EnabledModulesKey, "[]")
    val moduleCount = remember(modules) { runCatching { org.json.JSONArray(modules).length() }.getOrDefault(0) }
    val names = buildList {
        add("YouTube Music")
        if (saavn) add("JioSaavn")
        if (archive) add("Archive FLAC")
        if (moduleCount > 0) add(stringResource(R.string.lossless_source_name))
    }
    val count = 1 + (if (saavn) 1 else 0) + (if (archive) 1 else 0) + moduleCount
    BentoTile(
        icon = R.drawable.glyph_note,
        label = stringResource(R.string.about_tile_sources),
        value = pluralStringResource(R.plurals.about_tile_active, count, count),
        detail = names.distinct().joinToString(", "),
        modifier = modifier,
        onClick = onClick,
    )
}

private data class Usage(val saved: Long, val cached: Long)

@Composable
private fun StorageTile(modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val service = LocalPlayerConnection.current?.service
    // A song playing fills the cache, so the figure is read again while the page is open.
    val usage by produceState<Usage?>(null, service) {
        while (isActive) {
            value = service?.let { withContext(Dispatchers.IO) { runCatching { Usage(it.downloadCache.cacheSpace, it.playerCache.cacheSpace) }.getOrNull() } }
            delay(5_000)
        }
    }
    val saved = usage?.saved ?: 0L
    val cached = usage?.cached ?: 0L
    BentoTile(
        icon = R.drawable.glyph_storage,
        label = stringResource(R.string.about_tile_storage),
        value = size(context, saved + cached),
        detail = stringResource(R.string.about_tile_storage_split, size(context, saved), size(context, cached)),
        modifier = modifier,
        extra = {
            val total = (saved + cached).coerceAtLeast(1L).toFloat()
            Row(Modifier.padding(top = 10.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(IosTheme.colors.tertiaryLabel)) {
                if (saved > 0) Box(Modifier.weight(saved / total).fillMaxHeight().background(IosTheme.colors.systemBlue))
                if (cached > 0) Box(Modifier.weight(cached / total).fillMaxHeight().background(com.ozyern.exhale.ui.theme.LocalSignature.current?.metal ?: IosTheme.colors.systemOrange))
            }
        },
        onClick = onClick,
    )
}

private fun size(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

@Composable
private fun ConnectTile(modifier: Modifier, onClick: () -> Unit) {
    val status by PhoneConnect.status.collectAsState()
    LaunchedEffect(Unit) { WatchHandoff.refresh() }
    val watch by WatchHandoff.watchName.collectAsState()
    val pc = (status as? ConnectStatus.Connected)?.peer?.name
    val (value, detail) = when {
        pc != null -> pc to stringResource(R.string.about_tile_connect_pc)
        watch != null -> watch!! to stringResource(R.string.about_tile_connect_watch)
        status is ConnectStatus.Searching -> stringResource(R.string.about_tile_connect_none) to stringResource(R.string.about_tile_connect_searching)
        else -> stringResource(R.string.about_tile_connect_none) to stringResource(R.string.about_tile_connect_hint)
    }
    BentoTile(R.drawable.glyph_devices, stringResource(R.string.about_tile_connect), value, detail, modifier, onClick = onClick)
}
