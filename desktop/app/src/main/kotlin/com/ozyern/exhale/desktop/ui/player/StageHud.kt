/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.ui.LocalWindowState
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.OptionsDivider
import com.ozyern.exhale.desktop.ui.OptionsIcons
import com.ozyern.exhale.desktop.ui.OptionsMenu
import com.ozyern.exhale.desktop.ui.OptionsMenuRow
import com.ozyern.exhale.desktop.ui.OptionsMenuStyle
import com.ozyern.exhale.desktop.ui.OptionsMenuTitle
import com.ozyern.exhale.desktop.ui.PlayPauseIcon
import com.ozyern.exhale.desktop.ui.fillIcon
import com.ozyern.exhale.desktop.ui.glass.LiquidSlider
import com.ozyern.exhale.desktop.ui.glass.pageGlass
import com.ozyern.exhale.desktop.ui.pressScale
import com.ozyern.exhale.desktop.ui.shell.ChromeNav
import com.ozyern.exhale.desktop.ui.shell.DockTooltip
import com.ozyern.exhale.desktop.ui.signature
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/** Whether the stage's controls are out: for two seconds after the pointer last moved, and while it rests on them. */
@Stable
internal class StageQuiet {
    var awake by mutableStateOf(true)
    val moved = Channel<Unit>(Channel.CONFLATED)
    var at = Offset.Unspecified
}

@Composable
internal fun rememberStageQuiet(held: Boolean): StageQuiet {
    val quiet = remember { StageQuiet() }
    LaunchedEffect(held) {
        while (true) {
            quiet.awake = true
            if (held) awaitCancellation()
            while (withTimeoutOrNull(QuietAfterMs) { quiet.moved.receive() } != null) { /* moved again */ }
            quiet.awake = false
            quiet.moved.receive()
        }
    }
    // The window's own buttons leave with the rest, and come back when the pointer goes near them.
    DisposableEffect(quiet.awake) {
        ChromeNav.quiet = !quiet.awake
        onDispose { ChromeNav.quiet = false }
    }
    return quiet
}

private const val QuietAfterMs = 2_000L

/** Listens for the pointer over the stage, and takes it off the screen along with the controls. */
internal fun Modifier.stagePointer(quiet: StageQuiet): Modifier = this
    .pointerInput(quiet) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val at = event.changes.firstOrNull()?.position ?: continue
                // Compose repeats the last place as things move underneath a pointer that is lying still.
                if (event.type == PointerEventType.Exit || (event.type != PointerEventType.Press && at == quiet.at)) continue
                quiet.at = at
                quiet.moved.trySend(Unit)
            }
        }
    }
    .then(if (quiet.awake) Modifier else Modifier.pointerHoverIcon(PointerIcon(BlankCursor), overrideDescendants = true))

/** Takes the whole screen for as long as the stage is up, and gives the window back as it was. */
@Composable
internal fun StageFullscreen(wanted: Boolean) {
    val window = LocalWindowState.current ?: return
    DisposableEffect(wanted) {
        val before = window.placement
        if (wanted) window.placement = WindowPlacement.Fullscreen
        onDispose { if (wanted && window.placement == WindowPlacement.Fullscreen) window.placement = before }
    }
}

/** The stage's own controls, in a bar of glass at its corner. */
@Composable
internal fun StageHud(
    quiet: StageQuiet,
    hover: MutableInteractionSource,
    playing: Boolean,
    settings: Settings,
    onPlayPause: () -> Unit,
    onPlain: () -> Unit,
    onExit: () -> Unit,
    look: StageLook,
    modifier: Modifier,
) {
    AnimatedVisibility(
        visible = quiet.awake,
        enter = fadeIn(tween(160)) + slideInVertically(spring(0.86f, 480f)) { it / 3 },
        exit = fadeOut(tween(320)) + slideOutVertically(tween(320)) { it / 4 },
        modifier = modifier,
    ) {
        Row(
            Modifier
                .hoverable(hover)
                .height(50.dp)
                .pageGlass(CircleShape, tintAlpha = 0.34f)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.05f))
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            fun set(change: Settings.() -> Settings): () -> Unit = { AppSettings.update { it.change() } }
            HudButton(if (playing) "Pause" else "Play", onPlayPause) { PlayPauseIcon(playing, Color.White, Modifier.size(24.dp)) }
            HudGap()
            HudButton("Style and atmosphere", { look.onOpen(!look.open) }) {
                HudIcon(StyleIcon, 1f)
                StageLookMenu(look, settings)
            }
            if (look.style == StageStyle.Tunnel) {
                HudToggle(BeamIcon, "Edge beams", settings.stageBeams, set { copy(stageBeams = !stageBeams) })
                val signature = settings.signature
                if (signature != null && settings.stageBeams) HudToggle(TintIcon, signature.beamsName, settings.stageEmerald, set { copy(stageEmerald = !stageEmerald) })
            }
            if (look.style.keepsClock) HudToggle(ClockIcon, "Clock", settings.stageClock, set { copy(stageClock = !stageClock) })
            if (look.style == StageStyle.Tunnel) HudToggle(HeartIcon, "Word icons", settings.stageIcons, set { copy(stageIcons = !stageIcons) })
            HudToggle(CalmIcon, "Reduced motion", settings.stageCalm || settings.reducedMotion, set { copy(stageCalm = !stageCalm) }, enabled = !settings.reducedMotion)
            HudGap()
            HudButton("Lyrics beside the player", onPlain) { HudIcon(NavIcons.TextFields, 1f) }
            HudButton(if (settings.stageFullscreen) "Leave full screen" else "Full screen", set { copy(stageFullscreen = !stageFullscreen) }) {
                HudIcon(if (settings.stageFullscreen) NavIcons.FullscreenExit else NavIcons.Fullscreen, 1f)
            }
            HudButton("Exit (Esc)", onExit) { HudIcon(CloseIcon, 1f) }
        }
    }
}

@Composable
private fun HudGap() = Box(Modifier.padding(horizontal = 5.dp).width(1.dp).height(20.dp).background(Color.White.copy(alpha = 0.16f)))

@Composable
private fun HudToggle(icon: ImageVector, name: String, on: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    val lit by animateFloatAsState(if (on) 1f else 0.36f, tween(160), label = "hud_toggle")
    HudButton("$name: ${if (on) "on" else "off"}", onClick, enabled) { HudIcon(icon, lit) }
}

@Composable
private fun HudIcon(icon: ImageVector, lit: Float) = Icon(icon, null, tint = Color.White.copy(alpha = lit), modifier = Modifier.size(20.dp))

@Composable
private fun HudButton(description: String, onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val scale by pressScale(pressed, pressedScale = 0.86f)
    val wash by animateFloatAsState(if (hovered && enabled) 0.16f else 0f, tween(120), label = "hud_wash")
    StageHint(description) {
        Box(
            Modifier
                .size(40.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(Color.White.copy(alpha = wash))
                .hoverable(interaction)
                .clickable(interaction, indication = null, enabled = enabled, onClickLabel = description, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/** What a glyph does, over it, after a moment's rest. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StageHint(text: String, content: @Composable () -> Unit) = TooltipArea(
    tooltip = { DockTooltip(text) },
    delayMillis = 450,
    tooltipPlacement = TooltipPlacement.ComponentRect(anchor = Alignment.TopCenter, alignment = Alignment.TopCenter, offset = DpOffset(0.dp, (-10).dp)),
    content = content,
)

/** The look the stage has taken, and whether the glass panel that changes it is out. */
internal class StageLook(val style: StageStyle, val air: Atmosphere, val open: Boolean, val onOpen: (Boolean) -> Unit)

/** The stage's looks and the chosen one's atmosphere, on a pane of glass poured out of the button. */
@Composable
private fun StageLookMenu(look: StageLook, settings: Settings) {
    OptionsMenu(expanded = look.open, onDismiss = { look.onOpen(false) }, width = 272.dp) {
        OptionsMenuTitle("Stage style")
        StageStyle.entries.forEach { style ->
            OptionsMenuRow(style.label, checked = style == look.style) { AppSettings.update { it.copy(stageStyle = style.id) } }
        }
        if (look.style == StageStyle.Tunnel || look.style == StageStyle.Vinyl) return@OptionsMenu
        OptionsDivider()
        OptionsMenuTitle("Atmosphere")
        val air = look.air
        AtmosphereSlider("Intensity", air.intensity, { air.intensity = it }) { AppSettings.update { it.copy(stageIntensity = air.intensity) } }
        AtmosphereSlider("Glow", air.glow, { air.glow = it }) { AppSettings.update { it.copy(stageGlow = air.glow) } }
        val calm = settings.reducedMotion || settings.stageCalm
        AtmosphereSlider(if (calm) "Motion (reduced motion is on)" else "Motion", air.motion, { air.motion = it }, enabled = !calm) {
            AppSettings.update { it.copy(stageMotion = air.motion) }
        }
        OptionsMenuRow("Reset atmosphere", OptionsIcons.Reset) {
            val plain = Settings()
            AppSettings.update { it.copy(stageIntensity = plain.stageIntensity, stageGlow = plain.stageGlow, stageMotion = plain.stageMotion) }
        }
    }
}

/** A labelled slider in the panel: the stage follows it while it is dragged, the setting is written when it is let go. */
@Composable
private fun AtmosphereSlider(title: String, value: Float, onChange: (Float) -> Unit, enabled: Boolean = true, onDone: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp).graphicsLayer { alpha = if (enabled) 1f else 0.38f }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = OptionsMenuStyle.RowText, color = OptionsMenuStyle.Label, modifier = Modifier.weight(1f))
            Text("${(value * 100).roundToInt()}%", fontSize = 12.5.sp, color = OptionsMenuStyle.SecondaryLabel)
        }
        if (enabled) LiquidSlider(value = value, onValueChange = onChange, onValueChangeFinished = onDone, accent = MaterialTheme.colorScheme.primary)
    }
}

/** An artist's palette: the stage's looks. */
private val StyleIcon by lazy {
    fillIcon(
        "Stage.Style",
        "M12,3c-4.97,0 -9,4.03 -9,9s4.03,9 9,9c0.83,0 1.5,-0.67 1.5,-1.5 0,-0.39 -0.15,-0.74 -0.39,-1.01 -0.23,-0.26 -0.38,-0.61 -0.38,-0.99 0,-0.83 0.67,-1.5 1.5,-1.5H16c2.76,0 5,-2.24 5,-5 0,-4.42 -4.03,-8 -9,-8zM6.5,12c-0.83,0 -1.5,-0.67 -1.5,-1.5S5.67,9 6.5,9 8,9.67 8,10.5 7.33,12 6.5,12zM9.5,8C8.67,8 8,7.33 8,6.5S8.67,5 9.5,5s1.5,0.67 1.5,1.5S10.33,8 9.5,8zM14.5,8c-0.83,0 -1.5,-0.67 -1.5,-1.5S13.67,5 14.5,5s1.5,0.67 1.5,1.5S15.33,8 14.5,8zM17.5,12c-0.83,0 -1.5,-0.67 -1.5,-1.5S16.67,9 17.5,9s1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5z",
    )
}

/** Two opposite corners of a screen, lit. */
private val BeamIcon by lazy { fillIcon("Stage.Beams", "M3,14V6c0,-1.66 1.34,-3 3,-3h9v2H6C5.45,5 5,5.45 5,6v8H3zM21,10v8c0,1.66 -1.34,3 -3,3H9v-2h9c0.55,0 1,-0.45 1,-1v-8H21z") }
private val ClockIcon by lazy { fillIcon("Stage.Clock", "M12,2C6.5,2 2,6.5 2,12s4.5,10 10,10 10,-4.5 10,-10S17.5,2 12,2zM12,20c-4.41,0 -8,-3.59 -8,-8s3.59,-8 8,-8 8,3.59 8,8 -3.59,8 -8,8zM12.5,7H11v6l5.25,3.15 0.75,-1.23 -4.5,-2.67z") }
private val HeartIcon by lazy { fillIcon("Stage.Heart", "M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z") }
private val CalmIcon by lazy { fillIcon("Stage.Calm", "M3,7h18v2H3zM6,11.5h12v2H6zM9,16h6v2H9z") }
private val TintIcon by lazy { fillIcon("Stage.Tint", "M12,2c-5.33,4.55 -8,8.48 -8,11.8 0,4.98 3.8,8.2 8,8.2s8,-3.22 8,-8.2c0,-3.32 -2.67,-7.25 -8,-11.8z") }
private val CloseIcon by lazy { fillIcon("Stage.Close", "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z") }
