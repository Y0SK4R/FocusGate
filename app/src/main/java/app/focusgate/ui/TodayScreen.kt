package app.focusgate.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focusgate.R
import app.focusgate.core.AppRow

/** Keeps content out from under a camera cutout when the phone is on its side. */
@Composable
fun Modifier.cutoutPadding(): Modifier =
    windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))

@Composable
fun TodayScreen(
    rows: List<AppRow>,
    protection: ProtectionState,
    dateText: String,
    onEdit: (AppRow) -> Unit,
    onAdd: () -> Unit,
    onProtectionAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalChrome.current
    val reduce = LocalReduceMotion.current
    val listState = rememberLazyListState()
    Box(modifier.fillMaxSize().cutoutPadding()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 20.dp,
                bottom = chrome.bottom + 56.dp + 40.dp,
            ),
        ) {
            item(key = "title") {
                LargeTitle(
                    title = stringResource(R.string.today_title),
                    subtitle = dateText,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
            item(key = "status") {
                ProtectionCard(
                    protection = protection,
                    noLimits = rows.isEmpty(),
                    onAction = onProtectionAction,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(top = 22.dp),
                )
            }
            if (rows.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = GlassIcons.Hourglass,
                        title = stringResource(R.string.today_empty_title),
                        body = stringResource(R.string.today_empty_body),
                        modifier = Modifier
                            .fillParentMaxHeight(0.5f)
                            .then(if (reduce) Modifier else Modifier.animateItem()),
                    )
                }
            } else {
                item(key = "header") {
                    SectionLabel(
                        stringResource(R.string.today_limits_header),
                        modifier = Modifier.padding(top = 28.dp, bottom = 10.dp),
                    )
                }
                itemsIndexed(rows, key = { _, row -> row.pkg }) { index, row ->
                    LimitRow(
                        row = row,
                        index = index,
                        count = rows.size,
                        onClick = { onEdit(row) },
                        modifier = if (reduce) Modifier else Modifier.animateItem(),
                    )
                }
            }
        }

        PrimaryButton(
            text = stringResource(R.string.today_add_app),
            onClick = onAdd,
            icon = GlassIcons.Plus,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = chrome.bottom + 16.dp),
        )
    }
}

/** Centered message for a screen with nothing to show yet. */
@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(76.dp)
                .glassSurface(ContinuousShape(24.dp), GlassStyles.Panel),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Glass.Text.copy(alpha = 0.92f), modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = GlassType.Title2, color = Glass.Text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            body,
            style = GlassType.Callout,
            color = Glass.TextDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 340.dp),
        )
    }
}

private class CardSpec(
    val icon: ImageVector,
    val title: Int,
    val body: Int,
    val action: Int?,
    val attention: Boolean,
)

@Composable
private fun ProtectionCard(
    protection: ProtectionState,
    noLimits: Boolean,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spec = when (protection) {
        ProtectionState.Active -> CardSpec(GlassIcons.CircleCheck, R.string.protection_active_title, R.string.protection_active_body, null, false)
        ProtectionState.Idle -> CardSpec(GlassIcons.CircleCheck, R.string.protection_idle_title, R.string.protection_idle_body, null, false)
        ProtectionState.ReminderOnly -> CardSpec(GlassIcons.Warning, R.string.protection_reminder_title, R.string.protection_reminder_body, R.string.protection_reminder_action, true)
        ProtectionState.CountingOnly -> CardSpec(GlassIcons.Warning, R.string.protection_counting_title, R.string.protection_counting_body, R.string.protection_reminder_action, true)
        ProtectionState.NoUsageAccess -> CardSpec(
            GlassIcons.Warning,
            R.string.protection_nousage_title,
            if (noLimits) R.string.protection_nousage_body_first else R.string.protection_nousage_body,
            if (noLimits) R.string.protection_setup_action else R.string.protection_nousage_action,
            true,
        )
        ProtectionState.Stopped -> CardSpec(GlassIcons.Warning, R.string.protection_stopped_title, R.string.protection_stopped_body, R.string.protection_stopped_action, true)
    }
    val reduce = LocalReduceMotion.current
    val accent by animateColorAsState(
        targetValue = if (spec.attention) Glass.Warn else Glass.Mint,
        animationSpec = if (reduce) snap() else tween(Motion.Fade),
        label = "protectionAccent",
    )
    Column(modifier.fillMaxWidth().glassPanel(30.dp).padding(horizontal = 18.dp, vertical = 18.dp)) {
        Row(
            Modifier.semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .drawBehind {
                        drawCircle(accent.copy(alpha = 0.16f))
                        drawCircle(accent.copy(alpha = 0.34f), style = Stroke(1.dp.toPx()))
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(spec.icon, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = spec.title,
                    transitionSpec = {
                        if (reduce) fadeIn(snap()) togetherWith fadeOut(snap())
                        else fadeIn(tween(Motion.Fade)) togetherWith fadeOut(tween(Motion.Micro))
                    },
                    label = "protectionTitle",
                ) { title ->
                    Text(stringResource(title), style = GlassType.Title3, color = Glass.Text)
                }
                Spacer(Modifier.height(3.dp))
                AnimatedContent(
                    targetState = spec.body,
                    transitionSpec = {
                        if (reduce) fadeIn(snap()) togetherWith fadeOut(snap())
                        else fadeIn(tween(Motion.Fade)) togetherWith fadeOut(tween(Motion.Micro))
                    },
                    label = "protectionBody",
                ) { body ->
                    Text(stringResource(body), style = GlassType.Subhead, color = Glass.TextDim)
                }
            }
        }
        if (spec.action != null) {
            Spacer(Modifier.height(6.dp))
            QuietButton(
                text = stringResource(spec.action),
                onClick = onAction,
                color = Glass.Mint,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}

@Composable
private fun LimitRow(
    row: AppRow,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val res = LocalContext.current.resources
    val reduce = LocalReduceMotion.current
    val press = rememberPressState()

    // Animated from state, keyed by the row: a new reading eases the bar to its new length instead of restarting it.
    val progress = animateFloatAsState(
        targetValue = row.fraction,
        animationSpec = if (reduce) snap() else spring(dampingRatio = 1f, stiffness = 120f),
        label = "usage",
    )
    val barColor by animateColorAsState(
        targetValue = when {
            row.isExhausted -> Glass.Danger
            row.fraction >= 0.85f -> Glass.Warn
            else -> Glass.Mint
        },
        animationSpec = if (reduce) snap() else tween(Motion.Fade),
        label = "usageColor",
    )

    val limitText = DurationFormat.short(res, row.limitMs)
    val leftText = when {
        row.isExhausted -> stringResource(R.string.row_reached)
        row.remainingMs < 60_000L -> stringResource(R.string.row_under_minute)
        else -> stringResource(R.string.row_left, DurationFormat.short(res, row.remainingMs, roundUp = true))
    }
    val description = if (row.isExhausted) {
        stringResource(R.string.row_description_reached, row.label, DurationFormat.spoken(res, row.limitMs))
    } else {
        stringResource(
            R.string.row_description,
            row.label,
            DurationFormat.spoken(res, row.limitMs),
            DurationFormat.spoken(res, row.usedMs),
            DurationFormat.spoken(res, row.remainingMs, roundUp = true),
        )
    }
    val editHint = stringResource(R.string.row_edit_hint)

    Row(
        modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .pressable(press, onClick, role = Role.Button, onClickLabel = editHint, scaleTo = 0.985f)
            .groupedSegment(index, count, dividerInset = 78.dp, press = press.progress)
            .heightIn(min = 76.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AppIcon(row.pkg, 48.dp)
        Column(Modifier.weight(1f)) {
            Text(row.label, style = GlassType.Headline, color = Glass.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            AnimatedContent(
                targetState = leftText,
                transitionSpec = {
                    if (reduce) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn(tween(Motion.Fade)) togetherWith fadeOut(tween(Motion.Micro))
                },
                label = "left",
            ) { text ->
                Text(
                    stringResource(R.string.row_limit_left, limitText, text),
                    style = GlassType.Footnote,
                    color = if (row.isExhausted) Glass.Danger else Glass.TextDim,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(9.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .drawBehind {
                        val radius = CornerRadius(size.height / 2f)
                        drawRoundRect(Color.White.copy(alpha = 0.10f), cornerRadius = radius)
                        val w = size.width * progress.value
                        if (w > 0.5f) {
                            drawRoundRect(
                                Brush.horizontalGradient(listOf(barColor.copy(alpha = 0.78f), barColor)),
                                size = Size(w.coerceAtLeast(size.height), size.height),
                                cornerRadius = radius,
                            )
                        }
                    },
            )
        }
        Icon(
            GlassIcons.ChevronRight,
            contentDescription = null,
            tint = Glass.Text.copy(alpha = 0.38f),
            modifier = Modifier.size(20.dp),
        )
    }
}
