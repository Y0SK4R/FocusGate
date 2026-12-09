package app.focusgate.ui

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.focusgate.R
import app.focusgate.data.Access

@Composable
fun SettingsScreen(
    access: Access,
    simplifyGlass: Boolean,
    onSimplifyGlassChange: (Boolean) -> Unit,
    onRequest: (AccessKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalChrome.current
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    LazyColumn(
        modifier.fillMaxSize().cutoutPadding(),
        contentPadding = PaddingValues(
            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 20.dp,
            bottom = chrome.bottom + 24.dp,
        ),
    ) {
        item(key = "title") {
            LargeTitle(stringResource(R.string.settings_title), modifier = Modifier.padding(horizontal = 24.dp))
        }
        item(key = "protectionHeader") {
            SectionLabel(
                stringResource(R.string.settings_protection),
                modifier = Modifier.padding(top = 26.dp, bottom = 10.dp),
            )
        }
        item(key = "usage") {
            AccessRow(
                icon = GlassIcons.Clock, title = R.string.setup_usage_title, granted = access.usageAccess,
                index = 0, count = 3, onClick = { onRequest(AccessKind.Usage) },
            )
        }
        item(key = "overlay") {
            AccessRow(
                icon = GlassIcons.Layers, title = R.string.setup_overlay_title, granted = access.overlay,
                index = 1, count = 3, onClick = { onRequest(AccessKind.Overlay) },
            )
        }
        item(key = "notifications") {
            AccessRow(
                icon = GlassIcons.Bell, title = R.string.setup_notif_title, granted = access.notifications,
                index = 2, count = 3, onClick = { onRequest(AccessKind.Notifications) },
                offLabel = R.string.setup_optional,
            )
        }
        item(key = "protectionNote") {
            Text(
                stringResource(R.string.settings_protection_note),
                style = GlassType.Footnote,
                color = Glass.TextFaint,
                modifier = Modifier.padding(horizontal = 26.dp, vertical = 10.dp),
            )
        }
        item(key = "appearanceHeader") {
            SectionLabel(
                stringResource(R.string.settings_appearance),
                modifier = Modifier.padding(top = 18.dp, bottom = 10.dp),
            )
        }
        item(key = "glass") {
            val label = stringResource(R.string.settings_reduce_glass)
            Row(
                Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .groupedSegment(0, 1)
                    .toggleable(value = simplifyGlass, role = Role.Switch, onValueChange = onSimplifyGlassChange)
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = GlassType.Headline, color = Glass.Text)
                    Text(
                        stringResource(R.string.settings_reduce_glass_body),
                        style = GlassType.Footnote,
                        color = Glass.TextDim,
                    )
                }
                Switch(
                    checked = simplifyGlass,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Glass.OnMint,
                        checkedTrackColor = Glass.Mint,
                        checkedBorderColor = Color.Transparent,
                        uncheckedThumbColor = Glass.Text.copy(alpha = 0.85f),
                        uncheckedTrackColor = Color.White.copy(alpha = 0.12f),
                        uncheckedBorderColor = Color.White.copy(alpha = 0.22f),
                    ),
                )
            }
        }
        item(key = "aboutHeader") {
            SectionLabel(
                stringResource(R.string.settings_about),
                modifier = Modifier.padding(top = 28.dp, bottom = 10.dp),
            )
        }
        item(key = "about") {
            Column(
                Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .glassPanel(28.dp)
                    .padding(horizontal = 20.dp, vertical = 18.dp)
                    .semantics(mergeDescendants = true) {},
            ) {
                Text(stringResource(R.string.app_name), style = GlassType.Title3, color = Glass.Text)
                Text(stringResource(R.string.tagline), style = GlassType.Subhead, color = Glass.Mint)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.settings_about_body), style = GlassType.Subhead, color = Glass.TextDim)
                if (version.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.settings_version, version),
                        style = GlassType.Footnote,
                        color = Glass.TextFaint,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccessRow(
    icon: ImageVector,
    title: Int,
    granted: Boolean,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    offLabel: Int = R.string.settings_off,
) {
    val press = rememberPressState(enabled = !granted)
    val status = stringResource(if (granted) R.string.setup_done else offLabel)
    val base = Modifier
        .padding(horizontal = 16.dp)
        .fillMaxWidth()
    Row(
        (if (granted) base else base.pressable(press, onClick, role = Role.Button, scaleTo = 0.985f))
            .groupedSegment(index, count, dividerInset = 66.dp, press = press.progress)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .size(34.dp)
                .drawBehind {
                    drawRoundRect(
                        Glass.Mint.copy(alpha = if (granted) 0.16f else 0.08f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (granted) Glass.Mint else Glass.TextDim,
                modifier = Modifier.size(20.dp),
            )
        }
        val statusColor = if (granted) Glass.Mint else if (offLabel == R.string.setup_optional) Glass.TextDim else Glass.Warn
        val titleStyle = GlassType.Headline.copy(fontWeight = FontWeight.Medium)
        val statusStyle = GlassType.Subhead.copy(fontWeight = FontWeight.Medium)
        if (LocalDensity.current.fontScale >= 1.3f) {
            // Large text: the status sits under the title so neither is squeezed into a mid-word break.
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = titleStyle, color = Glass.Text)
                Text(status, style = statusStyle, color = statusColor)
            }
        } else {
            Text(stringResource(title), style = titleStyle, color = Glass.Text, modifier = Modifier.weight(1f))
            Text(status, style = statusStyle, color = statusColor)
        }
        if (!granted) {
            Icon(
                GlassIcons.ChevronRight,
                contentDescription = null,
                tint = Glass.Text.copy(alpha = 0.38f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
