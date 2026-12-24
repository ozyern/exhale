package com.ozyern.exhale.ui.player

import com.ozyern.exhale.ui.theme.holdTouches
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.composables.sfsymbols.SfSymbol
import com.ozyern.exhale.LocalPlayerConnection
import com.ozyern.exhale.R
import com.ozyern.exhale.core.BluetoothCodecStatus
import com.ozyern.exhale.connect.ConnectStatus
import com.ozyern.exhale.core.AudioDevice
import com.ozyern.exhale.core.loadDevices
import com.ozyern.exhale.core.rememberAudioDeviceIcons
import com.ozyern.exhale.core.rememberAudioDeviceNames
import com.ozyern.exhale.phoneconnect.PcMirror
import com.ozyern.exhale.phoneconnect.PhoneConnect
import com.ozyern.exhale.ui.component.HostedOverlay
import com.ozyern.exhale.ui.component.LocalAppBackdrop
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.glass.touchGlow
import com.ozyern.exhale.ui.component.glassCard
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.wear.WatchHandoff
import kotlinx.coroutines.launch

private val CardCorner = 46.dp

/** Lighter than a dialog's: no scrim sits behind it, and the player's colour should come through. */
private const val CardShade = 0.04f
private const val FallbackSymbol = "speaker.wave.2.fill"

/** Where the music plays: a card of glass docked to the bottom, the song on top, one capsule per output. */
@Composable
fun ExhaleSoundOutputPopup(
    onDismiss: () -> Unit,
    title: String,
    artist: String,
    artworkUrl: String?,
    onMore: () -> Unit,
) {
    HostedOverlay(onDismiss) { open, onClosed, dismiss ->
        val scope = rememberCoroutineScope()
        val offset = remember { Animatable(1f) }
        var travel by remember { mutableFloatStateOf(1f) }
        LaunchedEffect(open) {
            if (open) {
                offset.animateTo(0f, com.ozyern.exhale.ui.utils.ExhaleMotion.settle())
            } else {
                offset.animateTo(1f, com.ozyern.exhale.ui.utils.ExhaleMotion.crisp(0.004f))
                onClosed()
            }
        }
        BackHandler(enabled = open, onBack = dismiss)
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(open) { detectTapGestures { if (open) dismiss() } },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier
                    .onSizeChanged { travel = it.height.toFloat().coerceAtLeast(1f) }
                    .graphicsLayer { translationY = offset.value * travel }
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .holdTouches()
                    .draggable(
                        state = rememberDraggableState { delta ->
                            scope.launch { offset.snapTo((offset.value + delta / travel).coerceAtLeast(0f)) }
                        },
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity ->
                            if (velocity > 1400f || offset.value > 0.3f) {
                                dismiss()
                            } else {
                                offset.animateTo(0f, com.ozyern.exhale.ui.utils.ExhaleMotion.settle(), velocity / travel)
                            }
                        },
                    )
                    .glassCard(LocalAppBackdrop.current, dark = true, corner = CardCorner, shade = CardShade, saturation = 1.35f)
                    .clip(ContinuousRoundedRectangle(CardCorner))
                    .touchGlow(ContinuousRoundedRectangle(CardCorner), reach = 0.3f)
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.padding(top = 5.dp).size(36.dp, 5.dp).background(Color.White.copy(alpha = 0.36f), CircleShape))
                NowPlayingHeader(title, artist, artworkUrl)
                Column(
                    Modifier
                        .heightIn(min = 200.dp, max = 330.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) { Outputs(dismiss, onMore) }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun NowPlayingHeader(title: String, artist: String, artworkUrl: String?) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 9.dp, top = 30.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = ContinuousRoundedRectangle(8.dp)
        AsyncImage(
            model = artworkUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(77.dp).shadow(8.dp, shape).clip(shape),
        )
        Column(Modifier.padding(horizontal = 16.dp).weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist, color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp, letterSpacing = (-0.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SymbolIcon(symbol = sf("waveform"), contentDescription = null, size = 32.dp, tint = Color.White.copy(alpha = 0.6f))
    }
}

@Composable
private fun Outputs(dismiss: () -> Unit, onMore: () -> Unit) {
    val context = LocalContext.current
    val service = LocalPlayerConnection.current?.service
    val icons = rememberAudioDeviceIcons()
    val names = rememberAudioDeviceNames()
    var devices by remember { mutableStateOf<List<AudioDevice>>(emptyList()) }
    // Headphones come and go while the card is open, so it follows the system's own list.
    DisposableEffect(service) {
        val audio = context.getSystemService(AudioManager::class.java)
        fun reload() = loadDevices(context, service?.preferredDeviceId, onSuccess = { devices = it }, onError = {})
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = reload()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = reload()
        }
        reload()
        audio.registerAudioDeviceCallback(callback, null)
        onDispose { audio.unregisterAudioDeviceCallback(callback) }
    }
    val automatic = service?.preferredDeviceId == null

    devices.forEach { device ->
        OutputRow(
            symbol = icons.symbol(device.name, device.type),
            label = names.displayName(device.name),
            selected = device.isActive,
            detail = device.batteryLevel?.let { "$it%" },
        ) {
            service?.setPreferredAudioDevice(device.deviceId)
            dismiss()
        }
    }
    val codecs by remember(context) { BluetoothCodecStatus.watch(context) }.collectAsState(initial = null)
    codecs?.let { on ->
        on.better?.let { better ->
            OutputRow(firstSymbol("waveform", "sparkles"), stringResource(R.string.v2_route_better_codec, better), detail = on.current) {
                dismiss()
                BluetoothCodecStatus.openCodecSetting(context)
            }
        }
    }
    // With one output there is nothing for the system to choose between.
    if (devices.size > 1) {
        OutputRow(firstSymbol("wand.and.stars", "sparkles"), stringResource(R.string.v2_route_automatic), selected = automatic) {
            service?.setPreferredAudioDevice(null)
            dismiss()
        }
    }

    // While the PC plays in this player, its row brings the song here instead.
    val connect by PhoneConnect.status.collectAsState()
    val mirroredFrom by PcMirror.device.collectAsState()
    (connect as? ConnectStatus.Connected)?.let { connected ->
        OutputRow(
            symbol = firstSymbol("desktopcomputer", "laptopcomputer", "display"),
            label = if (mirroredFrom != null) stringResource(R.string.v2_route_this_phone) else stringResource(R.string.v2_route_continue_on, connected.peer.name),
        ) {
            if (mirroredFrom != null) PhoneConnect.takeOverFromPc() else PhoneConnect.handOffToPc()
            dismiss()
        }
    }

    // A paired watch running Exhale plays this queue from here on. Not while the song is the PC's.
    LaunchedEffect(Unit) { WatchHandoff.refresh() }
    val watch by WatchHandoff.watchName.collectAsState()
    val onWatch by WatchHandoff.onWatch.collectAsState()
    watch?.takeIf { onWatch || mirroredFrom == null }?.let { name ->
        OutputRow(
            symbol = firstSymbol("applewatch", "applewatch.radiowaves.left.and.right"),
            label = if (onWatch) stringResource(R.string.v2_route_this_phone) else stringResource(R.string.v2_route_continue_on, name),
        ) {
            if (onWatch) WatchHandoff.playOnPhone() else WatchHandoff.continueOnWatch()
            dismiss()
        }
    }
    Text(
        stringResource(R.string.v2_route_more),
        color = Color.White.copy(alpha = 0.6f),
        fontSize = 15.sp,
        modifier = Modifier
            .clickable(role = Role.Button) { dismiss(); onMore() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

/** `sf` throws on a name the bundled set lacks. */
private fun firstSymbol(vararg names: String): String = names.firstOrNull { SfSymbol.named(it) != null } ?: FallbackSymbol

@Composable
private fun OutputRow(symbol: String, label: String, selected: Boolean = false, detail: String? = null, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(51.dp)
            .clip(ContinuousRoundedRectangle(percent = 50))
            .background(Color.White.copy(alpha = if (selected) 0.12f else 0.06f))
            .semantics { this.selected = selected }
            .clickable(role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(35.dp)) { SymbolIcon(symbol = sf(symbol), contentDescription = null, size = 21.dp, tint = Color.White) }
        Text(label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        detail?.let { Text(it, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, modifier = Modifier.padding(end = 10.dp)) }
        if (selected) SymbolIcon(symbol = sf("checkmark"), contentDescription = null, size = 15.dp, tint = Color.White)
    }
}
