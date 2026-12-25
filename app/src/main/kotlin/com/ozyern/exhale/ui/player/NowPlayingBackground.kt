/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.player

import com.ozyern.exhale.ui.component.filmGrain
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.request.allowHardware
import coil3.toBitmap
import com.ozyern.exhale.ui.utils.resize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Top and bottom of the Now Playing gradient, ARGB. [vivid] and [second] are the colours that stand out
 * on the cover: a red title on a grey photo averages to grey, and it is the red that people see.
 */
data class NowPlayingGradient(val top: Int, val bottom: Int, val vivid: Int? = null, val second: Int? = null)

private val gradientCache = android.util.LruCache<String, NowPlayingGradient>(64)

/**
 * The design system Now Playing background: no blur, no mesh -- one vertical gradient from the artwork's
 * top-edge colour to its bottom-edge colour, the bottom pulled down toward black so the
 * transport reads (Resident Evil 2: sky teal over fire maroon; Flying Lotus: lit yellow over
 * olive). [hero]: the artwork itself fills the top of the screen and fades out at its foot, so
 * the gradient starts from the art's BOTTOM edge and the fade lands on its own colour.
 *
 * [pixels] is a small ARGB decode, [w] × [h].
 */
fun nowPlayingGradient(pixels: IntArray, w: Int, h: Int, hero: Boolean, vivid: Int? = null): NowPlayingGradient {
    require(w > 0 && h > 0 && w.toLong() * h <= pixels.size) { "Invalid artwork dimensions" }
    val band = (h * 0.15f).toInt().coerceAtLeast(1)
    val topEdge = cleanEdge(averageRows(pixels, w, 0, band), vivid)
    val bottomEdge = cleanEdge(averageRows(pixels, w, h - band, h), vivid)
    return if (hero) {
        // Carried on from the cover rather than sunk under it, as the reference design's player does: the ground
        // under the transport stays this cover's colour, only a little deeper.
        NowPlayingGradient(shade(bottomEdge, maxValue = 0.58f, scale = 0.95f), shade(bottomEdge, maxValue = 0.46f, scale = 0.80f))
    } else {
        // Keep the gradient dark enough for white controls to stay readable on pale covers.
        NowPlayingGradient(shade(topEdge, maxValue = 0.47f, scale = 0.80f), shade(bottomEdge, maxValue = 0.28f, scale = 0.50f))
    }
}

/** The strongest colour in [pixels] and the next one clearly apart from it, each null when there is none. */
internal fun vividColours(pixels: IntArray): Pair<Int?, Int?> {
    val weight = FloatArray(HUE_BINS)
    val red = FloatArray(HUE_BINS)
    val green = FloatArray(HUE_BINS)
    val blue = FloatArray(HUE_BINS)
    val hsv = FloatArray(3)
    for (argb in pixels) {
        android.graphics.Color.colorToHSV(argb, hsv)
        if (hsv[1] < 0.28f || hsv[2] < 0.18f) continue
        val bin = (hsv[0] / 360f * HUE_BINS).toInt().coerceIn(0, HUE_BINS - 1)
        val w = hsv[1] * hsv[1] * hsv[2]
        weight[bin] += w
        red[bin] += w * (argb shr 16 and 255)
        green[bin] += w * (argb shr 8 and 255)
        blue[bin] += w * (argb and 255)
    }
    fun colour(bin: Int) = android.graphics.Color.rgb(
        (red[bin] / weight[bin]).toInt(), (green[bin] / weight[bin]).toInt(), (blue[bin] / weight[bin]).toInt(),
    )
    val first = weight.indices.maxBy { weight[it] }
    if (weight[first] < pixels.size * VIVID_SHARE) return null to null
    val next = weight.indices.filter { bin ->
        val apart = kotlin.math.abs(bin - first).let { minOf(it, HUE_BINS - it) }
        apart >= 2 && weight[bin] >= weight[first] * 0.22f
    }.maxByOrNull { weight[it] }
    return colour(first) to next?.let(::colour)
}

/**
 * An edge that averages to a muddy mid tone (a greyed brown, olive or khaki) is what made dark
 * grounds read as dirty. It takes the cover's clean colour when there is one, at its own depth;
 * otherwise it drops to a neutral graphite, which reads as shadow rather than as dirt.
 */
internal fun cleanEdge(argb: Int, vivid: Int?): Int {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    val muddy = hsv[1] in 0.08f..0.42f && hsv[2] in 0.12f..0.78f && hsv[0] in 15f..75f
    if (!muddy) return argb
    if (vivid != null) {
        val clean = FloatArray(3)
        android.graphics.Color.colorToHSV(vivid, clean)
        val apart = kotlin.math.abs(clean[0] - hsv[0]).let { minOf(it, 360f - it) }
        // Close in hue, the cover's own colour is the edge without its grey; far, a lean towards it.
        val pull = if (apart < 40f) 0.8f else 0.45f
        hsv[0] = mixHue(hsv[0], clean[0], pull)
        hsv[1] = hsv[1] + (clean[1].coerceAtMost(0.8f) - hsv[1]) * pull
        return android.graphics.Color.HSVToColor(hsv)
    }
    hsv[1] *= 0.35f
    return android.graphics.Color.HSVToColor(hsv)
}

private fun mixHue(from: Float, to: Float, t: Float): Float {
    var d = to - from
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return (from + d * t + 360f) % 360f
}

private const val HUE_BINS = 18
/** A speck of colour is not the cover's colour. */
private const val VIVID_SHARE = 0.006f

private fun averageRows(pixels: IntArray, w: Int, from: Int, to: Int): Int {
    var r = 0L
    var g = 0L
    var b = 0L
    for (y in from until to) for (x in 0 until w) {
        val c = pixels[y * w + x]
        r += (c shr 16) and 0xFF
        g += (c shr 8) and 0xFF
        b += c and 0xFF
    }
    val n = ((to - from) * w).coerceAtLeast(1)
    return (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
}

/** Value scaled by [scale] and capped at [maxValue]; saturation nudged up so dark ends stay coloured. */
private fun shade(argb: Int, maxValue: Float, scale: Float): Int {
    val channels = intArrayOf((argb shr 16) and 255, (argb shr 8) and 255, argb and 255)
    val high = channels.max().toFloat()
    val low = channels.min().toFloat()
    val saturation = if (high == 0f) 0f else ((high - low) / high * 1.15f).coerceAtMost(1f)
    val value = (high * scale).coerceAtMost(maxValue * 255f)
    fun channel(index: Int): Int {
        val hueComponent = if (high == low) 0f else (channels[index] - low) / (high - low)
        return kotlin.math.round(value * (1f - saturation + saturation * hueComponent)).toInt().coerceIn(0, 255)
    }
    var red = channel(0)
    var green = channel(1)
    var blue = channel(2)
    fun linear(c: Int): Double {
        val normalized = c / 255.0
        return if (normalized <= 0.04045) normalized / 12.92
        else Math.pow((normalized + 0.055) / 1.055, 2.4)
    }
    // Preserve saturated reference colours; pale neutral artwork needs a slightly lower cap.
    while (0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue) > 0.183) {
        red = (red * 0.98f).toInt()
        green = (green * 0.98f).toInt()
        blue = (blue * 0.98f).toInt()
    }
    return (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
}

@Composable
internal fun rememberNowPlayingGradient(
    artworkUrl: String?,
    hero: Boolean,
    videoLook: CanvasVideoLook? = null,
): androidx.compose.runtime.State<NowPlayingGradient?> {
    val context = LocalContext.current
    val key = if (videoLook != null) {
        "video:${videoLook.mediaId}:${videoLook.liveFrameVersion}|$hero"
    } else artworkUrl?.let { "$it|$hero" }
    return produceState(key?.let { gradientCache.get(it) }, key) {
        if (key == null) {
            value = null
            return@produceState
        }
        // produceState retains its last value when its key changes. Check this
        // track's cache, rather than mistaking the previous gradient for a hit.
        gradientCache.get(key)?.let {
            value = it
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            val bitmap = videoLook?.representative ?: run {
                val request = coil3.request.ImageRequest.Builder(context)
                    .data(artworkUrl?.resize(120, 120))
                    .size(48)
                    .allowHardware(false)
                    .build()
                (coil3.SingletonImageLoader.get(context).execute(request) as? coil3.request.SuccessResult)
                    ?.image?.toBitmap() ?: return@withContext null
            }
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val (vivid, second) = vividColours(pixels)
            nowPlayingGradient(pixels, bitmap.width, bitmap.height, hero, vivid).copy(vivid = vivid, second = second)
                .also { gradientCache.put(key, it) }
        } ?: value
    }
}

@Composable
fun NowPlayingBackground(
    artworkUrl: String?,
    hero: Boolean,
    modifier: Modifier = Modifier,
    transitionMillis: Int = 800,
    videoLook: CanvasVideoLook? = null,
    /**
     * Whether Exhale's bled artwork may show. The player passes "fully open and not morphing", so
     * The open and close animations play over the app's own ground, untouched, and the bleed fades
     * in only once the player has settled.
     */
    bleedVisible: () -> Boolean = { true },
    /**
     * Exhale's live background under the bleed: the cover as a slowly moving field of its own
     * colours, drifting while the song plays (see FluidArtworkBackground). Off for the previews.
     */
    live: Boolean = true,
    /**
     * Lyrics or the queue on screen: the whole cover, blurred, fades in over the ground (360 ms),
     * since those pages have no hero for the mesh to carry on from.
     */
    pageShowing: () -> Boolean = { false },
    /**
     * Pure Black in a dark theme: the cover's colour melts into true #000000 across the controls,
     * with no grey fog left between them.
     */
    pureBlack: Boolean = false,
) {
    val gradient by rememberNowPlayingGradient(artworkUrl, hero, videoLook)
    val top = animateColorAsState(
        Color(gradient?.top ?: 0xFF2C2C2E.toInt()),
        tween(transitionMillis),
        label = "nowPlayingTop",
    )
    val bottom = animateColorAsState(
        if (pureBlack) Color.Black else Color(gradient?.bottom ?: 0xFF121214.toInt()),
        tween(transitionMillis),
        label = "nowPlayingBottom",
    )
    // Colours read in the draw phase: a track change redraws, never recomposes. The stops are
    // rebuilt only while the colours move.
    Box(
        modifier
            .drawWithCache {
                val brush = Brush.verticalGradient(
                    *easedStops(top.value, bottom.value, start = if (hero) 0.62f else 0.606f),
                )
                onDrawBehind { drawRect(brush) }
            },
    ) {
        val (liveSetting) = com.ozyern.exhale.utils.rememberPreference(com.ozyern.exhale.constants.PlayerLiveArtworkKey, true)
        // Master's live ground, under the hero as well as the square: the cover's colours moving
        // slowly, and the cover itself bled down the screen beneath the banner. An animated cover
        // keeps it too: its palette is sampled over the clip's first seconds, and dropping the
        // ground when that landed faded the bleed out a few seconds into every such song.
        val liveGround = live && liveSetting
        if (hero && videoLook == null && !liveGround) {
            // The cover's own colours, hung from where the hero stops: the screen carries on in the
            // colours the cover ends in.
            val mesh = rememberArtworkMesh(artworkUrl)
            ArtworkMeshBackdrop(
                mesh = mesh,
                seam = { heroSeamPx(size.width, size.height) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Folded away under the mini player nobody sees a ground move, yet every step of it would redraw the
        // whole window and the glass over it.
        val folded by remember { androidx.compose.runtime.derivedStateOf { PlayerMorph.progress < 0.01f } }
        if (liveGround) {
            val playing = com.ozyern.exhale.LocalPlayerConnection.current?.isPlaying
                ?.collectAsState()?.value ?: false
            // The little movement that shows through the bleed, as on Exhale master's player.
            com.ozyern.exhale.ui.component.FluidArtworkBackground(
                url = artworkUrl,
                brightness = 0.7f,
                paused = !playing || folded || PlayerMorph.active,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // No cover to take colours from: the theme's own painted ground stands in for it.
        if (artworkUrl == null && !folded) com.ozyern.exhale.ui.theme.LocalSignature.current?.ground?.invoke(
            com.ozyern.exhale.ui.ios.compat.AppTheme.colorScheme.background == Color.Black, Modifier.fillMaxSize(), 1f,
        )
        val showBleed by remember { androidx.compose.runtime.derivedStateOf(bleedVisible) }
        val bleedAlpha by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (showBleed) 1f else 0f,
            animationSpec = tween(if (showBleed) 650 else 180),
            label = "nowPlayingBleedIn",
        )
        if ((!hero || liveGround) && bleedAlpha > 0f) {
            androidx.compose.animation.Crossfade(
                targetState = artworkUrl,
                animationSpec = tween(transitionMillis),
                label = "nowPlayingBleed",
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = bleedAlpha }
                    // Exhale's grain, with the bleed: the ground reads as a photograph, and a slow
                    // dark fade no longer bands into steps.
                    .filmGrain(0.07f),
            ) { url ->
                // The square look has no full-width cover: the whole cover, blurred, is its ground.
                // The hero's bleed starts where its banner stops, so the cover never ends.
                if (url != null) {
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                        val heroFraction = if (hero && constraints.maxHeight > 0) {
                            heroSeamPx(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()) / constraints.maxHeight
                        } else {
                            1f
                        }
                        BleedingArtwork(url, heroFraction = heroFraction, hero = hero, live = live)
                    }
                }
            }
            // The bleed carries its own scrim. A second one here, over the hero, put the transport on
            // a near-black ground whatever the cover's colours were.
        }
        if (pureBlack) {
            // Over the bleed and the moving ground as well as the gradient: whatever lies under the
            // controls ends in #000000, eased from the cover's edge so there is no line where it starts.
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val cover = UnderArtStage.cover.takeIf { live && !it.isEmpty }
                val sideways = cover != null && UnderArtStage.sideBySide
                val length = if (sideways) size.width else size.height
                val seam = when {
                    cover == null -> if (hero) heroSeamPx(size.width, size.height) else size.height * 0.6f
                    sideways -> cover.right
                    else -> cover.bottom
                }
                val start = (seam / length).coerceIn(0f, 0.95f)
                val melt = easedStops(Color.Transparent, Color.Black, start, end = start + (1f - start) * 0.55f)
                drawRect(
                    if (sideways) Brush.horizontalGradient(*melt) else Brush.verticalGradient(*melt),
                )
            }
        }
        if (live) {
            UnderArtGlow(gradient = gradient, pureBlack = pureBlack)
        }
        val pageBlur = rememberFullArtworkBlur(artworkUrl)
        val showPageBlur by remember { androidx.compose.runtime.derivedStateOf(pageShowing) }
        val pageBlurAlpha by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (showPageBlur && pageBlur != null) 1f else 0f,
            animationSpec = tween(360, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            label = "nowPlayingPageBlur",
        )
        if (pageBlur != null && pageBlurAlpha > 0f) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                drawFullArtworkBlur(pageBlur, pageBlurAlpha)
            }
        }
    }
}

/**
 * Where the hero cover stops on a [width] × [height] player: the V2 hero is laid out
 * 524/393 of the width tall, flush with the top, short of the controls on a short screen.
 */
internal fun heroSeamPx(width: Float, height: Float): Float =
    minOf(width * 524f / 393f, height * 0.72f)

/**
 * Gradient stops holding [from] until [start], then easing into [to] by [end] on a smootherstep,
 * mixed in Oklab. Three linear stops met at a visible crease and greyed half-way between two hues;
 * this has no slope break to catch the eye and keeps the colour clean through the middle.
 */
internal fun easedStops(from: Color, to: Color, start: Float, end: Float = 1f): Array<Pair<Float, Color>> {
    val span = (end - start).coerceAtLeast(0.001f)
    return Array(EASED_STEPS + 2) { i ->
        when (i) {
            0 -> 0f to from
            EASED_STEPS + 1 -> 1f to to
            else -> {
                val t = (i - 1) / (EASED_STEPS - 1f)
                val eased = t * t * t * (t * (t * 6f - 15f) + 10f)
                (start + span * t).coerceIn(0f, 1f) to androidx.compose.ui.graphics.lerp(from, to, eased)
            }
        }
    }
}

private const val EASED_STEPS = 10


/** Decoded covers for the bleed, so reopening the player never waits on a decode. */
private val bleedCache = android.util.LruCache<String, Bleed>(8)

/** A decoded bleed: the softened cover, the colour its foot settles into, and how light its lower part is (0..1). */
private class Bleed(
    val image: androidx.compose.ui.graphics.ImageBitmap,
    val foot: Color,
    val deckLight: Float,
    /** What its right edge averages to, for the player with the cover beside the controls. */
    val side: Color,
)

/** How far down the screen the hero cover reaches before it dissolves into the ground. */
private const val HERO_FRACTION = 0.65f

/**
 * The cover, bled down the screen the way the lock screen does it (Exhale's player ground): drawn
 * where the hero cover sits, its last rows stretched to the foot, the whole blurred hard and its
 * colours lifted, settling into the one colour its foot averages to. Under the hero's own fade
 * this is the same picture softened, so the cover never ends: it melts into itself instead of
 * into a flat colour sampled from it.
 */
@Composable
private fun BleedingArtwork(url: String, heroFraction: Float, hero: Boolean = false, live: Boolean = false) {
    val context = LocalContext.current
    val decoded by produceState(bleedCache.get(url), url) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            val request = coil3.request.ImageRequest.Builder(context)
                .data(url.resize(226, 226))
                // Tiny on purpose: softened once here and stretched smoothly when drawn, so the
                // ground costs one plain image. A live blur layer under the dock-to-player morph
                // would be re-rendered on every frame of it.
                .size(BLEED_SIZE, BLEED_SIZE)
                .allowHardware(false)
                .build()
            runCatching {
                (coil3.SingletonImageLoader.get(context).execute(request) as? coil3.request.SuccessResult)
                    ?.image?.toBitmap()?.let { Bleed(softened(it).asImageBitmap(), footColour(it), lowerLight(it), sideColour(it)) }
            }.getOrNull()?.also { bleedCache.put(url, it) }
        }
    }
    val bleed = decoded ?: return
    val image = bleed.image
    val foot = bleed.foot
    val saturate = remember {
        androidx.compose.ui.graphics.ColorFilter.colorMatrix(
            androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(1.35f) },
        )
    }
    // Already decoded (the player reopened, the same song): there at once, so the open
    // animation carries the finished ground instead of fading it in behind itself.
    val appear = remember(url) { androidx.compose.animation.core.Animatable(if (bleedCache.get(url) != null) 1f else 0f) }
    LaunchedEffect(url) { appear.animateTo(1f, tween(500)) }
    androidx.compose.foundation.Canvas(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = appear.value * 0.92f
                clip = true
            },
    ) {
        val beside = UnderArtStage.cover.takeIf { live && UnderArtStage.dissolves && UnderArtStage.sideBySide && !it.isEmpty }
        if (beside != null) {
            drawBesideCover(bleed, seam = beside.right.coerceAtMost(size.width), saturate)
            return@Canvas
        }
        // Whole pixels: the reflection hangs from this row, and a fraction of one opened a line between them.
        val bannerH = (size.height * heroFraction).roundToInt().toFloat()
        val scale = maxOf(size.width / image.width, bannerH / image.height)
        val srcW = (size.width / scale).coerceAtMost(image.width.toFloat())
        val srcH = (bannerH / scale).coerceAtMost(image.height.toFloat())
        val srcX = ((image.width - srcW) / 2f).roundToInt()
        val srcY = ((image.height - srcH) / 2f).roundToInt()
        drawImage(
            image = image,
            srcOffset = IntOffset(srcX, srcY),
            srcSize = IntSize(srcW.roundToInt(), srcH.roundToInt()),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.roundToInt(), bannerH.roundToInt()),
            colorFilter = saturate,
            filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
        )
        // Below the banner the softened cover carries on as its own reflection: the row either side
        // of the join is the same row, so there is no edge where the banner stops, and nothing is
        // stretched into streaks the way extending its last rows was.
        val rest = (size.height - bannerH).roundToInt()
        if (rest > 0) {
            withTransform({ scale(1f, -1f, pivot = Offset(0f, bannerH)) }) {
                drawImage(
                    image = image,
                    srcOffset = IntOffset(srcX, srcY),
                    srcSize = IntSize(srcW.roundToInt(), srcH.roundToInt()),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(size.width.roundToInt(), bannerH.roundToInt()),
                    colorFilter = saturate,
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
                )
            }
            // A very short screen reaches past the reflection: the foot's colour holds the rest.
            if (size.height > bannerH * 2f) {
                drawRect(foot, topLeft = Offset(0f, bannerH * 2f), size = Size(size.width, size.height - bannerH * 2f))
            }
            // The stretched columns run together on the way down into the colour the cover's foot
            // averages to, so the ground under the transport is calm and still this cover's.
            drawRect(
                brush = Brush.verticalGradient(
                    0f to foot.copy(alpha = 0f),
                    0.55f to foot.copy(alpha = if (hero) 0.45f else 0.62f),
                    1f to foot.copy(alpha = if (hero) 0.65f else 0.86f),
                    startY = bannerH,
                    endY = size.height,
                ),
                topLeft = Offset(0f, bannerH),
                size = Size(size.width, size.height - bannerH),
            )
        }
        // Only as dark as the controls need: clear under the cover, deepening towards the transport.
        // The hero's ground keeps the cover's colour (the reference design's player): a lighter hand there.
        drawRect(if (hero) HeroScrim else SquareScrim)
        // A pale cover reflected under itself put white text on near-white. The lighter its lower
        // part, the deeper a shade from the cover's foot down to the transport, eased so it reads as
        // the light falling off rather than as a box behind the controls.
        val lift = smoothstep(0.28f, 0.85f, bleed.deckLight) * DECK_SHADE_MAX
        if (lift > 0f) {
            drawRect(
                Brush.verticalGradient(
                    *easedStops(Color.Transparent, Color.Black.copy(alpha = lift), start = 0f),
                    startY = bannerH * 0.82f,
                    endY = size.height,
                ),
            )
        }
    }
}

/**
 * The ground of the side-by-side player: the softened cover lies exactly under the cover, and past [seam], its
 * right edge, carries on as its own reflection into the colour that edge averages to. Every shade runs the way
 * the cover fades, so the ground only ever settles from the cover to the controls, with no darker band between.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBesideCover(bleed: Bleed, seam: Float, filter: androidx.compose.ui.graphics.ColorFilter) {
    val image = bleed.image
    val scale = maxOf(seam / image.width, size.height / image.height)
    val srcW = (seam / scale).coerceAtMost(image.width.toFloat())
    val srcH = (size.height / scale).coerceAtMost(image.height.toFloat())
    val from = IntOffset(((image.width - srcW) / 2f).roundToInt(), ((image.height - srcH) / 2f).roundToInt())
    val part = IntSize(srcW.roundToInt(), srcH.roundToInt())
    val to = IntSize(seam.roundToInt(), size.height.roundToInt())
    fun cover() = drawImage(
        image = image, srcOffset = from, srcSize = part, dstOffset = IntOffset.Zero, dstSize = to,
        colorFilter = filter, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
    )
    cover()
    // Stretched where the controls have more room than the cover, so it reaches the far edge.
    val stretch = ((size.width - seam) / seam).coerceAtLeast(1f)
    withTransform({ scale(-stretch, 1f, pivot = Offset(seam, 0f)) }) { cover() }
    // Settled by the join: softened, the shapes in the middle of the cover reach its edge, and would stand
    // there as a bar of their colour.
    drawRect(
        Brush.horizontalGradient(
            *easedStops(bleed.side.copy(alpha = 0f), bleed.side.copy(alpha = 0.86f), start = 0f),
            startX = seam * 0.3f,
            endX = seam * 0.96f,
        ),
    )
    val shade = 0.12f + smoothstep(0.28f, 0.85f, bleed.deckLight) * DECK_SHADE_MAX * 0.7f
    drawRect(
        Brush.horizontalGradient(
            *easedStops(Color.Transparent, Color.Black.copy(alpha = shade), start = 0f),
            startX = seam * 0.72f,
            endX = size.width,
        ),
    )
}

/**
 * The bleed's source size. Large enough that the bilinear stretch over a whole screen shows no
 * blocks or diamonds, small enough that the blur below costs a few milliseconds once per cover.
 */
private const val BLEED_SIZE = 96

/** Box radius and passes for the bleed: three passes approach a gaussian of about 5% of the cover. */
private const val BLEED_BLUR_RADIUS = 4
private const val BLEED_BLUR_PASSES = 3

private val SquareScrim = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.06f),
    0.45f to Color.Black.copy(alpha = 0.16f),
    0.75f to Color.Black.copy(alpha = 0.30f),
    1f to Color.Black.copy(alpha = 0.46f),
)

private val HeroScrim = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.02f),
    0.45f to Color.Black.copy(alpha = 0.08f),
    0.75f to Color.Black.copy(alpha = 0.16f),
    1f to Color.Black.copy(alpha = 0.24f),
)

/**
 * The played part of the player's bars: the cover's strongest colour into its next one, both lifted so they
 * read on the cover's own ground. A cover of one colour runs from a pale tint of it to the full colour,
 * and one with no colour stays white.
 */
internal fun coverBarGradient(cover: NowPlayingGradient): com.ozyern.exhale.ui.player.controls.BarGradient {
    val top = barHue(cover.vivid ?: cover.top)
    val bottom = barHue(cover.second ?: cover.vivid ?: cover.bottom)
    val main = top ?: bottom ?: return com.ozyern.exhale.ui.player.controls.BarGradient(Color.White, Color.White.copy(alpha = 0.78f))
    val other = bottom ?: main
    val apart = kotlin.math.abs(main[0] - other[0]).let { minOf(it, 360f - it) }
    val start = if (apart < BAR_HUES_APART) floatArrayOf(main[0], main[1] * 0.42f, 1f) else main
    return com.ozyern.exhale.ui.player.controls.BarGradient(
        Color(android.graphics.Color.HSVToColor(start)),
        Color(android.graphics.Color.HSVToColor(other)),
    )
}

private fun barHue(argb: Int): FloatArray? {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    if (hsv[1] < 0.12f) return null
    hsv[1] = (hsv[1] * 1.1f).coerceIn(0.58f, 0.84f)
    hsv[2] = 0.97f
    return hsv
}

private const val BAR_HUES_APART = 24f

/**
 * The cover's colour as a light tint for the player's quieter icons (volume, lyrics, output,
 * queue), as the reference design tints them: the hue kept, softened and lifted so it reads on the cover's
 * own ground. A colourless cover gives soft white.
 */
internal fun nowPlayingAccent(argb: Int): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    if (hsv[1] < 0.12f) return Color.White.copy(alpha = 0.78f)
    hsv[1] = hsv[1].coerceIn(0.32f, 0.52f)
    hsv[2] = 0.96f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * [bitmap] blurred by separable box passes: three of them approach a gaussian, so with the smooth
 * stretch at draw time the ground is soft all over with no blocky edges. Edges clamp, so the
 * cover's border colours run on rather than darkening.
 */
internal fun softened(
    bitmap: android.graphics.Bitmap,
    radius: Int = BLEED_BLUR_RADIUS,
    passes: Int = BLEED_BLUR_PASSES,
): android.graphics.Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    if (w < 3 || h < 3 || radius < 1) return bitmap
    var src = IntArray(w * h)
    bitmap.getPixels(src, 0, w, 0, 0, w, h)
    var dst = IntArray(w * h)
    val span = 2 * radius + 1
    repeat(passes) {
        // Horizontal, then vertical: each a running sum, so the cost doesn't grow with the radius.
        for (pass in 0..1) {
            val horizontal = pass == 0
            val lines = if (horizontal) h else w
            val length = if (horizontal) w else h
            for (line in 0 until lines) {
                fun at(i: Int): Int {
                    val c = i.coerceIn(0, length - 1)
                    return if (horizontal) src[line * w + c] else src[c * w + line]
                }
                var r = 0; var g = 0; var b = 0
                for (k in -radius..radius) {
                    val c = at(k)
                    r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
                }
                for (i in 0 until length) {
                    val out = (0xFF shl 24) or ((r / span) shl 16) or ((g / span) shl 8) or (b / span)
                    if (horizontal) dst[line * w + i] = out else dst[i * w + line] = out
                    val add = at(i + radius + 1)
                    val drop = at(i - radius)
                    r += ((add shr 16) and 0xFF) - ((drop shr 16) and 0xFF)
                    g += ((add shr 8) and 0xFF) - ((drop shr 8) and 0xFF)
                    b += (add and 0xFF) - (drop and 0xFF)
                }
            }
            val t = src; src = dst; dst = t
        }
    }
    return android.graphics.Bitmap.createBitmap(src, w, h, android.graphics.Bitmap.Config.ARGB_8888)
}

/** How light the lower third of [bitmap] is, as relative luminance: what ends up behind the controls. */
private fun lowerLight(bitmap: android.graphics.Bitmap): Float {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return 0f
    val rows = (h / 3).coerceAtLeast(1)
    val pixels = IntArray(w * rows)
    bitmap.getPixels(pixels, 0, w, 0, h - rows, w, rows)
    var sum = 0.0
    for (pixel in pixels) {
        sum += 0.2126 * linear((pixel shr 16) and 0xFF) + 0.7152 * linear((pixel shr 8) and 0xFF) + 0.0722 * linear(pixel and 0xFF)
    }
    return (sum / pixels.size).toFloat()
}

private fun linear(channel: Int): Double {
    val c = channel / 255.0
    return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
}

private fun smoothstep(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** The most the pale-cover shade darkens the foot of the screen. */
private const val DECK_SHADE_MAX = 0.42f

/** The colour the last rows of [bitmap] average to, a little richer: what the ground settles into. */
private fun footColour(bitmap: android.graphics.Bitmap): Color {
    val rows = (bitmap.height * 0.08f).toInt().coerceAtLeast(1)
    return edgeColour(bitmap, 0, bitmap.height - rows, bitmap.width, rows)
}

/** The same for its right edge. */
private fun sideColour(bitmap: android.graphics.Bitmap): Color {
    val columns = (bitmap.width * 0.08f).toInt().coerceAtLeast(1)
    return edgeColour(bitmap, bitmap.width - columns, 0, columns, bitmap.height)
}

private fun edgeColour(bitmap: android.graphics.Bitmap, x: Int, y: Int, w: Int, h: Int): Color {
    if (x < 0 || y < 0 || w <= 0 || h <= 0) return Color.Black
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, x, y, w, h)
    var r = 0L
    var g = 0L
    var b = 0L
    for (pixel in pixels) {
        r += (pixel shr 16) and 0xFF
        g += (pixel shr 8) and 0xFF
        b += pixel and 0xFF
    }
    val n = pixels.size.toFloat() * 255f
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(
        (r / n * 255f).toInt().coerceIn(0, 255),
        (g / n * 255f).toInt().coerceIn(0, 255),
        (b / n * 255f).toInt().coerceIn(0, 255),
        hsv,
    )
    hsv[1] = (hsv[1] * 1.35f).coerceAtMost(0.85f)
    hsv[2] = hsv[2].coerceIn(0.16f, 0.55f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}
