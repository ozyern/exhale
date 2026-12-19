package com.ozyern.exhale.ui.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** List glyphs for the menus, on one 24-unit grid so their lines share a weight and a left edge. */
internal object MenuGlyphs {
    val Playlist: ImageVector by lazy {
        glyph("MenuPlaylist") {
            stroke {
                line(3f, 6f, 15f, 6f)
                line(3f, 11f, 15f, 11f)
                line(3f, 16f, 10f, 16f)
                line(14f, 16f, 21.4f, 16f)
                line(17.7f, 12.3f, 17.7f, 19.7f)
            }
        }
    }

    val PlayNext: ImageVector by lazy {
        glyph("MenuPlayNext") {
            stroke {
                line(3f, 6f, 17f, 6f)
                line(3f, 11f, 17f, 11f)
                line(3f, 16f, 11f, 16f)
            }
            fill {
                moveTo(15f, 14.4f)
                lineTo(21f, 18f)
                lineTo(15f, 21.6f)
                close()
            }
        }
    }

    val Queue: ImageVector by lazy {
        glyph("MenuQueue") {
            stroke {
                line(3f, 6f, 13.5f, 6f)
                line(3f, 11f, 13.5f, 11f)
                line(3f, 16f, 10f, 16f)
                moveTo(18f, 16.6f)
                lineTo(18f, 6f)
                lineTo(21.4f, 6f)
            }
            fill {
                moveTo(18.9f, 16.8f)
                arcToRelative(2.7f, 2.7f, 0f, true, true, -5.4f, 0f)
                arcToRelative(2.7f, 2.7f, 0f, true, true, 5.4f, 0f)
                close()
            }
        }
    }

    val Disc: ImageVector by lazy {
        glyph("MenuDisc") {
            path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                circle(10f)
                circle(4f)
                circle(1f)
            }
        }
    }

    private fun PathBuilder.circle(radius: Float) {
        moveTo(12f + radius, 12f)
        arcToRelative(radius, radius, 0f, true, true, -2f * radius, 0f)
        arcToRelative(radius, radius, 0f, true, true, 2f * radius, 0f)
        close()
    }

    private fun glyph(name: String, draw: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(draw).build()

    private fun ImageVector.Builder.stroke(draw: PathBuilder.() -> Unit) = path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.9f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = draw,
    )

    private fun ImageVector.Builder.fill(draw: PathBuilder.() -> Unit) = path(
        fill = SolidColor(Color.Black),
        pathBuilder = draw,
    )

    private fun PathBuilder.line(x1: Float, y1: Float, x2: Float, y2: Float) {
        moveTo(x1, y1)
        lineTo(x2, y2)
    }
}
