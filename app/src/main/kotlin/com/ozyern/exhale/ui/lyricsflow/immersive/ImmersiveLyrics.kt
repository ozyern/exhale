/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.lyricsflow.immersive

import android.graphics.Typeface
import android.os.Build
import android.text.format.DateFormat
import android.view.RoundedCorner
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import com.ozyern.exhale.ui.component.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.res.ResourcesCompat
import coil3.compose.AsyncImage
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.ImmersiveBeamsKey
import com.ozyern.exhale.constants.ImmersiveCalmKey
import com.ozyern.exhale.constants.ImmersiveClockKey
import com.ozyern.exhale.constants.ImmersiveEmeraldKey
import com.ozyern.exhale.constants.ImmersiveGlowKey
import com.ozyern.exhale.constants.ImmersiveIntensityKey
import com.ozyern.exhale.constants.ImmersiveMotionKey
import com.ozyern.exhale.constants.ImmersiveStyleKey
import com.ozyern.exhale.constants.ImmersiveWordIconsKey
import com.ozyern.exhale.constants.PureBlackKey
import com.ozyern.exhale.extensions.togglePlayPause
import com.ozyern.exhale.ui.component.AnimatedPlayPauseIcon
import com.ozyern.exhale.ui.component.isLowRamDevice
import com.ozyern.exhale.ui.ios.compat.Slider
import com.ozyern.exhale.ui.lyricsflow.rememberFlowPosition
import com.ozyern.exhale.ui.lyricsflow.rememberIsForeground
import com.ozyern.exhale.ui.lyricsflow.rememberLyricClock
import com.ozyern.exhale.ui.lyricsflow.rememberLyricPlayhead
import com.ozyern.exhale.ui.lyricsflow.rememberRomanizedLines
import com.ozyern.exhale.ui.lyricsflow.toFlowLines
import com.ozyern.exhale.ui.player.FullscreenVideoOrientation
import com.ozyern.exhale.ui.theme.LocalSignature
import com.ozyern.exhale.ui.utils.resize
import com.ozyern.exhale.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/** Whether the lyrics have the whole screen, and whether nothing under them can be seen. */
@Stable
class ImmersiveLyricsState {
    var open by mutableStateOf(false)
        private set
    internal var covering by mutableStateOf(false)

    fun show() {
        open = true
    }

    fun close() {
        covering = false
        open = false
    }
}

val LocalImmersiveLyrics = staticCompositionLocalOf<ImmersiveLyricsState?> { null }

/** Draws nothing while the stage hides it, so a player nobody can see costs the GPU nothing. */
fun Modifier.restUnderStage(stage: ImmersiveLyricsState): Modifier = drawWithContent { if (!stage.covering) drawContent() }

@Composable
fun ImmersiveLyricsOverlay(stage: ImmersiveLyricsState) {
    AnimatedVisibility(
        visible = stage.open,
        enter = fadeIn(tween(320)) + scaleIn(spring(dampingRatio = 0.9f, stiffness = 260f), initialScale = 1.06f),
        exit = fadeOut(tween(240)) + scaleOut(tween(260), targetScale = 1.04f),
        modifier = Modifier.fillMaxSize().zIndex(99f),
    ) {
        val settled = transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible
        SideEffect { stage.covering = settled && stage.open }
        Stage(onExit = stage::close)
    }
}

/** The way in, from the lyrics page; only there when the song's lyrics are timed. */
@Composable
fun ImmersiveLyricsButton(lyrics: String?, tint: Color, modifier: Modifier = Modifier) {
    val stage = LocalImmersiveLyrics.current ?: return
    if (!isTimed(lyrics)) return
    val label = stringResource(R.string.immersive_lyrics)
    Box(
        modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = stage::show).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Image(StageIcons.Depth, null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(tint)) }
}

internal fun isTimed(lyrics: String?): Boolean = lyrics?.trimStart()?.startsWith("[") == true

/** The stage's own clock: seconds gone by, how lively the last word left it, and how far the specks have flown. */
@Stable
internal class StagePulse {
    var seconds by mutableFloatStateOf(0f)
    var energy by mutableFloatStateOf(0f)

    /** The song's beat, eased until it breathes. */
    var level by mutableFloatStateOf(0.4f)
    var flight by mutableFloatStateOf(0f)
}

/** A song's beat, where it has been measured: where its bars start, and the time from one beat to the next. */
class SongBeat(private val bars: List<Double>, private val first: Double, private val interval: Double) {
    /** 1 on the beat, falling away after it; the first of a bar lands hardest. */
    fun kickAt(seconds: Double): Float {
        val at = bars.binarySearch(seconds).let { if (it >= 0) it else -it - 2 }
        val since = seconds - (bars.getOrNull(at) ?: first)
        if (since < 0 || interval <= 0.0) return 0f
        return (if (since < interval) 1f else 0.72f) * exp(-(since % interval) / 0.15).toFloat()
    }
}

/**
 * Lyrics as a place rather than a page: the words wait in line under the clock, come forward one at a time
 * as they are sung, and fly past. The cover drifts behind them out of focus, and light runs around the edge
 * of the screen, flaring with each word.
 */
@Composable
private fun Stage(onExit: () -> Unit) {
    val connection = LocalPlayerConnection.current ?: return
    val player = connection.player
    val song by connection.mediaMetadata.collectAsState()
    val playing by connection.isPlaying.collectAsState()
    val stored by connection.currentLyrics.collectAsState(initial = null)
    val saved by connection.currentSong.collectAsState(initial = null)
    val trackKey = song?.id ?: return
    val lyrics = stored?.takeIf { it.id == trackKey }?.lyrics

    var beams by rememberPreference(ImmersiveBeamsKey, true)
    var emerald by rememberPreference(ImmersiveEmeraldKey, true)
    var clockShown by rememberPreference(ImmersiveClockKey, true)
    var icons by rememberPreference(ImmersiveWordIconsKey, true)
    var calm by rememberPreference(ImmersiveCalmKey, false)
    var styleId by rememberPreference(ImmersiveStyleKey, StageStyle.Tunnel.id)
    var intensity by rememberPreference(ImmersiveIntensityKey, Atmosphere.Intensity)
    var glow by rememberPreference(ImmersiveGlowKey, Atmosphere.Glow)
    var motion by rememberPreference(ImmersiveMotionKey, Atmosphere.Motion)
    val pureBlack by rememberPreference(PureBlackKey, false)
    val air = remember { Atmosphere(intensity, glow, motion) }
    LaunchedEffect(intensity, glow, motion) {
        air.intensity = intensity
        air.glow = glow
        air.motion = motion
    }
    val signature = LocalSignature.current
    val still = calm || !android.animation.ValueAnimator.areAnimatorsEnabled()
    val lite = isLowRamDevice()

    val timed = isTimed(lyrics)
    val (lines) = rememberRomanizedLines(remember(lyrics) { if (timed) toFlowLines(lyrics.orEmpty()) else emptyList() })
    val tunnel = remember(lines) { WordTunnel.of(lines).takeIf { it.words.isNotEmpty() } }
    val sung = remember(lines) { SungLine.of(lines) }
    // Without timed lines there is only the tunnel's ground, which says so.
    val style = StageStyle.of(styleId).takeIf { sung.isNotEmpty() } ?: StageStyle.Tunnel

    val offset by rememberUpdatedState(saved?.song?.lyricsOffset?.toLong() ?: 0L)
    // The panel under the stage shares this clock's own correction, which the song's offset is already in.
    LaunchedEffect(offset) { com.ozyern.exhale.ui.lyricsflow.PlayerSettings.lyricsOffsetMs.value = -offset.toInt() }
    val clock = rememberLyricClock(trackKey, rememberLyricPlayhead(rememberFlowPosition(player) { null }), playing)
    val now = remember(clock) { { clock.longValue } }
    val beat by produceState<SongBeat?>(null, trackKey) {
        value = null
        while (isActive && value == null) {
            value = connection.service.songBeat(trackKey)
            if (value == null) delay(4_000)
        }
    }
    val pulse = rememberPulse(playing, tunnel, still, beat, now)
    val cover = rememberStageCover(song?.thumbnailUrl)
    val specks = remember(lite) { List(if (lite) 18 else 40, ::Speck) }

    var awake by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }
    var styling by remember { mutableStateOf(false) }
    LaunchedEffect(touches, awake, styling) {
        if (!awake || styling) return@LaunchedEffect
        delay(3_200)
        awake = false
    }
    BackHandler { if (styling) styling = false else onExit() }
    FullscreenVideoOrientation()

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color(0xFF07080B)).pointerInput(Unit) {
            detectTapGestures {
                if (styling) styling = false else awake = !awake
                touches++
            }
        },
    ) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val density = LocalDensity.current
        val shape = remember(width, height) { StageShape(width, height) }
        val unit = with(density) { (minOf(width, height).toDp() / 620.dp).coerceIn(0.5f, 1.3f).dp.toPx() }

        if (style != StageStyle.Tunnel) {
            val corner = rememberScreenCorner()
            val scene = remember(sung, pulse, air, cover.current, song, unit, corner, still, lite, pureBlack) {
                StyleScene(
                    lines = sung,
                    now = now,
                    pulse = pulse,
                    air = air,
                    colors = cover.current?.colors.orEmpty(),
                    title = song?.title.orEmpty(),
                    artist = song?.artists.orEmpty().joinToString { it.name },
                    unit = unit,
                    corner = corner,
                    still = still,
                    lite = lite,
                    pureBlack = pureBlack,
                )
            }
            StyledStage(style, scene)
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val t = pulse.seconds
                cover.draw(this, sin(t * 0.13f) * size.width * 0.03f, focus = 0.5f + 0.5f * sin(t * 0.31f + 0.9f))
                // Only as much shade as white type needs over this cover; a dark one keeps all of its colour.
                drawRect(Color.Black.copy(alpha = (0.04f + 0.80f * cover.luma).coerceAtMost(0.56f)))
            }
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.radialGradient(0.35f to Color.Transparent, 1f to Night.copy(alpha = 0.74f), center = Offset(size.width / 2f, size.height * 0.46f), radius = hypot(size.width, size.height) / 2f))
            }
            Rim(pulse, beams, signature?.beams?.takeIf { emerald }, wisps = !lite && !still, unit)
            if (!still) Canvas(Modifier.fillMaxSize()) { specks.forEach { it.draw(this, pulse.flight, pulse.energy) } }
        }

        AnimatedVisibility(clockShown && style.keepsClock, enter = fadeIn(tween(260)), exit = fadeOut(tween(220))) { Timepiece(shape) }

        if (tunnel != null && style == StageStyle.Tunnel) {
            Words(tunnel, shape, now, moving = playing && !still, lite, icons, calm = still)
        } else if (style == StageStyle.Tunnel && stored != null && !timed) {
            Column(
                Modifier.align(Alignment.Center).padding(horizontal = 36.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(stringResource(R.string.immersive_lyrics_none), style = TextStyle(Color.White.copy(alpha = 0.72f), 20.sp, FontWeight.SemiBold, textAlign = TextAlign.Center))
                BasicText(
                    stringResource(R.string.immersive_lyrics_back),
                    style = TextStyle(Color.White, 15.sp, FontWeight.Medium),
                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).clickable(onClick = onExit).padding(horizontal = 20.dp, vertical = 11.dp),
                )
            }
        }

        // The looks set in lines run through the foot of a stage on its side: there it stands in the corner.
        val beside = style != StageStyle.Tunnel && width > height
        AnimatedVisibility(
            visible = awake && styling,
            enter = fadeIn(tween(160)) + scaleIn(spring(0.86f, 480f), initialScale = 0.94f, transformOrigin = TransformOrigin(0.5f, 1f)),
            exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f, transformOrigin = TransformOrigin(0.5f, 1f)),
            modifier = Modifier.align(if (beside) Alignment.BottomEnd else Alignment.BottomCenter).padding(start = 16.dp, end = if (beside) 34.dp else 16.dp, bottom = 100.dp),
        ) {
            LookPanel(
                style, air, still,
                onStyle = { styleId = it.id },
                onAir = {
                    intensity = air.intensity
                    glow = air.glow
                    motion = air.motion
                },
            )
        }

        Foot(
            if (beside) Alignment.BottomEnd else Alignment.BottomCenter,
            awake, playing, song?.thumbnailUrl,
            onPlayPause = { touches++; player.togglePlayPause() },
            onExit = onExit,
            toggles = buildList {
                fun put(icon: ImageVector, name: Int, on: Boolean, set: (Boolean) -> Unit) = add(StageToggle(icon, name, on) { touches++; set(!on) })
                add(StageToggle(StageIcons.Style, R.string.immersive_style_open, true) { touches++; styling = !styling })
                val inTunnel = style == StageStyle.Tunnel
                if (inTunnel) put(StageIcons.Beams, R.string.immersive_beams, beams) { beams = it }
                if (inTunnel && signature != null && beams) put(StageIcons.Tint, signature.beamsName, emerald) { emerald = it }
                if (style.keepsClock) put(StageIcons.Clock, R.string.immersive_clock, clockShown) { clockShown = it }
                if (inTunnel) put(StageIcons.Heart, R.string.immersive_icons, icons) { icons = it }
                put(StageIcons.Calm, R.string.immersive_calm, calm) { calm = it }
            },
        )
    }
}

private val Night = Color(0xFF080B10)

/** The light, worked out at half the screen's own resolution: it is all glow, and that is a quarter of the work. */
@Composable
private fun Rim(pulse: StagePulse, beams: Boolean, hue: Color?, wisps: Boolean, unit: Float) {
    val lit by animateFloatAsState(if (beams) 1f else 0f, tween(420), label = "stage_beams")
    // Plain light is white; a signature theme's tint eases in and out over it.
    val tint by animateColorAsState(hue ?: Color.White, tween(420), label = "stage_tint")
    if (lit <= 0.004f && !wisps) return
    val light = remember { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) RimLight.orNull() else null }
    if (light != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Canvas(
            Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth / 2, constraints.maxHeight / 2))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.placeWithLayer(0, 0) {
                            scaleX = constraints.maxWidth / placeable.width.coerceAtLeast(1).toFloat()
                            scaleY = constraints.maxHeight / placeable.height.coerceAtLeast(1).toFloat()
                            transformOrigin = TransformOrigin(0f, 0f)
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                    }
                }
                .fillMaxSize(),
        ) { light.draw(this, RimState(pulse.seconds, pulse.energy, pulse.level, lit, tint, wisps), unit / 2f) }
    } else {
        Canvas(Modifier.fillMaxSize()) { plainRim(RimState(pulse.seconds, pulse.energy, pulse.level, lit, tint, wisps), unit) }
    }
}

@Composable
private fun rememberPulse(playing: Boolean, tunnel: WordTunnel?, still: Boolean, beat: SongBeat?, now: () -> Long): StagePulse {
    val pulse = remember { StagePulse() }
    val foreground = rememberIsForeground()
    LaunchedEffect(playing, tunnel, still, beat, foreground) {
        if (still || !foreground) return@LaunchedEffect
        var last = -1L
        var word = tunnel?.indexAt(now()) ?: -1
        while (true) {
            // Paused, it only breathes, and a quarter of the frames are enough for that.
            if (!playing) delay(28)
            withFrameNanos { frame ->
                val dt = if (last < 0) 0f else ((frame - last) / 1e9f).coerceAtMost(0.05f)
                last = frame
                val ms = now()
                val index = tunnel?.indexAt(ms) ?: -1
                if (index != word) {
                    word = index
                    // Longer-held words land harder.
                    val held = tunnel?.words?.getOrNull(index)?.let { it.endMs - it.startMs } ?: 0L
                    pulse.energy = maxOf(pulse.energy, (0.62f + held / 1_600f).coerceAtMost(1f))
                }
                val rest = if (playing) 0.40f + 0.08f * sin(pulse.seconds * 1.7f) else 0.12f
                pulse.energy = rest + (pulse.energy - rest) * exp(-dt * 1.7f)
                val target = when {
                    !playing -> 0.30f + 0.12f * sin(pulse.seconds * 1.3f)
                    beat != null -> 0.34f + 0.56f * beat.kickAt(ms / 1000.0)
                    else -> 0.30f + 0.10f * sin(pulse.seconds * 1.3f) + 0.36f * pulse.energy
                }
                // Taken in quickly, let go slowly.
                pulse.level += (target - pulse.level) * (1f - exp(-dt / if (target > pulse.level) 0.05f else 0.30f))
                pulse.seconds += dt
                pulse.flight += dt * (0.08f + 0.62f * pulse.energy + 0.22f * pulse.level)
            }
        }
    }
    return pulse
}

/** The day over the time, the time in a cut-glass serif: an outline with only a breath of white in it. */
@Composable
private fun Timepiece(shape: StageShape) {
    val context = LocalContext.current
    val minute by produceState(System.currentTimeMillis()) {
        while (isActive) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            value = System.currentTimeMillis()
        }
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val tall = with(density) { shape.clock.toSp() }
    val small = with(density) { (shape.clock * 0.2f).coerceAtLeast(13.dp.toPx()).toSp() }
    val (time, day) = remember(minute, tall, small) {
        val at = Calendar.getInstance().apply { timeInMillis = minute }
        val digits = DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", at).toString()
        val date = DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMM"), at).toString()
        measurer.measure(digits, TextStyle(fontFamily = FontFamily.Serif, fontFeatureSettings = "lnum", fontSize = tall, letterSpacing = (-0.03).em)) to
            measurer.measure(date, TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = small))
    }
    Canvas(Modifier.fillMaxSize()) {
        val at = Offset((size.width - time.size.width) / 2f, shape.clockY - time.size.height / 2f)
        drawText(day, Color.White.copy(alpha = 0.86f), Offset((size.width - day.size.width) / 2f, shape.clockY - shape.clock * 0.55f - day.size.height))
        drawText(time, Color.White.copy(alpha = 0.26f), at, drawStyle = Fill)
        drawText(time, Color.White.copy(alpha = 0.62f), at, drawStyle = Stroke(1.1.dp.toPx()))
    }
}

@Composable
private fun Words(tunnel: WordTunnel, shape: StageShape, now: () -> Long, moving: Boolean, lite: Boolean, icons: Boolean, calm: Boolean) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val typeface = remember(context) { runCatching { ResourcesCompat.getFont(context, R.font.sfprodisplaybold) }.getOrNull() ?: Typeface.DEFAULT_BOLD }
    val press = remember(tunnel, shape, typeface, icons) { WordPress(tunnel, typeface, shape, with(density) { 14.dp.toPx() }, icons) }
    val smears = remember(lite) { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) WordSmear.orNull(if (lite) 10 else 18) else null }
    LaunchedEffect(press) {
        withContext(Dispatchers.Default) {
            while (isActive) {
                press.prepare(tunnel.indexAt(now()))
                delay(120)
            }
        }
    }
    Canvas(Modifier.fillMaxSize()) { stageWords(tunnel, press, shape, smears, now(), moving, calm) }
}

private class StageToggle(val icon: ImageVector, val name: Int, val on: Boolean, val onClick: () -> Unit)

/** The cover at the foot of the stage, which is the way out; touched, the stage puts its controls there instead. */
@Composable
private fun BoxScope.Foot(place: Alignment, awake: Boolean, playing: Boolean, artwork: String?, onPlayPause: () -> Unit, onExit: () -> Unit, toggles: List<StageToggle>) {
    val corner = RoundedCornerShape(11.dp)
    val side = if (place == Alignment.BottomEnd) 34.dp else 0.dp
    // Seven buttons and their gaps have to fit the narrowest phone.
    val cell = ((LocalConfiguration.current.screenWidthDp - 50) / (toggles.size + 2)).coerceIn(34, 44).dp
    AnimatedVisibility(
        visible = !awake,
        enter = fadeIn(tween(420, delayMillis = 120)),
        exit = fadeOut(tween(120)),
        modifier = Modifier.align(place).padding(end = side, bottom = 34.dp),
    ) {
        AsyncImage(
            artwork?.resize(226, 226),
            contentDescription = stringResource(R.string.immersive_lyrics_back),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(54.dp).shadow(12.dp, corner).clip(corner).clickable(onClick = onExit),
        )
    }
    AnimatedVisibility(
        visible = awake,
        enter = fadeIn(tween(160)) + slideInVertically(spring(0.86f, 480f)) { it / 3 },
        exit = fadeOut(tween(320)) + slideOutVertically(tween(320)) { it / 4 },
        modifier = Modifier.align(place).padding(end = side, bottom = 34.dp),
    ) {
        Row(
            Modifier
                .height(54.dp)
                .clip(CircleShape)
                .background(Color(0xFF14161B).copy(alpha = 0.62f))
                .border(0.7.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.06f))), CircleShape)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Press(stringResource(if (playing) R.string.pause else R.string.play), cell, onPlayPause) { AnimatedPlayPauseIcon(playing, tint = Color.White, size = 26.dp) }
            Gap()
            toggles.forEach { toggle ->
                val lit by animateFloatAsState(if (toggle.on) 1f else 0.36f, tween(160), label = "stage_toggle")
                Press(stringResource(toggle.name), cell, toggle.onClick, stringResource(if (toggle.on) R.string.immersive_on else R.string.immersive_off)) {
                    Image(toggle.icon, null, Modifier.size(21.dp), alpha = lit, colorFilter = ColorFilter.tint(Color.White))
                }
            }
            Gap()
            Press(stringResource(R.string.immersive_lyrics_back), cell, onExit) { Image(StageIcons.Close, null, Modifier.size(21.dp), colorFilter = ColorFilter.tint(Color.White)) }
        }
    }
}

/** The stage's looks, and under them the chosen one's atmosphere. The stage follows a slider as it is dragged. */
@Composable
private fun LookPanel(style: StageStyle, air: Atmosphere, still: Boolean, onStyle: (StageStyle) -> Unit, onAir: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier
            .widthIn(max = 380.dp)
            .clip(shape)
            .background(Color(0xFF14161B).copy(alpha = 0.88f))
            .border(0.7.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.06f))), shape)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val looks = rememberLazyListState(initialFirstVisibleItemIndex = style.ordinal)
        LazyRow(state = looks, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(StageStyle.entries, key = { it.id }) { look ->
                val chosen = look == style
                BasicText(
                    stringResource(look.label),
                    style = TextStyle(if (chosen) Color.Black else Color.White.copy(alpha = 0.86f), 14.sp, FontWeight.SemiBold),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (chosen) 0.94f else 0.12f))
                        .selectable(chosen, role = Role.RadioButton) { onStyle(look) }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                )
            }
        }
        if (style != StageStyle.Tunnel) {
            Spacer(Modifier.height(4.dp))
            AirSlider(R.string.immersive_intensity, air.intensity, { air.intensity = it }, onAir)
            AirSlider(R.string.immersive_glow, air.glow, { air.glow = it }, onAir)
            AirSlider(R.string.immersive_motion, air.motion, { air.motion = it }, onAir, enabled = !still)
            BasicText(
                stringResource(R.string.immersive_atmosphere_reset),
                style = TextStyle(Color.White.copy(alpha = 0.72f), 14.sp, FontWeight.Medium),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clip(CircleShape)
                    .clickable {
                        air.reset()
                        onAir()
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun AirSlider(name: Int, value: Float, onChange: (Float) -> Unit, onDone: () -> Unit, enabled: Boolean = true) {
    val label = stringResource(name)
    Row(Modifier.padding(horizontal = 20.dp).graphicsLayer { alpha = if (enabled) 1f else 0.38f }, verticalAlignment = Alignment.CenterVertically) {
        BasicText(label, Modifier.width(82.dp), style = TextStyle(Color.White.copy(alpha = 0.86f), 14.sp, FontWeight.Medium))
        Slider(value, onChange, Modifier.weight(1f).semantics { contentDescription = label }, enabled = enabled, onValueChangeFinished = onDone)
    }
}

/** How round the screen is at its corners; light along the edge would otherwise be cut off by them. */
@Composable
private fun rememberScreenCorner(): Float {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0f
    val view = LocalView.current
    val turned = LocalConfiguration.current.orientation
    return remember(view, turned) { view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f }
}

@Composable
private fun Gap() = Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(20.dp).background(Color.White.copy(alpha = 0.16f)))

@Composable
private fun Press(name: String, cell: Dp, onClick: () -> Unit, state: String? = null, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.84f else 1f, spring(0.6f, 700f), label = "stage_press")
    Box(
        Modifier
            .size(cell, 44.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interaction, indication = null, onClick = onClick)
            .semantics {
                contentDescription = name
                state?.let { stateDescription = it }
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

private object StageIcons {
    /** Lines of type coming forward out of the distance. */
    val Depth by lazy { icon("Depth", "M9.4,4.2h5.2c0.44,0 0.8,0.36 0.8,0.8s-0.36,0.8 -0.8,0.8H9.4c-0.44,0 -0.8,-0.36 -0.8,-0.8S8.96,4.2 9.4,4.2zM7,9.2h10c0.66,0 1.2,0.54 1.2,1.2s-0.54,1.2 -1.2,1.2H7c-0.66,0 -1.2,-0.54 -1.2,-1.2S6.34,9.2 7,9.2zM4.4,15.4h15.2c0.99,0 1.8,0.81 1.8,1.8s-0.81,1.8 -1.8,1.8H4.4c-0.99,0 -1.8,-0.81 -1.8,-1.8S3.41,15.4 4.4,15.4z") }
    val Beams by lazy { icon("Beams", "M3,14V6c0,-1.66 1.34,-3 3,-3h9v2H6C5.45,5 5,5.45 5,6v8H3zM21,10v8c0,1.66 -1.34,3 -3,3H9v-2h9c0.55,0 1,-0.45 1,-1v-8H21z") }
    /** An artist's palette: the stage's looks. */
    val Style by lazy { icon("Style", "M12,3c-4.97,0 -9,4.03 -9,9s4.03,9 9,9c0.83,0 1.5,-0.67 1.5,-1.5 0,-0.39 -0.15,-0.74 -0.39,-1.01 -0.23,-0.26 -0.38,-0.61 -0.38,-0.99 0,-0.83 0.67,-1.5 1.5,-1.5H16c2.76,0 5,-2.24 5,-5 0,-4.42 -4.03,-8 -9,-8zM6.5,12c-0.83,0 -1.5,-0.67 -1.5,-1.5S5.67,9 6.5,9 8,9.67 8,10.5 7.33,12 6.5,12zM9.5,8C8.67,8 8,7.33 8,6.5S8.67,5 9.5,5s1.5,0.67 1.5,1.5S10.33,8 9.5,8zM14.5,8c-0.83,0 -1.5,-0.67 -1.5,-1.5S13.67,5 14.5,5s1.5,0.67 1.5,1.5S15.33,8 14.5,8zM17.5,12c-0.83,0 -1.5,-0.67 -1.5,-1.5S16.67,9 17.5,9s1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5z") }
    val Clock by lazy { icon("Clock", "M12,2C6.5,2 2,6.5 2,12s4.5,10 10,10 10,-4.5 10,-10S17.5,2 12,2zM12,20c-4.41,0 -8,-3.59 -8,-8s3.59,-8 8,-8 8,3.59 8,8 -3.59,8 -8,8zM12.5,7H11v6l5.25,3.15 0.75,-1.23 -4.5,-2.67z") }
    val Heart by lazy { icon("Heart", "M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z") }
    val Calm by lazy { icon("Calm", "M3,7h18v2H3zM6,11.5h12v2H6zM9,16h6v2H9z") }
    val Tint by lazy { icon("Tint", "M12,2c-5.33,4.55 -8,8.48 -8,11.8 0,4.98 3.8,8.2 8,8.2s8,-3.22 8,-8.2c0,-3.32 -2.67,-7.25 -8,-11.8z") }
    val Close by lazy { icon("Close", "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z") }

    private fun icon(name: String, data: String): ImageVector =
        ImageVector.Builder("Stage.$name", 24.dp, 24.dp, 24f, 24f).addPath(addPathNodes(data), PathFillType.EvenOdd, fill = SolidColor(Color.Black)).build()
}
