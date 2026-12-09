package app.focusgate.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * A rounded rectangle with "continuous" (squircle) corners: the curvature eases into the straight edges instead of
 * jumping from flat to circular, the way Apple's continuous corners and Figma's corner smoothing do. Per-corner radii
 * let grouped lists round only their first and last rows. When a corner has no room for the full easing (pills,
 * circles) it quietly falls back to a plain circular arc.
 *
 * The curve construction follows the published "Figma squircle" derivation (corner smoothing 0.6 is the usual default).
 */
@Immutable
data class ContinuousShape(
    val topLeft: Dp,
    val topRight: Dp,
    val bottomRight: Dp,
    val bottomLeft: Dp,
    val smoothing: Float = 0.6f,
) : Shape {

    constructor(all: Dp, smoothing: Float = 0.6f) : this(all, all, all, all, smoothing)

    /** Same shape for a child inset by [padding]: concentric corners keep the gap between the two curves even. */
    fun inset(padding: Dp): ContinuousShape = ContinuousShape(
        (topLeft - padding).coerceAtLeast(0.dp),
        (topRight - padding).coerceAtLeast(0.dp),
        (bottomRight - padding).coerceAtLeast(0.dp),
        (bottomLeft - padding).coerceAtLeast(0.dp),
        smoothing,
    )

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        with(density) {
            buildContinuousPath(
                path, size.width, size.height,
                topLeft.toPx(), topRight.toPx(), bottomRight.toPx(), bottomLeft.toPx(), smoothing,
            )
        }
        return Outline.Generic(path)
    }
}

private class CornerParams(
    val r: Float, val a: Float, val b: Float, val c: Float, val d: Float,
    val p: Float, val arcLen: Float, val arcMeasure: Float,
)

private fun toRad(deg: Float) = deg * (Math.PI.toFloat() / 180f)

private fun cornerParams(radius: Float, smoothing: Float, budget: Float): CornerParams {
    val r = min(radius, budget)
    if (r <= 0.01f) return CornerParams(0f, 0f, 0f, 0f, 0f, 0f, 0f, 90f)
    val s = min(smoothing, budget / r - 1f).coerceAtLeast(0f)
    val p = (1f + s) * r
    val arcMeasure = 90f * (1f - s)
    val arcLen = sin(toRad(arcMeasure / 2f)) * r * sqrt(2f)
    val angleAlpha = (90f - arcMeasure) / 2f
    val p3p4 = r * tan(toRad(angleAlpha / 2f))
    val beta = 45f * s
    val c = p3p4 * cos(toRad(beta))
    val d = c * tan(toRad(beta))
    val b = (p - arcLen - c - d) / 3f
    val a = 2f * b
    return CornerParams(r, a, b, c, d, p, arcLen, arcMeasure)
}

internal fun buildContinuousPath(
    path: Path,
    w: Float,
    h: Float,
    tlR: Float,
    trR: Float,
    brR: Float,
    blR: Float,
    smoothing: Float,
) {
    val budget = min(w, h) / 2f
    val tl = cornerParams(tlR, smoothing, budget)
    val tr = cornerParams(trR, smoothing, budget)
    val br = cornerParams(brR, smoothing, budget)
    val bl = cornerParams(blR, smoothing, budget)

    path.moveTo(w - tr.p, 0f)
    if (tr.r > 0f) {
        path.relativeCubicTo(tr.a, 0f, tr.a + tr.b, 0f, tr.a + tr.b + tr.c, tr.d)
        path.arcTo(
            Rect(Offset(w - tr.r, tr.r), tr.r),
            -45f - tr.arcMeasure / 2f, tr.arcMeasure, false,
        )
        path.relativeCubicTo(tr.d, tr.c, tr.d, tr.b + tr.c, tr.d, tr.a + tr.b + tr.c)
    } else {
        path.lineTo(w, 0f)
    }

    path.lineTo(w, h - br.p)
    if (br.r > 0f) {
        path.relativeCubicTo(0f, br.a, 0f, br.a + br.b, -br.d, br.a + br.b + br.c)
        path.arcTo(
            Rect(Offset(w - br.r, h - br.r), br.r),
            45f - br.arcMeasure / 2f, br.arcMeasure, false,
        )
        path.relativeCubicTo(-br.c, br.d, -(br.b + br.c), br.d, -(br.a + br.b + br.c), br.d)
    } else {
        path.lineTo(w, h)
    }

    path.lineTo(bl.p, h)
    if (bl.r > 0f) {
        path.relativeCubicTo(-bl.a, 0f, -(bl.a + bl.b), 0f, -(bl.a + bl.b + bl.c), -bl.d)
        path.arcTo(
            Rect(Offset(bl.r, h - bl.r), bl.r),
            135f - bl.arcMeasure / 2f, bl.arcMeasure, false,
        )
        path.relativeCubicTo(-bl.d, -bl.c, -bl.d, -(bl.b + bl.c), -bl.d, -(bl.a + bl.b + bl.c))
    } else {
        path.lineTo(0f, h)
    }

    path.lineTo(0f, tl.p)
    if (tl.r > 0f) {
        path.relativeCubicTo(0f, -tl.a, 0f, -(tl.a + tl.b), tl.d, -(tl.a + tl.b + tl.c))
        path.arcTo(
            Rect(Offset(tl.r, tl.r), tl.r),
            225f - tl.arcMeasure / 2f, tl.arcMeasure, false,
        )
        path.relativeCubicTo(tl.c, -tl.d, tl.b + tl.c, -tl.d, tl.a + tl.b + tl.c, -tl.d)
    } else {
        path.lineTo(0f, 0f)
    }
    path.close()
}
