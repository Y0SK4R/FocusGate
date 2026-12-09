package app.focusgate.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.focusgate.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The app being edited: [currentLimitMs] is null when adding a brand-new limit. */
data class LimitTarget(val pkg: String, val label: String, val currentLimitMs: Long?, val usedMs: Long)

/** Keeps the open sheet across rotation and process recreation. */
val LimitTargetSaver = listSaver<LimitTarget?, Any>(
    save = { t -> if (t == null) emptyList() else listOf(t.pkg, t.label, t.currentLimitMs ?: -1L, t.usedMs) },
    restore = { l ->
        if (l.size < 4) {
            null
        } else {
            LimitTarget(l[0] as String, l[1] as String, (l[2] as Long).takeIf { it >= 0L }, l[3] as Long)
        }
    },
)

/**
 * One number drives the whole sheet: 1 is fully shown, 0 is gone. The sheet's position, the scrim behind it and the
 * blur on the screen underneath all read it, so they cannot drift apart. Every move is a damped spring (or a snap when
 * animations are off) and any new touch or target interrupts the one before it.
 */
@Stable
class SheetController(initiallyShown: Boolean, private val reduceMotion: () -> Boolean) {
    val shown = Animatable(if (initiallyShown) 1f else 0f)
    var heightPx by mutableFloatStateOf(0f)
    var closing by mutableStateOf(false)

    /** 0 to 1 for the scrim and background treatment. */
    val progress: Float get() = shown.value.coerceIn(0f, 1f)

    private fun <T> spec(): AnimationSpec<T> = if (reduceMotion()) snap() else Motion.sheetSpring()

    suspend fun show() {
        closing = false
        shown.animateTo(1f, spec())
    }

    /** Slides away; [velocity] is the finger's downward speed as a fraction of the sheet's travel per second. */
    suspend fun hide(velocity: Float = 0f) {
        closing = true
        shown.animateTo(0f, spec(), initialVelocity = -velocity)
    }

    /** A drag that did not go far enough: spring back up, carrying the finger's speed. */
    suspend fun settle(velocity: Float) {
        shown.animateTo(
            1f,
            if (reduceMotion()) snap() else Motion.settleSpring(),
            initialVelocity = -velocity,
        )
    }
}

@Composable
fun rememberSheetController(initiallyShown: Boolean): SheetController {
    val reduce = LocalReduceMotion.current
    val latestReduce = androidx.compose.runtime.rememberUpdatedState(reduce)
    return remember { SheetController(initiallyShown) { latestReduce.value } }
}

/**
 * The "Set daily limit" sheet: a glass panel that rises over a dimmed, blurred screen. Drag it by its header to
 * dismiss; the wheel below it keeps its own scrolling.
 */
@Composable
fun BoxScope.LimitSheet(
    target: LimitTarget,
    controller: SheetController,
    maxHeight: Dp,
    onSave: (Long) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: (velocityFraction: Float) -> Unit,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val res = LocalContext.current.resources
    val scope = rememberCoroutineScope()
    val travel = controller.heightPx + with(density) { 120.dp.toPx() }
    val paneTitle = stringResource(R.string.limit_sheet_title)

    // Wheel state survives rotation; a different app starts from its own value.
    val initialMinutes = remember(target.pkg) { LimitRules.minutesFromMillis(target.currentLimitMs) }
    var hours by rememberSaveable(target.pkg) { mutableIntStateOf(initialMinutes / 60) }
    var minutes by rememberSaveable(target.pkg) { mutableIntStateOf(initialMinutes % 60) }
    var submitted by rememberSaveable(target.pkg) { mutableStateOf(false) }
    val valid = LimitRules.isValid(hours, minutes)
    val canSave = valid && !submitted && !controller.closing

    val dragState = rememberDraggableState { delta ->
        if (travel > 0f && !controller.closing) {
            scope.launch { controller.shown.snapTo((controller.shown.value - delta / travel).coerceIn(0f, 1.04f)) }
        }
    }

    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = 8.dp)
            .padding(bottom = 8.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .onSizeChanged { controller.heightPx = it.height.toFloat() }
            .graphicsLayer {
                translationY = (1f - controller.shown.value) * travel
                alpha = if (controller.heightPx > 0f) 1f else 0f
            }
            .glassSurface(ContinuousShape(40.dp), GlassStyles.Sheet, invalidateOn = { controller.shown.value })
            .semantics {
                this.paneTitle = paneTitle
                isTraversalGroup = true
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header: grabber, title and app. Dragging it moves the sheet with the finger.
        Column(
            Modifier
                .fillMaxWidth()
                .draggable(
                    state = dragState,
                    orientation = Orientation.Vertical,
                    enabled = !controller.closing,
                    onDragStopped = { velocity ->
                        val fastDown = velocity > 1_400f
                        if (fastDown || controller.shown.value < 0.62f) {
                            onDismiss(if (travel > 0f) velocity / travel else 0f)
                        } else {
                            controller.settle(if (travel > 0f) velocity / travel else 0f)
                        }
                    },
                )
                .padding(top = 10.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .padding(vertical = 4.dp)
                    .width(38.dp)
                    .height(5.dp)
                    .drawBehind { drawRoundRect(Color.White.copy(alpha = 0.34f), cornerRadius = CornerRadius(size.height / 2f)) },
            )
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.limit_sheet_title),
                style = GlassType.Title3,
                color = Glass.Text,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() },
            )
            Spacer(Modifier.height(2.dp))
            Text(
                target.label,
                style = GlassType.Callout,
                color = Glass.TextDim,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            if (target.usedMs >= 60_000L) {
                Text(
                    stringResource(R.string.limit_used_today, DurationFormat.spoken(res, target.usedMs)),
                    style = GlassType.Footnote,
                    color = Glass.TextFaint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
                )
            }
        }

        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(6.dp))
            TimeWheel(
                hours = hours,
                minutes = minutes,
                onHoursChange = { hours = it },
                onMinutesChange = { minutes = it },
            )
            Box(Modifier.heightIn(min = 28.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // The row keeps its height either way, so the button below never jumps.
                if (!valid) {
                    Text(
                        stringResource(R.string.limit_too_short),
                        style = GlassType.Footnote,
                        color = Glass.Warn,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            val summary = if (valid) {
                DurationFormat.spoken(res, LimitRules.millis(hours, minutes))
            } else {
                stringResource(R.string.limit_too_short)
            }
            PrimaryButton(
                text = stringResource(R.string.limit_set),
                onClick = {
                    submitted = true
                    view.performHapticFeedback(
                        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK,
                    )
                    onSave(LimitRules.millis(hours, minutes))
                },
                enabled = canSave,
                stateDescription = summary,
                modifier = Modifier.fillMaxWidth(),
            )
            val secondary: @Composable () -> Unit = {
                QuietButton(
                    stringResource(R.string.limit_cancel),
                    onClick = { onDismiss(0f) },
                    enabled = !controller.closing,
                )
                if (onRemove != null) {
                    QuietButton(
                        stringResource(R.string.limit_remove),
                        onClick = { if (!submitted && !controller.closing) { submitted = true; onRemove() } },
                        color = Glass.Danger,
                        enabled = !submitted && !controller.closing,
                    )
                }
            }
            if (LocalDensity.current.fontScale >= 1.3f) {
                // Large text: stack the quiet actions so each keeps a full-width, 48 dp target.
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 2.dp)) { secondary() }
            } else {
                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.padding(top = 2.dp)) { secondary() }
            }
        }
    }
}

/** Dim layer behind the sheet. Tapping it dismisses, but it is invisible to screen readers: Cancel does the same. */
@Composable
fun SheetScrim(progress: () -> Float, onTap: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress() }
            .drawBehind { drawRect(Color(0xFF020A09).copy(alpha = 0.58f)) }
            .pointerInput(Unit) { detectTapGestures { onTap() } }
            .clearAndSetSemantics {},
    )
}
