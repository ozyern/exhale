/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.toBitmap
import com.ozyern.exhale.desktop.data.Graphics
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.desktop.ui.LocalWindowAway
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas as SkCanvas
import org.jetbrains.skia.Color4f
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Shader
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Player background "Artwork": the cover itself fills the window, rather than a tile over its colours. */
internal fun Settings.fullBleedCover(): Boolean = playerBackground == "ARTWORK" && !vinylPlayer()

/**
 * A cover made as wide as any window: itself in the middle, mirrored out to either side, the mirror going
 * softer the further it runs. Worked out once per song off the UI thread — on screen it is one picture
 * being drawn, however heavy the blur in it.
 */
internal class CoverPlate(private val wideBitmap: Bitmap, private val softBitmap: Bitmap, val luma: Float) {
    val wide: ImageBitmap = wideBitmap.asComposeImageBitmap()
    /** The same picture with nothing left but its light, for the panel side and the lyrics stage. */
    val soft: ImageBitmap = softBitmap.asComposeImageBitmap()

    private var holders = 0
    private var retired = false
    private var closed = false

    /** Taken by every screen showing it, so a plate the cache lets go of stays alive until nothing draws it. */
    fun hold() = synchronized(this) { holders++ }

    fun letGo() {
        val last = synchronized(this) { --holders == 0 && retired }
        if (last) CoverPlates.retireLater(this)
    }

    /** Out of the cache: freed once no screen holds it. */
    fun retire() {
        val free = synchronized(this) {
            retired = true
            holders == 0
        }
        if (free) CoverPlates.retireLater(this)
    }

    fun closeIfFree() {
        synchronized(this) {
            if (closed || holders > 0) return
            closed = true
        }
        wideBitmap.close()
        softBitmap.close()
    }
}

internal object CoverPlates {
    private const val Side = 1080
    private const val Kept = 3
    private val retirement = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Native pixels, some 14 MB a plate, so they are freed as they leave rather than left to the collector.
    private val cache = object : LinkedHashMap<String, CoverPlate>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CoverPlate>): Boolean {
            if (size <= Kept) return false
            eldest.value.retire()
            return true
        }
    }

    /** A frame already recorded may still read the pixels, so they are freed a little after the last holder goes. */
    fun retireLater(plate: CoverPlate) {
        retirement.launch {
            delay(4_000)
            runCatching { plate.closeIfFree() }
        }
    }

    private fun keep(key: String, plate: CoverPlate) {
        val replaced = synchronized(cache) { cache.put(key, plate) }
        if (replaced != null && replaced !== plate) replaced.retire()
    }

    fun cached(url: String): CoverPlate? = synchronized(cache) { cache[url] }

    private val underWay = HashMap<String, Deferred<CoverPlate?>>()

    /** The plate for [url]; asked for twice at once, as by the flight and the player it lands in, it is made once. */
    suspend fun load(url: String): CoverPlate? {
        cached(url)?.let { return it }
        return synchronized(underWay) {
            underWay.getOrPut(url) {
                retirement.async { make(url) }.also { work -> work.invokeOnCompletion { synchronized(underWay) { underWay.remove(url, work) } } }
            }
        }.await()
    }

    /** The largest copy of [url]'s picture already decoded for something else: the row it was played from, or the dock. */
    fun inMemory(url: String): MemoryCache.Key? {
        val cache = SingletonImageLoader.get(PlatformContext.INSTANCE).memoryCache ?: return null
        val same = url.resizedThumbnail(1)
        return cache.keys.filter { it.key.resizedThumbnail(1) == same }.maxByOrNull { key -> cache[key]?.image?.let { it.width * it.height } ?: 0 }
    }

    @Volatile
    private var lastStandIn: Pair<String, CoverPlate>? = null

    /** Something to show for [url] at once, while its plate is still to come: the cover as it stands elsewhere, or a bare one. */
    suspend fun standIn(url: String): CoverPlate {
        lastStandIn?.takeIf { it.first == url }?.let { return it.second }
        return withContext(Dispatchers.Default) {
            runCatching {
                val found = inMemory(url)?.let { SingletonImageLoader.get(PlatformContext.INSTANCE).memoryCache?.get(it) } ?: return@runCatching null
                small(Image.makeFromBitmap(found.image.toBitmap())).also { lastStandIn = url to it }
            }.getOrNull() ?: blank
        }
    }

    private val blank by lazy {
        val (grey, canvas) = canvasOf(16, 16)
        canvas.clear(0xFF1C1C20.toInt())
        canvas.close()
        small(Image.makeFromBitmap(grey.setImmutable()))
    }

    private fun small(cover: Image): CoverPlate = try {
        build(cover, Side / 3)
    } finally {
        cover.close()
    }

    private suspend fun make(url: String): CoverPlate? =
        withContext(Dispatchers.IO) {
            runCatching {
                val context = PlatformContext.INSTANCE
                val request = ImageRequest.Builder(context).data(url.resizedThumbnail(1200)).build()
                val loaded = SingletonImageLoader.get(context).execute(request).image ?: return@runCatching null
                val cover = Image.makeFromBitmap(loaded.toBitmap())
                try {
                    build(cover)
                } finally {
                    cover.close()
                }
            }.getOrNull()?.also { keep(url, it) }
        }

    /** A plate from a moving cover's own [frame], copied before the next one takes its place. */
    suspend fun fromFrame(key: String, frame: Image): CoverPlate? {
        cached(key)?.let { return it }
        val (copy, canvas) = canvasOf(frame.width, frame.height)
        canvas.drawImage(frame, 0f, 0f)
        canvas.close()
        return withContext(Dispatchers.Default) {
            runCatching {
                val cover = Image.makeFromBitmap(copy.setImmutable())
                try {
                    build(cover)
                } finally {
                    cover.close()
                    copy.close()
                }
            }.getOrNull()?.also { keep(key, it) }
        }
    }

    fun canvasOf(width: Int, height: Int): Pair<Bitmap, SkCanvas> {
        val bitmap = Bitmap().apply { allocPixels(ImageInfo.makeN32(width, height, ColorAlphaType.PREMUL)) }
        return bitmap to SkCanvas(bitmap)
    }

    /** The cover and its two mirrors at [side] pixels high, blurred by [sigma]. */
    private fun mirrored(cover: Image, side: Int, sigma: Float): Image {
        val s = side.toFloat()
        val (flat, canvas) = canvasOf(side * 3, side)
        // Short of the very edge: video and some covers end in a darker line, which a mirror would double.
        val crop = minOf(cover.width, cover.height) * 0.988f
        val src = Rect.makeXYWH((cover.width - crop) / 2f, (cover.height - crop) / 2f, crop, crop)
        for (tile in 0..2) {
            canvas.save()
            canvas.translate(tile * s, 0f)
            if (tile != 1) {
                canvas.translate(s, 0f)
                canvas.scale(-1f, 1f)
            }
            canvas.drawImageRect(cover, src, Rect.makeWH(s, s), SamplingMode.MITCHELL, null, true)
            canvas.restore()
        }
        val image = Image.makeFromBitmap(flat.setImmutable())
        canvas.close()
        if (sigma <= 0f) return image.also { flat.close() }
        val (soft, over) = canvasOf(side * 3, side)
        over.drawImage(image, 0f, 0f, Paint().apply { imageFilter = ImageFilter.makeBlur(sigma, sigma, FilterTileMode.CLAMP) })
        over.close()
        image.close()
        flat.close()
        return Image.makeFromBitmap(soft.setImmutable()).also { soft.close() }
    }

    private fun build(cover: Image, side: Int = Side): CoverPlate {
        val (out, canvas) = canvasOf(side * 3, side)
        val whole = Rect.makeWH(side * 3f, side.toFloat())
        mirrored(cover, side, 0f).let { sharp ->
            canvas.drawImage(sharp, 0f, 0f)
            sharp.close()
        }
        // How far past the cover's edge each weight of blur comes in, in covers: light at the seam, heavy
        // a third of a cover out. Each is blurred small and drawn up, which a blur forgives.
        for ((divide, sigma, from) in listOf(Triple(2, 3.5f, -0.05f), Triple(4, 5f, 0.03f), Triple(8, 7f, 0.13f))) {
            val to = from + if (divide == 8) 0.24f else 0.12f
            val soft = mirrored(cover, side / divide, sigma * side / Side)
            canvas.saveLayer(whole, null)
            canvas.drawImageRect(soft, Rect.makeWH(soft.width.toFloat(), soft.height.toFloat()), whole, SamplingMode.LINEAR, null, true)
            val clear = Color4f(0f, 0f, 0f, 0f)
            val solid = Color4f(0f, 0f, 0f, 1f)
            val mask = Shader.makeLinearGradient(
                0f, 0f, whole.width, 0f,
                Gradient(
                    Gradient.Colors(
                        arrayOf(solid, solid, clear, clear, solid, solid),
                        floatArrayOf(0f, (1f - to) / 3f, (1f - from) / 3f, (2f + from) / 3f, (2f + to) / 3f, 1f),
                        FilterTileMode.CLAMP,
                    ),
                ),
            )
            canvas.drawRect(whole, Paint().apply { shader = mask; blendMode = org.jetbrains.skia.BlendMode.DST_IN })
            canvas.restore()
            soft.close()
        }
        canvas.close()

        val glow = mirrored(cover, side / 12, 6.5f * side / Side)
        val (soft, over) = canvasOf(glow.width, glow.height)
        over.drawImage(glow, 0f, 0f)
        over.close()
        glow.close()
        // How bright the cover is: white type over a pale one needs more held back behind it.
        var light = 0f
        var count = 0
        val step = (side / 180).coerceAtLeast(1)
        for (y in 0 until soft.height step step) for (x in soft.width / 3 until soft.width * 2 / 3 step step) {
            val c = soft.getColor(x, y)
            light += ((c shr 16 and 0xFF) * 0.299f + (c shr 8 and 0xFF) * 0.587f + (c and 0xFF) * 0.114f) / 255f
            count++
        }
        return CoverPlate(out.setImmutable(), soft.setImmutable(), light / count.coerceAtLeast(1))
    }
}

/** The plate on show and the one it is taking over from. */
@Stable
internal class CoverPlateState {
    private var shown by mutableStateOf<CoverPlate?>(null)
    private var leaving by mutableStateOf<CoverPlate?>(null)

    var current: CoverPlate?
        get() = shown
        set(value) {
            val old = shown
            if (old === value) return
            value?.hold()
            shown = value
            old?.letGo()
        }

    var previous: CoverPlate?
        get() = leaving
        set(value) {
            val old = leaving
            if (old === value) return
            value?.hold()
            leaving = value
            old?.letGo()
        }

    /** Lets go of whatever it shows, for a screen that is leaving for good. */
    fun clear() {
        previous = null
        current = null
    }
    val blend = Animatable(1f)
    val luma: Float
        get() {
            val now = current?.luma ?: return 0f
            val before = previous?.luma ?: now
            return before + (now - before) * blend.value
        }

    /** How long the change under way takes, or 0 for a plain fade: the same song's cover from another source. */
    private var melting = 0

    /** [plate] at once, with nothing before it. */
    suspend fun put(plate: CoverPlate?) {
        previous = null
        current = plate
        blend.snapTo(1f)
    }

    suspend fun show(plate: CoverPlate, millis: Int = 0, fade: Int = 700) {
        if (plate === current) return
        previous = current
        current = plate
        melting = if (Graphics.lite) 0 else millis
        blend.snapTo(if (previous == null) 1f else 0f)
        blend.animateTo(1f, if (melting > 0) tween(melting, easing = { it }) else tween(fade))
        previous = null
    }

    /** The plate, or the two of them on the way from one to the next, by the picture [of] each. */
    fun draw(scope: DrawScope, shift: Float, zoom: Float = 1f, rise: Float = 0f, of: (CoverPlate) -> ImageBitmap) = with(scope) {
        val now = current ?: return@with
        val before = previous
        if (before != null && melting > 0) {
            CoverMelt.draw(this, laid(of(before), shift, zoom, rise), laid(of(now), shift, zoom, rise), blend.value, melting, before.hashCode() * 31 + now.hashCode())
            return@with
        }
        before?.let { drawPlate(of(it), shift, zoom = zoom, rise = rise) }
        drawPlate(of(now), shift, blend.value, zoom, rise)
    }
}

@Composable
internal fun rememberCoverPlate(url: String, songId: String, enabled: Boolean, hurry: Boolean): CoverPlateState {
    val state = remember { CoverPlateState() }
    DisposableEffect(state) { onDispose { state.clear() } }
    val mixing = LocalMixing.current
    val id by rememberUpdatedState(songId)
    val now by rememberUpdatedState(hurry)
    val reveal by rememberUpdatedState(LocalPlayerReveal.current)
    LaunchedEffect(url, enabled) {
        if (!enabled) return@LaunchedEffect
        // Out of sight, a cover is simply there: the player must not come in still changing from the last one.
        suspend fun change(plate: CoverPlate, millis: Int) = if (reveal() <= 0.01f) state.put(plate) else state.show(plate, millis)
        // Put away, the player waits for the skipping to stop before it works on a cover nobody is looking at.
        if (!now && CoverPlates.cached(url) == null && state.current != null) {
            withTimeoutOrNull(1_200) { snapshotFlow { now }.first { it } }
        }
        val ready = CoverPlates.cached(url)
        if (ready != null) {
            change(ready, mixing.coverMillis(id, skip = 700))
            return@LaunchedEffect
        }
        val loading = async { CoverPlates.load(url) }
        // Asked for while its cover is still on the way, the player opens on what there is of it.
        if (reveal() <= 0.01f) {
            snapshotFlow { now }.first { it || loading.isCompleted }
            if (!loading.isCompleted) state.put(CoverPlates.standIn(url))
            loading.await()?.let { change(it, 0) }
        } else {
            loading.await()?.let { change(it, mixing.coverMillis(id, skip = 700)) }
        }
    }
    return state
}

/** Draws [image] one window high and centred, moved by [shift]; its last column carries on where it ends. */
internal fun DrawScope.drawPlate(image: ImageBitmap, shift: Float, alpha: Float = 1f, zoom: Float = 1f, rise: Float = 0f) {
    val h = size.height * zoom
    val w = h * image.width / image.height
    val left = ((size.width - w) / 2f + shift).roundToInt()
    val top = ((size.height - h) / 2f + rise).roundToInt()
    val height = h.roundToInt()
    val right = left + w.roundToInt()
    drawImage(image, dstOffset = IntOffset(left, top), dstSize = IntSize(right - left, height), alpha = alpha, filterQuality = FilterQuality.Low)
    if (left > 0) {
        drawImage(image, srcSize = IntSize(1, image.height), dstOffset = IntOffset(0, top), dstSize = IntSize(left, height), alpha = alpha)
    }
    val gap = size.width.roundToInt() - right
    if (gap > 0) {
        drawImage(image, srcOffset = IntOffset(image.width - 1, 0), srcSize = IntSize(1, image.height), dstOffset = IntOffset(right, top), dstSize = IntSize(gap, height), alpha = alpha)
    }
}

/** [image] as [drawPlate] lays it, for a shader to read. */
private fun DrawScope.laid(image: ImageBitmap, shift: Float, zoom: Float, rise: Float): Shader {
    val scale = size.height * zoom / image.height
    val left = (size.width - image.width * scale) / 2f + shift
    val top = (size.height - image.height * scale) / 2f + rise
    return image.asSkiaBitmap().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR, Matrix33(scale, 0f, left, 0f, scale, top, 0f, 0f, 1f))
}

/**
 * [image] as [drawPlate] has it, melting away downwards and gone by [until] of the height. One shader does
 * both, so there is no window-sized layer to fill and mask on every frame.
 */
internal fun DrawScope.drawPlateMelting(image: ImageBitmap, shift: Float, alpha: Float, zoom: Float, rise: Float, until: Float) {
    val scale = size.height * zoom / image.height
    val left = (size.width - image.width * scale) / 2f + shift
    val top = (size.height - image.height * scale) / 2f + rise
    val end = size.height * until
    val ink = Color4f(0f, 0f, 0f, alpha.coerceIn(0f, 1f))
    val mask = Shader.makeLinearGradient(0f, 0f, 0f, end, Gradient(Gradient.Colors(arrayOf(ink, ink, Color4f(0f, 0f, 0f, 0f)), floatArrayOf(0f, 0.55f, 1f), FilterTileMode.CLAMP)))
    val cover = image.asSkiaBitmap().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR, Matrix33(scale, 0f, left, 0f, scale, top, 0f, 0f, 1f))
    val paint = Paint().apply { shader = Shader.makeBlend(org.jetbrains.skia.BlendMode.DST_IN, cover, mask) }
    drawIntoCanvas { it.skiaCanvas.drawRect(Rect.makeWH(size.width, end), paint) }
    paint.close()
}

/**
 * A moving cover laid out as a [CoverPlate] is: itself in the middle, mirrors to either side going softer as
 * they go. Live, so a cover that changes colour takes its surroundings with it. The soft part is worked out
 * small, once for each frame of the video, however many times the window draws that frame.
 */
private class LiveMirrors {
    private var of: Image? = null
    private var soft: Image? = null

    private fun soften(frame: Image): Image {
        soft?.let { if (of === frame) return it }
        val (bitmap, canvas) = CoverPlates.canvasOf(Small * 3, Small)
        val blur = Paint().apply { imageFilter = ImageFilter.makeBlur(Small * 0.035f, Small * 0.035f, FilterTileMode.CLAMP) }
        canvas.saveLayer(null, blur)
        tiles(canvas, frame, 0f, Small.toFloat())
        canvas.restore()
        canvas.close()
        blur.close()
        val made = Image.makeFromBitmap(bitmap.setImmutable())
        bitmap.close()
        soft?.close()
        of = frame
        soft = made
        return made
    }

    /** [frame] at [left], [side] across, and its mirrors beside it; short of the frame's very edge, as the plates are. */
    private fun tiles(canvas: SkCanvas, frame: Image, left: Float, side: Float, only: ClosedFloatingPointRange<Float>? = null) {
        val edge = frame.width * 0.006f
        val src = Rect.makeLTRB(edge, edge, frame.width - edge, frame.height - edge)
        val middle = if (only == null) left + side else left
        for (tile in -1..1) {
            val x = middle + tile * side
            if (only != null && (x + side < only.start || x > only.endInclusive)) continue
            canvas.save()
            canvas.translate(x, 0f)
            if (tile != 0) {
                canvas.translate(side, 0f)
                canvas.scale(-1f, 1f)
            }
            canvas.drawImageRect(frame, src, Rect.makeWH(side, side), SamplingMode.LINEAR, null, true)
            canvas.restore()
        }
    }

    fun draw(scope: DrawScope, frame: Image, shift: Float) = with(scope) {
        val side = size.height
        val left = (size.width - side) / 2f + shift
        val small = soften(frame)
        val scale = side / Small
        val clear = Color4f(0f, 0f, 0f, 0f)
        val solid = Color4f(0f, 0f, 0f, 1f)
        val reach = 0.16f
        drawIntoCanvas { target ->
            val canvas = target.skiaCanvas
            tiles(canvas, frame, left, side, 0f..size.width)
            val from = left - reach * side
            val span = side * (1f + 2f * reach)
            val seam = (reach - 0.02f) / (1f + 2f * reach)
            val mask = Shader.makeLinearGradient(
                from, 0f, from + span, 0f,
                Gradient(Gradient.Colors(arrayOf(solid, clear, clear, solid), floatArrayOf(0f, seam, 1f - seam, 1f), FilterTileMode.CLAMP)),
            )
            val light = small.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR, Matrix33(scale, 0f, left - side, 0f, scale, 0f, 0f, 0f, 1f))
            Paint().use {
                it.shader = Shader.makeBlend(org.jetbrains.skia.BlendMode.DST_IN, light, mask)
                canvas.drawRect(Rect.makeWH(size.width, size.height), it)
            }
        }
    }

    private companion object {
        const val Small = 120
    }
}

/**
 * The cover as the player's whole background. [shift] slides it aside as a panel opens; [panel] brings the
 * soft, dark ground in behind that panel, from [panelFrom] of the width to the far edge (mirrored when the
 * panel opens on the left). [veil] puts that ground behind everything, for full-screen lyrics.
 */
@Composable
internal fun FullBleedCover(
    song: SongItem,
    plate: CoverPlateState,
    playing: Boolean,
    shift: () -> Dp,
    panel: () -> Float,
    panelFrom: () -> Float,
    panelLeft: Boolean,
    veil: () -> Float,
) {
    val settings = LocalSettings.current
    val active = LocalPlayerActive.current
    val drift = rememberSlowClock(active && playing && settings.animatedBackground && !settings.reducedMotion && !Graphics.lite) { panel() > 0.01f || veil() > 0.01f }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = maxHeight
        Canvas(Modifier.fillMaxSize()) {
            plate.draw(this, shift().toPx()) { it.wide }
        }
        if (settings.motionCovers && !com.ozyern.exhale.desktop.ui.Bench.off("motioncover")) {
            // Keyed on the song, so the next one starts from its still cover and fades its own in.
            key(song.id) {
                val scope = rememberCoroutineScope()
                // It is often drawn from another edition of the cover: what surrounds it has to come from it.
                val onStart: (Image) -> Unit = { frame -> scope.launch { CoverPlates.fromFrame("motion:${song.id}", frame)?.let { plate.show(it) } } }
                if (!Graphics.lite) {
                    val mirrors = remember { LiveMirrors() }
                    MotionCoverLayer(song, playing, Modifier.fillMaxSize(), onStart) { mirrors.draw(this, it, shift().toPx()) }
                } else {
                    MotionCoverLayer(
                        song,
                        playing,
                        Modifier
                            .align(Alignment.Center)
                            .requiredSize(side)
                            .graphicsLayer {
                                translationX = shift().toPx()
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            // Melts into the still plate's mirrors rather than ending at a line.
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    Brush.horizontalGradient(0f to Color.Transparent, 0.09f to Color.Black, 0.91f to Color.Black, 1f to Color.Transparent),
                                    blendMode = BlendMode.DstIn,
                                )
                            },
                        onStart,
                    )
                }
            }
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val over = panel()
            val all = veil()
            if (over <= 0.005f && all <= 0.005f) return@Canvas
            if (plate.current == null) return@Canvas
            val t = drift.floatValue
            val sway = shift().toPx() + sin(t * 0.23f) * size.width * 0.035f
            val rise = cos(t * 0.17f) * size.height * 0.03f
            val zoom = 1.14f + 0.04f * sin(t * 0.11f)
            plate.draw(this, sway, zoom, rise) { it.soft }
            drawRect(Color.Black.copy(alpha = (0.30f + 0.45f * plate.luma).coerceAtMost(0.72f)))
            val from = panelFrom()
            val strength = maxOf(over, all)
            val stops = arrayOf(
                0f to Color.Black.copy(alpha = all),
                from to Color.Black.copy(alpha = all),
                (from + 0.17f) to Color.Black.copy(alpha = strength),
                1f to Color.Black.copy(alpha = strength),
            )
            drawRect(
                if (panelLeft) Brush.horizontalGradient(*stops, startX = size.width, endX = 0f) else Brush.horizontalGradient(*stops),
                blendMode = BlendMode.DstIn,
            )
        }
        // Where type sits: the foot of the window for the controls, the head of it for the clock.
        Canvas(Modifier.fillMaxSize()) {
            val luma = plate.luma
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.06f + 0.42f * luma),
                    0.2f to Color.Black.copy(alpha = 0.10f * luma),
                    0.42f to Color.Black.copy(alpha = 0.10f * luma),
                    0.72f to Color.Black.copy(alpha = 0.26f + 0.34f * luma),
                    1f to Color.Black.copy(alpha = 0.50f + 0.22f * luma),
                ),
            )
        }
    }
}

/** Seconds, moved on thirty times a second while [running] and [wanted]: enough for a drift nobody sees step. */
@Composable
internal fun rememberSlowClock(running: Boolean, wanted: () -> Boolean): androidx.compose.runtime.FloatState {
    val clock = remember { mutableFloatStateOf(0f) }
    val window = LocalWindowAway.current
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = System.nanoTime()
        while (true) {
            window.awaitBack()
            delay(33)
            val now = System.nanoTime()
            if (wanted()) clock.floatValue += ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now
        }
    }
    return clock
}
