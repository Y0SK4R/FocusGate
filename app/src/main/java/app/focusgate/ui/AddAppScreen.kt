package app.focusgate.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focusgate.R
import app.focusgate.data.InstalledApp

/**
 * Choose an app: back button, large title, glass search field and one grouped glass list of installed apps. The title
 * folds away while the keyboard is up, so the list keeps its room.
 */
@Composable
fun AddAppScreen(
    apps: List<InstalledApp>?,
    limitedPackages: Map<String, Long>,
    usedToday: Map<String, Long>,
    onPick: (InstalledApp) -> Unit,
    onBack: () -> Unit,
    onLoad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val res = LocalContext.current.resources
    val reduce = LocalReduceMotion.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { onLoad() }

    val visible = remember(apps, query) {
        val q = query.trim()
        apps.orEmpty().filter { q.isEmpty() || it.label.contains(q, ignoreCase = true) }
    }
    val listState = rememberLazyListState()
    // A new query starts from the top, and scrolling the list puts the keyboard away.
    LaunchedEffect(query) { listState.scrollToItem(0) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) {
                focusManager.clearFocus()
                keyboard?.hide()
            }
        }
    }

    val keyboardUp = WindowInsets.ime.getBottom(density) > 0
    val bottomInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()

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
        AnimatedVisibility(
            visible = !keyboardUp,
            enter = if (reduce) fadeIn(snap()) else expandVertically(tween(Motion.Fade)) + fadeIn(tween(Motion.Fade)),
            exit = if (reduce) fadeOut(snap()) else shrinkVertically(tween(Motion.Micro)) + fadeOut(tween(Motion.Micro)),
        ) {
            LargeTitle(
                title = stringResource(R.string.add_title),
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp),
            )
        }
        SearchField(
            query = query,
            onQueryChange = { query = it },
            onSearch = {
                focusManager.clearFocus()
                keyboard?.hide()
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                apps == null -> Column(
                    Modifier.fillMaxSize().padding(top = 48.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(
                        color = Glass.Mint,
                        trackColor = Color0,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.add_loading), style = GlassType.Callout, color = Glass.TextDim)
                }

                visible.isEmpty() -> Column(
                    Modifier.fillMaxSize().padding(top = 48.dp, start = 32.dp, end = 32.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(GlassIcons.Search, contentDescription = null, tint = Glass.TextFaint, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.add_no_results, query.trim()),
                        style = GlassType.Callout,
                        color = Glass.TextDim,
                        textAlign = TextAlign.Center,
                    )
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = bottomInset + 28.dp),
                ) {
                    itemsIndexed(visible, key = { _, app -> app.pkg }) { index, app ->
                        val limit = limitedPackages[app.pkg]
                        val used = usedToday[app.pkg] ?: 0L
                        val subtitle = when {
                            limit != null -> stringResource(R.string.add_already, DurationFormat.short(res, limit))
                            used >= 60_000L -> stringResource(R.string.add_used_today, DurationFormat.short(res, used))
                            else -> null
                        }
                        AppListRow(
                            app = app,
                            subtitle = subtitle,
                            index = index,
                            count = visible.size,
                            onClick = {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                onPick(app)
                            },
                        )
                    }
                }
            }
        }
    }
}

private val Color0 = androidx.compose.ui.graphics.Color.Transparent

@Composable
private fun AppListRow(
    app: InstalledApp,
    subtitle: String?,
    index: Int,
    count: Int,
    onClick: () -> Unit,
) {
    val press = rememberPressState()
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(press, onClick, role = Role.Button, scaleTo = 0.985f)
            .groupedSegment(index, count, dividerInset = 76.dp, press = press.progress)
            .heightIn(min = 66.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AppIcon(app.pkg, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(
                app.label,
                style = GlassType.Headline.copy(fontWeight = FontWeight.Medium),
                color = Glass.Text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, style = GlassType.Footnote, color = Glass.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(
            GlassIcons.ChevronRight,
            contentDescription = null,
            tint = Glass.Text.copy(alpha = 0.38f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.add_search)
    val clearLabel = stringResource(R.string.add_search_clear)
    val focusRequester = remember { FocusRequester() }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .glassSurface(ContinuousShape(26.dp), GlassStyles.Control)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(GlassIcons.Search, contentDescription = null, tint = Glass.TextDim, modifier = Modifier.size(20.dp))
        Spacer(Modifier.size(10.dp))
        Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
            if (query.isEmpty()) {
                Text(label, style = GlassType.Body, color = Glass.TextFaint, maxLines = 1)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = GlassType.Body.copy(color = Glass.Text),
                cursorBrush = SolidColor(Glass.Mint),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    imeAction = ImeAction.Search,
                ),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .semantics { contentDescription = label },
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier
                    .size(48.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClickLabel = clearLabel,
                    ) {
                        onQueryChange("")
                        focusRequester.requestFocus()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    GlassIcons.Close,
                    contentDescription = clearLabel,
                    tint = Glass.TextDim,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
