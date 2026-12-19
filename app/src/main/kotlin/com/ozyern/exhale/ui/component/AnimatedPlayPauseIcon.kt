package com.ozyern.exhale.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.ReduceDynamicBlurKey
import com.ozyern.exhale.ui.ios.compat.Icon
import com.ozyern.exhale.ui.ios.compat.LocalContentColor
import com.ozyern.exhale.ui.player.controls.PlayerIcons
import com.ozyern.exhale.utils.rememberPreference

@Composable
fun AnimatedPlayPauseIcon(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    size: Dp = 32.dp,
) {
    val (reduceMotion) = rememberPreference(ReduceDynamicBlurKey, false)
    val description = stringResource(if (isPlaying) R.string.pause else R.string.play)
    val phase by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 1f, stiffness = 520f),
        label = "playPause",
    )
    // The expanded player's dissolve, so the mini player and every other button change the same way.
    Box(modifier = modifier.size(size).semantics { contentDescription = description }) {
        for (pause in listOf(false, true)) {
            Icon(
                imageVector = if (pause) PlayerIcons.TransportPause else PlayerIcons.TransportPlay,
                contentDescription = null,
                tint = if (tint.isSpecified) tint else LocalContentColor.current,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val weight = (if (pause) phase else 1f - phase).coerceIn(0f, 1f)
                        alpha = weight * weight * (3f - 2f * weight)
                        val radius = this.size.width * BlurFraction * (1f - weight)
                        renderEffect = if (alpha > 0f && radius > 0.5f) BlurEffect(radius, radius, TileMode.Decal) else null
                    }
                    .padding(size * GlyphInset),
            )
        }
    }
}

private const val BlurFraction = 0.2f

/** Room around the glyph, so it reads the size of the symbols it sits beside. */
private const val GlyphInset = 0.1f
