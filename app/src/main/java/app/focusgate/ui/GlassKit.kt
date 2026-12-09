package app.focusgate.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * Liquid-glass rendering for Android.
 *
 * What it is: a translucent dark-teal surface that blurs whatever sits behind it, with a thin specular rim, a faint
 * sheen on the upper half, soft shading on the lower edge and an ambient shadow.
 *
 * How the backdrop blur works: the blurred content is never "a blurred composable" (that would blur the foreground
 * too). Instead one subtree, the backdrop source, records itself into a GraphicsLayer. A glass surface elsewhere
 * draws that recording, shifted so it lines up with what is really behind the surface, into its own small layer that
 * carries a RenderEffect blur, clips it to its shape and puts the tint and rim on top. The surface's own children are
 * drawn afterwards, so text and icons stay sharp. Only a few small surfaces (tab bar, sheet) sample the backdrop, and
 * list rows use a flat translucent fill, so scrolling never runs a blur per row.
 *
 * Fallback: RenderEffect needs Android 12 (API 31). Below that, on low-RAM devices, or when the user turns on
 * "Reduce glass effects", every surface skips the sample and uses a denser tint so text stays readable.
 */

@Stable
class BackdropState(val layer: GraphicsLayer) {
    var coordinates: LayoutCoordinates? = null
}

@Composable
fun rememberBackdropState(): BackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { BackdropState(layer) }
}

val LocalBackdrop = staticCompositionLocalOf<BackdropState?> { null }

/** Marks the content glass surfaces should blur. Must not contain the surfaces that sample it. */
fun Modifier.backdropSource(state: BackdropState): Modifier =
    this
        .onGloballyPositioned { state.coordinates = it }
        .drawWithContent {
            // DrawScope.record retargets this scope's canvas into the layer (the 4-arg member would not).
            state.layer.record(IntSize(size.width.roundToInt(), size.height.roundToInt())) {
                this@drawWithContent.drawContent()
            }
            drawLayer(state.layer)
        }

@Immutable
class GlassStyle(
    /** Tint opacity when the backdrop blur is available. */
    val tintAlpha: Float,
    /** Tint opacity when it is not: denser, so text over busy content stays legible. */
    val fallbackAlpha: Float,
    /** Blur radius; zero means this surface never samples the backdrop (it sits on the quiet aurora or inside a list). */
    val blur: Dp,
    val elevation: Dp,
    val sheen: Float = 0.10f,
    val rim: Float = 0.38f,
)

object GlassStyles {
    val Bar = GlassStyle(tintAlpha = 0.52f, fallbackAlpha = 0.96f, blur = 22.dp, elevation = 20.dp)
    val Sheet = GlassStyle(tintAlpha = 0.74f, fallbackAlpha = 0.99f, blur = 30.dp, elevation = 30.dp, sheen = 0.09f, rim = 0.34f)
    val Control = GlassStyle(tintAlpha = 0.58f, fallbackAlpha = 0.66f, blur = 0.dp, elevation = 8.dp)
    val Panel = GlassStyle(tintAlpha = 0.46f, fallbackAlpha = 0.52f, blur = 0.dp, elevation = 0.dp, sheen = 0.07f, rim = 0.24f)
    val Dialog = GlassStyle(tintAlpha = 0.98f, fallbackAlpha = 0.98f, blur = 0.dp, elevation = 28.dp, sheen = 0.07f, rim = 0.3f)
}

/** Any [Outline] as a [Path], so one code path can fill, clip and stroke circles, pills and squircles alike. */
internal fun Outline.toPath(): Path = when (this) {
    is Outline.Generic -> path
    is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
    is Outline.Rectangle -> Path().apply { addRect(rect) }
}

@Stable
class CoordinatesHolder {
    var value: LayoutCoordinates? = null
}

/**
 * The glass look as a background. Put it before padding so the surface fills the whole box; children draw on top and
 * stay crisp. [press] (0 to 1) adds the restrained pressed highlight.
 */
@Composable
fun Modifier.glassSurface(
    shape: Shape,
    style: GlassStyle,
    press: State<Float>? = null,
    /**
     * For a surface that slides on a graphics layer (the sheet, the hiding tab bar): read the value that drives the
     * slide, so the sampled backdrop is re-aligned while it moves instead of staying where it was first drawn.
     */
    invalidateOn: (() -> Float)? = null,
): Modifier {
    val fx = LocalGlassEffects.current
    val backdrop = LocalBackdrop.current
    val blurLayer = rememberGraphicsLayer()
    val self = remember { CoordinatesHolder() }
    val sampling = fx.blur && backdrop != null && style.blur > 0.dp

    val shadowed = if (style.elevation > 0.dp) {
        Modifier.shadow(
            elevation = style.elevation,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.40f),
            spotColor = Color.Black.copy(alpha = 0.60f),
        )
    } else {
        Modifier
    }

    return this
        .then(shadowed)
        .onGloballyPositioned { self.value = it }
        .drawBehind {
            invalidateOn?.invoke()
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = outline.toPath()

            var sampled = false
            if (sampling) {
                val me = self.value
                val source = backdrop?.coordinates
                if (me != null && me.isAttached && source != null && source.isAttached) {
                    val origin = source.localPositionOf(me, Offset.Zero)
                    val blurPx = style.blur.toPx()
                    // Record a margin around the surface so the blur has real pixels to read at the edges.
                    val margin = ceil(blurPx * 2.5f)
                    blurLayer.renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                    blurLayer.record(
                        this,
                        layoutDirection,
                        IntSize((size.width + 2 * margin).roundToInt(), (size.height + 2 * margin).roundToInt()),
                    ) {
                        translate(margin - origin.x, margin - origin.y) { drawLayer(backdrop.layer) }
                    }
                    clipPath(path) { translate(-margin, -margin) { drawLayer(blurLayer) } }
                    sampled = true
                }
            }

            val alpha = if (sampled) style.tintAlpha else style.fallbackAlpha
            drawPath(path, Glass.Tint.copy(alpha = alpha))
            // Faint sheen across the upper half, soft shading toward the lower edge.
            drawPath(
                path,
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = style.sheen),
                    0.55f to Color.Transparent,
                ),
            )
            drawPath(
                path,
                Brush.verticalGradient(
                    0.55f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.20f),
                ),
            )
            val pressAmount = press?.value ?: 0f
            if (pressAmount > 0.001f) drawPath(path, Color.White.copy(alpha = 0.09f * pressAmount))

            // Specular rim: bright on the upper edge, nearly gone through the middle, a hint of mint at the bottom.
            val sw = 1.dp.toPx()
            val rimOutline = shape.createOutline(Size(size.width - sw, size.height - sw), layoutDirection, this)
            val rimPath = rimOutline.toPath()
            translate(sw / 2f, sw / 2f) {
                drawPath(
                    rimPath,
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = style.rim),
                        0.30f to Color.White.copy(alpha = 0.10f),
                        0.72f to Color.White.copy(alpha = 0.05f),
                        1f to Glass.Mint.copy(alpha = 0.20f),
                    ),
                    style = Stroke(width = sw),
                )
            }
        }
}

/** The ground behind everything: near-black with a deep teal glow. Static: no decorative loops. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier.fillMaxSize()) {
    Box(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val base = Brush.verticalGradient(
                0f to Color(0xFF0F1B1A),
                0.5f to Glass.Background,
                1f to Color(0xFF09100F),
            )
            val glowTop = Brush.radialGradient(
                colors = listOf(Glass.Tint.copy(alpha = 0.62f), Color.Transparent),
                center = Offset(w * 0.12f, h * 0.06f),
                radius = w * 1.0f,
            )
            val glowSide = Brush.radialGradient(
                colors = listOf(Color(0xFF1B6B63).copy(alpha = 0.20f), Color.Transparent),
                center = Offset(w * 1.0f, h * 0.52f),
                radius = w * 0.85f,
            )
            val glowLow = Brush.radialGradient(
                colors = listOf(Glass.Mint.copy(alpha = 0.075f), Color.Transparent),
                center = Offset(w * 0.18f, h * 1.02f),
                radius = w * 0.9f,
            )
            onDrawBehind {
                drawRect(base)
                drawRect(glowTop)
                drawRect(glowSide)
                drawRect(glowLow)
            }
        },
    )
}

/** Press feedback shared by every control: a small scale-down and a restrained highlight, both on one spring. */
@Stable
class PressState(val interaction: MutableInteractionSource, val progress: State<Float>)

@Composable
fun rememberPressState(enabled: Boolean = true): PressState {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    val progress = animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = if (reduce) androidx.compose.animation.core.snap() else Motion.pressSpring(),
        label = "press",
    )
    return remember(source, progress) { PressState(source, progress) }
}

fun Modifier.pressable(
    press: PressState,
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    scaleTo: Float = 0.97f,
): Modifier = this
    .graphicsLayer {
        val s = 1f - (1f - scaleTo) * press.progress.value
        scaleX = s
        scaleY = s
    }
    .clickable(
        interactionSource = press.interaction,
        indication = null,
        enabled = enabled,
        onClickLabel = onClickLabel,
        role = role,
        onClick = onClick,
    )
