/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.player.AudioOutputStatus
import com.ozyern.exhale.desktop.ui.AppShortcuts
import com.ozyern.exhale.desktop.ui.Chord
import com.ozyern.exhale.desktop.ui.Command
import com.ozyern.exhale.desktop.ui.DoomsdayBackdrop
import com.ozyern.exhale.desktop.ui.KeyMap
import com.ozyern.exhale.desktop.ui.KeyScope
import com.ozyern.exhale.desktop.ui.Keycap
import com.ozyern.exhale.desktop.ui.NavIcons
import com.ozyern.exhale.desktop.ui.TransportIcons
import com.ozyern.exhale.desktop.ui.glass.liquidGlass
import kotlinx.coroutines.delay

/** One place in the sidebar's list, under a heading with its neighbours. */
internal class PaneSection(val title: String, val panes: List<Category>)

/** Pages that sit inside another: reached by a row on it, and highlighted as it in the sidebar. */
internal val PaneParents = mapOf("home_sections" to "appearance", "equalizer" to "audio", "lyrics_sources" to "lyrics", "network" to "content")

/** Where a page that has since been divided or renamed is now. */
internal fun currentPane(id: String): String = when (id) {
    "player" -> "audio"
    "account" -> "general"
    else -> id
}

/**
 * The pages of Settings as the sidebar lists them. Every row of [all] is kept: groups are only dealt out
 * to the page somebody would look for them on, and the long editors given one of their own.
 */
internal fun arrange(all: List<Category>, s: Settings): List<PaneSection> {
    val by = all.associateBy { it.id }
    fun page(id: String) = by.getValue(id)
    val dealt = mutableSetOf<Group>()
    fun take(id: String, vararg titles: String): List<Group> = page(id).groups.filter { it.title in titles }.onEach { dealt += it }
    fun rest(id: String): List<Group> = page(id).groups.filterNot { it in dealt }

    val layout = take("appearance", "Layout")
    val home = take("appearance", "Home")
    val effects = take("appearance", "Effects").single()
    val graphics = effects.items.filter { it.key == "graphics" || it.key == "reduced_motion" }
    val equalizer = take("player", "Equalizer")
    val streaming = take("player", "Streaming").single()
    val lossless = take("player", "Lossless")
    val video = streaming.items.filter { it.key == "video_quality" }
    val sources = take("lyrics", "Sources")
    val network = take("content", "Network")
    val queue = take("player", "Queue")
    val tray = take("player", "Notification area")

    val general = Category(
        "general", "General", "Account, start-up and the notification area", NavIcons.Artists, { it.primary },
        rest("account") + layout + tray,
    )
    val appearance = Category(
        "appearance", "Appearance", "Theme, glass and motion", NavIcons.Palette, { it.primary },
        rest("appearance") + Group("Effects", effects.items - graphics.toSet()) +
            Group("Home", listOf(LinkItem("Home sections", "Their order, and which of them show", "home_sections").withIcon(NavIcons.Home))),
    )
    val audio = Category(
        "audio", "Audio", "Output, spatial audio and sound", NavIcons.Headphones, { it.tertiary },
        listOf(Group("Output", listOf(CustomItem("Audio pipeline", keywords = "output device wasapi bit-perfect exclusive sample rate") { PipelineCard(s) }))) +
            rest("player") +
            Group("Equalizer", listOf(LinkItem("Equalizer", if (s.equalizerEnabled) s.equalizerPreset.lowercase().replaceFirstChar { it.uppercase() } else "Off", "equalizer").withIcon(TransportIcons.Equalizer, "equalizer_enabled"))),
    )
    val playback = Category("playback", "Playback", "The queue, and seeking", TransportIcons.Queue, { it.tertiary }, queue)
    val watching = Category(
        "video", "Video", "How music videos are shown", NavIcons.Video, { it.tertiary },
        listOf(
            Group(
                "Picture",
                video + listOf(
                    SwitchItem("Fill the window", "Cuts the picture's edges rather than leaving black beside it.", s.videoFill) { v -> AppSettings.update { it.copy(videoFill = v) } }.withIcon(NavIcons.Fullscreen, "video_fill"),
                    SwitchItem("Ambient glow", "The picture's colours, spilling into the black beside it. Off with Pure black.", s.videoGlow) { v -> AppSettings.update { it.copy(videoGlow = v) } }.withIcon(NavIcons.Palette, "video_glow"),
                    SwitchItem("Lyrics over the picture", null, s.videoCaptions) { v -> AppSettings.update { it.copy(videoCaptions = v) } }.withIcon(TransportIcons.Lyrics, "video_captions"),
                ),
            ),
        ),
    )
    val lyrics = Category(
        "lyrics", "Lyrics", "Layout, karaoke and timing", TransportIcons.Lyrics, { it.secondary },
        rest("lyrics") + Group("Sources", listOf(LinkItem("Lyrics sources", "Which are asked, and in what order", "lyrics_sources").withIcon(NavIcons.Backup))),
    )
    val stage = Category(
        "stage", "Immersive Lyrics", "The full-screen stage", NavIcons.Sparkles, { it.secondary },
        listOf(
            Group(
                "Stage",
                listOf(
                    SwitchItem("Edge beams", "Arcs of light round the window, moving with the music.", s.stageBeams) { v -> AppSettings.update { it.copy(stageBeams = v) } }.withIcon(NavIcons.Sparkles, "stage_beams"),
                    SwitchItem("Emerald beams", "With the Doomsday theme.", s.stageEmerald) { v -> AppSettings.update { it.copy(stageEmerald = v) } }.withIcon(NavIcons.Palette, "stage_emerald"),
                    SwitchItem("Clock", "The date and time at the top.", s.stageClock) { v -> AppSettings.update { it.copy(stageClock = v) } }.withIcon(NavIcons.Timer, "stage_clock"),
                    SwitchItem("Word icons", "A heart beside love, a moon beside night.", s.stageIcons) { v -> AppSettings.update { it.copy(stageIcons = v) } }.withIcon(NavIcons.Taste, "stage_icons"),
                    SwitchItem("Open in full screen", null, s.stageFullscreen) { v -> AppSettings.update { it.copy(stageFullscreen = v) } }.withIcon(NavIcons.Fullscreen, "stage_fullscreen"),
                    SwitchItem("Gentle motion", "Words cross-fade instead of flying past.", s.stageCalm) { v -> AppSettings.update { it.copy(stageCalm = v) } }.withIcon(NavIcons.Speed, "stage_calm"),
                ),
            ),
        ),
    )
    val origins = Category(
        "sources", "Sources", "Where songs are played from", NavIcons.HighQuality, { it.tertiary },
        listOf(Group("Streaming", streaming.items - video.toSet())) + lossless,
    )
    val content = Category(
        "content", "Content", "Language, region and filters", NavIcons.Language, { it.secondary },
        rest("content") + Group("Network", listOf(LinkItem("Proxy", if (s.proxyEnabled) "On" else "Off", "network").withIcon(NavIcons.Lock, "proxy_enabled"))),
    )
    val performance = Category(
        "performance", "Performance", "Graphics, power and memory", NavIcons.Speed, { it.secondary },
        listOf(
            Group("Renderer", listOf(CustomItem("Renderer", keywords = "gpu graphics directx d3d12 integrated igpu dgpu") { RendererCard(s) })),
            Group(
                "Graphics",
                graphics + SwitchItem("Prefer the integrated GPU", "Leaves the graphics card asleep. Applies after restarting Exhale.", s.preferIntegrated) { v ->
                    AppSettings.update { it.copy(preferIntegrated = v) }
                }.withIcon(NavIcons.Chip, "prefer_integrated"),
            ),
            Group(
                "In the background",
                listOf(
                    SwitchItem("Give memory back when minimized", "Covers held for drawing are let go a few seconds after the window is put away, and loaded again when it returns.", s.shedMemory) { v ->
                        AppSettings.update { it.copy(shedMemory = v) }
                    }.withIcon(NavIcons.Storage, "shed_memory"),
                ),
            ),
        ),
    )
    val keys = Category(
        "shortcuts", "Keyboard shortcuts", "What every key does, and changing it", NavIcons.Keyboard, { it.secondary },
        KeyScope.entries.map { scope ->
            Group(scope.title, Command.entries.filter { it.scope == scope }.map { command -> CustomItem(command.label, keywords = "keys hotkeys shortcut ${command.name}") { KeyRow(command) } })
        } + Group("All shortcuts", listOf(ActionItem("Put every shortcut back", null, "Reset") { KeyMap.resetAll() }.withIcon(NavIcons.Reset))),
    )
    return listOf(
        PaneSection("General & Appearance", listOf(general, appearance, content)),
        PaneSection("Audio & Playback", listOf(audio, playback, watching)),
        PaneSection("Lyrics & Immersive", listOf(lyrics, stage)),
        PaneSection("Sources & Downloads", listOf(origins, page("storage"))),
        PaneSection("Sync & Exhale Connect", listOf(page("devices"), page("listen_together"), page("backup"), page("integrations"), page("privacy"))),
        PaneSection("Performance & Shortcuts", listOf(performance, keys)),
        PaneSection("About & Software Update", listOf(page("updates"), page("about"))),
        // Not listed: each opens from a row on the page it belongs to.
        PaneSection(
            "",
            listOf(
                Category("home_sections", "Home sections", "", NavIcons.Home, { it.primary }, home),
                Category("equalizer", "Equalizer", "", TransportIcons.Equalizer, { it.tertiary }, equalizer),
                Category("lyrics_sources", "Lyrics sources", "", NavIcons.Backup, { it.secondary }, sources),
                Category("network", "Proxy", "", NavIcons.Lock, { it.secondary }, network),
            ),
        ),
    )
}

/** Glass over a picture, as thick as the slider under it says. */
@Composable
internal fun GlassSample(doomsday: Boolean) {
    val picture = rememberLayerBackdrop()
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 14.dp).height(128.dp).clip(RoundedCornerShape(12.dp))) {
        Box(Modifier.fillMaxSize().layerBackdrop(picture)) {
            if (doomsday) DoomsdayBackdrop(pureBlack = false, modifier = Modifier.fillMaxSize(), dim = 0.1f) else DefaultGround()
            Text("Exhale", fontSize = 54.sp, lineHeight = 60.sp, fontWeight = FontWeight.Black, letterSpacing = (-2).sp, color = Color.White, modifier = Modifier.align(Alignment.Center))
        }
        Row(
            Modifier.align(Alignment.Center).width(250.dp).height(56.dp).liquidGlass(CircleShape, picture, tintAlpha = 0.34f, blurRadius = 64.dp).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf(TransportIcons.Shuffle to 18, TransportIcons.Backward to 24, TransportIcons.Play to 28, TransportIcons.Forward to 24, TransportIcons.Lyrics to 18).forEach { (icon, size) ->
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size.dp))
            }
        }
    }
}

/** From Exhale to the device, and everything that has a hand in the sound on the way. */
@Composable
private fun PipelineCard(s: Settings) {
    val output by AudioOutputStatus.state.collectAsState()
    val touched = listOfNotNull(
        "Equalizer".takeIf { s.equalizerEnabled },
        "Normalization".takeIf { s.normalization },
        "Surround".takeIf { s.spatialAudio != "OFF" },
        "8D".takeIf { s.eightD },
        "Speed".takeIf { s.playbackSpeed != 1f || s.soundPreset != "NORMAL" },
    )
    val exact = s.exclusiveAudio && touched.isEmpty()
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Stop("Exhale", if (touched.isEmpty()) "Sound left as it is" else touched.joinToString(", "), Modifier.weight(1f))
            Arrow()
            Stop(if (s.exclusiveAudio) "Exclusive" else "Windows", if (s.exclusiveAudio) "Straight to the device" else "Shared with other apps", Modifier.weight(1f))
            Arrow()
            Stop("Output", output?.describe() ?: "Play a song to see it", Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (exact) Color(0xFF34C759) else Color.White.copy(alpha = 0.35f)))
            Spacer(Modifier.width(8.dp))
            Text(
                if (exact) "Bit-perfect: the device gets the file's own samples." else if (s.exclusiveAudio) "Not bit-perfect while the sound is being changed." else "Turn on Exclusive mode below for bit-perfect output.",
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                color = SettingsStyle.SecondaryLabel,
            )
        }
    }
}

@Composable
private fun Stop(title: String, detail: String, modifier: Modifier) = Column(
    modifier.clip(RoundedCornerShape(11.dp)).background(Color.White.copy(alpha = 0.05f)).heightIn(min = 62.dp).padding(horizontal = 12.dp, vertical = 10.dp),
) {
    Text(title, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = SettingsStyle.Label, maxLines = 1)
    Text(detail, fontSize = 11.5.sp, lineHeight = 15.sp, color = SettingsStyle.SecondaryLabel, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Arrow() = Icon(NavIcons.ChevronRight, contentDescription = null, tint = SettingsStyle.SecondaryLabel.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))

/** What is drawing the window, and on which chip. */
@Composable
private fun RendererCard(s: Settings) {
    val api = when (System.getProperty("skiko.renderApi")?.uppercase()) {
        "OPENGL" -> "OpenGL"
        "SOFTWARE", "SOFTWARE_FAST" -> "Software"
        else -> "Direct3D 12"
    }
    val integrated = System.getProperty("skiko.directx.gpu.priority") == "integrated"
    val gpus = Graphics.detectedGpu?.split(", ").orEmpty()
    val chip = (if (integrated) Graphics.integratedGpu else gpus.firstOrNull { it != Graphics.integratedGpu }) ?: gpus.firstOrNull()
    val asleep = if (integrated) gpus.firstOrNull { it != chip && Graphics.integratedGpu != null } else null
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsGlyph("model", 34.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(chip ?: "Checking this PC's graphics", fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = SettingsStyle.Label)
            Text(
                listOfNotNull(if (Graphics.lite) "Lite effects" else "Full effects", asleep?.let { "$it stays asleep" }).joinToString(" · "),
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                color = SettingsStyle.SecondaryLabel,
            )
        }
        Text(
            api,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF34C759),
            modifier = Modifier.clip(CircleShape).background(Color(0xFF34C759).copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * One command and its keys. Clicked, it listens for new ones: the next key pressed is the shortcut, Escape
 * leaves it alone and Backspace takes its keys away. A key already in use moves here, and says from where.
 */
@Composable
internal fun KeyRow(command: Command) {
    val settings by AppSettings.state.collectAsState()
    val keys = remember(settings.keyMap) { KeyMap.keys(command) }
    val changed = remember(settings.keyMap) { KeyMap.changed(command) }
    var listening by remember { mutableStateOf<Boolean?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val out by animateFloatAsState(if (hovered && listening == null) 1f else 0f, tween(130), label = "key_row")
    val adding = listening
    if (adding != null) {
        DisposableEffect(Unit) {
            val capture: (androidx.compose.ui.input.key.KeyEvent) -> Unit = capture@{ event ->
                if (event.type != KeyEventType.KeyDown) return@capture
                when {
                    event.key == Key.Escape -> Unit
                    event.key == Key.Backspace && Chord.of(event).caps.size == 1 -> KeyMap.clear(command)
                    !KeyMap.usable(event) -> return@capture
                    else -> note = KeyMap.assign(command, Chord.of(event), add = adding)?.let { "Moved from ${it.label}" }
                }
                listening = null
            }
            AppShortcuts.capture = capture
            onDispose { if (AppShortcuts.capture === capture) AppShortcuts.capture = null }
        }
        LaunchedEffect(Unit) {
            delay(8_000)
            listening = null
        }
    }
    LaunchedEffect(note) {
        if (note != null) {
            delay(4_000)
            note = null
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = SettingsStyle.RowHeight)
            .background(if (listening != null) LocalAccent().copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f * out))
            .hoverable(interaction)
            .clickable(interaction, indication = null, onClickLabel = "Change the shortcut") { listening = if (listening == null) false else null }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(highlighted(command.label), fontSize = 14.sp, lineHeight = 19.sp, color = SettingsStyle.Label)
            note?.let { Text(it, fontSize = 12.sp, lineHeight = 15.sp, color = LocalAccent()) }
        }
        if (listening != null) {
            Text("Press a key · Esc to cancel · Backspace for none", fontSize = 12.sp, color = SettingsStyle.SecondaryLabel)
            return@Row
        }
        if (changed) KeyAction(NavIcons.Reset, "Back to its own keys", out) { KeyMap.reset(command) }
        if (keys.isNotEmpty() && keys.size < 4) KeyAction(PlusIcon, "Add another", out) { listening = true }
        Spacer(Modifier.width(6.dp))
        val shown = keys.map { it.caps }.distinct().take(3)
        if (shown.isEmpty()) Text("None", fontSize = 12.5.sp, color = SettingsStyle.SecondaryLabel.copy(alpha = 0.5f))
        shown.forEachIndexed { index, caps ->
            if (index > 0) Text("or", fontSize = 11.5.sp, color = SettingsStyle.SecondaryLabel.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 7.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { caps.forEach { Keycap(it) } }
        }
    }
}

@Composable
private fun KeyAction(icon: ImageVector, description: String, shown: Float, onClick: () -> Unit) = Box(
    Modifier.size(28.dp).graphicsLayer { alpha = shown }.clip(CircleShape).clickable(enabled = shown > 0.1f, onClickLabel = description, onClick = onClick),
    contentAlignment = Alignment.Center,
) {
    Icon(icon, contentDescription = description, tint = SettingsStyle.SecondaryLabel, modifier = Modifier.size(15.dp))
}

@Composable
internal fun LocalAccent(): Color = MaterialTheme.colorScheme.primary

private val PlusIcon by lazy { com.ozyern.exhale.desktop.ui.fillIcon("Key.Plus", "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z") }
internal val UpDownIcon by lazy { com.ozyern.exhale.desktop.ui.fillIcon("Settings.UpDown", "M12,5.2l3.9,3.9 1.3,-1.3L12,2.6 6.8,7.8l1.3,1.3zM12,18.8l-3.9,-3.9 -1.3,1.3L12,21.4l5.2,-5.2 -1.3,-1.3z") }
internal val SidebarIcon by lazy { com.ozyern.exhale.desktop.ui.fillIcon("Settings.Sidebar", "M19,4H5C3.9,4 3,4.9 3,6v12c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2V6c0,-1.1 -0.9,-2 -2,-2zM5,18V6h4v12H5zM19,18h-8V6h8v12z") }
