package com.ozyern.exhale.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import com.ozyern.exhale.constants.PlayerArtworkStyle
import com.ozyern.exhale.ui.component.shapes.ContinuousRoundedRectangle

/** How a cover joins a page change: its bounds travel into the header, or both dissolve in place. */
internal enum class CoverMorph { SHARED, FADE }

/**
 * One cover presentation (card, vinyl, clover, anything added later). The cover, the page header's
 * small cover and the transition between them all read the style, so a new look needs only a new
 * implementation here and is animated like the rest: pick [morph] and the page change does the work.
 */
@Stable
internal interface PlayerCoverStyle {
    val morph: CoverMorph

    /** Turns while playing. */
    val spins: Boolean

    /** The art turns with the shape (a record's label); false keeps the art upright under a turning shape. */
    val artSpinsWithShape: Boolean

    @Composable
    fun shape(cornerRadius: Dp): Shape

    /** Drawn over the art, e.g. a record's grooves. */
    @Composable
    fun Decoration(modifier: Modifier)
}

internal object CardCoverStyle : PlayerCoverStyle {
    override val morph = CoverMorph.SHARED
    override val spins = false
    override val artSpinsWithShape = true
    @Composable
    override fun shape(cornerRadius: Dp): Shape = ContinuousRoundedRectangle(cornerRadius)

    @Composable
    override fun Decoration(modifier: Modifier) = Unit
}

internal object VinylCoverStyle : PlayerCoverStyle {
    override val morph = CoverMorph.SHARED
    override val spins = true
    override val artSpinsWithShape = true
    @Composable
    override fun shape(cornerRadius: Dp): Shape = CircleShape

    @Composable
    override fun Decoration(modifier: Modifier) {
        val finish = rememberVinylFinish()
        // The wax with its middle left open, so the cover underneath shows through as the label.
        Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawVinylDisc()
            drawCircle(Color.Black, size.minDimension / 2f * VINYL_LABEL, blendMode = BlendMode.Clear)
            drawVinylLabel(finish)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object CloverCoverStyle : PlayerCoverStyle {
    override val morph = CoverMorph.SHARED
    override val spins = true
    override val artSpinsWithShape = false
    @Composable
    override fun shape(cornerRadius: Dp): Shape = MaterialShapes.Clover8Leaf.toShape()

    @Composable
    override fun Decoration(modifier: Modifier) = Unit
}

internal fun PlayerArtworkStyle.coverStyle(): PlayerCoverStyle = when (this) {
    PlayerArtworkStyle.CARD -> CardCoverStyle
    PlayerArtworkStyle.VINYL -> VinylCoverStyle
    PlayerArtworkStyle.CLOVER -> CloverCoverStyle
}

/** Joins the cover to the page header only for styles that travel; the others dissolve in place. */
@Composable
internal fun Modifier.coverMorph(style: PlayerCoverStyle): Modifier =
    if (style.morph == CoverMorph.SHARED) auxiliaryArtworkMorph() else this

/**
 * The turning of a cover that turns. The big cover and the header's small one read the same platter,
 * so a record keeps its angle as it shrinks, and a pause leaves it where it stopped.
 */
@Composable
internal fun rememberCoverRotation(style: PlayerCoverStyle, isPlaying: Boolean, current: Boolean = true): State<Float> =
    if (current && style.spins) rememberPlatterAngle(isPlaying) else remember { mutableFloatStateOf(0f) }
