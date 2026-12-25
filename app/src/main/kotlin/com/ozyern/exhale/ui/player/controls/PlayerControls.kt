/*
 * Ported from the reference design, GPL-3.0, for Exhale's default
 * player. The reference design's own code; only the package and the imports of its app-wide pieces changed,
 * those pieces being stood in for by BcShims.kt.
 */
package com.ozyern.exhale.ui.player.controls

import com.ozyern.exhale.ui.component.glass.specularRim
import androidx.compose.ui.res.vectorResource
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * How long the shuffle glyph ignores further taps after one lands.
 *
 * Toggling shuffle replaces the upcoming stretch of the live queue. A second
 * tap while that command is crossing the session boundary could otherwise ask
 * to undo work that has not landed yet. One tap is all a toggle can usefully
 * mean in that window, so the rest are dropped rather than queued behind it.
 */
private const val SHUFFLE_TAP_WINDOW_MS = 400L
/**
 * The same gate for AutoPlay, held longer because its work is heavier: the
 * toggle crosses to the playback service, tears down the in-flight suggestion
 * load, and then either strips AutoPlay's tracks out of the queue or goes back
 * to the network for a fresh set of them.
 */
private const val AUTOPLAY_TAP_WINDOW_MS = 700L



/** The plain medium face under the main player's cover: its times and the name of the output. */
internal val PlainFace = FontFamily(Font(com.ozyern.exhale.R.font.sf_pro_text_medium, FontWeight.Medium))
private val PlainTimeStyle = TextStyle(fontFamily = PlainFace, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)

/** The screen width the main player's controls are measured for. */
private const val CONTROLS_WIDTH_DP = 360f

/** What a dp has to grow by for [CONTROLS_WIDTH_DP] of them to span an upright phone; 1 anywhere else. */
@Composable
internal fun controlsShare(): Float {
    val window = LocalWindowInfo.current.containerSize
    if (window.height < window.width * 1.9f) return 1f
    val share = window.width / CONTROLS_WIDTH_DP / LocalDensity.current.density
    return if (share in 0.85f..1.35f) share else 1f
}

/**
 * The main player's controls at the same share of the screen on every phone: the bars, glyphs and gaps
 * grow with it together, instead of standing smaller and closer on a wider one.
 */
@Composable
internal fun ProportionalControls(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * controlsShare(), density.fontScale), content = content)
}

/** How far [PlayerScrubber] draws its times above the slot they are laid out in. */
internal val SCRUBBER_LABEL_LIFT = 9.dp

/**
 * The seek bar, with elapsed and remaining either side under it and
 * [centerLabel] — the quality badge — between them.
 */
@Composable
internal fun PlayerScrubber(
    /**
     * Where the handle is, read in here so the playhead's tick recomposes the
     * bar and its two times rather than the player the bar sits in.
     */
    shown: () -> Float,
    durationMs: Long,
    /** A version switch's wait, drawn along the bar — see [ThinSlider.loading]. */
    loading: Boolean,
    /** An analysed Automix handoff, drawn as a travelling sheen. */
    mixing: Boolean,
    transitionWindow: ClosedFloatingPointRange<Float>?,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    /** The right-hand label shows the track's length rather than the time left. */
    showTotalDuration: Boolean = false,
    /** The artwork's accent for the played part's gradient; null keeps the plain fill. */
    accent: BarGradient? = null,
    /** How much of the song has arrived, 0..1. */
    buffered: () -> Float = { 0f },
    /** The times in the plain medium face of the main player rather than the app's own. */
    plainTimes: Boolean = false,
    centerLabel: @Composable BoxScope.() -> Unit = {},
) {
    val shown = shown()
    // Held as a State and read only inside the bar's draw: the blend republishes
    // every fade tick, and collecting it by value here would recompose the
    // scrubber and its labels thirty times a second for a change only the
    // canvas needs.
    val mixBlend = PlayerSettings.smartMixBlend.collectAsStateWithLifecycle()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    // One clock for the bar and the "Mixing" label, so they breathe on the same beat.
    val mixPulse = rememberMixPulse({ mixBlend.value }, enabled = !reduceAnimation)
    Column(Modifier.fillMaxWidth()) {
        val ink = sliderInk()
        ThinSlider(
            value = shown,
            onValueChange = onScrub,
            onValueChangeFinished = onScrubFinished,
            loading = loading,
            mixing = mixing,
            mixPulse = mixPulse,
            transitionWindow = transitionWindow,
            buffered = buffered,
            vibrant = ink != null,
            activeColor = ink?.active ?: Color.White.copy(alpha = 0.92f),
            inactiveColor = ink?.inactive ?: Color.White.copy(alpha = 0.26f),
            markerColor = ink?.marker ?: Color.White.copy(alpha = 0.5f),
            activeAccent = accent,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // The slider's touch target extends well past the drawn bar,
                // so pull the labels back up under it.
                .offset(y = -SCRUBBER_LABEL_LIFT),
        ) {
            // Dodged like the bottom row's glyphs — see [SCRUBBER_LABELS_DODGED].
            val chrome = LocalPlayerChrome.current
            val dodged = chrome && SCRUBBER_LABELS_DODGED
            val timeStyle = if (plainTimes) PlainTimeStyle else MaterialTheme.typography.labelMedium
            val timeColor = if (dodged) brightRowInk() else chromeWhite(0.55f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (dodged) Modifier.brightRowChrome(true) else Modifier.additiveChrome(chrome)),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatTime((shown * durationMs).toLong()),
                    style = timeStyle,
                    color = timeColor,
                )
                Text(
                    text = if (showTotalDuration && durationMs > 0L) {
                        formatTime(durationMs)
                    } else {
                        "-" + formatTime(durationMs - (shown * durationMs).toLong())
                    },
                    style = timeStyle,
                    color = timeColor,
                )
            }
            // Pinned to the box's own centre rather than squeezed into the gap
            // between the two timestamps: that gap's width changes by a digit's
            // worth every time a minute rolls over. Cross-faded with "Mixing"
            // for as long as a blend holds the bar.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    // The badge is taller than the times; held to their height it lost its descenders.
                    .wrapContentHeight(unbounded = true)
                    .graphicsLayer { alpha = 1f - mixPulse.cover },
            ) {
                centerLabel()
            }
            val mixingShown by remember { derivedStateOf { mixPulse.cover > 0f } }
            if (mixingShown) {
                MixingLabel(mixPulse, Modifier.align(Alignment.Center))
            }
        }
    }
}

/**
 * "Mixing", in the quality badge's place while an Automix blend runs, breathing on the same
 * beat as the bar above it. Its opacity is read in a graphics layer, so the pulse redraws the
 * label every frame without recomposing it. Plain text in the badge's own type, no icon and
 * no glow: over artwork, a white haze reads as grey fog rather than light.
 */
@Composable
private fun MixingLabel(pulse: MixPulse, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(Res.string.mixing),
        modifier = modifier
            // Opens the mix view. Plain text that takes taps: no padding, no
            // ripple, so it lays out exactly as the label always did and
            // nothing around it moves when it appears.
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) { MixViewRequest.open = true }
            .graphicsLayer {
                alpha = pulse.cover * pulse.alpha(1f, restShare = MIXING_LABEL_REST)
                // A buffer to fade through would cut the blend below off from the backdrop.
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .additiveChrome(LocalPlayerChrome.current),
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Medium,
            fontSize = (MaterialTheme.typography.labelMedium.fontSize.value + BADGE_SIZE_BUMP).sp,
        ),
        color = chromeWhite(0.85f),
        maxLines = 1,
    )
}


/** The label dips only to half between beats: text fading further stops reading as a word. */
private const val MIXING_LABEL_REST = 0.5f

/**
 * Sp over labelMedium for the quality badge and what stands in for it. Was a
 * whole point at SemiBold, which shouted next to the timestamps either side.
 */
private const val BADGE_SIZE_BUMP = 0.5f



/**
 * Previous, play/pause, next.
 *
 * [compact] is the landscape player on a phone, where the portrait player's
 * 100dp play target is a third of the window's height on its own.
 */
@Composable
internal fun TransportRow(
    isPlaying: Boolean,
    /** While the stream resolves and buffers, the play glyph would be a lie. */
    isLoading: Boolean,
    /**
     * Lit whenever back has something to do — a track to step to, or enough
     * elapsed to restart this one. Faded and inert, not removed, while a party
     * host holds the controls: the transport keeps its shape either way.
     */
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    compact: Boolean = false,
    animationsActive: Boolean = true,
    /** The main player's larger, slightly flattened skip glyphs; their touch box and press circle stay. */
    wideSkips: Boolean = false,
) {
    val playSize = if (compact) 58.dp else 74.dp
    val playTouch = if (compact) 76.dp else 92.dp
    val skipSize = if (compact) 44.dp else if (wideSkips) PLAYER_SKIP_WIDE_SIZE else PLAYER_SKIP_ICON_SIZE
    val skipHeight = if (wideSkips) PLAYER_SKIP_FLAT else 1f
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val previousMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceAnimation)
    val nextMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceAnimation)
    val playPauseMotion = rememberExpandedPlayPauseMotion(
        isPlaying = isPlaying,
        active = animationsActive && !isLoading,
        reduceMotion = reduceAnimation,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        // SpaceAround, not SpaceEvenly: the outer margins take half a gap, so
        // the three buttons spread a little further apart from each other.
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TransportGlyph(
            icon = Res.drawable.ic_player_previous,
            contentDescription = stringResource(Res.string.widget_previous),
            size = skipSize,
            touchSize = PLAYER_SKIP_TOUCH_SIZE,
            heightScale = skipHeight,
            onClick = onPrevious,
            enabled = previousEnabled,
            haptic = Haptic.SkipPrevious,
            skipMotion = previousMotion,
            skipPrevious = true,
        )
        if (isLoading) {
            // Same footprint as the play/pause target — a smaller box here
            // would shunt everything below it on every load.
            Box(Modifier.size(playTouch), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(if (compact) 30.dp else 38.dp),
                )
            }
        } else {
            TransportGlyph(
                icon = if (isPlaying) Res.drawable.ic_player_pause else Res.drawable.ic_player_play,
                contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                size = playSize,
                touchSize = playTouch,
                onClick = onPlayPause,
                haptic = if (isPlaying) Haptic.Pause else Haptic.Resume,
                playPauseMotion = playPauseMotion,
                soft = wideSkips,
            )
        }
        TransportGlyph(
            icon = Res.drawable.ic_player_next,
            contentDescription = stringResource(Res.string.widget_next),
            size = skipSize,
            touchSize = PLAYER_SKIP_TOUCH_SIZE,
            heightScale = skipHeight,
            onClick = onNext,
            enabled = nextEnabled,
            haptic = Haptic.SkipNext,
            skipMotion = nextMotion,
        )
    }
}

/** ThinSlider's fixed touch target at the volume bar's size: 10dp + 22dp. */
internal val VOLUME_ROW_HEIGHT = 32.dp

/** The volume bar between its two speaker glyphs. */
@Composable
internal fun VolumeRow(
    /**
     * Read inside the row, so the level's tween recomposes the row alone rather
     * than the whole player around it.
     */
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    accent: BarGradient? = null,
    solidSpeakers: Boolean = false,
) {
    val chrome = LocalPlayerChrome.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VolumeSpeaker(
            level = value,
            loud = false,
            solid = solidSpeakers,
            ink = if (chrome) brightRowInk() else chromeWhite(0.5f),
            modifier = Modifier.brightRowChrome(chrome),
        )
        Spacer(Modifier.width(10.dp))
        val ink = sliderInk()
        ThinSlider(
            value = value(),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            idleHeight = 6.dp,
            activeHeight = 10.dp,
            modifier = Modifier.weight(1f),
            vibrant = ink != null,
            activeColor = ink?.active ?: Color.White.copy(alpha = 0.92f),
            inactiveColor = ink?.inactive ?: Color.White.copy(alpha = 0.26f),
            activeAccent = accent,
        )
        Spacer(Modifier.width(10.dp))
        VolumeSpeaker(
            level = value,
            loud = true,
            solid = solidSpeakers,
            ink = if (chrome) brightRowInk() else chromeWhite(0.5f),
            modifier = Modifier.brightRowChrome(chrome),
        )
    }
}

/**
 * Lyrics, the capsule, and the queue — the row both layouts end on.
 *
 * The capsule swaps: output and party normally, the three playback modes while
 * the queue is up, since that is when they are what you are about to reach for.
 * It stays centred between the two glyphs either way.
 */
@Composable
internal fun PlayerActionRow(
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    autoplayEnabled: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onOpenOutput: () -> Unit,
    onListenTogether: () -> Unit,
    /** Opens [ListenTogetherMembersSheet] rather than settings directly. */
    onOpenListenTogetherMembers: () -> Unit,
    // Exhale: 8D in the queue's capsule, and the output glyph Exhale picks for the device.
    eightDEnabled: Boolean = false,
    onToggleEightD: () -> Unit = {},
    outputSymbol: String? = null,
    /** Marks the queue glyph with what is on inside it (autoplay, shuffle, repeat, 8D) while it is shut. */
    queueBadges: Boolean = false,
    /** Draws the lyrics and queue glyphs in thinner lines. */
    fineGlyphs: Boolean = false,
) {
    val showPartyButton by PlayerSettings.showListenTogetherButton.collectAsStateWithLifecycle()
    val inParty = false
    // Just the output glyph in the middle.
    val compact = !queueOpen && !showPartyButton && !inParty
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Sized for the wider of the two capsules — the three-up one — whether
        // that or the output/party one is up, so the lyrics and queue glyphs
        // hold still as they swap. A lone output glyph is spaced as though the
        // two-up capsule held it — closer in, without crowding — and they part
        // again as the queue opens to make room.
        // Narrower segments on a narrow phone, so the capsule never runs under the glyphs beside it.
        val segment = ((maxWidth - BOTTOM_ACTION_SIZE * 2 - PILL_CLEARANCE * 2 - 3.dp) / 4).coerceIn(PILL_SEGMENT_MIN, PILL_SEGMENT_WIDTH)
        val edgeInset = ((maxWidth - BOTTOM_ACTION_SIZE * 2 - pillWidth(4, segment)) / 4).coerceAtLeast(0.dp)
        val compactInset = ((maxWidth - BOTTOM_ACTION_SIZE * 2 - pillWidth(2)) / 4).coerceAtLeast(0.dp)
        val closeIn = compactInset - edgeInset
        // Held as State and read only in the glyphs' placement, so the slide
        // re-places two glyphs a frame rather than recomposing and remeasuring
        // the row — the capsule's own animation included — on every one.
        val compactness = animateFloatAsState(
            targetValue = if (compact) 1f else 0f,
            // In step with the capsule's own width change.
            animationSpec = tween(220),
            label = "actionRowCompact",
        )
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = edgeInset),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset((closeIn.toPx() * compactness.value).roundToInt(), 0) },
            ) {
                BottomGlyph(
                    kind = ToggleGlyphKind.Lyrics,
                    contentDescription = stringResource(if (lyricsOpen) Res.string.close_lyrics else Res.string.open_lyrics),
                    // Lyrics and the queue are two things to show in one place, so
                    // opening either closes the other; lit to say which is up.
                    onClick = onToggleLyrics,
                    highlighted = lyricsOpen,
                    vibrant = true,
                    fine = fineGlyphs,
                )
            }
            AnimatedContent(
                targetState = queueOpen,
                transitionSpec = {
                    (fadeIn(tween(180, delayMillis = 140)) togetherWith fadeOut(tween(140)))
                        // Unclipped: the capsule's own rounded ends are what
                        // the eye follows through the width change, and the
                        // default clip cuts them square while it happens.
                        .using(SizeTransform(clip = false) { _, _ -> tween(220) })
                },
                label = "playerBottomPill",
            ) { showQueueModes ->
                if (showQueueModes) {
                    // Spaced the same as the output/party capsule, so the two
                    // read as one control growing a segment.
                    Pill {
                        PillSegment(
                            width = segment,
                            kind = ToggleGlyphKind.Shuffle,
                            contentDescription = stringResource(
                                if (shuffleEnabled) Res.string.shuffle_on else Res.string.shuffle_off,
                            ),
                            onClick = onToggleShuffle,
                            highlighted = shuffleEnabled,
                            haptic = if (shuffleEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
                            tapWindowMs = SHUFFLE_TAP_WINDOW_MS,
                        )
                        PillDivider()
                        PillSegment(
                            width = segment,
                            kind = ToggleGlyphKind.Repeat,
                            state = repeatMode,
                            label = if (repeatMode == RepeatModes.ONE) "1" else null,
                            contentDescription = when (repeatMode) {
                                RepeatModes.ONE -> stringResource(Res.string.repeat_one)
                                RepeatModes.ALL -> stringResource(Res.string.repeat_all)
                                else -> stringResource(Res.string.repeat_off)
                            },
                            onClick = onCycleRepeat,
                            highlighted = repeatMode != RepeatModes.OFF,
                            // Three states, so the buzz tracks the edges of the
                            // cycle: leaving off rises, returning to off falls,
                            // and the step between the two repeat modes is just
                            // a selection.
                            haptic = when (repeatMode) {
                                RepeatModes.OFF -> Haptic.ToggleOn
                                RepeatModes.ONE -> Haptic.ToggleOff
                                else -> Haptic.Select
                            },
                        )
                        PillDivider()
                        PillSegment(
                            width = segment,
                            kind = ToggleGlyphKind.Autoplay,
                            contentDescription = stringResource(
                                if (autoplayEnabled) Res.string.autoplay_on else Res.string.autoplay_off,
                            ),
                            onClick = onToggleAutoplay,
                            highlighted = autoplayEnabled,
                            haptic = if (autoplayEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
                            tapWindowMs = AUTOPLAY_TAP_WINDOW_MS,
                        )
                        // Exhale: 8D, beside the other ways the queue plays.
                        PillDivider()
                        PillSegment(
                            width = segment,
                            icon = ImageVector.vectorResource(com.ozyern.exhale.R.drawable.ic_queue_8d),
                            contentDescription = stringResource(if (eightDEnabled) Res.string.eight_d_on else Res.string.eight_d_off),
                            onClick = onToggleEightD,
                            highlighted = eightDEnabled,
                            haptic = if (eightDEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
                        )
                    }
                } else {
                    // Exhale: the output glyph alone, the one Exhale picks for what is playing it
                    // (earbuds, speaker, car...), plain like the lyrics and queue glyphs beside it.
                    Pill(filled = false) {
                        val source = remember { MutableInteractionSource() }
                        val press = rememberPressMotion(source)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(PILL_SEGMENT_WIDTH)
                                .fillMaxHeight()
                                .clickable(
                                    interactionSource = source,
                                    indication = null,
                                    onClick = onOpenOutput,
                                ),
                        ) {
                            val chrome = LocalPlayerChrome.current
                            val ink = if (chrome) brightRowInk() else chromeWhite(0.75f)
                            val place = Modifier.tactileScale(press, 0.88f).brightRowChrome(chrome)
                            if (outputSymbol == "airpods") {
                                val arrival = remember { Animatable(0.8f) }
                                LaunchedEffect(Unit) { arrival.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f)) }
                                Icon(
                                    imageVector = EarbudsGlyph,
                                    contentDescription = stringResource(Res.string.output),
                                    tint = ink,
                                    modifier = place
                                        .size(27.dp)
                                        .graphicsLayer {
                                            scaleX = arrival.value
                                            scaleY = arrival.value
                                        },
                                )
                            } else {
                                com.ozyern.exhale.ui.component.SymbolIcon(
                                    symbol = com.ozyern.exhale.ui.component.sf(outputSymbol ?: "airplayaudio"),
                                    contentDescription = stringResource(Res.string.output),
                                    size = if (chrome) 25.dp else 23.dp,
                                    tint = ink,
                                    bounceOnChange = true,
                                    modifier = place,
                                )
                            }
                        }
                    }
                }
            }
            val mode = when {
                !queueBadges -> null
                repeatMode == RepeatModes.ONE -> PlayerIcons.QueueRepeatOne to Res.string.repeat_one
                shuffleEnabled -> PlayerIcons.QueueShuffle to Res.string.shuffle_on
                repeatMode == RepeatModes.ALL -> PlayerIcons.QueueRepeat to Res.string.repeat_all
                else -> null
            }
            val autoplayBadge = queueBadges && autoplayEnabled
            val modePresence = rememberBadgePresence(mode != null && !queueOpen)
            val autoplayPresence = rememberBadgePresence(autoplayBadge && !queueOpen)
            val eightDBadge = queueBadges && eightDEnabled
            val eightDPresence = rememberBadgePresence(eightDBadge && !queueOpen)
            // The last mark stays drawn while it fades away.
            var lastMode by remember { mutableStateOf(mode) }
            if (mode != null && mode != lastMode) lastMode = mode
            val chrome = LocalPlayerChrome.current
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .offset { IntOffset(-(closeIn.toPx() * compactness.value).roundToInt(), 0) }
                    .then(
                        if (queueBadges) {
                            Modifier
                                .queueBadgeDisc(modePresence, bottom = false)
                                .queueBadgeDisc(autoplayPresence, bottom = true)
                                .queueBadgeDisc(eightDPresence, bottom = true, start = true)
                                // One layer for the list and its marks, so a mark can cut the list away under it.
                                .then(
                                    if (chrome) Modifier.brightRowChrome(true)
                                    else Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
                                )
                        } else Modifier,
                    ),
            ) {
                BottomGlyph(
                    kind = ToggleGlyphKind.Queue,
                    contentDescription = stringResource(Res.string.up_next),
                    onClick = onToggleQueue,
                    highlighted = queueOpen,
                    haptic = if (queueOpen) Haptic.Tap else Haptic.Expand,
                    vibrant = true,
                    status = listOfNotNull(
                        mode?.second,
                        Res.string.autoplay_on.takeIf { autoplayBadge },
                        Res.string.eight_d_on.takeIf { eightDBadge },
                    )
                        .joinToString(", ").takeIf { it.isNotEmpty() && !queueOpen },
                    blendedOutside = queueBadges,
                    fine = fineGlyphs,
                )
                if (queueBadges) {
                    lastMode?.let { QueueBadge(it.first, modePresence, bottom = false, Modifier.matchParentSize()) }
                    QueueBadge(PlayerIcons.Infinity, autoplayPresence, bottom = true, Modifier.matchParentSize())
                    QueueBadge(
                        ImageVector.vectorResource(com.ozyern.exhale.R.drawable.ic_queue_8d),
                        eightDPresence,
                        bottom = true,
                        Modifier.matchParentSize(),
                        start = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberBadgePresence(shown: Boolean): State<Float> {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    return animateFloatAsState(if (shown) 1f else 0f, if (reduceAnimation) snap() else tween(180), label = "queueBadge")
}

/** A small mark in one of the queue glyph's corners, with the list cut away beneath it. */
@Composable
private fun QueueBadge(icon: ImageVector, presence: State<Float>, bottom: Boolean, modifier: Modifier, start: Boolean = false) {
    val ink = if (LocalPlayerChrome.current) brightRowInk() else chromeWhite(0.95f)
    Box(
        modifier = modifier
            .queueBadgeDisc(presence, bottom, start, cutout = true)
            .padding(QUEUE_BADGE_INSET),
        contentAlignment = when {
            bottom && start -> Alignment.BottomStart
            bottom -> Alignment.BottomEnd
            start -> Alignment.TopStart
            else -> Alignment.TopEnd
        },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(QUEUE_BADGE_SIZE)
                .graphicsLayer {
                    alpha = presence.value
                    scaleX = queueBadgeScale(presence.value)
                    scaleY = scaleX
                },
        ) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
        }
    }
}

private val QUEUE_BADGE_INSET = 4.dp
private val QUEUE_BADGE_SIZE = 17.dp
private const val QUEUE_BADGE_DISC_ALPHA = 0.08f

private fun queueBadgeScale(presence: Float): Float = 0.8f + 0.2f * presence

private fun Modifier.queueBadgeDisc(
    presence: State<Float>,
    bottom: Boolean,
    start: Boolean = false,
    cutout: Boolean = false,
): Modifier =
    drawBehind {
        val shown = presence.value
        if (shown <= 0f) return@drawBehind
        val radius = QUEUE_BADGE_SIZE.toPx() / 2f
        val inset = QUEUE_BADGE_INSET.toPx() + radius
        drawCircle(
            color = if (cutout) Color.Black else Color.White.copy(alpha = QUEUE_BADGE_DISC_ALPHA),
            radius = radius * queueBadgeScale(shown),
            center = Offset(
                if ((layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) != start) inset else size.width - inset,
                if (bottom) size.height - inset else inset,
            ),
            alpha = shown,
            blendMode = if (cutout) BlendMode.DstOut else BlendMode.SrcOver,
        )
    }

/**
 * The lyrics, output and queue glyphs, and the volume bar's speakers, dodged
 * harder than the rest of the chrome: a thin glyph shows far less of a blend
 * than a filled disc does, and at the usual strength they read as dim on any
 * cover that isn't already bright. More of the cover's own colour, not more
 * white. False puts them back as they were.
 */
private const val BOTTOM_ROW_BRIGHT = true

/**
 * The bottom row's ink: solid, and a lighter grey than [VibrantChromeInk] for
 * a dodge of about 3x rather than 2.5x. Short of the 3.4x that flattened
 * bright, saturated covers to one loud colour.
 */
private val BrightChromeInk = Color(0xFFAAAAAA)

/**
 * The timestamps and the quality badge between them dodged as the bottom row's
 * glyphs are, rather than added in white. False puts them back.
 */
private const val SCRUBBER_LABELS_DODGED = true

/** The volume bar's two speakers, drawn as the bottom row's glyphs are. */
@Composable
@ReadOnlyComposable
private fun brightRowInk(): Color = when {
    !BOTTOM_ROW_BRIGHT -> VibrantChromeInk
    LocalChromeSoftened.current -> SoftenedChromeInk
    else -> BrightChromeInk
}

/** [BrightChromeInk] a touch down, about 2.75x, for [LocalChromeSoftened]. */
private val SoftenedChromeInk = Color(0xFFA2A2A2)

private fun Modifier.brightRowChrome(chrome: Boolean): Modifier = vibrantChrome(chrome)

/**
 * The seek and volume bars dodged as the bottom row's glyphs are, rather than
 * laid over the cover in white. False puts them back.
 */
private const val SLIDERS_DODGED = true

/**
 * The bars' ink: a shade lighter than the bottom row's, for about 3.2x. A bar
 * is a thin line too, and at the glyphs' strength it read as dim.
 */
private val SliderChromeInk = Color(0xFFB0B0B0)

/** [SliderChromeInk] a touch down, about 2.9x, for [LocalChromeSoftened]. */
private val SoftenedSliderInk = Color(0xFFA8A8A8)

@Composable
@ReadOnlyComposable
private fun sliderChromeInk(): Color =
    if (LocalChromeSoftened.current) SoftenedSliderInk else SliderChromeInk

/** The unplayed track's share of [SliderChromeInk]. */
private const val SLIDER_TRACK_ALPHA = 0.6f

/** Played, unplayed and the Automix window, in the bars' ink. */
private data class SliderInk(val active: Color, val inactive: Color, val marker: Color)

/** Null where the bars are drawn as they always were. */
@Composable
private fun sliderInk(): SliderInk? =
    if (LocalPlayerChrome.current && SLIDERS_DODGED) {
        SliderInk(
            active = sliderChromeInk(),
            // Enough of the cover to read as track, well short of the played part.
            inactive = sliderChromeInk().copy(alpha = SLIDER_TRACK_ALPHA),
            marker = sliderChromeInk().copy(alpha = 0.75f),
        )
    } else {
        null
    }

/**
 * Glass's edge. One rim for the Best Part pill and the star and ⋯ discs, so they
 * read as the same material.
 */
internal fun Modifier.glassRim(shape: Shape): Modifier = specularRim(shape)

/**
 * Transport / bottom glyphs. The circular clip belongs on the touch target,
 * never on the [Icon] — clipping the icon itself shaves the corners off wide
 * glyphs like fast-forward and the queue list.
 */
@Composable
private fun TransportGlyph(
    icon: DrawableResource,
    contentDescription: String,
    size: androidx.compose.ui.unit.Dp,
    touchSize: androidx.compose.ui.unit.Dp = size,
    onClick: () -> Unit,
    enabled: Boolean = true,
    haptic: Haptic = Haptic.Tap,
    skipMotion: PlayerSkipMotion? = null,
    skipPrevious: Boolean = false,
    playPauseMotion: ExpandedPlayPauseMotion? = null,
    heightScale: Float = 1f,
    soft: Boolean = false,
) {
    val haptics = rememberHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberPressMotion(interactionSource, enabled)
    // Faded rather than hidden: the row keeps its shape at the ends of a queue.
    val alpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.3f,
        label = "transportAlpha",
    )
    Box(
        modifier = Modifier
            .size(touchSize)
            .then(
                if (skipMotion != null) Modifier.playerSkipPressCircle(
                    motion = skipMotion,
                    interactionSource = interactionSource,
                    enabled = enabled,
                    tint = Color.White.copy(alpha = alpha),
                    glyphSize = size,
                    diameter = PLAYER_PRESS_CIRCLE_DIAMETER,
                ) else if (playPauseMotion != null) Modifier.expandedPlayPausePressCircle(
                    motion = playPauseMotion,
                    interactionSource = interactionSource,
                    tint = (com.ozyern.exhale.ui.theme.LocalSignature.current?.accent ?: Color.White)
                        .copy(alpha = alpha),
                    glyphSize = size,
                    diameter = PLAYER_PRESS_CIRCLE_DIAMETER,
                ) else Modifier,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
            ) {
                haptics.play(haptic)
                skipMotion?.onTap()
                playPauseMotion?.onTap()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (skipMotion != null) {
            PlayerSkipGlyph(
                motion = skipMotion,
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = alpha),
                modifier = Modifier
                    .requiredSize(size)
                    .tactileScale(press, 0.88f)
                    .then(if (heightScale != 1f) Modifier.graphicsLayer { scaleY = heightScale } else Modifier),
                previous = skipPrevious,
            )
        } else if (playPauseMotion != null) {
            ExpandedPlayPauseGlyph(
                motion = playPauseMotion,
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = alpha),
                modifier = Modifier.size(size).tactileScale(press, 0.86f),
                soft = soft,
            )
        } else {
            Icon(
                painter = painterResource(icon),
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = alpha),
                modifier = Modifier
                    .size(size),
            )
        }
    }
}

/** The main player's skip glyphs: wide and a little flattened, beside the full-height play button. */
private const val PLAYER_SKIP_FLAT = 0.94f
private val PLAYER_SKIP_WIDE_SIZE = 71.dp

/** The skip glyphs' width, and their touch box, beside the larger play button. */
private val PLAYER_SKIP_ICON_SIZE = 53.dp
private val PLAYER_SKIP_TOUCH_SIZE = 53.dp

/** Draw-only diameter shared by expanded playback controls; hit targets stay unchanged. */
private val PLAYER_PRESS_CIRCLE_DIAMETER = 60.dp

private val BOTTOM_ACTION_SIZE = 44.dp

/** What the lyrics and queue glyphs are drawn at inside [BOTTOM_ACTION_SIZE]. */
private val BOTTOM_ICON_SIZE = 26.dp

/**
 * The lit lyrics/queue tile, measured off the reference design's: the glyph fills about
 * three quarters of it, its corners about a fifth, and it is the tint at a
 * little over half strength so the artwork still colours it.
 */
private val BOTTOM_ACTIVE_TILE_SIZE = 35.dp
private val BOTTOM_ACTIVE_TILE_CORNER = 7.dp
private const val BOTTOM_ACTIVE_TILE_ALPHA = 0.62f

/**
 * One half of the output capsule — wider than it is tall, so the capsule reads
 * as a capsule rather than as two circles that have been pushed together.
 */
// The count reserve is kept on both halves, so entering a party never makes
// the capsule lopsided or shifts the queue control beside it.
private val PILL_SEGMENT_WIDTH = 64.dp
private val PILL_SEGMENT_MIN = 40.dp

/** Clear air between the open queue's capsule and the glyphs either side. */
private val PILL_CLEARANCE = 6.dp





/** What a segment's glyph is drawn at when it has no optical quirk to correct. */
private val PILL_ICON_SIZE = 24.dp

/** How wide a capsule of [segments] comes out, dividers included. */
private fun pillWidth(segments: Int, segment: Dp = PILL_SEGMENT_WIDTH): Dp =
    segment * segments + 1.dp * (segments - 1)

/**
 * A row of controls joined into one capsule.
 *
 * The join is a hairline rather than a gap, which is what makes several
 * controls read as a single object — the shape the player uses for a set of
 * choices that all answer the same question. There are two: where the sound is
 * going, and how the queue is played.
 */
@Composable
private fun Pill(
    modifier: Modifier = Modifier,
    /** False draws the glyphs on the page with no capsule behind them, like the row's other icons. */
    filled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .height(BOTTOM_ACTION_SIZE)
            .clip(CircleShape)
            .background(if (filled) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun PillDivider() {
    Box(
        Modifier
            .width(1.dp)
            .fillMaxHeight()
            .background(Color.White.copy(alpha = 0.20f)),
    )
}




/**
 * One control inside a [Pill] — [BottomGlyph]'s twin, squared off.
 *
 * Same behaviour down to the tap window, and deliberately not the same
 * composable: a glyph's highlight is a circle sized to itself, and a segment's
 * has to fill its share of the capsule edge to edge or the join stops reading
 * as one.
 */
@Composable
private fun PillSegment(
    contentDescription: String,
    onClick: () -> Unit,
    kind: ToggleGlyphKind? = null,
    icon: ImageVector? = null,
    iconSize: Dp = PILL_ICON_SIZE,
    label: String? = null,
    trailingLabel: String? = null,
    highlighted: Boolean = false,
    /** What the control shows, where that is more than on or off. */
    state: Any = highlighted,
    haptic: Haptic = Haptic.Tap,
    loading: Boolean = false,
    /** See [BottomGlyph], where the same window means the same thing. */
    tapWindowMs: Long = 0L,
    /** Per-segment override — see [OutputPartyPill]'s three-up capsule. */
    width: Dp = PILL_SEGMENT_WIDTH,
    /** See [BottomGlyph], where the same flag means the same thing. */
    vibrant: Boolean = false,
) {
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    val toggle = rememberToggleMotion(state)
    val lastTap = remember { mutableLongStateOf(-tapWindowMs) }
    val chrome = LocalPlayerChrome.current
    Box(
        modifier = Modifier
            .width(width)
            .height(BOTTOM_ACTION_SIZE)
            // Round the highlight and both fades, not inside them — see [CircleGlyph].
            .additiveChrome(chrome && !vibrant)
            .background(if (highlighted) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = !loading,
            ) {
                val now = uptimeMillis()
                if (now - lastTap.longValue >= tapWindowMs) {
                    lastTap.longValue = now
                    haptics.play(haptic)
                    onClick()
                }
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        val tint = when {
            vibrant && chrome -> brightRowInk()
            !highlighted -> chromeWhite(0.75f)
            chrome -> Color.White.copy(alpha = CHROME_FULL_ALPHA)
            else -> Color.White
        }
        Crossfade(
            targetState = loading,
            modifier = Modifier.tactileScale(press, 0.88f).vibrantChrome(chrome && vibrant),
            animationSpec = tween(durationMillis = 200),
            label = "pillSegmentLoading",
        ) { isLoading ->
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(17.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
            } else if (kind != null && label == null) {
                ToggleGlyph(kind, toggle, tint, iconSize)
            } else if (icon != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The size travels with the icon, so the outgoing glyph
                    // fades at its own size rather than the incoming one's.
                    Crossfade(
                        targetState = icon to iconSize,
                        animationSpec = tween(durationMillis = 200),
                        label = "pillSegmentIcon",
                    ) { (currentIcon, currentSize) ->
                        Icon(
                            imageVector = currentIcon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(currentSize).graphicsLayer {
                                val swell = 1f + 0.13f * kotlin.math.sin(Math.PI.toFloat() * toggle.kick.value)
                                scaleX = swell
                                scaleY = swell
                            },
                        )
                    }
                    if (trailingLabel != null) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = trailingLabel,
                            color = tint,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            } else if (label != null) {
                Text(
                    text = label,
                    color = tint,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}






@Composable
private fun BottomGlyph(
    kind: ToggleGlyphKind,
    contentDescription: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    haptic: Haptic = Haptic.Tap,
    iconSize: Dp = BOTTOM_ICON_SIZE,
    /**
     * Shortest gap between taps that both reach [onClick]. A tap inside the
     * window of the last one is dropped whole — haptic included, so a swallowed
     * tap doesn't buzz as though something happened. The default lets every tap
     * through: only the glyphs whose work is too heavy to repeat at finger speed
     * ask for a window.
     */
    tapWindowMs: Long = 0L,
    /** Dodged rather than added, for the bottom row's glyphs — see [vibrantChrome]. */
    vibrant: Boolean = false,
    /** Said after [contentDescription]: what the marks on the glyph mean. */
    status: String? = null,
    /** The caller's own layer blends this glyph with what it draws beside it. */
    blendedOutside: Boolean = false,
    fine: Boolean = false,
) {
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    val toggle = rememberToggleMotion(highlighted)
    // Read only from the click handler, never during composition, so writing it
    // costs no recomposition. Starts a full window in the past so the first tap
    // is never the one that gets swallowed.
    val lastTap = remember { mutableLongStateOf(-tapWindowMs) }
    val tileChrome = LocalPlayerChrome.current
    // The lit tile dodged like the glyphs around it, so lyrics or the queue
    // being up reads in the cover's colour rather than as a white patch.
    val tileDodged = tileChrome && vibrant && BOTTOM_ROW_BRIGHT
    val tileColor = if (tileDodged) brightRowInk() else chromeWhite(BOTTOM_ACTIVE_TILE_ALPHA)
    Box(
        modifier = Modifier
            .size(BOTTOM_ACTION_SIZE)
            // Lit, the design system's way: a rounded tile with the glyph cut out of it, the
            // artwork showing through. The glyph is drawn first and the tile over
            // it with SrcOut, which keeps the tile only where the glyph is not.
            // Offscreen only while lit, so an unlit glyph costs no extra layer.
            // The blend's own layer serves as that offscreen when it is on.
            .then(
                if (highlighted) {
                    (
                        if (blendedOutside) {
                            Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        } else if (tileDodged) {
                            Modifier.vibrantChrome(true)
                        } else if (tileChrome) {
                            Modifier.additiveChrome(true)
                        } else {
                            Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        }
                    )
                        .drawWithContent {
                            drawContent()
                            val side = BOTTOM_ACTIVE_TILE_SIZE.toPx()
                            val corner = BOTTOM_ACTIVE_TILE_CORNER.toPx()
                            drawRoundRect(
                                color = tileColor,
                                topLeft = Offset((size.width - side) / 2f, (size.height - side) / 2f),
                                size = Size(side, side),
                                cornerRadius = CornerRadius(corner, corner),
                                blendMode = BlendMode.SrcOut,
                            )
                        }
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = source,
                indication = null,
            ) {
                val now = uptimeMillis()
                if (now - lastTap.longValue >= tapWindowMs) {
                    lastTap.longValue = now
                    haptics.play(haptic)
                    onClick()
                }
            }
            .semantics { this.contentDescription = if (status == null) contentDescription else "$contentDescription, $status" },
        contentAlignment = Alignment.Center,
    ) {
        // Not while lit: the tile's cut-out needs the glyph drawn plainly in the
        // layer above, which is blended as a whole.
        val chrome = LocalPlayerChrome.current && !highlighted
        val tint = when {
            vibrant && chrome -> brightRowInk()
            highlighted -> Color.White
            else -> chromeWhite(0.75f)
        }
        val glyphChrome = if (blendedOutside) Modifier else if (vibrant) Modifier.vibrantChrome(chrome) else Modifier.additiveChrome(chrome)
        ToggleGlyph(kind, toggle, tint, iconSize, Modifier.tactileScale(press, 0.88f).then(glyphChrome), fine)
    }
}

/** A credit that links somewhere, when [browseId] is known. */
internal fun Modifier.opensPage(browseId: String?, onOpen: (String) -> Unit): Modifier =
    if (browseId == null) {
        this
    } else {
        clip(LinkPressShape).clickable { onOpen(browseId) }
    }

/**
 * The press shape of anything in the player that links somewhere.
 *
 * Shared with [opensPage] so a credited name inside the artist line and a whole
 * title row above it answer a finger the same way, rather than one drawing a
 * rounded ripple and the other a square one.
 */
private val LinkPressShape = RoundedCornerShape(6.dp)

/** How fast the title/artist marquee crawls — unhurried, not a ticker. */
private const val MARQUEE_DP_PER_SEC = 26f

/** Clear air between the tail of the line and the copy chasing it round. */
private val MARQUEE_GAP = 48.dp

/** How long a line sits back at its start before the next pass — the "5 seconds" rest. */
private const val MARQUEE_REST_MS = 5_000L

/** Artist's head start is ceded to the title when both are scrolling, so they don't start as one block. */
internal const val MARQUEE_ARTIST_STAGGER_MS = 3_000L

/**
 * A single line of text that scrolls in place, only when it is too long for
 * [modifier]'s width to show in full.
 *
 * Idle text never animates — the scroll only kicks in once measurement proves
 * an ellipsis would otherwise be needed. When it does, the line is drawn twice
 * with [MARQUEE_GAP] between the copies and the pair is crawled leftwards by
 * exactly one copy-plus-gap: the trailing copy chases the leading one in from
 * the right and lands precisely where it started, so the offset reset at the
 * end of the pass falls under a copy already in position and cannot be seen.
 * The line therefore only ever travels one way — right to left, round and back
 * to its resting place — rather than bouncing back the way it came.
 *
 * A pass is: wait [startDelayMillis] (used to stagger the artist line behind
 * the title), crawl one full loop, then rest [MARQUEE_REST_MS] at the start
 * before going again. [onOverflowChange] reports whether this line is scrolling
 * at all, so a sibling line can decide whether it needs to stagger behind it.
 *
 * A line too long for its width fades out at its end rather than stopping at
 * a hard edge, as the design system's does, and once it is crawling at its start too — see
 * [marqueeFade]. [leading] and [trailing] sit either side of the line,
 * outside the crawl — the explicit badge goes before the title.
 *
 * With [enabled] false the line holds still at its start — no copies, no
 * animation, nothing left running off screen — and only fades at its end.
 */
@Composable
internal fun MarqueeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    startDelayMillis: Long = 0L,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onOverflowChange: (Boolean) -> Unit = {},
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(6.dp))
        }
        // The viewport: everything that scrolls is clipped and faded here, to the right of the
        // fixed leading badge, so the line never passes under it.
        BoxWithConstraints(Modifier.weight(1f, fill = false)) {
            val maxWidthPx = constraints.maxWidth
            val layout = remember(text, style, maxWidthPx) {
                textMeasurer.measure(text = text, style = style, maxLines = 1, softWrap = false)
            }
            val overflowing = layout.size.width > maxWidthPx
            val crawls = enabled && overflowing
            LaunchedEffect(crawls) { onOverflowChange(crawls) }

            // One whole copy plus the gap behind it: that is the distance at
            // which the second copy is sitting exactly where the first was.
            val travelPx = if (crawls) {
                layout.size.width + with(density) { MARQUEE_GAP.roundToPx() }
            } else {
                0
            }

            val offsetX = remember { Animatable(0f) }
            LaunchedEffect(text, travelPx, startDelayMillis) {
                offsetX.snapTo(0f)
                if (travelPx <= 0) return@LaunchedEffect
                val pxPerMs = with(density) { MARQUEE_DP_PER_SEC.dp.toPx() } / 1000f
                val scrollMs = (travelPx / pxPerMs).roundToInt().coerceAtLeast(400)
                delay(startDelayMillis)
                while (true) {
                    offsetX.animateTo(-travelPx.toFloat(), tween(scrollMs, easing = LinearEasing))
                    // Invisible: the trailing copy has arrived at the leading
                    // one's starting mark, so the line is already back where
                    // this puts it.
                    offsetX.snapTo(0f)
                    delay(MARQUEE_REST_MS)
                }
            }

            Box(
                Modifier
                    .marqueeFade(overflowing, travelPx) { offsetX.value }
                    .clipToBounds(),
            ) {
                Row(
                    // Measured unbounded so the copies actually lay out at their
                    // full width, wider than the clipped box around them — bounded,
                    // the text is truncated during its own measurement and sliding
                    // it sideways just moves an already-cut string.
                    modifier = Modifier
                        .wrapContentWidth(align = Alignment.Start, unbounded = true)
                        .graphicsLayer { translationX = offsetX.value },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MarqueeLine(text = text, style = style, color = color)
                    if (crawls) {
                        Spacer(Modifier.width(MARQUEE_GAP))
                        MarqueeLine(text = text, style = style, color = color)
                    }
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            trailing()
        }
    }
}

/**
 * A marquee line's fades, where it [overflows] its box: out at its end always,
 * and at its start while it is away from its resting place — in over the first
 * fade's width of a pass of [travelPx] and back out over the last, by when the
 * copy chasing it has arrived where it started. [offset] is read as it draws.
 */
private fun Modifier.marqueeFade(overflows: Boolean, travelPx: Int, offset: () -> Float): Modifier =
    if (!overflows) {
        this
    } else {
        composed {
            val fadePx = with(LocalDensity.current) { LINE_FADE.toPx() }
            fadingEdges(
                LINE_FADE,
                start = {
                    val moved = -offset()
                    minOf(moved, travelPx - moved) / fadePx
                },
                end = { 1f },
            )
        }
    }

/** One copy of a marquee's line, laid out at its full width rather than clipped. */
@Composable
private fun MarqueeLine(text: String, style: TextStyle, color: Color) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
    )
}



/**
 * Measure a child wider than its slot by [gutter] on each side and place it back
 * over that margin, still reporting the original width to the parent.
 *
 * The lists are the only things in the player you can scroll, and the side
 * padding left a strip of bare sheet down each edge. A finger that drifted into
 * one scrolled nothing and closed the player instead. Matching content padding
 * puts every row back exactly where it was drawn, so this is invisible.
 */
internal fun Modifier.bleedHorizontally(gutter: Dp): Modifier = layout { measurable, constraints ->
    val extra = gutter.roundToPx() * 2
    val widened = if (constraints.hasBoundedWidth) {
        constraints.copy(
            minWidth = constraints.minWidth + extra,
            maxWidth = constraints.maxWidth + extra,
        )
    } else {
        constraints
    }
    val placeable = measurable.measure(widened)
    val width = (placeable.width - extra).coerceAtLeast(0)
    layout(width, placeable.height) {
        placeable.place(-(placeable.width - width) / 2, 0)
    }
}

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val minutes = TimeUnit.MILLISECONDS.toMinutes(ms)
    val seconds = TimeUnit.MILLISECONDS.toSeconds(ms) % 60
    return "%d:%02d".format(Locale.ROOT, minutes, seconds)
}






