package app.focusgate.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.focusgate.R
import app.focusgate.data.Access

/** Which Android access an explanation dialog is about. */
enum class AccessKind { Usage, Overlay, Notifications }

@Composable
fun SetupScreen(
    access: Access,
    onBack: () -> Unit,
    onRequest: (AccessKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .cutoutPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
    ) {
        Box(Modifier.padding(start = 16.dp, top = 8.dp)) {
            GlassIconButton(
                icon = GlassIcons.ChevronLeft,
                contentDescription = stringResource(R.string.navigate_back),
                onClick = onBack,
            )
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LargeTitle(stringResource(R.string.setup_title), modifier = Modifier.padding(horizontal = 8.dp))
            Text(
                stringResource(R.string.tagline),
                style = GlassType.Headline,
                color = Glass.Mint,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Text(
                stringResource(R.string.setup_intro),
                style = GlassType.Callout,
                color = Glass.TextDim,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
            AccessCard(
                icon = GlassIcons.Clock,
                title = R.string.setup_usage_title,
                body = R.string.setup_usage_body,
                granted = access.usageAccess,
                requiredLabel = R.string.setup_needed,
                actionLabel = R.string.setup_open_settings,
                onAction = { onRequest(AccessKind.Usage) },
            )
            AccessCard(
                icon = GlassIcons.Layers,
                title = R.string.setup_overlay_title,
                body = R.string.setup_overlay_body,
                granted = access.overlay,
                requiredLabel = R.string.setup_needed,
                actionLabel = R.string.setup_open_settings,
                onAction = { onRequest(AccessKind.Overlay) },
            )
            AccessCard(
                icon = GlassIcons.Bell,
                title = R.string.setup_notif_title,
                body = R.string.setup_notif_body,
                granted = access.notifications,
                requiredLabel = R.string.setup_optional,
                actionLabel = R.string.setup_allow,
                onAction = { onRequest(AccessKind.Notifications) },
            )
        }
    }
}

@Composable
private fun AccessCard(
    icon: ImageVector,
    title: Int,
    body: Int,
    granted: Boolean,
    requiredLabel: Int,
    actionLabel: Int,
    onAction: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .glassPanel(28.dp)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .drawBehind {
                        drawRoundRect(
                            Glass.Mint.copy(alpha = if (granted) 0.16f else 0.08f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(11.dp.toPx()),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = if (granted) Glass.Mint else Glass.TextDim, modifier = Modifier.size(21.dp))
            }
            Text(
                stringResource(title),
                style = GlassType.Headline,
                color = Glass.Text,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Text(
                stringResource(if (granted) R.string.setup_done else requiredLabel),
                style = GlassType.Subhead.copy(fontWeight = FontWeight.Medium),
                color = if (granted) Glass.Mint else if (requiredLabel == R.string.setup_optional) Glass.TextDim else Glass.Warn,
            )
        }
        Text(stringResource(body), style = GlassType.Subhead, color = Glass.TextDim)
        if (!granted) {
            PrimaryButton(
                text = stringResource(actionLabel),
                onClick = onAction,
                minHeight = 48.dp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Always shown before Android Settings opens, so nobody lands on a system screen without knowing what to do there. */
@Composable
fun AccessExplainDialog(kind: AccessKind, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val (title, body, icon) = when (kind) {
        AccessKind.Usage -> Triple(R.string.dialog_usage_title, R.string.dialog_usage_body, GlassIcons.Clock)
        AccessKind.Overlay -> Triple(R.string.dialog_overlay_title, R.string.dialog_overlay_body, GlassIcons.Layers)
        AccessKind.Notifications -> Triple(R.string.dialog_notif_title, R.string.dialog_notif_body, GlassIcons.Bell)
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .glassSurface(ContinuousShape(36.dp), GlassStyles.Dialog)
                .padding(horizontal = 24.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .drawBehind { drawCircle(Glass.Mint.copy(alpha = 0.14f)) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = Glass.Mint, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(title),
                style = GlassType.Title3,
                color = Glass.Text,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(body),
                style = GlassType.Callout,
                color = Glass.TextDim,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            PrimaryButton(
                text = stringResource(if (kind == AccessKind.Notifications) R.string.setup_allow else R.string.setup_open_settings),
                onClick = onConfirm,
                modifier = Modifier.fillMaxWidth(),
            )
            QuietButton(stringResource(R.string.dialog_cancel), onClick = onDismiss, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
