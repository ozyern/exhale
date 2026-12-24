/*
 * Adapted from BitChord (https://github.com/kushagrasinghx/BitChord), Copyright (c) kushagrasinghx, GPLv3
 *
 * Changes for Exhale (2026, ozyern, GPL-3.0): the drawer is Exhale's liquid glass, over the song's
 * cover, in a window of its own rather than inside BitChord's player; Exhale's canvas sources,
 * settings, haptics and icons; saved pictures go to Pictures/Exhale.
 */

package com.ozyern.exhale.ui.component.share

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.ui.AspectRatioFrameLayout
import coil3.compose.AsyncImage
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.LyricsCardLogoKey
import com.ozyern.exhale.designsystem.glass.GlassRole
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.backdrop.backdrops.layerBackdrop
import com.ozyern.exhale.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.ui.component.glass.GlassPalette
import com.ozyern.exhale.ui.ios.foundation.IosGlassSpec
import com.ozyern.exhale.ui.ios.foundation.iosGlass
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle
import com.ozyern.exhale.ui.ios.compat.Switch
import com.ozyern.exhale.ui.player.CanvasArtworkPlayer
import com.ozyern.exhale.utils.ComposeToImage
import com.ozyern.exhale.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The picked lines, drawn, with the two things you can do to the picture.
 *
 * A drawer of Exhale's liquid glass, rising over the song's own colours. The render happens on a
 * background dispatcher and the preview is the result itself: the still card as an `Image`, or the
 * card's painter run on the song's clock for a video, so what is shared is what was seen.
 */
@Composable
fun LyricsShareSheet(
    request: LyricsShareRequest,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    fun tap() = haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)

    var image by remember(request) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(request) { mutableStateOf(false) }
    var saved by remember(request) { mutableStateOf(false) }
    // The 9:16 story is what these are mostly made for, so it is where the sheet opens; the card
    // cut to its lines is one tap away.
    var story by remember(request) { mutableStateOf(true) }
    // Remembered across shares: someone who takes the mark off wants it off.
    val (showLogo, setShowLogo) = rememberPreference(LyricsCardLogoKey, true)

    // The song's animated covers, each offered as a background when it exists. The gradient is
    // the default, and all there is until these come back (or when none does).
    var clips by remember(request) { mutableStateOf<Map<ShareClipSource, ShareClip>>(emptyMap()) }
    LaunchedEffect(request) {
        clips = runCatching { shareClipsFor(context, request.song) }.getOrDefault(emptyMap())
    }
    // Exhale's own look (the reference lyric card) is where the sheet opens. It is a look of its
    // own, so it is there for every song and with the mark on; the song's catalogue motion artwork
    // plays behind it when there is one.
    var background by remember(request) { mutableStateOf(ShareBackground.APPLE) }
    // What is actually drawn: a canvas choice the song has no clip for would only be the gradient
    // again, so until its clip turns up it is the gradient, and the choice is greyed out below.
    val shown = background.takeIf { it.source == null || it == ShareBackground.APPLE || it.source in clips }
        ?: ShareBackground.GRADIENT
    val look = if (shown == ShareBackground.APPLE) ShareLook.EXHALE else ShareLook.GRADIENT
    // Video (the song, the words sweeping with it, on the gradient or a canvas) or Image (the
    // still card, every line lit white, on the gradient or a frame of the canvas).
    var asVideo by remember(request) { mutableStateOf(true) }
    val chosenClip = shown.source?.let(clips::get)?.let { found ->
        // A story is 9:16: the portrait rendition crops to it with less thrown away.
        if (story) found.copy(url = found.portraitUrl ?: found.url) else found
    }
    // The clip plays under a video; an image takes one still frame of it.
    val clip = chosenClip?.takeIf { asVideo }
    val stillClip = chosenClip?.takeIf { !asVideo }
    // Synced lines carry where they are sung: the share becomes a video of that stretch of the
    // song, each line lighting up as the vocal reaches it.
    val timeline = remember(request) { shareTimeline(request.lines) }
    // Nothing would move in a video with no vocal to follow and no clip.
    val videoPossible = timeline != null || clips.isNotEmpty()
    val isVideo = asVideo && (clip != null || timeline != null)
    // Saving runs from the tap until the file is in the gallery. "Saved!" only once both are done.
    var saving by remember(request) { mutableStateOf(false) }

    // The card laid out once and drawable at any moment of the song. [image] is the still card,
    // for the frame's shape and for a PNG.
    var painter by remember(request) { mutableStateOf<LyricsCardPainter?>(null) }
    LaunchedEffect(request, story, showLogo, clip, stillClip, look) {
        image = null
        painter = null
        failed = false
        saved = false
        runCatching {
            // A still of the canvas, when the image has one to sit on; without it, the gradient.
            val frame = stillClip?.let { clipStill(it) }
            val paint = lyricsCardPainter(context, request, story, showLogo, transparent = clip != null || frame != null, look = look)
            image = withContext(Dispatchers.Default) {
                val card = paint.render(null)
                if (frame != null) composeOnStill(frame, card) else card
            }
            painter = paint
        }.onFailure { failed = true }
    }

    // One export per look, reused by Save and Share alike.
    var exporting by remember(request) { mutableStateOf(false) }
    var exported by remember(request) { mutableStateOf<Pair<Any, File>?>(null) }
    suspend fun videoFile(): File? {
        val key = listOf(clip, story, showLogo, look)
        exported?.takeIf { it.first == key && it.second.exists() }?.let { return it.second }
        exporting = true
        return try {
            // The export lays its own background (the clip, or the backdrop) so the card it is
            // handed is always the bare one.
            // The Exhale card brings its own colour, so it is laid clear only over a clip.
            val overlay = lyricsCardPainter(
                context, request, story, showLogo,
                transparent = look == ShareLook.GRADIENT || clip != null, look = look,
            )
            exportLyricsVideo(context, request, clip, overlay, portrait = story) { shareAudioFor(context, request.song) }
                ?.also { exported = key to it }
        } finally {
            exporting = false
        }
    }

    GlassShareDrawer(
        title = stringResource(R.string.lyrics_share_title),
        artworkUrl = request.artworkUrl,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.lyrics_share_description),
                fontSize = 15.sp,
                lineHeight = 20.sp,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
            )

            GlassSegmentedControl(
                options = listOf(
                    stringResource(R.string.lyrics_share_video),
                    stringResource(R.string.lyrics_share_image),
                ),
                selectedIndex = if (asVideo && videoPossible) 0 else 1,
                onSelect = {
                    tap()
                    asVideo = it == 0
                },
                disabled = if (videoPossible) emptySet() else setOf(0),
            )

            run {
                // Exhale (its own card, over the catalogue's motion artwork when there is some) and Spotify
                // are always shown; Spotify is greyed out when the song has no clip from it, and the
                // other sources' clip is offered only when there is one.
                val choices = ShareBackground.entries.filter {
                    it != ShareBackground.OTHER || ShareClipSource.OTHER in clips
                }
                GlassSegmentedControl(
                    options = choices.map { stringResource(it.label) },
                    selectedIndex = choices.indexOf(shown).coerceAtLeast(0),
                    onSelect = {
                        tap()
                        background = choices[it]
                    },
                    disabled = choices.withIndex()
                        .filter { (_, choice) ->
                            choice != ShareBackground.APPLE && choice.source != null && choice.source !in clips
                        }
                        .mapTo(HashSet()) { it.index },
                )
            }

            val bitmap = image
            // The card is only as tall as its lines, so the frame follows it: a strip comes out
            // wide, a full verse narrow. Sized off the screen's height so the whole drawer fits.
            val ratio = bitmap?.let { it.width.toFloat() / it.height } ?: (9f / 16f)
            val previewH = (LocalConfiguration.current.screenHeightDp * PREVIEW_SCREEN_SHARE).dp
            val preview = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentWidth()
                .height(previewH)
                .aspectRatio(ratio, matchHeightConstraintsFirst = true)
                .clip(RoundedCornerShape(18.dp))
            if (bitmap == null) {
                Box(
                    modifier = preview.background(Color.White.copy(alpha = 0.06f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!failed) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                            color = Color.White.copy(alpha = 0.75f),
                        )
                    }
                }
            } else if (clip != null) {
                // The clip live under the card, blurred and dimmed the way the export draws it.
                Box(modifier = preview, contentAlignment = Alignment.Center) {
                    CanvasArtworkPlayer(
                        primaryUrl = clip.url,
                        fallbackUrl = clip.fallbackUrl,
                        isPlaying = true,
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                        modifier = Modifier.matchParentSize().blur(PREVIEW_BLUR),
                    )
                    // As dark as the export's.
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = CLIP_SCRIM)))
                    CardPreview(painter, bitmap, timeline.takeIf { isVideo }, Modifier.matchParentSize())
                    if (exporting) ExportSpinner()
                }
            } else {
                Box(modifier = preview, contentAlignment = Alignment.Center) {
                    CardPreview(painter, bitmap, timeline.takeIf { isVideo }, Modifier.matchParentSize())
                    if (exporting) ExportSpinner()
                }
            }

            // Opens as a story; this switches between the two shapes.
            ShareAction(
                label = stringResource(if (story) R.string.lyrics_share_story_revert else R.string.lyrics_share_story),
                symbol = if (story) "photo" else "rectangle.portrait",
                accent = false,
                enabled = image != null,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    tap()
                    story = !story
                },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(PlainFill)
                    .toggleable(
                        value = showLogo,
                        role = Role.Switch,
                        onValueChange = {
                            tap()
                            setShowLogo(it)
                        },
                    )
                    .padding(start = 18.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.lyrics_share_show_logo),
                    fontSize = 17.sp,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                // The row is the toggle; the switch only shows its state.
                Switch(checked = showLogo, onCheckedChange = null)
            }

            if (failed) {
                Text(
                    text = stringResource(R.string.lyrics_share_failed),
                    fontSize = 15.sp,
                    color = Color(0xFFFF6961),
                    textAlign = TextAlign.Center,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ShareAction(
                    label = stringResource(R.string.save),
                    symbol = "square.and.arrow.down",
                    accent = false,
                    enabled = image != null && !exporting && !saving,
                    modifier = Modifier.weight(1f),
                    // Once the file is in the gallery the button says so itself. Until then it
                    // says it's working.
                    saved = saved,
                    savedLabel = stringResource(R.string.lyrics_share_saved),
                    busy = saving,
                    busyLabel = stringResource(R.string.lyrics_share_saving),
                    onClick = {
                        val drawn = image
                        if (drawn != null) {
                            tap()
                            saved = false
                            saving = true
                            scope.launch {
                                val done = try {
                                    if (isVideo) {
                                        val video = videoFile()
                                        video != null && saveVideoToGallery(context, video, request.song.title)
                                    } else {
                                        withContext(Dispatchers.IO) {
                                            runCatching {
                                                ComposeToImage.saveBitmapAsFile(context, drawn, galleryName(request.song.title))
                                            }.isSuccess
                                        }
                                    }
                                } finally {
                                    saving = false
                                }
                                if (!done) failed = true
                                saved = done
                            }
                        }
                    },
                )
                ShareAction(
                    label = stringResource(R.string.share),
                    symbol = "square.and.arrow.up",
                    accent = true,
                    enabled = image != null && !exporting && !saving,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val drawn = image
                        if (drawn != null) {
                            tap()
                            scope.launch {
                                val send = if (isVideo) {
                                    videoFile()?.let { shareVideoIntent(context, it) }
                                } else {
                                    cacheForSharing(context, drawn)?.let(::imageIntent)
                                }
                                if (send == null) {
                                    failed = true
                                    saved = false
                                } else {
                                    context.startActivity(
                                        Intent.createChooser(send, context.getString(R.string.share_lyrics)),
                                    )
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

/**
 * What the card sits on: the song's colours, or one of its animated covers, which turns Save and
 * Share into a video.
 */
private enum class ShareBackground(@param:StringRes val label: Int, val source: ShareClipSource?) {
    GRADIENT(R.string.lyrics_share_gradient, null),
    APPLE(R.string.lyrics_share_apple_canvas, ShareClipSource.APPLE),
    SPOTIFY(R.string.lyrics_share_spotify_canvas, ShareClipSource.SPOTIFY),

    /** The clip from Tidal or the community index: offered only when there is one. */
    OTHER(R.string.lyrics_share_canvas, ShareClipSource.OTHER),
}

/**
 * The drawer: Exhale's liquid glass, rising from the bottom over the song's cover blurred to its
 * colours, which is what the glass samples and refracts. Drag the grabber or title down, tap
 * outside, or go back to close it.
 */
@Composable
private fun GlassShareDrawer(
    title: String,
    artworkUrl: String?,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    // 1 is off screen below, 0 is open: the drawer rides it, the backdrop fades with it.
    val offset = remember { Animatable(1f) }
    LaunchedEffect(Unit) { offset.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 340f)) }
    var closing by remember { mutableStateOf(false) }
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            offset.animateTo(1f, tween(240))
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler(onBack = ::close)
        val glassBackdrop = rememberLayerBackdrop()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val travel = with(LocalDensity.current) { maxHeight.toPx() }
            // What the glass sits on: the song's cover, blurred and darkened to its colours.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 1f - offset.value }
                    .layerBackdrop(glassBackdrop)
                    .background(Color.Black)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = ::close,
                    ),
            ) {
                if (artworkUrl != null) {
                    AsyncImage(
                        model = artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur(BACKDROP_BLUR),
                    )
                }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = BACKDROP_DIM)))
            }

            val sheetShape = ContinuousRoundedRectangle(topStart = 38.dp, topEnd = 38.dp, bottomEnd = 0.dp, bottomStart = 0.dp)
            val dragState = rememberDraggableState { delta ->
                scope.launch { offset.snapTo((offset.value + delta / travel).coerceIn(0f, 1f)) }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * DRAWER_SCREEN_SHARE)
                    .graphicsLayer { translationY = offset.value * travel }
                    // The 1.0.601 sheet glass, over the sheet's own recording of the card.
                    .iosGlass(
                        shape = sheetShape,
                        spec = IosGlassSpec.Sheet,
                        backdrop = glassBackdrop,
                    )
                    .clickable(interactionSource = null, indication = null, onClick = {})
                    .navigationBarsPadding(),
            ) {
                // Grabber and title: the handle the drawer is dragged down by.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggable(
                            state = dragState,
                            orientation = Orientation.Vertical,
                            onDragStopped = { velocity ->
                                if (offset.value > DISMISS_FRACTION || velocity > DISMISS_VELOCITY) close()
                                else offset.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 380f))
                            },
                        )
                        .padding(top = 8.dp, start = 20.dp, end = 12.dp, bottom = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .width(36.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.35f)),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(PlainFill)
                                .clickable(onClick = ::close),
                        ) {
                            SymbolIcon(
                                symbol = sf("xmark"),
                                contentDescription = stringResource(R.string.close),
                                size = 13.dp,
                                tint = Color.White.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 16.dp),
                ) { content() }
            }
        }
    }
}

/**
 * Segmented choices on the glass: a track with a lit pill under the chosen one, which slides to
 * the next. [disabled] options are greyed and can't be picked.
 */
@Composable
private fun GlassSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    disabled: Set<Int> = emptySet(),
) {
    val shape = RoundedCornerShape(12.dp)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(shape)
            .background(PlainFill)
            .padding(2.dp),
    ) {
        val count = options.size.coerceAtLeast(1)
        val segment = maxWidth / count
        val pill = remember { Animatable(selectedIndex.toFloat()) }
        LaunchedEffect(selectedIndex) { pill.animateTo(selectedIndex.toFloat(), spring(dampingRatio = 0.8f, stiffness = 500f)) }
        Box(
            Modifier
                .offset(x = segment * pill.value)
                .width(segment)
                .height(maxHeight)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.24f)),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { index, label ->
                val off = index in disabled
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !off && index != selectedIndex) { onSelect(index) },
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (index == selectedIndex) FontWeight.SemiBold else FontWeight.Medium,
                        color = Color.White.copy(alpha = if (off) 0.3f else 1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * One of the sheet's buttons: [accent] is the white primary, the rest sit on [PlainFill]. While
 * [busy] it shows a spinner and [busyLabel]; once [saved], a check and [savedLabel].
 */
@Composable
private fun ShareAction(
    label: String,
    symbol: String,
    accent: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    saved: Boolean = false,
    savedLabel: String = label,
    busy: Boolean = false,
    busyLabel: String = label,
    onClick: () -> Unit,
) {
    val content = if (accent) Color.Black else Color.White
    val alpha = if (enabled || busy || saved) 1f else 0.45f
    Row(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (accent) Color.White.copy(alpha = if (enabled) 1f else 0.5f) else PlainFill)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            busy -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = content)
            else -> SymbolIcon(
                symbol = sf(if (saved) "checkmark" else symbol),
                contentDescription = null,
                size = 18.dp,
                tint = content.copy(alpha = alpha),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = when {
                busy -> busyLabel
                saved -> savedLabel
                else -> label
            },
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = content.copy(alpha = alpha),
            maxLines = 1,
        )
    }
}

/** Over the preview while the video is being made. */
@Composable
private fun ExportSpinner() {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Color.Black.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(26.dp),
            strokeWidth = 2.5.dp,
            color = Color.White.copy(alpha = 0.85f),
        )
    }
}

/**
 * The card as the video will play it: [painter] drawn every frame at the moment of the song the
 * loop has reached, the syllable sweep, the lifts and the held words, as in the player. The still
 * [card] when there's no vocal to follow, or until the painter is ready.
 */
@Composable
private fun CardPreview(
    painter: LyricsCardPainter?,
    card: Bitmap,
    timeline: ShareTimeline?,
    modifier: Modifier,
) {
    val description = stringResource(R.string.lyrics_share_preview)
    if (painter == null || timeline == null) {
        Image(bitmap = card.asImageBitmap(), contentDescription = description, modifier = modifier)
        return
    }
    var elapsedMs by remember(painter, timeline) { mutableLongStateOf(0L) }
    LaunchedEffect(painter, timeline) {
        val start = withFrameMillis { it }
        val length = (timeline.durationMs + PREVIEW_REST_MS).coerceAtLeast(1L)
        while (true) withFrameMillis { elapsedMs = (it - start) % length }
    }
    Canvas(modifier.semantics { contentDescription = description }) {
        val at = timeline.trackMsAt(elapsedMs * 1000)
        val scale = size.width / painter.width
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.scale(scale, scale)
            painter.drawOn(native, at)
            native.restore()
        }
    }
}

/** [bitmap] in the cache's share folder, for another app to read through the FileProvider. */
private suspend fun cacheForSharing(context: android.content.Context, bitmap: Bitmap): android.net.Uri? =
    withContext(Dispatchers.IO) {
        runCatching {
            val folder = File(context.cacheDir, "shared").apply { mkdirs() }
            // Its own name, so a picture and a video shared back to back can't overwrite each other.
            val file = File(folder, LYRICS_FILE_NAME)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
        }.getOrNull()
    }

private fun imageIntent(uri: android.net.Uri): Intent =
    Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

private fun galleryName(title: String): String =
    "exhale-lyrics-${title.replace(' ', '-').lowercase(java.util.Locale.ROOT)}-${System.currentTimeMillis()}"

private const val LYRICS_FILE_NAME = "lyrics.png"

/** How much of the screen the drawer may take: enough for every control. */
private const val DRAWER_SCREEN_SHARE = 0.92f

/** The preview's height, as a share of the screen's. */
private const val PREVIEW_SCREEN_SHARE = 0.3f

/** A beat on the finished verse before the preview loops back to the start. */
private const val PREVIEW_REST_MS = 1_200L

/** The black over the canvas clip in the preview: the export's 60% dim. */
private const val CLIP_SCRIM = 0.4f

/** About the blur the export draws, at the preview's size. */
private val PREVIEW_BLUR: Dp = 10.dp

/** The cover under the glass: blurred to its colours, darkened so white labels hold. */
private val BACKDROP_BLUR: Dp = 60.dp
private const val BACKDROP_DIM = 0.45f

/** Pulled down past this much of its height, or flung, the drawer closes. */
private const val DISMISS_FRACTION = 0.25f
private const val DISMISS_VELOCITY = 1_800f

/** The glass is always over dark colours here, so it takes a dark tint and white labels. */
private val SheetPalette = GlassPalette(tint = Color(0xFF141416), brightest = Color(0xFF3A3A3C), darkest = Color.Black)

/** One fill for the sheet's plain controls: the story button, Save and the logo row. */
private val PlainFill = Color.White.copy(alpha = 0.10f)
