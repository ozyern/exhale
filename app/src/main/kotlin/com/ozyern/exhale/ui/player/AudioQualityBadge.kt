package com.ozyern.exhale.ui.player

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.player.controls.rememberPlayerHaptics
import com.ozyern.exhale.ui.player.controls.tactileScale
import com.ozyern.exhale.ui.player.controls.rememberPressMotion
import com.ozyern.exhale.ui.ios.foundation.iosMenuSurface
import android.animation.ValueAnimator
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.ReduceDynamicBlurKey
import com.ozyern.exhale.constants.ShowAudioQualityBadgeKey
import com.ozyern.exhale.playback.PlayerConnection
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.utils.VibrantChromeInk
import com.ozyern.exhale.ui.utils.vibrantChrome
import com.ozyern.exhale.ui.ios.compat.Icon
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.utils.rememberPreference
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/** Shows the active track's audio quality between the elapsed and remaining times. */
@Composable
fun AudioQualityBadge(
    playerConnection: PlayerConnection,
    tint: Color,
    modifier: Modifier = Modifier,
    chrome: Boolean = false,
    /** "Audio Quality Settings" in the tap card; null hides that button. */
    onOpenQualitySettings: (() -> Unit)? = null,
) {
    var showCard by remember { mutableStateOf(false) }
    val showBadge by rememberPreference(ShowAudioQualityBadgeKey, defaultValue = true)
    if (!showBadge) return
    val playerFormat = rememberLiveAudioFormat(playerConnection)
    // Prefer database metadata for its bitrate, but only when it matches the live codec.
    val currentFormat = playerConnection.currentFormat.collectAsState(initial = null).value
        ?.takeIf { it.agreesWith(playerFormat) }
    val mime = currentFormat?.mimeType ?: playerFormat?.sampleMimeType
    val codecs = currentFormat?.codecs ?: playerFormat?.codecs
    val bitrate = currentFormat?.bitrate?.takeIf { it > 0 }
        ?: playerFormat?.averageBitrate?.takeIf { it > 0 }
        ?: playerFormat?.bitrate?.takeIf { it > 0 }
    val detailBitrate = currentFormat?.bitrate?.takeIf { it > 0 }
        ?: playerFormat?.averageBitrate?.takeIf { it > 0 }
    // What the decoder reports first: an Archive copy is saved with 44.1 kHz when the archive
    // names no rate, and preferring that kept a 96 kHz file on "Lossless".
    val sampleRate = playerFormat?.sampleRate?.takeIf { it > 0 }
        ?: currentFormat?.sampleRate?.takeIf { it > 0 }
    val bitDepth = pcmBitDepth(playerFormat?.pcmEncoding) ?: currentFormat?.archiveBitDepth()
    val channels = playerFormat?.channelCount?.takeIf { it > 0 }
    val quality = audioQualityLabel(
        mime = mime,
        codecs = codecs,
        bitrate = bitrate,
        sampleRate = sampleRate,
        bitDepth = bitDepth,
    ) ?: return
    val direct by com.ozyern.exhale.playback.audio.bitperfect.BitPerfectOutput.status.collectAsState()
    val untouched = quality.lossless && direct.active && direct.exact && !direct.dacLimited
    val label = if (untouched) stringResource(R.string.audio_tier_bit_perfect) else quality.label

    if (showCard) {
        AudioQualityCard(
            quality = quality,
            detail = audioQualityDetail(mime, codecs, detailBitrate, sampleRate, bitDepth),
            specs = audioQualitySpecs(
                mime = mime,
                codecs = codecs,
                bitrate = detailBitrate,
                sampleRate = sampleRate,
                bitDepth = bitDepth,
                channels = channels,
                source = if (currentFormat?.itag == ARCHIVE_FLAC_ITAG) stringResource(R.string.lossless_source_name) else null,
            ),
            live = liveSpecs(untouched),
            onOpenSettings = onOpenQualitySettings,
            onDismiss = { showCard = false },
        )
    }

    // Lossless names catch a band of light while the song plays; a lossy one sits still and quieter.
    val ink = if (chrome) VibrantChromeInk else tint
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val (reduceMotion) = rememberPreference(ReduceDynamicBlurKey, false)
    val confirmed = quality.lossless || quality.atmos
    val shimmering = confirmed && isPlaying && !reduceMotion && ValueAnimator.areAnimatorsEnabled()
    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    val haptics = rememberPlayerHaptics()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .tactileScale(press, 0.94f)
            .clip(CircleShape)
            .background(ink.copy(alpha = 0.07f))
            .border(
                Dp.Hairline,
                Brush.linearGradient(listOf(ink.copy(alpha = 0.32f), ink.copy(alpha = 0.06f))),
                CircleShape,
            )
            .clickable(source, indication = null, role = Role.Button) {
                haptics.light()
                showCard = true
            }
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        if (quality.lossless) {
            Icon(
                painter = painterResource(R.drawable.ic_lossless),
                contentDescription = null,
                tint = ink.copy(alpha = ink.alpha * 0.7f),
                modifier = Modifier
                    .size(width = 15.dp, height = 8.dp)
                    .vibrantChrome(chrome),
            )
        } else {
            SymbolIcon(
                symbol = sf("headphones"),
                contentDescription = null,
                size = 11.dp,
                tint = ink.copy(alpha = ink.alpha * 0.5f),
                modifier = Modifier.vibrantChrome(chrome),
            )
        }
        Spacer(Modifier.width(4.dp))
        QualityText(
            text = label,
            ink = ink,
            chrome = chrome,
            base = if (confirmed) 0.55f else 0.45f,
            shimmering = shimmering,
        )
    }
}

/**
 * The tier's name; with [shimmering], a highlight band sweeps across it every three seconds. The words are laid out once and the
 * band is painted over them in the draw phase with SrcIn, so a frame of the sweep is a redraw of
 * this line only, never a recomposition.
 */
@Composable
private fun QualityText(text: String, ink: Color, chrome: Boolean, base: Float, shimmering: Boolean) {
    val style = TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
    val baseColor = ink.copy(alpha = ink.alpha * base)
    if (!shimmering) {
        Text(text, style = style, color = baseColor, maxLines = 1, modifier = Modifier.vibrantChrome(chrome))
        return
    }
    val progress = rememberInfiniteTransition(label = "qualityShimmer").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 3_000, easing = LinearEasing)),
        label = "qualityShimmerProgress",
    )
    Text(
        text = text,
        style = style,
        color = ink,
        maxLines = 1,
        modifier = Modifier
            .vibrantChrome(chrome)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val width = size.width
                val band = width * 0.6f
                val center = -band + progress.value * (width + 2 * band)
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(0f to baseColor, 0.5f to ink, 1f to baseColor),
                        start = androidx.compose.ui.geometry.Offset(center - band, 0f),
                        end = androidx.compose.ui.geometry.Offset(center + band, 0f),
                    ),
                    blendMode = BlendMode.SrcIn,
                )
            },
    )
}

/** What the badge says. [lossless] adds the waveform glyph; [hiRes] marks the above-48 kHz tier. */
data class AudioQuality(val label: String, val lossless: Boolean, val hiRes: Boolean = false, val atmos: Boolean = false)

/** `itag` [com.ozyern.exhale.playback.MusicService] stores for an Internet Archive FLAC copy. */
internal const val ARCHIVE_FLAC_ITAG = 9998

/**
 * "Lossless" up to 16-bit/48 kHz, "Hi-Res Lossless" above it, "Dolby Atmos" for E-AC-3 JOC, and the
 * codec with its tier for a lossy stream. Null while no format is known: the badge does not guess.
 */
fun audioQualityLabel(mime: String?, codecs: String?, bitrate: Int?, sampleRate: Int?, bitDepth: Int? = null): AudioQuality? {
    val normalizedMime = mime.orEmpty().lowercase()
    val normalizedCodecs = codecs.orEmpty().lowercase()
    if (normalizedMime.isEmpty() && normalizedCodecs.isEmpty()) return null

    fun containsFormat(format: String) =
        format in normalizedMime || format in normalizedCodecs

    return when {
        containsFormat("ec-3") || containsFormat("eac3") || containsFormat("joc") || containsFormat("atmos") ->
            AudioQuality("Dolby Atmos", lossless = false, atmos = true)
        containsFormat("flac") || containsFormat("alac") -> {
            // A 24-bit file is Hi-Res whatever its rate.
            val hiRes = isHiRes(sampleRate, bitDepth)
            AudioQuality(if (hiRes) "Hi-Res Lossless" else "Lossless", lossless = true, hiRes = hiRes)
        }
        else -> {
            val codec = when {
                containsFormat("opus") -> "Opus"
                containsFormat("mp4a") || containsFormat("aac") -> "AAC"
                containsFormat("mp3") || containsFormat("mpeg") -> "MP3"
                containsFormat("vorbis") -> "Vorbis"
                else -> return null
            }
            AudioQuality(listOfNotNull(codec, lossyTier(codec, bitrate)).joinToString(" · "), lossless = false)
        }
    }
}

/** Low, Standard or High for a lossy [bitrate], judged by how far each codec makes a bit go. */
internal fun lossyTier(codec: String, bitrate: Int?): String? {
    val kbps = (bitrate ?: return null) / 1000
    val (standard, high) = when (codec) {
        "Opus" -> 64 to 112
        "MP3" -> 128 to 224
        else -> 96 to 192
    }
    return when {
        kbps < standard -> "Low"
        kbps < high -> "Standard"
        else -> "High"
    }
}

internal fun isHiRes(sampleRate: Int?, bitDepth: Int?): Boolean =
    (bitDepth ?: 0) > 16 || (sampleRate ?: 0) > 48_000

/** Card detail line: "24-bit/96 kHz FLAC", "Opus · 151 kbps · 48 kHz". */
fun audioQualityDetail(
    mime: String?,
    codecs: String?,
    bitrate: Int?,
    sampleRate: Int?,
    bitDepth: Int? = null,
): String {
    val codec = codecDisplayName(mime, codecs)
    val khz = sampleRate?.let(::formatKhz)
    return if (codec == "FLAC" || codec == "ALAC") {
        val resolution = listOfNotNull(bitDepth?.let { "$it-bit" }, khz).joinToString("/").ifEmpty { null }
        listOfNotNull(resolution, codec).joinToString(" ")
    } else {
        listOfNotNull(codec, bitrate?.let { "${it / 1000} kbps" }, khz).joinToString(" · ")
    }
}

/** A row of the quality card's spec sheet; [label] is its name in the card. */
enum class AudioSpec(@StringRes val label: Int) {
    QUALITY(R.string.audio_spec_quality),
    CODEC(R.string.audio_spec_codec),
    BIT_DEPTH(R.string.audio_spec_bit_depth),
    SAMPLE_RATE(R.string.audio_spec_sample_rate),
    CHANNELS(R.string.audio_spec_channels),
    BITRATE(R.string.audio_spec_bitrate),
    SOURCE(R.string.audio_spec_source),
    PROCESSING(R.string.audio_spec_processing),
    OUTPUT(R.string.audio_spec_output),
}

/**
 * The full spec sheet for the tap card, one row per known fact. Rows whose value
 * is unknown are left out rather than shown as "—". A lossless stream without a measured
 * bitrate gets its PCM rate (rate × depth × channels), which is what it decodes to.
 */
fun audioQualitySpecs(
    mime: String?,
    codecs: String?,
    bitrate: Int?,
    sampleRate: Int?,
    bitDepth: Int?,
    channels: Int?,
    source: String? = null,
): List<Pair<AudioSpec, String>> {
    val codec = codecDisplayName(mime, codecs)
    val lossless = codec == "FLAC" || codec == "ALAC"
    val shownBitrate = bitrate
        ?: if (lossless && sampleRate != null && bitDepth != null) sampleRate * bitDepth * (channels ?: 2) else null
    val tier = when {
        // The tier alone: the bit depth and sample rate rows below already say what it means.
        lossless && isHiRes(sampleRate, bitDepth) -> "Hi-Res Lossless"
        lossless -> "Lossless"
        else -> "Lossy"
    }
    return listOfNotNull(
        AudioSpec.QUALITY to tier,
        AudioSpec.CODEC to codec,
        bitDepth?.let { AudioSpec.BIT_DEPTH to "$it-bit" },
        sampleRate?.let { AudioSpec.SAMPLE_RATE to formatKhz(it) },
        channels?.let { AudioSpec.CHANNELS to channelName(it) },
        shownBitrate?.let { AudioSpec.BITRATE to "${it / 1000} kbps" },
        source?.let { AudioSpec.SOURCE to it },
    )
}

private fun codecDisplayName(mime: String?, codecs: String?): String {
    val audioFormat = (mime.orEmpty() + " " + codecs.orEmpty()).lowercase()
    return when {
        "flac" in audioFormat -> "FLAC"
        "alac" in audioFormat -> "ALAC"
        "ec-3" in audioFormat || "eac3" in audioFormat -> "Dolby Digital Plus"
        "opus" in audioFormat -> "Opus"
        "mp4a" in audioFormat || "aac" in audioFormat -> "AAC"
        "mp3" in audioFormat || "mpeg" in audioFormat -> "MP3"
        "vorbis" in audioFormat -> "Vorbis"
        else -> "Audio"
    }
}

internal fun formatKhz(hz: Int): String =
    if (hz % 1000 == 0) "${hz / 1000} kHz" else "%.1f kHz".format(java.util.Locale.ROOT, hz / 1000f)

private fun channelName(count: Int): String = when (count) {
    1 -> "Mono"
    2 -> "Stereo"
    6 -> "5.1 Surround"
    8 -> "7.1 Surround"
    else -> "$count channels"
}

/** Bits per sample for a decoded PCM encoding, or null when the player has not said. */
internal fun pcmBitDepth(encoding: Int?): Int? = when (encoding) {
    androidx.media3.common.C.ENCODING_PCM_8BIT -> 8
    androidx.media3.common.C.ENCODING_PCM_16BIT -> 16
    androidx.media3.common.C.ENCODING_PCM_24BIT -> 24
    androidx.media3.common.C.ENCODING_PCM_32BIT,
    androidx.media3.common.C.ENCODING_PCM_FLOAT -> 32
    else -> null
}

/** An Archive FLAC row stores bitrate = rate × depth × 2, so its depth can be read back. */
internal fun com.ozyern.exhale.db.entities.FormatEntity.archiveBitDepth(): Int? {
    if (itag != ARCHIVE_FLAC_ITAG) return null
    val rate = sampleRate?.takeIf { it > 0 } ?: return null
    return (bitrate / (rate * 2)).takeIf { it in setOf(16, 24, 32) }
}

/** What happens to the stream after it is decoded, and where it comes out. */
@Composable
private fun liveSpecs(untouched: Boolean): List<Pair<AudioSpec, String>> {
    val equalizer = org.koin.compose.koinInject<com.ozyern.exhale.eq.EqualizerService>()
    val shaped by equalizer.active.collectAsState()
    val (normalized) = rememberPreference(com.ozyern.exhale.constants.AudioNormalizationKey, true)
    val output by rememberActiveAudioOutput()
    val processing = if (untouched) stringResource(R.string.audio_processing_untouched) else listOfNotNull(
        stringResource(R.string.audio_processing_equalizer).takeIf { shaped },
        stringResource(R.string.audio_processing_normalized).takeIf { normalized },
        stringResource(R.string.audio_processing_headroom)
            .takeIf { com.ozyern.exhale.eq.audio.CustomEqualizerAudioProcessor.peakProtection },
    ).ifEmpty { listOf(stringResource(R.string.audio_processing_none)) }.joinToString(" · ")
    return listOf(
        AudioSpec.PROCESSING to processing,
        AudioSpec.OUTPUT to (output?.name ?: stringResource(R.string.phone_speaker)),
    )
}

/**
 * The stream inspector: a glass card that springs out of the badge, with the tier, everything known
 * about the stream, what is being done to it, and the way to the quality settings. Sized as fractions
 * of the screen's short side so it reads the same on any phone or tablet.
 */
@Composable
private fun AudioQualityCard(
    quality: AudioQuality,
    detail: String,
    specs: List<Pair<AudioSpec, String>>,
    live: List<Pair<AudioSpec, String>>,
    onOpenSettings: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    // Window px through the current density: V2 rescales dp, so screenWidthDp would overshoot.
    val windowPx = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val shortSide = with(androidx.compose.ui.platform.LocalDensity.current) { minOf(windowPx.width, windowPx.height).toDp() }
    val cardW = (shortSide * 0.79f).coerceAtMost(380.dp)
    val panelMax = with(androidx.compose.ui.platform.LocalDensity.current) { windowPx.height.toDp() } * 0.9f
    val edge = cardW * 0.047f // pills to card edge, and card bottom
    val textInset = cardW * 0.09f - edge
    val pillH = cardW * 0.149f
    // Same elastic pull + bloom as the menus.
    val menuStretch = androidx.compose.runtime.rememberCoroutineScope().let { scope ->
        remember(scope) { com.ozyern.exhale.ui.component.backdrop.catalog.utils.InteractiveHighlight(animationScope = scope, radiusScale = 0.6f, sheenAlpha = 0.06f, spotAlpha = 0.32f, releasePulse = true) }
    }
    V2Floating(onDismiss = onDismiss, placement = Centered) {
        androidx.compose.runtime.CompositionLocalProvider(com.ozyern.exhale.ui.ios.foundation.LocalMenuLiquid provides true) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .width(cardW)
                    .heightIn(max = panelMax)
                    .iosMenuSurface(ContinuousRoundedRectangle(cardW * 0.085f), menuStretch)
                    .verticalScroll(rememberScrollState())
                    .padding(start = edge, end = edge, bottom = edge, top = if (quality.lossless) cardW * 0.13f else cardW * 0.09f),
            ) {
                if (quality.lossless) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lossless),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = cardW * 0.13f)
                            .size(width = cardW * 0.21f, height = cardW * 0.21f * 8f / 15f),
                    )
                }
                Text(
                    quality.label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = textInset),
                )
                Text(
                    detail,
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 17.sp,
                    modifier = Modifier.padding(start = textInset, top = 4.dp, bottom = cardW * 0.05f),
                )
                (specs + live).forEach { (spec, value) ->
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = textInset, vertical = 3.dp),
                    ) {
                        Text(stringResource(spec.label), color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
                        Spacer(Modifier.width(16.dp))
                        Text(
                            value,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
                androidx.compose.foundation.layout.Spacer(Modifier.height(cardW * 0.06f))
                if (onOpenSettings != null) {
                    AudioQualityCardPill(
                        text = stringResource(R.string.audio_quality_settings) + " →",
                        height = pillH,
                        fill = Color.White.copy(alpha = 0.16f),
                        textColor = Color.White,
                        onClick = { onDismiss(); onOpenSettings() }, // navigates away: no close animation
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.height(cardW * 0.026f))
                }
                AudioQualityCardPill(
                    text = stringResource(android.R.string.ok),
                    height = pillH,
                    fill = Color.White,
                    textColor = Color.Black,
                    onClick = LocalV2FloatingClose.current ?: onDismiss,
                )
            }
        }
    }
}

@Composable
private fun AudioQualityCardPill(text: String, height: androidx.compose.ui.unit.Dp, fill: Color, textColor: Color, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(ContinuousRoundedRectangle(percent = 50))
            .background(fill)
            .clickable(onClick = onClick),
    ) {
        Text(text, color = textColor, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Format the active player is decoding right now; null until it reports one. */
@Composable
fun rememberLiveAudioFormat(playerConnection: PlayerConnection?): androidx.media3.common.Format? {
    val activePlayer = playerConnection?.service?.playerFlow?.collectAsStateWithLifecycle()?.value
    var playerFormat by remember(activePlayer) {
        mutableStateOf(currentAudioFormat(activePlayer))
    }
    DisposableEffect(activePlayer) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                playerFormat = currentAudioFormat(activePlayer)
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                playerFormat = currentAudioFormat(activePlayer)
            }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                playerFormat = currentAudioFormat(activePlayer)
            }
        }
        activePlayer?.addListener(listener)
        onDispose { activePlayer?.removeListener(listener) }
    }
    return playerFormat
}

/**
 * The audio format of the item playing now, or null while it has none. [ExoPlayer.audioFormat]
 * outlives its song: a song that would not load kept the one before it's format, so a live video
 * after an Archive FLAC was badged "Lossless". The current item's selected audio track says
 * whether there is audio of its own yet; its tracks are emptied the moment the item changes.
 */
private fun currentAudioFormat(player: Player?): androidx.media3.common.Format? {
    val selected = player?.currentTracks?.groups
        ?.firstOrNull { it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO && it.isSelected }
        ?: return null
    val trackFormat = (0 until selected.length).firstOrNull { selected.isTrackSelected(it) }
        ?.let { selected.getTrackFormat(it) }
    val decoding = (((player as? com.ozyern.exhale.phoneconnect.MirrorPlayer)?.wrapped ?: player) as? ExoPlayer)?.audioFormat
    // The decoder's format has the real rate and depth, but only when it is this track's codec.
    return decoding?.takeIf {
        trackFormat == null || codecFamily(it.sampleMimeType, it.codecs) == codecFamily(trackFormat.sampleMimeType, trackFormat.codecs)
    } ?: trackFormat
}

/** "flac", "alac", "opus", "eac3", "aac", "mp3", or null when unrecognised. */
internal fun codecFamily(mime: String?, codecs: String?): String? {
    val m = (mime.orEmpty() + " " + codecs.orEmpty()).lowercase()
    return when {
        "flac" in m -> "flac"
        "alac" in m -> "alac"
        "opus" in m -> "opus"
        "ec-3" in m || "eac3" in m || "ac-4" in m -> "eac3"
        "mp4a" in m || "aac" in m -> "aac"
        "mpeg" in m || "mp3" in m -> "mp3"
        else -> null
    }
}

/**
 * The stored row describes what is decoding. Rows go stale: a download, a prefetch or
 * another source rewrites them, and cached/downloaded playback never does -- which is how
 * the badge and Song info could say Opus while FLAC played, or the other way round.
 */
fun com.ozyern.exhale.db.entities.FormatEntity.agreesWith(live: androidx.media3.common.Format?): Boolean {
    val liveFamily = codecFamily(live?.sampleMimeType, live?.codecs) ?: return true
    return codecFamily(mimeType, codecs) == liveFamily
}
