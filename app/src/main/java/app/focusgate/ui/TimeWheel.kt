package app.focusgate.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.focusgate.R
import kotlin.math.abs
import kotlin.math.roundToInt

/** Hours 0 to 23, minutes 0 to 59, at one-minute resolution. One minute is also the shortest limit allowed. */
object LimitRules {
    const val MAX_HOURS = 23
    const val MIN_TOTAL_MINUTES = 1
    const val MAX_TOTAL_MINUTES = MAX_HOURS * 60 + 59
    const val DEFAULT_MINUTES = 30

    fun total(hours: Int, minutes: Int): Int = hours * 60 + minutes

    fun isValid(hours: Int, minutes: Int): Boolean = total(hours, minutes) in MIN_TOTAL_MINUTES..MAX_TOTAL_MINUTES

    /** A stored limit in milliseconds as wheel minutes: rounded up to a whole minute and kept inside the range. */
    fun minutesFromMillis(ms: Long?): Int =
        if (ms == null) DEFAULT_MINUTES else ((ms + 59_999L) / 60_000L).toInt().coerceIn(MIN_TOTAL_MINUTES, MAX_TOTAL_MINUTES)

    fun millis(hours: Int, minutes: Int): Long = total(hours, minutes) * 60_000L
}

private const val VISIBLE_ROWS = 5

/**
 * Two-column hours / minutes wheel in a glass selection capsule. Flings coast and snap to a row, rows fall away like
 * a cylinder, the centred value ticks the haptic motor, and each column is one adjustable control for TalkBack.
 */
@Composable
fun TimeWheel(
    hours: Int,
    minutes: Int,
    onHoursChange: (Int) -> Unit,
    onMinutesChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Row height follows the text size, so the wheel stays readable at large font scales.
    val rowHeight = with(LocalDensity.current) { maxOf(46.dp, (GlassType.Wheel.lineHeight * 1.3f).toDp()) }
    val capsule = ContinuousShape(rowHeight / 2)
    Box(
        modifier
            .fillMaxWidth()
            .height(rowHeight * VISIBLE_ROWS),
        contentAlignment = Alignment.Center,
    ) {
        // The selection capsule, shared by both columns.
        Box(
            Modifier
                .fillMaxWidth()
                .height(rowHeight)
                .drawBehind {
                    val path = capsule.createOutline(size, layoutDirection, this).toPath()
                    drawPath(path, Color.White.copy(alpha = 0.10f))
                    drawPath(
                        path,
                        Brush.verticalGradient(0f to Color.White.copy(alpha = 0.10f), 1f to Color.Transparent),
                    )
                    val sw = 1.dp.toPx()
                    drawPath(
                        capsule.createOutline(Size(size.width - sw, size.height - sw), layoutDirection, this).toPath().also {
                            it.translate(androidx.compose.ui.geometry.Offset(sw / 2f, sw / 2f))
                        },
                        Brush.verticalGradient(0f to Color.White.copy(alpha = 0.26f), 1f to Color.White.copy(alpha = 0.07f)),
                        style = Stroke(sw),
                    )
                },
        )
        Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WheelColumn(
                count = LimitRules.MAX_HOURS + 1,
                value = hours,
                onValueChange = onHoursChange,
                rowHeight = rowHeight,
                name = stringResource(R.string.wheel_hours_name),
                unitLabel = pluralStringResource(R.plurals.wheel_hours_label, hours),
                spoken = { pluralStringResource(R.plurals.spoken_hours, it, it) },
                increaseLabel = stringResource(R.string.wheel_hours_increase),
                decreaseLabel = stringResource(R.string.wheel_hours_decrease),
                modifier = Modifier.weight(1f),
            )
            WheelColumn(
                count = 60,
                value = minutes,
                onValueChange = onMinutesChange,
                rowHeight = rowHeight,
                name = stringResource(R.string.wheel_minutes_name),
                unitLabel = stringResource(R.string.wheel_minutes_label),
                spoken = { pluralStringResource(R.plurals.spoken_minutes, it, it) },
                increaseLabel = stringResource(R.string.wheel_minutes_increase),
                decreaseLabel = stringResource(R.string.wheel_minutes_decrease),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun WheelColumn(
    count: Int,
    value: Int,
    onValueChange: (Int) -> Unit,
    rowHeight: Dp,
    name: String,
    unitLabel: String,
    spoken: @Composable (Int) -> String,
    increaseLabel: String,
    decreaseLabel: String,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = value.coerceIn(0, count - 1))
    val fling = rememberSnapFlingBehavior(state, SnapPosition.Center)
    val view = LocalView.current
    val reduce = LocalReduceMotion.current
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onValueChange)

    // The row nearest the middle of the viewport is the selected one.
    val centered by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val middle = info.viewportStartOffset + (info.viewportEndOffset - info.viewportStartOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - middle) }?.index
        }
    }

    // Wheel to value: report what the user landed on, with a tick for every row that passes the centre.
    LaunchedEffect(state) {
        var previous: Int? = null
        snapshotFlow { centered }.collect { index ->
            if (index != null) {
                if (previous != null && index != previous && state.isScrollInProgress) {
                    view.performHapticFeedback(
                        if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
                        else HapticFeedbackConstants.CLOCK_TICK,
                    )
                }
                previous = index
                if (index != currentValue) currentOnChange(index)
            }
        }
    }

    // Value to wheel: accessibility actions and restored state move the wheel without a finger on it.
    LaunchedEffect(value) {
        val target = value.coerceIn(0, count - 1)
        if (!state.isScrollInProgress && centered != target) {
            if (reduce) state.scrollToItem(target) else state.animateScrollToItem(target)
        }
    }

    val valueText = spoken(value)
    Row(
        modifier
            .fillMaxSize()
            .clearAndSetSemantics {
                contentDescription = name
                stateDescription = valueText
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..(count - 1).toFloat(), steps = count - 2)
                setProgress { target ->
                    onValueChange(target.roundToInt().coerceIn(0, count - 1))
                    true
                }
                customActions = listOf(
                    CustomAccessibilityAction(increaseLabel) {
                        onValueChange((value + 1).coerceAtMost(count - 1))
                        true
                    },
                    CustomAccessibilityAction(decreaseLabel) {
                        onValueChange((value - 1).coerceAtLeast(0))
                        true
                    },
                )
            },
    ) {
        LazyColumn(
            state = state,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = rowHeight * (VISIBLE_ROWS / 2)),
            modifier = Modifier.weight(1f).fillMaxSize(),
        ) {
            items(count) { index ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .graphicsLayer {
                            val info = state.layoutInfo
                            val me = info.visibleItemsInfo.firstOrNull { it.index == index }
                            if (me != null) {
                                val middle = info.viewportStartOffset + (info.viewportEndOffset - info.viewportStartOffset) / 2f
                                val rows = ((me.offset + me.size / 2f) - middle) / me.size
                                val distance = abs(rows).coerceAtMost(2.6f)
                                alpha = (1f - 0.30f * distance).coerceIn(0.16f, 1f)
                                val squeeze = 1f - 0.07f * distance
                                scaleX = squeeze
                                scaleY = squeeze
                                rotationX = -rows.coerceIn(-2f, 2f) * 26f
                                cameraDistance = 16f * density
                            }
                        }
                        .padding(end = 10.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        text = index.toString(),
                        style = GlassType.Wheel,
                        color = Glass.Text,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            Text(
                text = unitLabel,
                style = GlassType.Callout.copy(fontWeight = FontWeight.Medium),
                color = Glass.TextDim,
                maxLines = 1,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
    }
}
