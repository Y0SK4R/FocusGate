package app.focusgate.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.focusgate.R

/**
 * The full-screen gate shown over a limited app. Calm by design: one sentence, one way out.
 * It eases in (fade and a small rise), or simply appears when animations are off. The page is fully opaque: it has
 * to hide the app underneath, so the glass here sits on FocusGate's own background, never on the blocked app.
 */
@Composable
fun GateScreen(appLabel: String, pkg: String, limitMs: Long, onBackToHome: () -> Unit) {
    val res = LocalContext.current.resources
    val reduce = LocalReduceMotion.current
    var shown by remember { mutableStateOf(reduce) }
    LaunchedEffect(Unit) { shown = true }

    val alpha by animateFloatAsState(if (shown) 1f else 0f, calmSpec(320), label = "gateAlpha")
    val rise by animateDpAsState(if (shown) 0.dp else 20.dp, calmSpec(420), label = "gateRise")

    val message = stringResource(R.string.gate_message, DurationFormat.spoken(res, limitMs), appLabel)
    val paneTitle = stringResource(R.string.gate_pane_title)

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha }
            .semantics { this.paneTitle = paneTitle },
    ) {
        AuroraBackground()
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .graphicsLayer { translationY = rise.toPx() },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .glassSurface(ContinuousShape(40.dp), GlassStyles.Dialog)
                    .padding(horizontal = 26.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AppIcon(pkg, 88.dp)
                Spacer(Modifier.height(24.dp))
                Text(
                    stringResource(R.string.gate_heading),
                    style = GlassType.Title1,
                    color = Glass.Text,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    message,
                    style = GlassType.Title3,
                    color = Glass.Text,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.gate_reset),
                    style = GlassType.Callout,
                    color = Glass.TextDim,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(28.dp))
            PrimaryButton(
                text = stringResource(R.string.gate_home),
                onClick = onBackToHome,
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            )
        }
    }
}
