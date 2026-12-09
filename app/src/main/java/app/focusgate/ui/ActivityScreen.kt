package app.focusgate.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.focusgate.R
import app.focusgate.core.AppRow

/**
 * Today's time on the apps that have a limit. Built only from what FocusGate really measures: no history is invented,
 * and apps without a limit are not tracked here.
 */
@Composable
fun ActivityScreen(rows: List<AppRow>, dateText: String, modifier: Modifier = Modifier) {
    val chrome = LocalChrome.current
    val res = LocalContext.current.resources
    val sorted = remember(rows) { rows.sortedByDescending { it.usedMs } }
    val totalMs = rows.sumOf { it.usedMs }
    val reached = rows.count { it.isExhausted }

    LazyColumn(
        modifier.fillMaxSize().cutoutPadding(),
        contentPadding = PaddingValues(
            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 20.dp,
            bottom = chrome.bottom + 24.dp,
        ),
    ) {
        item(key = "title") {
            LargeTitle(
                title = stringResource(R.string.activity_title),
                subtitle = dateText,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        }
        if (rows.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = GlassIcons.Activity,
                    title = stringResource(R.string.activity_empty_title),
                    body = stringResource(R.string.activity_empty_body),
                    modifier = Modifier.fillParentMaxHeight(0.62f),
                )
            }
        } else {
            item(key = "summary") {
                val totalText = if (totalMs < 60_000L && totalMs == 0L) {
                    res.getString(R.string.duration_min, 0)
                } else {
                    DurationFormat.short(res, totalMs)
                }
                val totalSpoken = DurationFormat.spoken(res, totalMs)
                val appsText = pluralStringResource(R.plurals.activity_apps, rows.size, rows.size)
                val reachedText = if (reached == 0) {
                    stringResource(R.string.activity_none_reached)
                } else {
                    pluralStringResource(R.plurals.activity_reached, reached, reached)
                }
                val label = stringResource(R.string.activity_total_label)
                Column(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .padding(top = 22.dp)
                        .fillMaxWidth()
                        .glassPanel(30.dp)
                        .padding(horizontal = 22.dp, vertical = 20.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "$label: $totalSpoken. $appsText. $reachedText."
                        },
                ) {
                    Text(label, style = GlassType.Subhead, color = Glass.TextDim)
                    Spacer(Modifier.height(4.dp))
                    Text(totalText, style = GlassType.LargeTitle.copy(letterSpacing = (-0.8).sp), color = Glass.Text)
                    Spacer(Modifier.height(10.dp))
                    Text("$appsText · $reachedText", style = GlassType.Subhead, color = Glass.TextDim)
                }
            }
            item(key = "header") {
                SectionLabel(
                    stringResource(R.string.activity_by_app),
                    modifier = Modifier.padding(top = 28.dp, bottom = 10.dp),
                )
            }
            itemsIndexed(sorted, key = { _, row -> row.pkg }) { index, row ->
                ActivityRow(row, index, sorted.size)
            }
        }
    }
}

@Composable
private fun ActivityRow(row: AppRow, index: Int, count: Int) {
    val res = LocalContext.current.resources
    val reduce = LocalReduceMotion.current
    val progress = animateFloatAsState(
        targetValue = row.fraction,
        animationSpec = if (reduce) snap() else spring(dampingRatio = 1f, stiffness = 120f),
        label = "activityBar",
    )
    val used = DurationFormat.short(res, row.usedMs)
    val limit = DurationFormat.short(res, row.limitMs)
    val barColor = when {
        row.isExhausted -> Glass.Danger
        row.fraction >= 0.85f -> Glass.Warn
        else -> Glass.Mint
    }
    val description = stringResource(
        R.string.activity_row_description,
        row.label,
        DurationFormat.spoken(res, row.usedMs),
        DurationFormat.spoken(res, row.limitMs),
    )
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .groupedSegment(index, count, dividerInset = 70.dp)
            .heightIn(min = 68.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AppIcon(row.pkg, 40.dp)
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                Text(
                    row.label,
                    style = GlassType.Headline.copy(fontWeight = FontWeight.Medium),
                    color = Glass.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    stringResource(R.string.activity_used_of, used, limit),
                    style = GlassType.Footnote,
                    color = Glass.TextDim,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(8.dp))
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
    }
}
