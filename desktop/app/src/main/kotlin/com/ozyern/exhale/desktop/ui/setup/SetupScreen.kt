/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.desktop.data.SystemShell
import com.ozyern.exhale.desktop.WindowsTheme
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.StreamSource
import com.ozyern.exhale.desktop.integrations.DesktopConnect
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.ui.Doomsday as DoomsdayColors
import com.ozyern.exhale.desktop.ui.DoomsdayBackdrop
import com.ozyern.exhale.desktop.ui.glass.GlassDial
import com.ozyern.exhale.desktop.ui.glass.LiquidSlider
import com.ozyern.exhale.desktop.ui.settings.ThemeChoice
import com.ozyern.exhale.desktop.ui.shell.ChromeNav
import com.ozyern.exhale.desktop.ui.shell.LocalTitleBarHeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Laid out after Windows 11's own setup (OOBE) and the Fluent 2 guidance on Microsoft Learn:
 * one card of fixed size on a calm, lit backdrop; a picture on the left, the question on the right with
 * the headline in Segoe UI Variable Display; Back at the top left, the answer buttons pinned bottom
 * right. Containers are rounded 8 px, controls 4 px, this card 12 px. Pages enter with Fluent's
 * decelerate curve over 300 ms; a selection moves on the point-to-point curve.
 */

private val Decelerate = CubicBezierEasing(0.1f, 0.9f, 0.2f, 1.0f)
private val PointToPoint = CubicBezierEasing(0.55f, 0.55f, 0f, 1f)
private const val PageMs = 300
private const val ControlMs = 167
private const val FinishTimeoutMs = 8_000L

private val ControlShape = RoundedCornerShape(4.dp)
private val OverlayShape = RoundedCornerShape(8.dp)
private val CardShape = RoundedCornerShape(12.dp)

@OptIn(ExperimentalTextApi::class)
private val Display = FontFamily(
    SystemFont("Segoe UI Variable Display", FontWeight.SemiBold),
    SystemFont("Segoe UI", FontWeight.SemiBold),
)
@OptIn(ExperimentalTextApi::class)
private val Body = FontFamily(
    SystemFont("Segoe UI Variable Text", FontWeight.Normal),
    SystemFont("Segoe UI Variable Text", FontWeight.SemiBold),
    SystemFont("Segoe UI", FontWeight.Normal),
)

/** Windows 11's light and dark colours for setup, with the user's accent. */
private data class SetupPalette(
    val light: Boolean,
    val ground: Color,
    val bloomA: Color,
    val bloomB: Color,
    val card: Color,
    val cardStroke: Color,
    val text: Color,
    val secondary: Color,
    val control: Color,
    val controlHover: Color,
    val controlStroke: Color,
    val subtle: Color,
    val accent: Color,
    val onAccent: Color,
    val accentHover: Color,
) {
    companion object {
        val Doomsday = SetupPalette(
            light = false,
            ground = DoomsdayColors.Canvas,
            bloomA = Color.Transparent,
            bloomB = Color.Transparent,
            card = DoomsdayColors.Gunmetal.copy(alpha = 0.82f),
            cardStroke = Color(0x24FFFFFF),
            text = DoomsdayColors.Text,
            secondary = DoomsdayColors.TextSecondary,
            control = Color(0x12FFFFFF),
            controlHover = Color(0x1CFFFFFF),
            controlStroke = Color(0x16FFFFFF),
            subtle = Color(0x0EFFFFFF),
            accent = DoomsdayColors.Emerald,
            onAccent = DoomsdayColors.OnEmerald,
            accentHover = DoomsdayColors.Emerald.copy(alpha = 0.9f),
        )

        fun of(light: Boolean, accentRgb: Int?): SetupPalette {
            val accent = Color(0xFF000000 or (accentRgb ?: 0x0067C0).toLong())
            return if (light) {
                // Light mode uses the accent's darker shade so white text on it keeps its contrast.
                val shade = lerp(accent, Color.Black, 0.12f)
                SetupPalette(
                    light = true,
                    ground = Color(0xFFEFF3F8),
                    bloomA = lerp(accent, Color.White, 0.55f).copy(alpha = 0.55f),
                    bloomB = Color(0xFFF6E7F2).copy(alpha = 0.9f),
                    card = Color(0xFFFBFBFB).copy(alpha = 0.94f),
                    cardStroke = Color(0x14000000),
                    text = Color(0xE4000000),
                    secondary = Color(0x9E000000),
                    control = Color(0xB3FFFFFF),
                    controlHover = Color(0x80F9F9F9),
                    controlStroke = Color(0x0F000000),
                    subtle = Color(0x09000000),
                    accent = shade,
                    onAccent = Color.White,
                    accentHover = shade.copy(alpha = 0.9f),
                )
            } else {
                // Dark mode uses a lighter tint of the accent, with near-black text on it, as Windows does.
                val tint = lerp(accent, Color.White, 0.45f)
                SetupPalette(
                    light = false,
                    ground = Color(0xFF1A1D24),
                    bloomA = accent.copy(alpha = 0.32f),
                    bloomB = Color(0xFF5B3A6E).copy(alpha = 0.28f),
                    card = Color(0xFF2B2B2B).copy(alpha = 0.92f),
                    cardStroke = Color(0x1AFFFFFF),
                    text = Color.White,
                    secondary = Color(0xC5FFFFFF),
                    control = Color(0x0FFFFFFF),
                    controlHover = Color(0x15FFFFFF),
                    controlStroke = Color(0x12FFFFFF),
                    subtle = Color(0x0BFFFFFF),
                    accent = tint,
                    onAccent = Color(0xFF000000),
                    accentHover = tint.copy(alpha = 0.9f),
                )
            }
        }
    }
}

private val LocalPalette = staticCompositionLocalOf { SetupPalette.of(false, null) }

/**
 * First-run setup. Shows once, before the app, and again from Settings → Run setup again or `--setup`.
 * Nothing is saved until the last step, which writes every choice in one go, waits for the work it
 * really needs ([warmUp]), and hands over to the app.
 */
@Composable
fun SetupScreen(player: DesktopPlayer, warmUp: suspend () -> Unit, onDone: () -> Unit) {
    var choices by remember { mutableStateOf(SetupChoices.from(AppSettings.current)) }
    val palette = remember(choices.doomsday) {
        if (choices.doomsday) SetupPalette.Doomsday
        else SetupPalette.of(SetupLaunch.lightOverride ?: WindowsTheme.appsUseLightTheme(), WindowsTheme.accentRgb())
    }
    SideEffect { ChromeNav.lightCaption = palette.light }
    var step by remember { mutableStateOf(SetupStep.Welcome) }
    var forward by remember { mutableStateOf(true) }
    val intro = remember { Animatable(0f) }
    val card = remember { Animatable(0f) }
    val leaving = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }

    fun go(to: SetupStep) {
        forward = to.ordinal > step.ordinal
        step = to
    }
    fun next() = go(SetupStep.entries[(step.ordinal + 1).coerceAtMost(SetupStep.Finishing.ordinal)])
    fun back() {
        if (step != SetupStep.Welcome && step != SetupStep.Finishing) go(SetupStep.entries[step.ordinal - 1])
    }

    // The greeting: "Hi" settles, then gives way to the card, as Windows' own setup opens.
    LaunchedEffect(Unit) {
        intro.animateTo(1f, tween(500, easing = Decelerate))
        delay(500)
        intro.animateTo(0f, tween(250))
        card.animateTo(1f, tween(PageMs, easing = Decelerate))
        runCatching { focus.requestFocus() }
    }
    fun skipIntro() {
        if (card.value < 1f) scope.launch {
            intro.snapTo(0f)
            card.snapTo(1f)
        }
    }

    LaunchedEffect(step) {
        if (step != SetupStep.Finishing) return@LaunchedEffect
        withContext(Dispatchers.IO) { choices.commit() }
        withTimeoutOrNull(FinishTimeoutMs) { warmUp() }
        leaving.animateTo(0f, tween(PageMs, easing = Decelerate))
        onDone()
    }

    CompositionLocalProvider(LocalPalette provides palette) {
        Box(
            Modifier
                .fillMaxSize()
                .alpha(leaving.value)
                .background(palette.ground)
                .focusRequester(focus)
                .focusable()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyUp) return@onKeyEvent false
                    when (event.key) {
                        Key.Escape -> { if (card.value < 1f) skipIntro() else back(); true }
                        Key.Enter, Key.NumPadEnter -> {
                            if (card.value < 1f) skipIntro() else if (step != SetupStep.Finishing) next()
                            true
                        }
                        else -> false
                    }
                }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = card.value < 1f) { skipIntro() },
        ) {
            Crossfade(choices.doomsday to choices.pureBlack, animationSpec = tween(700), label = "setup_ground") { (hall, black) ->
                when {
                    hall -> DoomsdayBackdrop(black, Modifier.fillMaxSize(), dim = 0.5f)
                    black -> Box(Modifier.fillMaxSize().background(Color.Black))
                    else -> Backdrop(palette)
                }
            }
            Text(
                "Hi",
                style = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 46.sp, color = palette.text),
                modifier = Modifier.align(Alignment.Center).alpha(intro.value).offset(y = ((1f - intro.value) * 12f).dp),
            )
            BoxWithConstraints(Modifier.fillMaxSize().padding(top = LocalTitleBarHeight.current).padding(24.dp), contentAlignment = Alignment.Center) {
                // One size for every step, so the card never moves; smaller only when the window is.
                val width = maxWidth.coerceAtMost(1000.dp)
                val height = maxHeight.coerceAtMost(620.dp)
                val twoColumns = width >= 760.dp
                Box(
                    Modifier
                        .size(width, height)
                        .alpha(card.value)
                        .scale(0.985f + 0.015f * card.value)
                        .shadow(if (palette.light) 28.dp else 36.dp, CardShape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.28f))
                        .clip(CardShape)
                        .background(palette.card)
                        .border(1.dp, palette.cardStroke, CardShape),
                ) {
                    Row(Modifier.fillMaxSize()) {
                        if (twoColumns) {
                            Box(Modifier.fillMaxHeight().weight(0.43f).padding(start = 28.dp, top = 64.dp, bottom = 40.dp, end = 8.dp)) {
                                StepIllustration(step, forward)
                            }
                        }
                        Box(Modifier.fillMaxHeight().weight(0.57f)) {
                            StepPage(
                                step = step,
                                forward = forward,
                                choices = choices,
                                onChange = { choices = it },
                                player = player,
                                onNext = ::next,
                                onSkipAll = { go(SetupStep.Finishing) },
                            )
                        }
                    }
                    TopBar(step, onBack = ::back, modifier = Modifier.align(Alignment.TopStart))
                }
            }
        }
    }
}

/** A calm, lit ground in the manner of Windows 11's Bloom: two soft pools of colour, nothing moving. */
@Composable
private fun Backdrop(palette: SetupPalette) {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(palette.ground)
        drawCircle(
            Brush.radialGradient(listOf(palette.bloomA, Color.Transparent), center = Offset(size.width * 0.22f, size.height * 0.85f), radius = size.maxDimension * 0.6f),
            radius = size.maxDimension * 0.6f,
            center = Offset(size.width * 0.22f, size.height * 0.85f),
        )
        drawCircle(
            Brush.radialGradient(listOf(palette.bloomB, Color.Transparent), center = Offset(size.width * 0.85f, size.height * 0.1f), radius = size.maxDimension * 0.5f),
            radius = size.maxDimension * 0.5f,
            center = Offset(size.width * 0.85f, size.height * 0.1f),
        )
    }
}

@Composable
private fun TopBar(step: SetupStep, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val canGoBack = step != SetupStep.Welcome && step != SetupStep.Finishing
    Row(modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp, 36.dp)) {
            if (canGoBack) {
                val interaction = remember { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                val focused by interaction.collectIsFocusedAsState()
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(ControlShape)
                        .background(if (hovered) palette.subtle else Color.Transparent)
                        .border(if (focused) 2.dp else 0.dp, if (focused) palette.text else Color.Transparent, ControlShape)
                        .hoverable(interaction)
                        .clickable(interaction, indication = null, role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(16.dp)) {
                        val w = size.width
                        val path = Path().apply {
                            moveTo(w * 0.55f, w * 0.2f)
                            lineTo(w * 0.25f, w * 0.5f)
                            lineTo(w * 0.55f, w * 0.8f)
                            moveTo(w * 0.27f, w * 0.5f)
                            lineTo(w * 0.85f, w * 0.5f)
                        }
                        drawPath(path, palette.text, style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        // Which question of how many, as small dots: present without asking for attention.
        val questions = SetupStep.entries.filter { it != SetupStep.Welcome && it != SetupStep.Finishing }
        if (step in questions) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                questions.forEach { q ->
                    val on = q == step
                    val w by animateDpAsState(if (on) 16.dp else 6.dp, tween(ControlMs, easing = PointToPoint), label = "dot")
                    Box(Modifier.size(w, 6.dp).clip(CircleShape).background(if (on) palette.accent else palette.secondary.copy(alpha = 0.35f)))
                }
            }
        }
    }
}

@Composable
private fun StepPage(
    step: SetupStep,
    forward: Boolean,
    choices: SetupChoices,
    onChange: (SetupChoices) -> Unit,
    player: DesktopPlayer,
    onNext: () -> Unit,
    onSkipAll: () -> Unit,
) {
    AnimatedContent(
        targetState = step,
        transitionSpec = {
            val dir = if (forward) 1 else -1
            (slideInHorizontally(tween(PageMs, easing = Decelerate)) { dir * it / 8 } + fadeIn(tween(PageMs, easing = Decelerate))) togetherWith
                (slideOutHorizontally(tween(PageMs / 2)) { -dir * it / 16 } + fadeOut(tween(PageMs / 3)))
        },
        modifier = Modifier.fillMaxSize(),
        label = "setup_step",
    ) { target ->
        when (target) {
            SetupStep.Welcome -> Page(
                title = "Welcome to Exhale",
                subtitle = "Let's choose where your music comes from and how it sounds. It takes about a minute.",
                primary = "Get started" to onNext,
                secondary = "Skip setup" to onSkipAll,
            ) { WelcomeOutline() }
            SetupStep.Sources -> Page(
                title = "Where should music come from?",
                subtitle = "Exhale tries these in order. Turn off any you don't want.",
                primary = "Next" to onNext,
                secondary = "Skip" to onNext,
            ) { SourcesStep(choices, onChange) }
            SetupStep.Audio -> Page(
                title = "How should it sound?",
                subtitle = "Pick a quality and where to play it. You can change these in Settings.",
                primary = "Next" to onNext,
                secondary = "Skip" to onNext,
            ) { AudioStep(choices, onChange, player) }
            SetupStep.Look -> Page(
                title = "Make it yours",
                subtitle = "How Exhale looks, and what closing the window does.",
                primary = "Next" to onNext,
                secondary = "Skip" to onNext,
            ) { LookStep(choices, onChange) }
            SetupStep.Connect -> ConnectPage(onNext)
            SetupStep.Finishing -> Finishing()
        }
    }
}

/** What setup will ask, so the first page says how short it is. */
@Composable
private fun WelcomeOutline() {
    val palette = LocalPalette.current
    listOf(
        "Music sources" to "Lossless, JioSaavn and YouTube Music, in your order",
        "Sound" to "Quality and the speakers or headphones to play on",
        "Look and feel" to "Glass, motion, and what closing the window does",
        "Your phone" to "Link Exhale on Android or Wear OS, if you like",
    ).forEachIndexed { i, (title, detail) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(palette.subtle), contentAlignment = Alignment.Center) {
                Text("${i + 1}", style = TextStyle(fontFamily = Body, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.accent))
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = palette.text))
                Text(detail, style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = palette.secondary))
            }
        }
    }
}

/** The right-hand pane of a step: headline, one line of help, the controls, and the buttons pinned below. */
@Composable
private fun Page(
    title: String,
    subtitle: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>?,
    content: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(start = 36.dp, end = 36.dp, top = 64.dp, bottom = 28.dp)) {
        Text(title, style = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = (-0.2).sp, color = palette.text))
        Spacer(Modifier.height(8.dp))
        Text(subtitle, style = TextStyle(fontFamily = Body, fontSize = 14.sp, lineHeight = 20.sp, color = palette.secondary))
        Spacer(Modifier.height(20.dp))
        // Only the controls scroll, and only when the window is too short for them.
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) { content() }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            secondary?.let { (label, action) -> SetupButton(label, primary = false, onClick = action) }
            SetupButton(primary.first, primary = true, onClick = primary.second)
        }
    }
}

@Composable
private fun SetupButton(label: String, primary: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val fill = when {
        primary && pressed -> palette.accent.copy(alpha = 0.8f)
        primary && hovered -> palette.accentHover
        primary -> palette.accent
        pressed -> palette.subtle
        hovered -> palette.controlHover
        else -> palette.control
    }
    Box(
        Modifier
            .widthIn(min = 120.dp)
            .height(32.dp)
            .clip(ControlShape)
            .background(fill)
            .border(1.dp, if (primary) Color.Transparent else palette.controlStroke, ControlShape)
            .then(if (focused) Modifier.border(2.dp, palette.text, ControlShape) else Modifier)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = TextStyle(fontFamily = Body, fontSize = 14.sp, fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal),
            color = if (primary) palette.onAccent.copy(alpha = if (pressed) 0.8f else 1f) else palette.text,
        )
    }
}

/** A Fluent toggle switch: an outlined track off, the accent with a white knob on. */
@Composable
private fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit, interaction: MutableInteractionSource = remember { MutableInteractionSource() }) {
    val palette = LocalPalette.current
    val knob by animateDpAsState(if (checked) 22.dp else 4.dp, tween(ControlMs, easing = PointToPoint), label = "knob")
    val track by animateColorAsState(if (checked) palette.accent else Color.Transparent, tween(ControlMs), label = "track")
    Box(
        Modifier
            .size(40.dp, 20.dp)
            .clip(CircleShape)
            .background(track)
            .border(1.dp, if (checked) Color.Transparent else palette.secondary, CircleShape)
            .clickable(interaction, indication = null, role = Role.Switch) { onChange(!checked) },
    ) {
        Box(
            Modifier
                .offset(x = knob, y = if (checked) 3.dp else 4.dp)
                .size(if (checked) 14.dp else 12.dp)
                .clip(CircleShape)
                .background(if (checked) palette.onAccent else palette.secondary),
        )
    }
}

/**
 * A row in a Fluent list: the vertical accent pill on its left when it is the chosen one, its text,
 * and whatever goes at its end.
 */
@Composable
private fun ListRow(
    title: String,
    detail: String?,
    selected: Boolean,
    onClick: (() -> Unit)?,
    end: @Composable RowScope.() -> Unit = {},
) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val pill by animateDpAsState(if (selected) 16.dp else 0.dp, tween(ControlMs, easing = PointToPoint), label = "pill")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(ControlShape)
            .background(if (selected || hovered) palette.subtle else Color.Transparent)
            .then(if (focused) Modifier.border(2.dp, palette.text, ControlShape) else Modifier)
            .hoverable(interaction)
            .then(if (onClick != null) Modifier.clickable(interaction, indication = null, onClick = onClick) else Modifier)
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(14.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(3.dp, pill).clip(CircleShape).background(palette.accent))
        }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(title, style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = palette.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) {
                Text(detail, style = TextStyle(fontFamily = Body, fontSize = 12.sp, lineHeight = 16.sp, color = palette.secondary), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(16.dp))
        end()
    }
}

@Composable
private fun SectionLabel(text: String) {
    val palette = LocalPalette.current
    Text(text, style = TextStyle(fontFamily = Body, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.text), modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
}

@Composable
private fun SmallIconButton(enabled: Boolean, description: String, onClick: () -> Unit, draw: DrawScope.(Color) -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        Modifier
            .size(28.dp)
            .clip(ControlShape)
            .background(if (hovered && enabled) palette.subtle else Color.Transparent)
            .hoverable(interaction)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(12.dp)) { draw(if (enabled) palette.text else palette.secondary.copy(alpha = 0.35f)) }
    }
}

private fun DrawScope.chevron(color: Color, up: Boolean) {
    val w = size.width
    val (a, b) = if (up) 0.7f to 0.3f else 0.3f to 0.7f
    val path = Path().apply {
        moveTo(w * 0.15f, w * a)
        lineTo(w * 0.5f, w * b)
        lineTo(w * 0.85f, w * a)
    }
    drawPath(path, color, style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round))
}

private val SourceDetail = mapOf(
    StreamSource.LOSSLESS to "FLAC copies from your folders, servers and the Internet Archive",
    StreamSource.SAAVN to "JioSaavn's catalogue at up to 320 kbps AAC",
    StreamSource.YOUTUBE to "Everything else, from YouTube Music",
)

@Composable
private fun SourcesStep(choices: SetupChoices, onChange: (SetupChoices) -> Unit) {
    val palette = LocalPalette.current
    choices.sources.forEachIndexed { i, (source, on) ->
        ListRow(source.label, SourceDetail[source], selected = on, onClick = { onChange(choices.toggled(source)) }) {
            SmallIconButton(i > 0, "Move ${source.label} up", { onChange(choices.moved(source, -1)) }) { chevron(it, up = true) }
            SmallIconButton(i < choices.sources.lastIndex, "Move ${source.label} down", { onChange(choices.moved(source, 1)) }) { chevron(it, up = false) }
            Spacer(Modifier.width(12.dp))
            Toggle(on, { onChange(choices.toggled(source)) })
        }
        Spacer(Modifier.height(4.dp))
    }
    SectionLabel("Music on this PC")
    val folders = choices.newFolders
    ListRow(
        title = if (folders.isEmpty()) "Add a music folder" else folders.joinToString { java.io.File(it).name.ifBlank { it } },
        detail = if (folders.isEmpty()) "Your own FLAC, ALAC and WAV files play before anything streamed" else "Added as lossless sources when setup finishes",
        selected = folders.isNotEmpty(),
        onClick = null,
    ) {
        SetupButton("Browse…", primary = false) {
            SystemShell.chooseFolder("Choose a music folder")?.let { picked ->
                onChange(choices.copy(newFolders = (folders + picked.absolutePath).distinct()))
            }
        }
    }
    if (!choices.sources.any { it.second }) {
        Text(
            "With every source off, nothing can play. Turn at least one on.",
            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = palette.secondary),
            modifier = Modifier.padding(top = 10.dp, start = 14.dp),
        )
    }
}

@Composable
private fun AudioStep(choices: SetupChoices, onChange: (SetupChoices) -> Unit, player: DesktopPlayer) {
    val palette = LocalPalette.current
    PlaybackQuality.entries.forEach { q ->
        ListRow(q.title, q.detail, selected = choices.quality == q, onClick = { onChange(choices.withQuality(q)) }) { Radio(choices.quality == q) }
        Spacer(Modifier.height(2.dp))
    }
    SectionLabel("Output")
    var outputs by remember { mutableStateOf(listOf(DesktopPlayer.AudioOutput("auto", "Windows default"))) }
    LaunchedEffect(Unit) { outputs = withContext(Dispatchers.IO) { player.audioOutputs() }.ifEmpty { outputs } }
    ComboBox(
        options = outputs.map { it.name to it.description },
        selected = choices.audioOutput,
        onSelect = { onChange(choices.copy(audioOutput = it)) },
    )
    Spacer(Modifier.height(8.dp))
    ListRow("Exclusive mode", "Takes the device for bit-perfect output. Windows effects and other apps' sound pause.", selected = false, onClick = { onChange(choices.copy(exclusiveAudio = !choices.exclusiveAudio)) }) {
        Toggle(choices.exclusiveAudio, { onChange(choices.copy(exclusiveAudio = it)) })
    }
    ListRow("Dolby passthrough", "For a receiver or soundbar over HDMI or optical: Dolby tracks go to it undecoded.", selected = false, onClick = { onChange(choices.copy(dolbyPassthrough = !choices.dolbyPassthrough)) }) {
        Toggle(choices.dolbyPassthrough, { onChange(choices.copy(dolbyPassthrough = it)) })
    }
}

@Composable
private fun Radio(on: Boolean) {
    val palette = LocalPalette.current
    val dot by animateDpAsState(if (on) 8.dp else 0.dp, tween(ControlMs, easing = PointToPoint), label = "radio")
    Box(
        Modifier.size(20.dp).clip(CircleShape)
            .background(if (on) palette.accent else Color.Transparent)
            .border(1.dp, if (on) Color.Transparent else palette.secondary, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(dot).clip(CircleShape).background(palette.onAccent)) }
}

/** A Fluent ComboBox: the choice in a 32 px control with a chevron, its options in a flyout. */
@Composable
private fun ComboBox(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(ControlShape)
                .background(if (hovered) palette.controlHover else palette.control)
                .border(if (focused) 2.dp else 1.dp, if (focused) palette.text else palette.controlStroke, ControlShape)
                .hoverable(interaction)
                .clickable(interaction, indication = null, role = Role.DropdownList) { open = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                options.firstOrNull { it.first == selected }?.second ?: "Windows default",
                style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = palette.text),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Canvas(Modifier.size(10.dp)) { chevron(palette.secondary, up = false) }
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = OverlayShape,
            containerColor = if (palette.light) Color(0xFFF9F9F9) else Color(0xFF2C2C2C),
        ) {
            options.forEach { (name, description) ->
                DropdownMenuItem(
                    text = { Text(description, style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = palette.text)) },
                    onClick = { onSelect(name); open = false },
                    leadingIcon = { Box(Modifier.size(3.dp, if (name == selected) 16.dp else 0.dp).clip(CircleShape).background(palette.accent)) },
                )
            }
        }
    }
}

@Composable
private fun LookStep(choices: SetupChoices, onChange: (SetupChoices) -> Unit) {
    val palette = LocalPalette.current
    ThemeChoice(choices.doomsday, { onChange(choices.copy(doomsday = it)) }, height = 168.dp)
    Spacer(Modifier.height(8.dp))
    ListRow("Pure black", "Exact black behind everything, for OLED screens", selected = false, onClick = { onChange(choices.copy(pureBlack = !choices.pureBlack)) }) {
        Toggle(choices.pureBlack, { onChange(choices.copy(pureBlack = it)) })
    }
    SectionLabel("Translucency")
    ListRow("Liquid glass", "Panels pick up the colour of what's behind them", selected = choices.liquidGlass, onClick = { onChange(choices.copy(liquidGlass = true)) }) { Radio(choices.liquidGlass) }
    Spacer(Modifier.height(2.dp))
    ListRow("Solid", "Plain panels. Lighter on older graphics cards", selected = !choices.liquidGlass, onClick = { onChange(choices.copy(liquidGlass = false)) }) { Radio(!choices.liquidGlass) }
    if (choices.liquidGlass) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Clear", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = palette.secondary))
            LiquidSlider(
                value = choices.glassIntensity,
                onValueChange = {
                    GlassDial.preview(it)
                    onChange(choices.copy(glassIntensity = it))
                },
                accent = palette.accent,
                modifier = Modifier.weight(1f),
            )
            Text("Tinted", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = palette.secondary))
        }
    }
    SectionLabel("Window")
    ListRow("Moving background", "The artwork's colours drift slowly behind the app", selected = false, onClick = { onChange(choices.copy(animatedBackground = !choices.animatedBackground)) }) {
        Toggle(choices.animatedBackground, { onChange(choices.copy(animatedBackground = it)) })
    }
    ListRow("Keep playing when closed", "Closing the window leaves Exhale in the notification area", selected = false, onClick = { onChange(choices.copy(closeToTray = !choices.closeToTray)) }) {
        Toggle(choices.closeToTray, { onChange(choices.copy(closeToTray = it)) })
    }
}

@Composable
private fun ConnectPage(onNext: () -> Unit) {
    val palette = LocalPalette.current
    val code by DesktopConnect.pairingCode.collectAsState()
    val devices by DesktopConnect.devices.collectAsState()
    val connected by DesktopConnect.connected.collectAsState()
    val addresses = remember { DesktopConnect.localAddresses() }
    Page(
        title = "Link your phone",
        subtitle = "Exhale Connect hands music between this PC and Exhale on Android or Wear OS over Wi-Fi.",
        primary = (if (code != null || devices.isNotEmpty()) "Next" else "Show a pairing code") to {
            if (code != null || devices.isNotEmpty()) {
                DesktopConnect.cancelPairing()
                onNext()
            } else {
                DesktopConnect.startPairing()
            }
        },
        secondary = "Skip for now" to {
            DesktopConnect.cancelPairing()
            onNext()
        },
    ) {
        devices.forEach { device ->
            val linked = device.id in connected
            ListRow(device.name, if (linked) "Connected" else "Paired. Connects when it's on the same Wi-Fi", selected = linked, onClick = null)
            Spacer(Modifier.height(2.dp))
        }
        if (code != null) {
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().clip(OverlayShape).background(palette.subtle).padding(20.dp)) {
                Text("On your phone, open Exhale → Settings → Exhale Connect and enter", style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = palette.secondary))
                Spacer(Modifier.height(10.dp))
                Text(code!!.chunked(3).joinToString(" "), style = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, letterSpacing = 2.sp, color = palette.text))
                if (addresses.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("If it asks for this PC: ${addresses.joinToString()}", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = palette.secondary))
                }
            }
        } else if (devices.isEmpty()) {
            ListRow("No phone linked yet", "You can link one any time from Settings → Exhale Connect", selected = false, onClick = null)
        }
    }
}

/** The last page: real work, shown with Fluent's indeterminate ring, then the app. */
@Composable
private fun Finishing() {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(36.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.Start) {
        ProgressRing(palette.accent)
        Spacer(Modifier.height(24.dp))
        Text("Setting up your sound…", style = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, color = palette.text))
        Spacer(Modifier.height(8.dp))
        Text("Saving your choices and getting your sources ready.", style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = palette.secondary))
    }
}

/** Fluent's indeterminate ProgressRing: an arc that runs round, growing and shrinking as it goes. */
@Composable
private fun ProgressRing(color: Color, size: Dp = 36.dp) {
    val transition = rememberInfiniteTransition(label = "ring")
    val turn by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "turn")
    val sweep by transition.animateFloat(
        12f, 12f,
        infiniteRepeatable(keyframes { durationMillis = 1400; 12f at 0; 250f at 700 using PointToPoint; 12f at 1400 }, RepeatMode.Restart),
        label = "sweep",
    )
    Canvas(Modifier.size(size)) {
        val stroke = 3.dp.toPx()
        drawArc(color, startAngle = turn * 2f - 90f, sweepAngle = sweep, useCenter = false, topLeft = Offset(stroke / 2, stroke / 2), size = Size(this.size.width - stroke, this.size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

/** The left pane's picture for each step: Fluent geometry in the accent, crossfaded with the page. */
@Composable
private fun StepIllustration(step: SetupStep, forward: Boolean) {
    val palette = LocalPalette.current
    AnimatedContent(
        targetState = step,
        transitionSpec = {
            val dir = if (forward) 1 else -1
            (slideInHorizontally(tween(PageMs, easing = Decelerate)) { dir * it / 12 } + fadeIn(tween(PageMs))) togetherWith fadeOut(tween(PageMs / 3))
        },
        modifier = Modifier.fillMaxSize(),
        label = "setup_art",
    ) { target ->
        val breathe = rememberInfiniteTransition(label = "breathe")
        val pulse by breathe.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)), RepeatMode.Reverse), label = "pulse")
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            val unit = minOf(size.width, size.height) / 2.4f
            val accent = palette.accent
            val soft = lerp(accent, if (palette.light) Color.White else Color.Black, 0.55f)
            when (target) {
                SetupStep.Welcome, SetupStep.Finishing -> emblem(c, unit, accent, soft, pulse)
                SetupStep.Sources -> layers(c, unit, accent, soft, palette)
                SetupStep.Audio -> wave(c, unit, accent, soft, pulse)
                SetupStep.Look -> glass(c, unit, accent, soft, palette)
                SetupStep.Connect -> devicesArt(c, unit, accent, soft, palette, pulse)
            }
        }
    }
}

/** Exhale's mark: rings breathing out from a solid centre. */
private fun DrawScope.emblem(c: Offset, unit: Float, accent: Color, soft: Color, pulse: Float) {
    for (i in 3 downTo 1) {
        val r = unit * (0.32f + i * 0.2f + pulse * 0.03f * i)
        drawCircle(accent.copy(alpha = 0.06f + 0.05f * (3 - i)), r, c)
        drawCircle(accent.copy(alpha = 0.18f), r, c, style = Stroke(1.dp.toPx()))
    }
    drawCircle(Brush.linearGradient(listOf(soft, accent), start = c - Offset(unit * 0.4f, unit * 0.4f), end = c + Offset(unit * 0.4f, unit * 0.4f)), unit * 0.36f, c)
    val bars = listOf(0.35f, 0.7f, 1f, 0.6f, 0.3f)
    val w = unit * 0.05f
    bars.forEachIndexed { i, h ->
        val x = c.x + (i - 2) * w * 2f
        val half = unit * 0.16f * h
        drawLine(Color.White.copy(alpha = 0.92f), Offset(x, c.y - half), Offset(x, c.y + half), strokeWidth = w, cap = StrokeCap.Round)
    }
}

/** Three sources as stacked cards, the first in front. */
private fun DrawScope.layers(c: Offset, unit: Float, accent: Color, soft: Color, palette: SetupPalette) {
    val w = unit * 1.5f
    val h = unit * 0.5f
    for (i in 2 downTo 0) {
        val top = Offset(c.x - w / 2 + i * unit * 0.12f, c.y - h * 1.1f + i * h * 0.75f)
        val fill = when (i) {
            0 -> Brush.linearGradient(listOf(soft, accent), start = top, end = top + Offset(w, h))
            else -> Brush.linearGradient(listOf(soft.copy(alpha = 0.5f - i * 0.12f), accent.copy(alpha = 0.35f - i * 0.1f)), start = top, end = top + Offset(w, h))
        }
        drawRoundRect(fill, topLeft = top, size = Size(w, h), cornerRadius = CornerRadius(8.dp.toPx()))
        drawRoundRect(palette.cardStroke, topLeft = top, size = Size(w, h), cornerRadius = CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
    }
    val top = Offset(c.x - w / 2, c.y - h * 1.1f)
    drawCircle(Color.White.copy(alpha = 0.9f), h * 0.22f, top + Offset(h * 0.5f, h * 0.5f))
    drawRoundRect(Color.White.copy(alpha = 0.75f), topLeft = top + Offset(h, h * 0.36f), size = Size(w * 0.45f, h * 0.1f), cornerRadius = CornerRadius(h))
    drawRoundRect(Color.White.copy(alpha = 0.45f), topLeft = top + Offset(h, h * 0.56f), size = Size(w * 0.3f, h * 0.08f), cornerRadius = CornerRadius(h))
}

/** A waveform, its middle swelling slowly. */
private fun DrawScope.wave(c: Offset, unit: Float, accent: Color, soft: Color, pulse: Float) {
    val count = 13
    val gap = unit * 1.7f / count
    for (i in 0 until count) {
        val t = i / (count - 1f)
        val shape = kotlin.math.sin(t * Math.PI).toFloat()
        val h = unit * (0.15f + 0.85f * shape * (0.82f + 0.18f * (if (i % 2 == 0) pulse else 1 - pulse)))
        val x = c.x - unit * 0.85f + i * gap
        drawLine(Brush.verticalGradient(listOf(soft, accent, soft), startY = c.y - h / 2, endY = c.y + h / 2), Offset(x, c.y - h / 2), Offset(x, c.y + h / 2), strokeWidth = gap * 0.46f, cap = StrokeCap.Round)
    }
}

/** Overlapping panes of glass. */
private fun DrawScope.glass(c: Offset, unit: Float, accent: Color, soft: Color, palette: SetupPalette) {
    drawCircle(Brush.radialGradient(listOf(accent, soft.copy(alpha = 0f)), center = c + Offset(unit * 0.3f, -unit * 0.2f), radius = unit), unit, c + Offset(unit * 0.3f, -unit * 0.2f))
    val glassFill = if (palette.light) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.1f)
    val a = Offset(c.x - unit * 0.85f, c.y - unit * 0.55f)
    drawRoundRect(glassFill, a, Size(unit * 1.1f, unit * 0.8f), CornerRadius(8.dp.toPx()))
    drawRoundRect(Color.White.copy(alpha = 0.35f), a, Size(unit * 1.1f, unit * 0.8f), CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
    val b = Offset(c.x - unit * 0.3f, c.y - unit * 0.05f)
    drawRoundRect(glassFill, b, Size(unit * 1.1f, unit * 0.7f), CornerRadius(8.dp.toPx()))
    drawRoundRect(Color.White.copy(alpha = 0.35f), b, Size(unit * 1.1f, unit * 0.7f), CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
}

/** This PC and a phone, with Wi-Fi arcs between them. */
private fun DrawScope.devicesArt(c: Offset, unit: Float, accent: Color, soft: Color, palette: SetupPalette, pulse: Float) {
    val stroke = palette.cardStroke
    val screen = Offset(c.x - unit * 0.95f, c.y - unit * 0.45f)
    drawRoundRect(Brush.linearGradient(listOf(soft, accent), start = screen, end = screen + Offset(unit, unit * 0.65f)), screen, Size(unit, unit * 0.65f), CornerRadius(6.dp.toPx()))
    drawRoundRect(stroke, screen, Size(unit, unit * 0.65f), CornerRadius(6.dp.toPx()), style = Stroke(1.dp.toPx()))
    drawRoundRect(accent.copy(alpha = 0.5f), screen + Offset(unit * 0.35f, unit * 0.72f), Size(unit * 0.3f, unit * 0.05f), CornerRadius(4.dp.toPx()))
    val phone = Offset(c.x + unit * 0.5f, c.y - unit * 0.4f)
    drawRoundRect(Brush.linearGradient(listOf(accent, soft), start = phone, end = phone + Offset(unit * 0.38f, unit * 0.75f)), phone, Size(unit * 0.38f, unit * 0.75f), CornerRadius(8.dp.toPx()))
    drawRoundRect(stroke, phone, Size(unit * 0.38f, unit * 0.75f), CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
    val mid = Offset(c.x + unit * 0.27f, c.y - unit * 0.05f)
    for (i in 1..3) {
        val r = unit * 0.09f * i
        val alpha = (0.25f + 0.5f * (if (i == 1 + (pulse * 2.99f).toInt()) 1f else 0.4f)).coerceAtMost(0.9f)
        drawArc(accent.copy(alpha = alpha), -135f, 90f, false, topLeft = mid - Offset(r, r), size = Size(r * 2, r * 2), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}
