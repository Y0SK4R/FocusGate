package app.focusgate.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Space the floating tab bar takes at the bottom, so screens can keep their content clear of it. */
@Immutable
class ChromeInsets(val bottom: Dp)

val LocalChrome = compositionLocalOf { ChromeInsets(0.dp) }

private val MintTop = Color(0xFFA9E4DA)
private val MintBottom = Color(0xFF83CABD)

/** The mint call to action: solid, softly lit from above, lifted by a faint mint glow. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    stateDescription: String? = null,
    minHeight: Dp = 56.dp,
) {
    val press = rememberPressState(enabled)
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier
            .pressable(press, onClick, enabled, Role.Button)
            .then(
                if (enabled) {
                    Modifier.shadow(
                        14.dp, shape, clip = false,
                        ambientColor = Glass.Mint.copy(alpha = 0.25f),
                        spotColor = Glass.Mint.copy(alpha = 0.55f),
                    )
                } else {
                    Modifier
                },
            )
            .drawBehind {
                val outline = shape.createOutline(size, layoutDirection, this)
                val path = outline.toPath()
                if (enabled) {
                    drawPath(path, Brush.verticalGradient(listOf(MintTop, MintBottom)))
                    drawPath(
                        path,
                        Brush.verticalGradient(0f to Color.White.copy(alpha = 0.16f), 0.5f to Color.Transparent),
                    )
                    val p = press.progress.value
                    if (p > 0.001f) drawPath(path, Color.White.copy(alpha = 0.16f * p))
                    val sw = 1.dp.toPx()
                    val rim = shape.createOutline(Size(size.width - sw, size.height - sw), layoutDirection, this).toPath()
                    translate(sw / 2f, sw / 2f) {
                        drawPath(
                            rim,
                            Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.60f),
                                0.45f to Color.White.copy(alpha = 0.05f),
                                1f to Color(0xFF2F8F82).copy(alpha = 0.30f),
                            ),
                            style = Stroke(sw),
                        )
                    }
                } else {
                    drawPath(path, Glass.Mint.copy(alpha = 0.20f))
                }
            }
            .heightIn(min = minHeight)
            .padding(horizontal = 28.dp, vertical = 12.dp)
            .semantics { if (stateDescription != null) this.stateDescription = stateDescription },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (enabled) Glass.OnMint else Glass.TextFaint
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = GlassType.Headline, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A round glass button, 48 dp so it is easy to hit. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    tint: Color = Glass.Text,
) {
    val press = rememberPressState()
    Box(
        modifier
            .size(size)
            .pressable(press, onClick, role = Role.Button)
            .glassSurface(CircleShape, GlassStyles.Control, press.progress),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** A text-only action, such as Cancel. Dims slightly while pressed. */
@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Glass.TextDim,
    enabled: Boolean = true,
) {
    val press = rememberPressState(enabled)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .pressable(press, onClick, enabled, Role.Button, scaleTo = 0.98f)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = GlassType.Headline.copy(fontWeight = FontWeight.Medium),
            color = color,
            modifier = Modifier.graphicsLayer { alpha = (if (enabled) 1f else 0.4f) * (1f - 0.35f * press.progress.value) },
        )
    }
}

/** Large bold screen title with an optional quiet line under it. */
@Composable
fun LargeTitle(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier) {
        Text(
            title,
            style = GlassType.LargeTitle,
            color = Glass.Text,
            modifier = Modifier.semantics { heading() },
        )
        if (subtitle != null) {
            Text(subtitle, style = GlassType.Callout, color = Glass.TextDim, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = GlassType.Footnote.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
        color = Glass.TextFaint,
        modifier = modifier.padding(horizontal = 20.dp).semantics { heading() },
    )
}

/** One flat glass card. Used inside scrolling content, so it never samples the backdrop. */
@Composable
fun Modifier.glassPanel(radius: Dp = 28.dp, press: State<Float>? = null): Modifier =
    glassSurface(ContinuousShape(radius), GlassStyles.Panel, press)

/**
 * One row of a grouped list. The group reads as a single glass container: only the first row rounds its top corners,
 * only the last rounds its bottom ones, and thin inset dividers run between rows. Each row draws its own slice so the
 * list can stay lazy.
 */
@Composable
fun Modifier.groupedSegment(
    index: Int,
    count: Int,
    radius: Dp = 26.dp,
    dividerInset: Dp = 0.dp,
    press: State<Float>? = null,
): Modifier {
    val fx = LocalGlassEffects.current
    val first = index == 0
    val last = index == count - 1
    val shape = ContinuousShape(
        topLeft = if (first) radius else 0.dp,
        topRight = if (first) radius else 0.dp,
        bottomRight = if (last) radius else 0.dp,
        bottomLeft = if (last) radius else 0.dp,
    )
    val fillAlpha = if (fx.blur) GlassStyles.Panel.tintAlpha else GlassStyles.Panel.fallbackAlpha
    return drawBehind {
        val w = size.width
        val h = size.height
        val path = shape.createOutline(size, layoutDirection, this).toPath()
        drawPath(path, Glass.Tint.copy(alpha = fillAlpha))
        if (first) {
            drawPath(
                path,
                Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.07f), Color.Transparent),
                    endY = 56.dp.toPx(),
                ),
            )
        }
        val p = press?.value ?: 0f
        if (p > 0.001f) drawPath(path, Color.White.copy(alpha = 0.09f * p))

        // Rim: the outline of the whole group, drawn one slice at a time.
        val sw = 1.dp.toPx()
        val hw = sw / 2f
        val rimPath = shape.createOutline(Size(w - sw, h - sw), layoutDirection, this).toPath()
        val rimBrush = if (first) {
            Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.11f)),
                endY = 48.dp.toPx(),
            )
        } else {
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.11f), Color.White.copy(alpha = 0.11f)))
        }
        clipRect(top = if (first) 0f else sw, bottom = if (last) h else h - sw) {
            translate(hw, hw) { drawPath(rimPath, rimBrush, style = Stroke(sw)) }
        }
        val side = Color.White.copy(alpha = 0.11f)
        if (!first) {
            drawLine(side, Offset(hw, 0f), Offset(hw, sw), strokeWidth = sw)
            drawLine(side, Offset(w - hw, 0f), Offset(w - hw, sw), strokeWidth = sw)
        }
        if (!last) {
            drawLine(side, Offset(hw, h - sw), Offset(hw, h), strokeWidth = sw)
            drawLine(side, Offset(w - hw, h - sw), Offset(w - hw, h), strokeWidth = sw)
            val inset = dividerInset.toPx()
            drawLine(
                Color.White.copy(alpha = 0.10f),
                Offset(inset, h - 0.5.dp.toPx()),
                Offset(w - 18.dp.toPx(), h - 0.5.dp.toPx()),
                strokeWidth = 1f.coerceAtLeast(0.5.dp.toPx()),
            )
        }
    }
}

@Immutable
data class TabSpec(val icon: ImageVector, val label: String)

/**
 * The floating tab bar: a glass capsule over the content. The selection capsule glides between tabs on a spring while
 * the icons and labels stay put and only change colour.
 */
@Composable
fun GlassTabBar(
    tabs: List<TabSpec>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    invalidateOn: (() -> Float)? = null,
) {
    val reduce = LocalReduceMotion.current
    val position = animateFloatAsState(
        targetValue = selected.toFloat(),
        animationSpec = if (reduce) snap() else spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "tabSelection",
    )
    val barShape = ContinuousShape(34.dp)
    val capsuleShape = ContinuousShape(28.dp)
    Row(
        modifier
            .fillMaxWidth()
            .glassSurface(barShape, GlassStyles.Bar, invalidateOn = invalidateOn)
            .padding(6.dp)
            .drawBehind {
                val slot = size.width / tabs.size
                val inset = 1.dp.toPx()
                val capsule = ContinuousShape(28.dp).createOutline(
                    Size(slot - 2 * inset, size.height - 2 * inset), layoutDirection, this,
                ).toPath()
                translate(position.value * slot + inset, inset) {
                    drawPath(capsule, Glass.Mint.copy(alpha = 0.13f))
                    drawPath(
                        capsule,
                        Brush.verticalGradient(0f to Color.White.copy(alpha = 0.13f), 1f to Color.White.copy(alpha = 0.03f)),
                    )
                    drawPath(
                        capsule,
                        Brush.verticalGradient(0f to Color.White.copy(alpha = 0.28f), 1f to Color.White.copy(alpha = 0.06f)),
                        style = Stroke(1.dp.toPx()),
                    )
                }
            }
            .selectableGroup(),
    ) {
        tabs.forEachIndexed { index, tab ->
            val isSelected = index == selected
            val tint by animateColorAsState(
                targetValue = if (isSelected) Glass.Mint else Glass.Text.copy(alpha = 0.72f),
                animationSpec = if (reduce) snap() else tween(Motion.Micro),
                label = "tabTint",
            )
            val press = rememberPressState()
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .graphicsLayer {
                        val s = 1f - 0.04f * press.progress.value
                        scaleX = s
                        scaleY = s
                    }
                    .selectable(
                        selected = isSelected,
                        interactionSource = press.interaction,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    )
                    .padding(vertical = 7.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                Spacer(Modifier.size(3.dp))
                Text(
                    tab.label,
                    style = GlassType.Caption.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium),
                    color = tint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A short message with an optional action (Undo). */
@Immutable
data class ToastMessage(val id: Long, val text: String, val actionLabel: String?, val onAction: (() -> Unit)?)

@Stable
class ToastState {
    var current by mutableStateOf<ToastMessage?>(null)
        private set
    private var counter = 0L

    fun show(text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        current = ToastMessage(++counter, text, actionLabel, onAction)
    }

    fun dismiss(id: Long) {
        if (current?.id == id) current = null
    }
}

@Composable
fun GlassToastHost(state: ToastState, modifier: Modifier = Modifier) {
    val message = state.current
    var last by remember { mutableStateOf<ToastMessage?>(null) }
    if (message != null) last = message
    LaunchedEffect(message?.id) {
        if (message != null) {
            delay(if (message.actionLabel != null) 8_000 else 3_200)
            state.dismiss(message.id)
        }
    }
    val reduce = LocalReduceMotion.current
    val chrome = LocalChrome.current
    Box(
        modifier.fillMaxWidth().padding(bottom = chrome.bottom + 72.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = if (reduce) fadeIn(snap()) else slideInVertically(tween(Motion.Navigate, easing = Motion.Standard)) { it / 2 } + fadeIn(tween(Motion.Fade)),
            exit = if (reduce) fadeOut(snap()) else slideOutVertically(tween(Motion.Fade, easing = Motion.Standard)) { it / 3 } + fadeOut(tween(Motion.Micro)),
        ) {
            val shown = last
            if (shown != null) {
                Row(
                    Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .widthIn(max = 520.dp)
                        .glassSurface(ContinuousShape(26.dp), GlassStyles.Dialog)
                        .padding(start = 20.dp, end = if (shown.actionLabel != null) 6.dp else 20.dp)
                        .heightIn(min = 52.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        shown.text,
                        style = GlassType.Subhead.copy(fontWeight = FontWeight.Medium),
                        color = Glass.Text,
                        modifier = Modifier.weight(1f, fill = false).padding(vertical = 10.dp),
                    )
                    if (shown.actionLabel != null) {
                        QuietButton(
                            shown.actionLabel,
                            onClick = {
                                shown.onAction?.invoke()
                                state.dismiss(shown.id)
                            },
                            color = Glass.Mint,
                        )
                    }
                }
            }
        }
    }
}

/** Padding for a screen's scrolling content: clear of the status bar at the top and of the floating chrome below. */
@Composable
fun chromePadding(extraTop: Dp = 0.dp, extraBottom: Dp = 0.dp): PaddingValues {
    val chrome = LocalChrome.current
    return PaddingValues(top = extraTop, bottom = chrome.bottom + extraBottom)
}
