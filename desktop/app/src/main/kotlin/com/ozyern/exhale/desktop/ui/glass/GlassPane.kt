/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.glass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.skiaImageFilter
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.ozyern.exhale.designsystem.glass.ExhaleGlassTokens
import org.jetbrains.skia.ClipMode
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.ColorMatrix
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.RRect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import kotlin.math.ceil

/**
 * A pane of glass, drawn small. What's behind it is recorded at a half or a quarter of its size, frosted
 * and bent there, and stretched back: a picture blurred over dozens of pixels has nothing in between them
 * to lose, and an integrated chip is spared a full-size drawing of the page, and a full-size blur, for
 * every pane on screen. The pane's own outline, its rim and what's on it stay at full resolution.
 *
 * [layerBlock] is the transform the caller has already put on the pane, undone for what's behind it so
 * that stays where it is. [look] is read again whenever something it read changes, such as [GlassDial].
 */
fun Modifier.glassPane(
    backdrop: Backdrop,
    shape: Shape,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    parts: GlassParts? = null,
    look: Density.() -> PaneLook,
): Modifier = this then GlassPaneElement(backdrop, shape, layerBlock, parts, look)

/**
 * Several small panes drawn as one: a row of chips costs what a single pane does instead of a recording
 * and a set of blurs each. Every one of them still has its own outline, and its own bend at the rim.
 */
class GlassParts {
    internal class Part {
        /** Told every time it moves, though it is the same object each time. */
        var at: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
    }

    internal val parts = mutableStateListOf<Part>()

    internal fun within(pane: LayoutCoordinates): List<Rect> = parts.asSequence()
        .mapNotNull { part -> part.at?.takeIf { it.isAttached }?.let { pane.localBoundingBoxOf(it, clipBounds = false) } }
        .filter { it.right > 0f && it.left < pane.size.width }
        .take(MostParts)
        .toList()
}

/** The most panes one can stand for: a shader's lists are of a fixed length. */
private const val MostParts = 24

/**
 * What a pane does to what's behind it, sizes in pixels: saturates it, frosts it by [blur], darkens it by
 * [shade] and pulls glare in (null leaves the light alone), then bends it within [bend] of the rim by up to [reach].
 */
class PaneLook(
    val blur: Float,
    val vibrant: Boolean = false,
    val shade: Float? = null,
    val bend: Float = 0f,
    val reach: Float = 0f,
    /** Bent towards the middle of the pane as well, as a thicker piece would. */
    val deep: Boolean = false,
    /** How much of it shows on the way down. */
    val fade: PaneFade? = null,
)

/** How much of a pane shows from its top to its foot: at the top, at [knee] (a share of its height) and at the foot. */
class PaneFade(val top: Float, val knee: Float, val middle: Float, val foot: Float)

/**
 * The soft shadow a pane casts, everywhere but under itself. Cut out with a clip and blurred by the
 * rounded rectangle's own formula, where a layer of its own cost a window-sized buffer a pane.
 */
fun Modifier.paneShadow(shape: Shape, radius: Dp, alpha: Float): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val round = when (outline) {
        is Outline.Rounded -> outline.roundRect.let {
            RRect.makeComplexLTRB(
                it.left, it.top, it.right, it.bottom,
                floatArrayOf(
                    it.topLeftCornerRadius.x, it.topLeftCornerRadius.y, it.topRightCornerRadius.x, it.topRightCornerRadius.y,
                    it.bottomRightCornerRadius.x, it.bottomRightCornerRadius.y, it.bottomLeftCornerRadius.x, it.bottomLeftCornerRadius.y,
                ),
            )
        }
        else -> RRect.makeLTRB(0f, 0f, size.width, size.height, 0f)
    }
    val paint = Paint().apply {
        color = androidx.compose.ui.graphics.Color.Black.copy(alpha = alpha).toArgb()
        maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, radius.toPx())
    }
    onDrawBehind {
        drawIntoCanvas { canvas ->
            val skia = canvas.skiaCanvas
            skia.save()
            skia.clipRRect(round, ClipMode.DIFFERENCE, true)
            skia.translate(0f, radius.toPx() / 6f)
            skia.drawRRect(round, paint)
            skia.restore()
        }
    }
}

/** Small enough that the blur still covers several pixels of the recording, which is what hides the stretch. */
private fun paneScale(blur: Float): Float = when {
    blur >= 12f -> 0.25f
    blur >= 6f -> 0.5f
    else -> 1f
}

private data class GlassPaneElement(
    val backdrop: Backdrop,
    val shape: Shape,
    val layerBlock: (GraphicsLayerScope.() -> Unit)?,
    val parts: GlassParts?,
    val look: Density.() -> PaneLook,
) : ModifierNodeElement<GlassPaneNode>() {
    override fun create() = GlassPaneNode(backdrop, shape, layerBlock, parts, look)

    override fun update(node: GlassPaneNode) {
        node.backdrop = backdrop
        node.shape = shape
        node.layerBlock = layerBlock
        node.parts = parts
        node.look = look
        node.refresh()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "glassPane"
    }
}

private class GlassPaneNode(
    var backdrop: Backdrop,
    var shape: Shape,
    var layerBlock: (GraphicsLayerScope.() -> Unit)?,
    var parts: GlassParts?,
    var look: Density.() -> PaneLook,
) : Modifier.Node(), LayoutModifierNode, DrawModifierNode, GlobalPositionAwareModifierNode, ObserverModifierNode {

    private var layer: GraphicsLayer? = null

    /** Told every time it moves, though it is the same object each time. */
    private var coordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())

    private var small = 1f

    /** Recorded around the pane, for the blur and the rim to reach into, in the recording's own pixels. */
    private var margin = 0f
    private var paneSize = Size.Unspecified
    private var paneDensity = 0f
    private var stale = true
    private var panes = emptyList<Rect>()
    private val outline = Path()

    override fun onAttach() {
        layer = requireGraphicsContext().createGraphicsLayer()
        stale = true
    }

    override fun onDetach() {
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        coordinates = null
    }

    /** The look read something that changed, such as the Clear ↔ Tinted slider. */
    override fun onObservedReadsChanged() = refresh()

    fun refresh() {
        stale = true
        invalidateDraw()
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(IntOffset.Zero) {
                clip = parts == null
                shape = this@GlassPaneNode.shape
            }
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) this.coordinates = coordinates
    }

    override fun ContentDrawScope.draw() {
        val parts = parts
        if (parts == null) {
            if (stale || size != paneSize || density != paneDensity) prepare(listOf(Rect(Offset.Zero, size)))
            layer?.let { drawPane(it) }
        } else {
            val shown = coordinates?.takeIf { it.isAttached }?.let(parts::within).orEmpty()
            if (shown.isNotEmpty()) {
                if (stale || size != paneSize || density != paneDensity || shown != panes) prepare(shown)
                clipPath(outline) { layer?.let { drawPane(it) } }
            }
        }
        drawContent()
    }

    private fun DrawScope.prepare(shown: List<Rect>) {
        stale = false
        panes = shown
        if (parts != null) {
            outline.rewind()
            for (pane in shown) outline.addPath(Path().apply { addOutline(shape.createOutline(pane.size, layoutDirection, this@prepare)) }, pane.topLeft)
        }
        paneSize = size
        paneDensity = density
        var read: PaneLook? = null
        observeReads {
            val now = look()
            read = now
            layer?.renderEffect = effect(now)
        }
    }

    private fun DrawScope.effect(look: PaneLook): RenderEffect? {
        small = paneScale(look.blur)
        val blur = look.blur * small
        val bends = look.bend > 0f && look.reach > 0f
        // Saturated first, then frosted, as the colours would be behind real glass.
        var effect: RenderEffect? = if (look.vibrant) ImageFilter.makeColorFilter(Vibrant, null, null).asComposeRenderEffect() else null
        margin = if (look.vibrant) (blur - look.bend * small).coerceAtLeast(0f) else 0f
        if (blur > 0f) effect = BlurEffect(effect, blur, blur, TileMode.Clamp)
        // A plain blur Skia works out at the size it ends up on screen, however small the recording; with a
        // shader in the chain it keeps to the recording's own size, so every pane has one.
        if (look.shade == null && look.fade == null && !bends && small == 1f) return effect
        val corner = when (val outline = shape.createOutline(panes.first().size, layoutDirection, this)) {
            is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x.coerceAtMost(panes.first().minDimension / 2f) * small
            else -> 0f
        }
        // The middle of each pane and half its size.
        val places = FloatArray(MostParts * 4)
        panes.forEachIndexed { i, pane ->
            places[i * 4] = pane.center.x * small + margin
            places[i * 4 + 1] = pane.center.y * small + margin
            places[i * 4 + 2] = pane.width / 2f * small
            places[i * 4 + 3] = pane.height / 2f * small
        }
        val film = if (look.shade != null) glassFilm else null
        val shader = RuntimeShaderBuilder(GlassShader).apply {
            uniform("panes", places)
            uniform("count", panes.size)
            uniform("corner", corner)
            uniform("bend", if (bends) look.bend * small else 0f)
            uniform("reach", look.reach * small)
            uniform("deep", if (look.deep) 1f else 0f)
            uniform("settles", if (look.shade != null) 1f else 0f)
            uniform("shade", (look.shade ?: 0f).coerceIn(0f, ExhaleGlassTokens.MaxTintAlpha))
            uniform("film", film?.red ?: 0f, film?.green ?: 0f, film?.blue ?: 0f, film?.alpha ?: 0f)
        }
        val fade = look.fade
        shader.uniform("fades", if (fade != null) 1f else 0f)
        shader.uniform("fade", fade?.top ?: 1f, fade?.knee?.coerceIn(0.001f, 0.999f) ?: 0.5f, fade?.middle ?: 1f, fade?.foot ?: 1f)
        shader.uniform("start", margin)
        shader.uniform("tall", size.height * small)
        return ImageFilter.makeRuntimeShader(shader, "content", effect?.skiaImageFilter).asComposeRenderEffect()
    }

    private fun DrawScope.drawPane(layer: GraphicsLayer) {
        val pane = this
        val recorded = IntSize(
            ceil(size.width * small + margin * 2f).toInt().coerceAtLeast(1),
            ceil(size.height * small + margin * 2f).toInt().coerceAtLeast(1),
        )
        layer.record(recorded) {
            translate(margin, margin) {
                scale(small, pivot = Offset.Zero) {
                    with(backdrop) { drawBackdrop(pane, coordinates, layerBlock) }
                }
            }
        }
        scale(1f / small, pivot = Offset.Zero) {
            translate(-margin, -margin) { drawLayer(layer) }
        }
    }
}

/** Colours half as strong again, as light coming through glass picks them out. */
private val Vibrant: ColorFilter = run {
    val s = 1.5f
    val r = 0.213f * (1f - s)
    val g = 0.715f * (1f - s)
    val b = 0.072f * (1f - s)
    ColorFilter.makeMatrix(ColorMatrix(r + s, g, b, 0f, 0f, r, g + s, b, 0f, 0f, r, g, b + s, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
}

/**
 * The bend at the rim and the shade over it, in one pass. The bend is the rounded-rectangle refraction of
 * Kyant0/backdrop (https://github.com/Kyant0/backdrop, Copyright 2025 Kyant, Apache License 2.0). The
 * shade keeps white labels readable on clear glass: glare behind the pane is pulled in while darker
 * colour is left alone, so covers still glow through.
 */
private val GlassShader: RuntimeEffect by lazy {
    RuntimeEffect.makeForShader(
        """
uniform shader content;
uniform float4 panes[$MostParts];
uniform int count;
uniform float corner;
uniform float bend;
uniform float reach;
uniform float deep;
uniform float settles;
uniform float shade;
uniform float4 film;
uniform float fades;
uniform float4 fade;
uniform float start;
uniform float tall;

float edge(float2 at, float2 halfSize, float radius) {
    float2 c = abs(at) - (halfSize - float2(radius));
    return length(max(c, 0.0)) - radius + min(max(c.x, c.y), 0.0);
}

float2 outward(float2 at, float2 halfSize, float radius) {
    float2 c = abs(at) - (halfSize - float2(radius));
    if (c.x >= 0.0 || c.y >= 0.0) return sign(at) * normalize(max(c, 0.0));
    float x = step(c.y, c.x);
    return sign(at) * float2(x, 1.0 - x);
}

half4 main(float2 at) {
    float2 from = at;
    if (bend > 0.0) {
        // The pane this point is in, or the nearest one.
        float4 pane = panes[0];
        float depth = edge(at - pane.xy, pane.zw, corner);
        for (int i = 1; i < $MostParts; i++) {
            if (i >= count) break;
            float other = edge(at - panes[i].xy, panes[i].zw, corner);
            if (other < depth) { depth = other; pane = panes[i]; }
        }
        float2 middle = at - pane.xy;
        float2 halfSize = pane.zw;
        float inside = -min(depth, 0.0);
        if (inside < bend) {
            float x = 1.0 - inside / bend;
            float2 way = outward(middle, halfSize, min(corner * 1.5, min(halfSize.x, halfSize.y)));
            if (deep > 0.5) way = normalize(way + normalize(middle));
            from = at - (1.0 - sqrt(1.0 - x * x)) * reach * way;
        }
    }
    half4 c = content.eval(from);
    if (fades > 0.5) {
        float down = clamp((at.y - start) / tall, 0.0, 1.0);
        c *= half(down < fade.y ? mix(fade.x, fade.z, down / fade.y) : mix(fade.z, fade.w, (down - fade.y) / (1.0 - fade.y)));
    }
    if (settles < 0.5) return c;
    float l = dot(float3(c.rgb), float3(0.2126, 0.7152, 0.0722));
    float pull = 0.5 * smoothstep(0.45, 0.95, l);
    half3 lit = c.rgb * half(1.0 - clamp(shade + pull, 0.0, 0.92));
    return half4(mix(lit, half3(film.rgb) * c.a, half(film.a)), c.a);
}
""",
    )
}
