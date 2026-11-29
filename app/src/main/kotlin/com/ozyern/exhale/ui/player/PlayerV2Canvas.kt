/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
// Apple Music player UI adapted from an open-source (GPL-3.0) base.

package com.ozyern.exhale.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import android.view.Gravity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import com.ozyern.exhale.applecanvas.AppleMusicCanvasProvider
import com.ozyern.exhale.canvas.CanvasArtwork
import com.ozyern.exhale.canvas.TidalCanvasProvider
import com.ozyern.exhale.constants.CanvasSource
import com.ozyern.exhale.constants.CanvasSourceKey
import com.ozyern.exhale.constants.CanvasThumbnailAnimationKey
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.utils.rememberEnumPreference
import com.ozyern.exhale.utils.rememberPreference
import com.ozyern.exhale.exhalecanvas.ExhaleCanvasProvider
import com.ozyern.exhale.utils.SpotifyCanvasLookup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import java.util.Locale

/*
 * One muted canvas player and decoder are shared by the cover and lyrics/queue surfaces.
 * The latest attached surface receives video; each surface fades in on its first frame.
 * Track changes fade out the current loop before loading and fading in the next one.
 */

/** A canvas video's colour identity: a few small frames sampled once, stitched. */
@Immutable
class CanvasVideoLook(
    val mediaId: String,
    /** 2x2 grid of sampled frames -- palette extraction reads the whole clip's colours. */
    val stitched: Bitmap,
    /** One representative frame, for the blurred-artwork backgrounds. */
    val representative: Bitmap,
    val liveFrameVersion: Long = 0L,
)

/**
 * Per-track video looks. Colours are extracted ONCE per video from [SAMPLE_COUNT] tiny
 * readbacks spread over its first seconds -- never per frame -- and cached, so a replay or
 * a revisit is instant and the background eases between two fixed palettes.
 */
object CanvasVideoLooks {
    private val cache = android.util.LruCache<String, CanvasVideoLook>(24)
    private val latest = mutableStateOf<CanvasVideoLook?>(null)

    /** Composition-safe: re-reads when a new look lands, never per frame. */
    fun forMedia(mediaId: String?): CanvasVideoLook? {
        if (mediaId == null) return null
        val newest = latest.value
        return if (newest?.mediaId == mediaId) newest else cache.get(mediaId)
    }

    internal fun has(mediaId: String): Boolean = cache.get(mediaId) != null

    internal fun publish(look: CanvasVideoLook) {
        cache.put(look.mediaId, look)
        latest.value = look
    }

    internal fun publishLiveFrame(mediaId: String, frame: Bitmap, stitched: Bitmap) {
        val look = CanvasVideoLook(mediaId, stitched, frame, android.os.SystemClock.uptimeMillis())
        cache.put(mediaId, look)
        latest.value = look
    }
}

private const val SAMPLE_COUNT = 4
private const val SAMPLE_SIZE_PX = 96
private const val SAMPLE_START_MS = 450L
private const val SAMPLE_GAP_MS = 1_100L

/**
 * Samples [mediaId]'s look off [texture]. Main thread (TextureView.getBitmap), but only
 * four 96px readbacks across ~4s; the stitch runs on Default.
 */
internal suspend fun sampleCanvasVideoLook(mediaId: String, texture: () -> TextureView?) {
    if (CanvasVideoLooks.has(mediaId)) return
    val frames = ArrayList<Bitmap>(SAMPLE_COUNT)
    delay(SAMPLE_START_MS)
    for (i in 0 until SAMPLE_COUNT) {
        if (i > 0) delay(SAMPLE_GAP_MS)
        val view = texture()?.takeIf { it.isAvailable } ?: break
        view.getBitmap(SAMPLE_SIZE_PX, SAMPLE_SIZE_PX)?.let(frames::add)
    }
    if (frames.isEmpty()) return
    val stitched = withContext(Dispatchers.Default) {
        val out = Bitmap.createBitmap(SAMPLE_SIZE_PX * 2, SAMPLE_SIZE_PX * 2, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        // Short clips or an early stop repeat frames rather than leave black quadrants,
        // which would drag every palette toward black.
        for (slot in 0 until 4) {
            canvas.drawBitmap(
                frames[slot % frames.size],
                (slot % 2) * SAMPLE_SIZE_PX.toFloat(),
                (slot / 2) * SAMPLE_SIZE_PX.toFloat(),
                null,
            )
        }
        out
    }
    CanvasVideoLooks.publish(CanvasVideoLook(mediaId, stitched, frames[frames.size / 2]))
}

private const val LIVE_FRAME_SAMPLE_MS = 1_200L
private const val LIVE_FRAME_SAMPLE_PX = 48

internal suspend fun sampleLiveCanvasVideoLook(mediaId: String, texture: () -> TextureView?) {
    while (currentCoroutineContext().isActive) {
        delay(LIVE_FRAME_SAMPLE_MS)
        val frame = texture()?.takeIf { it.isAvailable }?.getBitmap(LIVE_FRAME_SAMPLE_PX, LIVE_FRAME_SAMPLE_PX) ?: continue
        val stitched = withContext(Dispatchers.Default) {
            Bitmap.createBitmap(LIVE_FRAME_SAMPLE_PX * 2, LIVE_FRAME_SAMPLE_PX * 2, Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = android.graphics.Canvas(bitmap)
                for (y in 0..1) for (x in 0..1) {
                    canvas.drawBitmap(frame, x * LIVE_FRAME_SAMPLE_PX.toFloat(), y * LIVE_FRAME_SAMPLE_PX.toFloat(), null)
                }
            }
        }
        CanvasVideoLooks.publishLiveFrame(mediaId, frame, stitched)
    }
}

/**
 * The morph's hook into the live video: at flight start the overlay grabs one poster of
 * the frame on screen (paused while collapsed, so it is also the frame the open lands on)
 * and dissolves the travelling cover into it, so mini -> player lands ON the video.
 */
internal object CanvasPosterSource {
    @JvmField var controller: CanvasVideoController? = null

    /**
     * The song whose music video is on, so the dock can carry on showing it while the player is
     * closed, as Exhale master's dock does. Null when no video is being watched.
     */
    var dockedVideoFor by androidx.compose.runtime.mutableStateOf<String?>(null)
    // Called from composition at flight start; reads nothing into the caller's snapshot
    // scope, so the overlay does not recompose along with the video's fades.
    fun capture(mediaId: String?): Bitmap? =
        androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { controller?.capturePoster(mediaId) }
}

@Stable
class CanvasVideoController internal constructor(
    internal val exoPlayer: ExoPlayer,
    private val scope: CoroutineScope,
) {
    /** Loop-level dissolve: out on a track change, in on the first frame. */
    internal val fade = Animatable(0f)
    internal var videoAspect by mutableFloatStateOf(1f)
        private set
    /** The texture that has received a frame since it was bound; surfaces dissolve on it. */
    internal var surfaceWithFrame by mutableStateOf<TextureView?>(null)
        private set

    private var loadingMediaId: String? = null
    private var loadingUrl: String? = null
    private var primary: String? = null
    private var fallback: String? = null
    private var loadingVideoStream: com.ozyern.exhale.utils.YTPlayerUtils.VideoStream? = null
    private var frameMediaId: String? = null
    private var boundTexture: TextureView? = null
    /** Every surface that wants the picture, with its rank: the player over the dock. */
    private val attached = ArrayList<Triple<Any, TextureView, Int>>()
    private var fadeInJob: Job? = null
    private var liveSampleJob: Job? = null
    internal var videoReady by mutableStateOf(false)
        private set
    internal var videoFailed by mutableStateOf(false)
        private set
    internal var videoLoading by mutableStateOf(false)
        private set

    /**
     * Shows the picture on the highest-ranked surface, the newest among equals (Exhale master's
     * SharedMusicVideo). Ranked, not newest-wins: the open player stays composed under the dock
     * when it closes, and the dock has to take the picture over from it, and give it back.
     */
    internal fun attach(token: Any, view: TextureView, priority: Int = 0) {
        val index = attached.indexOfFirst { it.first === token }
        if (index >= 0 && attached[index].second === view && attached[index].third == priority) return
        if (index >= 0 && attached[index].second === view) {
            attached[index] = Triple(token, view, priority)
        } else {
            attached.removeAll { it.first === token }
            attached.add(Triple(token, view, priority))
        }
        bind(best())
    }

    internal fun detach(token: Any) {
        attached.removeAll { it.first === token }
        bind(best())
    }

    private fun best(): TextureView? =
        attached.withIndex().maxWithOrNull(compareBy({ it.value.third }, { it.index }))?.value?.second

    internal fun onSurfaceFrame(view: TextureView) {
        if (boundTexture === view && surfaceWithFrame !== view) surfaceWithFrame = view
    }

    private fun bind(view: TextureView?) {
        if (boundTexture === view) return
        boundTexture = view
        surfaceWithFrame = null
        if (view == null) exoPlayer.clearVideoSurface() else exoPlayer.setVideoTextureView(view)
    }

    internal fun onFirstFrame() {
        frameMediaId = loadingMediaId
        surfaceWithFrame = boundTexture
        if (loadingVideoStream != null) {
            videoReady = true
            videoFailed = false
            videoLoading = false
        }
        fadeInJob?.cancel()
        fadeInJob = scope.launch { fade.animateTo(1f, tween(VIDEO_FADE_IN_MS, easing = SeamlessEasing)) }
        val id = loadingMediaId ?: return
        if (loadingVideoStream != null) {
            if (liveSampleJob?.isActive != true) liveSampleJob = scope.launch { sampleLiveCanvasVideoLook(id) { boundTexture } }
        } else {
            scope.launch { sampleCanvasVideoLook(id) { boundTexture } }
        }
    }

    internal fun onVideoSize(size: VideoSize) {
        if (size.width > 0 && size.height > 0) videoAspect = size.width.toFloat() / size.height
    }

    internal fun onError() {
        if (loadingVideoStream != null) {
            videoReady = false
            videoFailed = true
            videoLoading = false
            return
        }
        val next = if (loadingUrl == primary) fallback else null
        val id = loadingMediaId
        if (id != null && !next.isNullOrBlank() && next != loadingUrl) {
            loadingUrl = next
            exoPlayer.setMediaItem(mediaItem(id, next))
            exoPlayer.prepare()
        }
    }

    internal suspend fun load(mediaId: String?, primary: String?, fallback: String?, fadeOutMillis: Int) {
        if (loadingVideoStream != null) {
            loadingVideoStream = null
            liveSampleJob?.cancel()
            liveSampleJob = null
        }
        val url = primary ?: fallback
        if (mediaId == loadingMediaId && url == loadingUrl) return
        fadeInJob?.cancel()
        if (fade.value > 0f) fade.animateTo(0f, tween(fadeOutMillis, easing = SeamlessEasing))
        loadingMediaId = mediaId
        loadingUrl = url
        videoReady = false
        videoFailed = false
        videoLoading = false
        this.primary = primary
        this.fallback = fallback
        frameMediaId = null
        surfaceWithFrame = null
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        if (mediaId == null || url == null) return
        exoPlayer.setMediaItem(mediaItem(mediaId, url))
        exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
        exoPlayer.prepare()
    }

    internal suspend fun loadVideo(
        stream: com.ozyern.exhale.utils.YTPlayerUtils.VideoStream,
        startPositionMs: Long,
        fadeOutMillis: Int,
    ) {
        if (loadingVideoStream?.videoId == stream.videoId && loadingVideoStream?.url == stream.url) return
        fadeInJob?.cancel()
        liveSampleJob?.cancel()
        liveSampleJob = null
        if (fade.value > 0f) fade.animateTo(0f, tween(fadeOutMillis, easing = SeamlessEasing))
        loadingVideoStream = stream
        loadingMediaId = stream.mediaId
        loadingUrl = stream.url
        primary = stream.url
        fallback = null
        frameMediaId = null
        surfaceWithFrame = null
        videoReady = false
        videoFailed = false
        videoLoading = true
        exoPlayer.repeatMode = Player.REPEAT_MODE_OFF
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        exoPlayer.setMediaItem(
            MediaItem.Builder()
                .setUri(stream.url.trim())
                .setMimeType(stream.mimeType)
                .setCustomCacheKey("exhale-video-picture:${stream.videoId}")
                .build(),
            // A little past the song: fetching from a new place takes about this long, and the picture
            // then waits there for the song instead of starting late and chasing it (master).
            (startPositionMs + CATCH_UP_LEAD_MS).coerceAtLeast(0L),
        )
        exoPlayer.prepare()
    }

    internal fun seekTo(positionMs: Long) {
        if (loadingVideoStream != null) exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
    }

    /**
     * Keeps the picture with the song, as Exhale master's MusicVideoSurface does. The old rule
     * seeked whenever the two drifted half a second apart; ordinary jitter between two clocks crosses
     * that, and every seek on a video stream is a stall back to a keyframe, which was the stutter.
     * Now a small drift is closed by running the picture a little fast or slow, a picture ahead of
     * the song holds its frame until the song arrives, and only a real gap (a stall, a seek in the
     * song) seeks, to just past the song so it waits there rather than chasing. Called every 100 ms.
     */
    internal fun synchronizeTo(audioPlayer: Player) {
        if (loadingVideoStream == null || videoFailed) return
        val songSpeed = audioPlayer.playbackParameters.speed.takeIf { it > 0f } ?: 1f
        val target = audioPlayer.currentPosition
        val drift = target - exoPlayer.currentPosition
        when {
            !audioPlayer.isPlaying -> exoPlayer.playWhenReady = false
            exoPlayer.playbackState == Player.STATE_ENDED -> exoPlayer.playWhenReady = false
            // Still fetching: start as soon as it can, unless it would then be ahead of the song.
            exoPlayer.playbackState != Player.STATE_READY -> exoPlayer.playWhenReady = drift >= -HOLD_AHEAD_MS
            drift > RESEEK_MS -> exoPlayer.seekTo(target + CATCH_UP_LEAD_MS)
            drift < -RESEEK_MS -> exoPlayer.seekTo(target.coerceAtLeast(0L))
            drift < -HOLD_AHEAD_MS -> exoPlayer.playWhenReady = false
            else -> {
                exoPlayer.playWhenReady = true
                val nudge = if (kotlin.math.abs(drift) < IN_STEP_MS) 1f else 1f + (drift / 4_000f).coerceIn(-MAX_NUDGE, MAX_NUDGE)
                val speed = songSpeed * nudge
                if (kotlin.math.abs(exoPlayer.playbackParameters.speed - speed) > 0.005f) exoPlayer.setPlaybackSpeed(speed)
            }
        }
    }

    internal fun retryVideo() {
        val stream = loadingVideoStream ?: return
        videoReady = false
        videoFailed = false
        videoLoading = true
        exoPlayer.setMediaItem(
            MediaItem.Builder()
                .setUri(stream.url.trim())
                .setMimeType(stream.mimeType)
                .setCustomCacheKey("exhale-video-picture:${stream.videoId}")
                .build(),
            exoPlayer.currentPosition.coerceAtLeast(0L),
        )
        exoPlayer.prepare()
    }

    private fun mediaItem(mediaId: String, url: String): MediaItem {
        val normalized = url.trim()
        return MediaItem.Builder()
            .setUri(normalized)
            .setMimeType(canvasMimeType(normalized, primary, fallback))
            // Same key DownloadUtil pre-caches canvas loops under.
            .setCustomCacheKey("$mediaId#canvas")
            .build()
    }

    /** A still of whatever frame is on screen now, for the song showing; see [capturePoster]. */
    internal fun captureCurrentPoster(): Bitmap? =
        androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { capturePoster(frameMediaId) }

    /** A still of the frame on screen, <= 720px, or null when no video is showing. */
    internal fun capturePoster(mediaId: String?): Bitmap? {
        if (mediaId == null || frameMediaId != mediaId || fade.value < 0.99f) return null
        val view = boundTexture?.takeIf { it.isAvailable && it === surfaceWithFrame } ?: return null
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) return null
        val scale = minOf(1f, POSTER_MAX_PX / maxOf(w, h))
        return runCatching {
            view.getBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
        }.getOrNull()
    }
}

private const val VIDEO_FADE_IN_MS = 750

// Music video sync, from Exhale master's MusicVideoSurface.
/** Drift the picture is left with: below this it plays at the song's speed. */
private const val IN_STEP_MS = 60L
/** Drift past which the picture seeks instead of catching up. */
private const val RESEEK_MS = 1_500L
/** The most the picture is sped up or slowed to close a drift, as a fraction of the song's speed. */
private const val MAX_NUDGE = 0.08f
/** Ahead of the song by more than this, the picture holds still until the song catches it up. */
private const val HOLD_AHEAD_MS = 200L
/** How far past the song a seek lands, so the picture is waiting when the song arrives. */
private const val CATCH_UP_LEAD_MS = 900L
private const val VIDEO_FADE_OUT_MAX_MS = 1_400
private const val POSTER_MAX_PX = 720f

/**
 * V2's single canvas decoder. [isPlaying] should already fold in "sheet not collapsed";
 * [trackFadeMillis] is the ambient transition length (the DJ crossfade while one runs).
 */
@Composable
fun rememberCanvasVideoController(
    mediaMetadata: MediaMetadata?,
    isPlaying: Boolean,
    trackFadeMillis: Int,
    videoStream: com.ozyern.exhale.utils.YTPlayerUtils.VideoStream? = null,
    videoStartPositionMs: Long = 0L,
): CanvasVideoController {
    val context = LocalContext.current
    val mediaSourceFactory = rememberCanvasMediaSourceFactory()
    val scope = rememberCoroutineScope()
    val controller = remember {
        val player = ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            // Exhale master's music-video buffering: start on half a second of picture (the song is
            // already playing; the video only has to join it), and after a stall wait for two
            // seconds rather than one, which ran straight into the next stall on a slow connection.
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(8_000, 30_000, 500, 2_000)
                    .setTargetBufferBytes(24 * 1024 * 1024)
                    .build(),
            )
            .build()
            .apply {
                trackSelectionParameters = trackSelectionParameters
                    .buildUpon()
                    .setMaxVideoFrameRate(30)
                    .setMaxVideoBitrate(2_500_000)
                    .build()
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    false,
                )
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = false
            }
        CanvasVideoController(player, scope)
    }
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() = controller.onFirstFrame()
            override fun onVideoSizeChanged(videoSize: VideoSize) = controller.onVideoSize(videoSize)
            override fun onPlayerError(error: PlaybackException) = controller.onError()
        }
        controller.exoPlayer.addListener(listener)
        CanvasPosterSource.controller = controller
        onDispose {
            if (CanvasPosterSource.controller === controller) CanvasPosterSource.controller = null
            controller.exoPlayer.removeListener(listener)
            controller.exoPlayer.release()
        }
    }

    // Decorative: never decode with the app in the background.
    val lifecycleOwner = LocalLifecycleOwner.current
    var inForeground by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> inForeground = true
                Lifecycle.Event.ON_STOP -> inForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val shouldPlay = isPlaying && inForeground
    LaunchedEffect(shouldPlay) { controller.exoPlayer.playWhenReady = shouldPlay }

    val enableCanvas by rememberPreference(CanvasThumbnailAnimationKey, defaultValue = true)
    val (canvasSource) = rememberEnumPreference(CanvasSourceKey, defaultValue = CanvasSource.AUTO)
    val mediaId = mediaMetadata?.id
    val latestMetadata by rememberUpdatedState(mediaMetadata)
    // produceState keeps its previous value while keys change, so tag each result with its track ID.
    val fetched by produceState<Pair<String?, CanvasArtwork?>?>(null, mediaId, canvasSource, enableCanvas) {
        val metadata = latestMetadata
        value = mediaId to if (!enableCanvas || metadata == null) null else fetchCanvasArtwork(context, metadata, canvasSource)
    }
    val artwork = fetched?.takeIf { it.first == mediaId }?.second
    val fadeOut = trackFadeMillis.coerceAtMost(VIDEO_FADE_OUT_MAX_MS)
    val primary = artwork?.preferredAnimationUrl?.takeIf { it.isNotBlank() }
    val fallback = artwork?.animated?.takeIf { it.isNotBlank() }
    LaunchedEffect(mediaId, primary, fallback, videoStream) {
        if (videoStream != null) controller.loadVideo(videoStream, videoStartPositionMs, fadeOut)
        else controller.load(mediaId, primary, fallback, fadeOut)
    }
    return controller
}

/**
 * A surface showing [controller]'s video. Crop-fills its bounds (the poster the morph
 * captures is drawn the same way), and dissolves in on its own first frame.
 */
@Composable
fun CanvasVideoSurface(
    controller: CanvasVideoController?,
    modifier: Modifier = Modifier,
    crop: Boolean = true,
    onFrame: (() -> Unit)? = null,
    /** Which surface gets the picture when several are up: full screen 2, the open player 1, the dock 0. */
    priority: Int = LocalCanvasSurfacePriority.current,
    /**
     * Shows a still of the current frame instead of the live picture. Set while the cover flies
     * between the player and a page header: a TextureView cannot travel with a shared-element
     * flight, so the picture stood still or showed another page's frame until it landed.
     */
    stillOnly: Boolean = false,
) {
    if (controller == null) return
    val token = remember { Any() }
    // Captured when the flight starts, while the page it leaves still holds the picture, and kept
    // on screen until this surface has a frame of its own, so the picture never drops to the art.
    val posterHolder = remember { arrayOfNulls<androidx.compose.ui.graphics.ImageBitmap>(1) }
    remember(stillOnly) {
        if (stillOnly) controller.captureCurrentPoster()?.let { posterHolder[0] = it.asImageBitmap() }
    }
    var texture by remember { mutableStateOf<TextureView?>(null) }
    val surfaceAlpha = remember { Animatable(0f) }
    val hasFrame = texture != null && controller.surfaceWithFrame === texture
    LaunchedEffect(hasFrame) {
        // Only ever dissolves IN: a surface that loses the output keeps its last frame
        // (TextureView retains it), and loop-level fades belong to controller.fade.
        // Over a still of the same picture there is nothing to dissolve from.
        if (hasFrame) {
            if (posterHolder[0] != null) surfaceAlpha.snapTo(1f)
            else surfaceAlpha.animateTo(1f, tween(SURFACE_FADE_IN_MS, easing = SeamlessEasing))
        }
    }
    DisposableEffect(token) { onDispose { controller.detach(token) } }
    // Re-ranked in place when the sheet opens or closes, so the picture moves without a rebind.
    LaunchedEffect(priority, texture) { texture?.let { controller.attach(token, it, priority) } }
    val aspect = controller.videoAspect
    val poster = posterHolder[0]
    androidx.compose.foundation.layout.Box(modifier) {
    if (poster != null && (stillOnly || !hasFrame)) {
        androidx.compose.foundation.Image(
            bitmap = poster,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = androidx.compose.ui.Modifier
                .matchParentSize()
                .graphicsLayer { alpha = controller.fade.value },
        )
    }
    AndroidView(
        factory = { viewContext ->
            FrameLayout(viewContext).apply {
                clipChildren = true
                clipToPadding = true
                addView(AspectRatioFrameLayout(viewContext).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    resizeMode = if (crop) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    val view = com.ozyern.exhale.artistvideo.VideoFrameTextureView(viewContext).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    }
                    view.onFrame = {
                        controller.onSurfaceFrame(view)
                        onFrame?.invoke()
                    }
                    addView(view)
                    texture = view
                    controller.attach(token, view, priority)
                }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
            }
        },
        update = {
            val frame = it.getChildAt(0) as AspectRatioFrameLayout
            frame.setAspectRatio(aspect)
            frame.resizeMode = if (crop) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            val frameView = frame.getChildAt(0) as? com.ozyern.exhale.artistvideo.VideoFrameTextureView
            frameView?.let { view ->
                view.onFrame = {
                    controller.onSurfaceFrame(view)
                    onFrame?.invoke()
                }
            }
        },
        modifier = androidx.compose.ui.Modifier.matchParentSize().graphicsLayer {
            clip = true
            alpha = if (stillOnly) 0f else controller.fade.value * surfaceAlpha.value
        },
    )
    }
}

private const val SURFACE_FADE_IN_MS = 420

/**
 * The music video over the dock's cover while that song's video is on (Exhale master's docked
 * video): the same warm decoder as the player, so closing the player hands the picture straight
 * over instead of starting it again.
 */
@Composable
internal fun DockVideoOverArtwork(mediaId: String?, modifier: Modifier = Modifier) {
    if (mediaId == null || CanvasPosterSource.dockedVideoFor != mediaId) return
    val controller = CanvasPosterSource.controller ?: return
    CanvasVideoSurface(controller, modifier, crop = true, priority = 0)
}

/** The rank of the video surfaces drawn below: see [CanvasVideoController.attach]. */
val LocalCanvasSurfacePriority = androidx.compose.runtime.compositionLocalOf { 1 }

private suspend fun fetchCanvasArtwork(context: Context, metadata: MediaMetadata, canvasSource: CanvasSource): CanvasArtwork? {
    // Every provider below matches on title and artist alone, so a live take, a medley or a remix
    // found the studio song and its motion cover played over the performance's own artwork
    // ("Espresso / Bed Chem (Live)" turned into the Short n' Sweet cover). Those keep their art.
    if (isOtherRecording(metadata.title)) return null
    val cacheKey = "${metadata.id}:${canvasSource.name}"
    CanvasArtworkPlaybackCache.get(cacheKey)?.let { return it }
    val countryCode = Locale.getDefault().country
    val storefront = if (countryCode.length == 2) countryCode.lowercase(Locale.ROOT) else "us"
    val fetched = withContext(Dispatchers.IO) {
        runCatching {
            val songTitle = metadata.title
            val artistName = metadata.artists.firstOrNull()?.name ?: ""
            val albumName = metadata.album?.title ?: ""
            when (canvasSource) {
                CanvasSource.AUTO ->
                    SpotifyCanvasLookup.getBySongArtist(context, songTitle, artistName)
                        ?: AppleMusicCanvasProvider.getBySongArtist(songTitle, artistName, albumName, storefront)
                        ?.takeIf { !it.animated.isNullOrBlank() }
                        ?: TidalCanvasProvider.getBySongArtist(songTitle, artistName, albumName)
                            ?.takeIf { !it.animated.isNullOrBlank() }
                        ?: ExhaleCanvasProvider.getBySongArtist(songTitle, artistName)
                            ?.takeIf { !it.animated.isNullOrBlank() }
                CanvasSource.APPLE_MUSIC ->
                    AppleMusicCanvasProvider.getBySongArtist(songTitle, artistName, albumName, storefront)
                        ?.takeIf { !it.animated.isNullOrBlank() }
                CanvasSource.EXHALE ->
                    ExhaleCanvasProvider.getBySongArtist(songTitle, artistName)
                        ?.takeIf { !it.animated.isNullOrBlank() }
                CanvasSource.TIDAL ->
                    TidalCanvasProvider.getBySongArtist(songTitle, artistName, albumName)
                        ?.takeIf { !it.animated.isNullOrBlank() }
                CanvasSource.SPOTIFY ->
                    SpotifyCanvasLookup.getBySongArtist(context, songTitle, artistName)
            }
        }.getOrNull()
    }
    if (fetched != null) CanvasArtworkPlaybackCache.put(cacheKey, fetched)
    return fetched
}

/**
 * A recording that is not the studio song its title names: the tag after the name ("(Live)",
 * "- Acoustic", "[Sped Up]") or two songs run together with a spaced slash (a medley). Read as a
 * tag, not a word anywhere in the title, so "Live Forever" stays an ordinary song.
 */
private val otherRecordingTag = Regex(
    """(?i)[(\[|\-–—]\s*[^)\]|]*\b(live|medley|acoustic|unplugged|remix|mashup|session|tour|concert|sped\s*up|slowed|performance)\b""",
)
private val medleyJoin = Regex("""\s/|/\s""")

internal fun isOtherRecording(title: String): Boolean =
    otherRecordingTag.containsMatchIn(title) || medleyJoin.containsMatchIn(title)
