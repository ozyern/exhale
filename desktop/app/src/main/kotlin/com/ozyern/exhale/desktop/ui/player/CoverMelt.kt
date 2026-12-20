/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.toBitmap
import com.ozyern.exhale.desktop.data.LocalSettings
import com.ozyern.exhale.desktop.player.DesktopPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Shader
import kotlin.random.Random

/** The mix under way, for whatever on screen moves with it. */
internal val LocalMixing = staticCompositionLocalOf { NoMixing }
internal val NoMixing: StateFlow<DesktopPlayer.Mixing?> = MutableStateFlow(null)

/** How long a cover takes to become the next song's: as long as the songs overlap, or a moment for a skip. */
internal fun StateFlow<DesktopPlayer.Mixing?>.coverMillis(songId: String?, skip: Int = CoverMelt.SkipMillis): Int =
    value?.takeIf { it.songId == songId }?.millis?.coerceIn(skip, CoverMelt.LongestMillis) ?: skip

/**
 * One cover turning into the next, as the Android player does it. A skip melts: one field of noise pushes
 * both covers about and decides where the new one has come through. A mix, which is slow, lets the new one
 * through in soft patches that spread and sharpen, with nothing pushed.
 */
internal object CoverMelt {
    const val SkipMillis = 450
    const val LongestMillis = 8_000
    private const val MixMillis = 1_500
    private val melt by lazy { RuntimeEffect.makeForShader(MeltSource) }
    private val reveal by lazy { RuntimeEffect.makeForShader(RevealSource) }
    val Seamless = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)

    fun isMix(millis: Int) = millis >= MixMillis

    /** A cover's pixels laid over [width] by [height], cropped to fill it. */
    fun crop(cover: Bitmap, width: Float, height: Float): Shader {
        val scale = maxOf(width / cover.width, height / cover.height)
        return cover.makeShader(
            FilterTileMode.CLAMP,
            FilterTileMode.CLAMP,
            SamplingMode.LINEAR,
            Matrix33(scale, 0f, (width - cover.width * scale) / 2f, 0f, scale, (height - cover.height * scale) / 2f, 0f, 0f, 1f),
        )
    }

    /** Fills the scope with [from] on its way to [to], both already laid out in its pixels. Closes them. */
    fun draw(scope: DrawScope, from: Shader, to: Shader, progress: Float, millis: Int, seed: Int, blur: Float = 0f) = with(scope) {
        val t = progress.coerceIn(0f, 1f)
        val builder = RuntimeShaderBuilder(if (isMix(millis)) reveal else melt)
        builder.child("tCurrent", from)
        builder.child("tNext", to)
        builder.uniform("uResolution", size.width, size.height)
        if (isMix(millis)) {
            val eased = t * t * (3f - 2f * t)
            val random = Random(seed)
            builder.uniform("uProgress", eased)
            builder.uniform("uSeed", random.nextFloat() * 32f, random.nextFloat() * 32f)
            builder.uniform("uBlurPx", blur * (1f - (eased / 0.85f).coerceIn(0f, 1f)).let { it * it })
        } else {
            builder.uniform("uProgress", Seamless.transform(t))
            builder.uniform("uTime", t * millis / 1000f)
        }
        val made = builder.makeShader()
        val paint = Paint().apply { shader = made }
        drawIntoCanvas { it.nativeCanvas.drawRect(Rect.makeWH(size.width, size.height), paint) }
        paint.close()
        made.close()
        builder.close()
        from.close()
        to.close()
    }

    suspend fun load(url: String): Bitmap? = try {
        withContext(Dispatchers.IO) {
            val context = PlatformContext.INSTANCE
            SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).build()).image?.toBitmap()
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

private const val SwapWaitMillis = 350L

/** A song's cover, melting into the next song's when [songId] changes. At rest it is a plain image and costs no more. */
@Composable
internal fun MeltingCover(url: String, songId: String, modifier: Modifier = Modifier, description: String? = null) {
    val mixing = LocalMixing.current
    val calm by rememberUpdatedState(LocalSettings.current.reducedMotion)
    var shown by remember { mutableStateOf(url) }
    var shownId by remember { mutableStateOf(songId) }
    var before by remember { mutableStateOf<Bitmap?>(null) }
    var after by remember { mutableStateOf<Bitmap?>(null) }
    var millis by remember { mutableStateOf(CoverMelt.SkipMillis) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(url, songId) {
        if (url == shown) {
            shownId = songId
            return@LaunchedEffect
        }
        if (songId == shownId) {
            shown = url
            return@LaunchedEffect
        }
        val length = mixing.coverMillis(songId)
        // Cut short, it carries on from whichever cover was mostly there.
        val old = if (before != null && progress.value < 0.5f) before else after ?: CoverMelt.load(shown)
        val new = withTimeoutOrNull(SwapWaitMillis) { CoverMelt.load(url) }
        shown = url
        shownId = songId
        if (old != null && new != null) {
            millis = length
            progress.snapTo(0f)
            before = old
            after = new
            progress.animateTo(1f, tween(length, easing = { it }))
        }
        before = null
        after = null
    }

    Box(modifier) {
        AsyncImage(shown, contentDescription = description, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        val from = before
        val to = after
        if (from != null && to != null) {
            Canvas(Modifier.fillMaxSize()) {
                if (size.minDimension <= 0f) return@Canvas
                val old = CoverMelt.crop(from, size.width, size.height)
                val new = CoverMelt.crop(to, size.width, size.height)
                // With motion reduced nothing is pushed about, however quick the change.
                val kind = if (calm) maxOf(millis, 1_500) else millis
                CoverMelt.draw(this, old, new, progress.value, kind, from.generationId * 31 + to.generationId, 20.dp.toPx())
            }
        }
    }
}

private const val RevealSource = """
uniform shader tCurrent;
uniform shader tNext;
uniform float2 uResolution;
uniform float uProgress;
uniform float2 uSeed;
uniform float uBlurPx;

float hashCell(float2 cell) {
    // Neighbouring cells must agree on their shared corners: a bounded integer mix, not an amplified sine.
    float n = mod(cell.x * 127.0 + cell.y * 197.0, 251.0);
    n = mod(n * (n + 73.0) + cell.x * 97.0 + cell.y * 53.0, 251.0);
    n = mod(n * (n + 37.0) + cell.x * 31.0 + cell.y * 109.0, 251.0);
    return n / 251.0;
}

float valueNoise(float2 p) {
    float2 c = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hashCell(c), hashCell(c + float2(1.0, 0.0)), f.x),
               mix(hashCell(c + float2(0.0, 1.0)), hashCell(c + float2(1.0)), f.x), f.y);
}

float coverage(float2 xy) {
    float2 p = xy / min(uResolution.x, uResolution.y) * 2.6 + uSeed;
    float noise = 0.0;
    float weight = 0.5;
    float total = 0.0;
    for (int i = 0; i < 3; ++i) {
        noise += valueNoise(p) * weight;
        total += weight;
        p = p * 2.0 + float2(3.9, 5.1);
        weight *= 0.5;
    }
    float soft = 0.20;
    float threshold = mix(1.0 + soft, -soft, uProgress);
    float field = clamp((noise / total - 0.18) / 0.64, 0.0, 1.0);
    return smoothstep(threshold - soft, threshold + soft, field);
}

half4 incoming(float2 xy) {
    if (uBlurPx < 0.5) return tNext.eval(xy);
    half4 sum = half4(0.0);
    for (int i = -2; i <= 2; ++i) {
        for (int j = -2; j <= 2; ++j) {
            sum += tNext.eval(clamp(xy + float2(float(i), float(j)) * 0.5 * uBlurPx, float2(0.0), uResolution));
        }
    }
    return sum / 25.0;
}

half4 main(float2 xy) {
    return mix(tCurrent.eval(xy), incoming(xy), half(coverage(xy)));
}
"""

private const val MeltSource = """
uniform shader tCurrent;
uniform shader tNext;
uniform float2 uResolution;
uniform float uProgress;
uniform float uTime;

const float Intensity = 0.55;
const float Scale = 2.4;
const float Aberration = 0.35;

float hash21(float2 p) {
    float3 p3 = fract(p.xyx * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash21(i), hash21(i + float2(1.0, 0.0)), u.x),
               mix(hash21(i + float2(0.0, 1.0)), hash21(i + float2(1.0, 1.0)), u.x), u.y);
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += a * noise(p);
        p *= 2.0;
        a *= 0.5;
    }
    return v;
}

half4 main(float2 xy) {
    float side = min(uResolution.x, uResolution.y);
    float2 uv = xy / side;
    float p = clamp(uProgress, 0.0, 1.0);
    float env = sin(p * 3.14159265359);

    float nn = fbm(uv * Scale + uTime * 0.03);
    float warp = fbm(uv * Scale * 1.7 - uTime * 0.02);
    float2 g = (float2(nn, warp) - 0.5) * Intensity * 0.5 * side;

    float2 sC = xy + g * p;
    float2 sN = xy - g * (1.0 - p);
    float m = smoothstep(nn - 0.15, nn + 0.15, p);
    // The field never quite reaches either end of its range: the two ends are settled here.
    m = mix(m, 1.0, smoothstep(0.85, 1.0, p)) * smoothstep(0.0, 0.05, p);
    float2 ca = float2(Aberration * env * 0.03 * side, 0.0);

    float3 colC = float3(tCurrent.eval(sC + ca).r, tCurrent.eval(sC).g, tCurrent.eval(sC - ca).b);
    float3 colN = float3(tNext.eval(sN + ca).r, tNext.eval(sN).g, tNext.eval(sN - ca).b);
    return half4(half3(mix(colC, colN, m)), 1.0);
}
"""
