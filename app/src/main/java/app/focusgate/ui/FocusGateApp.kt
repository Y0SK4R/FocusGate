package app.focusgate.ui

import android.Manifest
import android.app.Activity
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focusgate.R
import app.focusgate.data.Permissions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val ROUTE_ADD = "add"
private const val ROUTE_SETUP = "setup"

/**
 * The shell. Three tabs (Today, Activity, Settings) share a floating glass tab bar; "Choose an app" and the first-run
 * setup page are pushed on top with a shared-axis slide. One sheet, one scrim and one background blur are all driven
 * by the sheet's single position value.
 */
@Composable
fun FocusGateApp(vm: MainViewModel) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val blurOn = LocalGlassEffects.current.blur

    val rows by vm.rows.collectAsStateWithLifecycle()
    val protection by vm.protection.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val installed by vm.installedApps.collectAsStateWithLifecycle()
    val usedToday by vm.usedToday.collectAsStateWithLifecycle()
    val simplifyGlass by vm.simplifyGlass.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var pushed by rememberSaveable { mutableStateOf<String?>(null) }
    var sheetTarget by rememberSaveable(stateSaver = LimitTargetSaver) { mutableStateOf<LimitTarget?>(null) }
    var explainName by rememberSaveable { mutableStateOf<String?>(null) }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    val explain = explainName?.let { runCatching { AccessKind.valueOf(it) }.getOrNull() }

    val toast = remember { ToastState() }
    val dateText = rememberDateText()
    val push = remember { Animatable(if (pushed != null) 1f else 0f) }
    val sheet = rememberSheetController(initiallyShown = sheetTarget != null)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    val navSpec: AnimationSpec<Float> = if (reduce) snap() else tween(Motion.Navigate, easing = Motion.Standard)

    fun openRoute(route: String) {
        if (pushed != null || sheetTarget != null) return // already on its way: a second tap does nothing
        pushed = route
        scope.launch { push.animateTo(1f, navSpec) }
    }

    fun closeRoute() {
        if (pushed == null) return
        scope.launch {
            push.animateTo(0f, navSpec)
            pushed = null
        }
    }

    fun dismissSheet(velocity: Float = 0f) {
        if (sheetTarget == null || sheet.closing) return
        scope.launch {
            sheet.hide(velocity)
            sheetTarget = null
            sheet.closing = false
        }
    }

    // Opening: the sheet starts once it has been measured, so it never flashes at rest before it slides up.
    LaunchedEffect(sheetTarget != null, sheet.heightPx > 0f) {
        if (sheetTarget != null && sheet.heightPx > 0f && !sheet.closing && sheet.shown.value < 1f) sheet.show()
    }

    // Back, from the most specific thing to the least: sheet, pushed page, other tab.
    BackHandler(enabled = pushed == null && sheetTarget == null && tab != 0) { tab = 0 }

    PredictiveBackHandler(enabled = pushed != null && sheetTarget == null) { events ->
        try {
            events.collect { push.snapTo(1f - it.progress) }
            push.animateTo(0f, if (reduce) snap() else tween(Motion.Fade, easing = Motion.Standard))
            pushed = null
        } catch (cancelled: CancellationException) {
            scope.launch { push.animateTo(1f, Motion.settleSpring()) }
        }
    }

    PredictiveBackHandler(enabled = sheetTarget != null && !sheet.closing) { events ->
        try {
            events.collect { sheet.shown.snapTo(1f - it.progress * 0.10f) }
            dismissSheet()
        } catch (cancelled: CancellationException) {
            scope.launch { sheet.settle(0f) }
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.refresh()
    }

    fun openAccessSettings(kind: AccessKind) {
        when (kind) {
            AccessKind.Usage -> context.startActivity(Permissions.usageAccessSettings(context))
            AccessKind.Overlay -> context.startActivity(Permissions.overlaySettings(context))
            AccessKind.Notifications -> {
                val canAsk = Build.VERSION.SDK_INT >= 33 &&
                    (!askedNotifications ||
                        ActivityCompat.shouldShowRequestPermissionRationale(
                            context as Activity,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ))
                if (canAsk) {
                    askedNotifications = true
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.startActivity(Permissions.notificationSettings(context))
                }
            }
        }
    }

    val removedFormat = stringResource(R.string.snackbar_removed)
    val undoLabel = stringResource(R.string.snackbar_undo)

    BoxWithConstraints(Modifier.fillMaxSize().background(Glass.Background)) {
        val rootHeight = maxHeight
        val backdrop = rememberBackdropState()
        var tabBarHeightPx by remember { mutableIntStateOf(0) }
        val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val tabBarMargin = navInset + 10.dp
        val chromeBottom = with(density) { tabBarHeightPx.toDp() } + tabBarMargin + 6.dp
        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

        CompositionLocalProvider(
            LocalBackdrop provides backdrop,
            LocalChrome provides ChromeInsets(chromeBottom),
        ) {
            // Everything glass can blur lives in this one subtree.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // The screen softens as the sheet rises. Without RenderEffect the scrim alone does the work.
                        val p = sheet.progress
                        if (blurOn && p > 0.01f) {
                            val radius = 16.dp.toPx() * p
                            renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                        } else {
                            renderEffect = null
                        }
                    }
                    .backdropSource(backdrop)
                    .then(if (sheetTarget != null) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
                AuroraBackground()

                val showBase by remember { derivedStateOf { push.value < 0.995f } }
                if (showBase) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = push.value
                                translationX = -p * size.width * 0.14f
                                alpha = 1f - 0.7f * p
                            },
                    ) {
                        Crossfade(
                            targetState = tab,
                            animationSpec = if (reduce) snap() else tween(Motion.Fade),
                            label = "tab",
                        ) { current ->
                            when (current) {
                                0 -> TodayScreen(
                                    rows = rows,
                                    protection = protection,
                                    dateText = dateText,
                                    onEdit = { row ->
                                        if (sheetTarget == null) {
                                            sheetTarget = LimitTarget(row.pkg, row.label, row.limitMs, row.usedMs)
                                        }
                                    },
                                    onAdd = { openRoute(ROUTE_ADD) },
                                    onProtectionAction = {
                                        when (protection) {
                                            ProtectionState.NoUsageAccess ->
                                                if (rows.isEmpty()) openRoute(ROUTE_SETUP) else explainName = AccessKind.Usage.name
                                            ProtectionState.ReminderOnly, ProtectionState.CountingOnly ->
                                                explainName = AccessKind.Overlay.name
                                            ProtectionState.Stopped -> vm.ensureServiceRunning()
                                            else -> Unit
                                        }
                                    },
                                )

                                1 -> ActivityScreen(rows = rows, dateText = dateText)

                                else -> SettingsScreen(
                                    access = access,
                                    simplifyGlass = simplifyGlass,
                                    onSimplifyGlassChange = vm::setSimplifyGlass,
                                    onRequest = { explainName = it.name },
                                )
                            }
                        }
                    }
                }

                val route = pushed
                if (route != null) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = push.value
                                translationX = (1f - p) * size.width * 0.26f
                                alpha = p.coerceIn(0f, 1f)
                            }
                            .pointerInput(Unit) {}, // the page underneath must not hear touches while this one is on top
                    ) {
                        when (route) {
                            ROUTE_ADD -> AddAppScreen(
                                apps = installed,
                                limitedPackages = rows.associate { it.pkg to it.limitMs },
                                usedToday = usedToday,
                                onPick = { app ->
                                    if (sheetTarget == null) {
                                        val existing = rows.firstOrNull { it.pkg == app.pkg }
                                        sheetTarget = LimitTarget(app.pkg, app.label, existing?.limitMs, usedToday[app.pkg] ?: 0L)
                                    }
                                },
                                onBack = { closeRoute() },
                                onLoad = vm::loadApps,
                            )

                            else -> SetupScreen(
                                access = access,
                                onBack = { closeRoute() },
                                onRequest = { explainName = it.name },
                            )
                        }
                    }
                }
            }

            // Soft protection behind the system navigation area, so scrolled text never collides with the
            // 3-button or gesture-bar icons. It sits under the tab bar, the sheet and the toast.
            if (navInset > 0.dp) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(navInset + 26.dp)
                        .drawBehind {
                            drawRect(
                                Brush.verticalGradient(
                                    listOf(Glass.Background.copy(alpha = 0f), Glass.Background.copy(alpha = 0.88f)),
                                ),
                            )
                        },
                )
            }

            // The floating tab bar rides above the content and fades away while a page is pushed.
            val tabBarVisible by remember { derivedStateOf { push.value < 0.98f } }
            if (tabBarVisible) {
                val tabs = listOf(
                    TabSpec(GlassIcons.Clock, stringResource(R.string.tab_today)),
                    TabSpec(GlassIcons.Activity, stringResource(R.string.tab_activity)),
                    TabSpec(GlassIcons.Gear, stringResource(R.string.tab_settings)),
                )
                GlassTabBar(
                    tabs = tabs,
                    selected = tab,
                    onSelect = { if (pushed == null && sheetTarget == null) tab = it },
                    invalidateOn = { push.value },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 20.dp)
                        .padding(bottom = tabBarMargin)
                        .onSizeChanged { tabBarHeightPx = it.height }
                        .graphicsLayer {
                            val p = push.value
                            // Gone when a page is pushed, and quietly out of the way while the sheet is up, so it never shows through the glass.
                            alpha = (1f - p) * (1f - sheet.progress)
                            translationY = p * 36.dp.toPx()
                        }
                        .then(if (sheetTarget != null) Modifier.clearAndSetSemantics {} else Modifier),
                )
            }

            GlassToastHost(toast, Modifier.align(Alignment.BottomCenter))

            val target = sheetTarget
            if (target != null) {
                SheetScrim(
                    progress = { (sheet.progress * (if (blurOn) 1f else 1.2f)).coerceAtMost(1f) },
                    onTap = { dismissSheet() },
                )
                LimitSheet(
                    target = target,
                    controller = sheet,
                    maxHeight = rootHeight - topInset - 12.dp,
                    onSave = { limitMs ->
                        vm.saveLimit(target.pkg, target.label, limitMs)
                        toast.show(
                            resources.getString(
                                if (target.currentLimitMs == null) R.string.toast_limit_set else R.string.toast_limit_updated,
                                target.label,
                            ),
                        )
                        dismissSheet()
                        closeRoute()
                    },
                    onRemove = target.currentLimitMs?.let { previous ->
                        {
                            vm.removeLimit(target.pkg)
                            toast.show(removedFormat.format(target.label), undoLabel) {
                                vm.saveLimit(target.pkg, target.label, previous)
                            }
                            dismissSheet()
                            closeRoute()
                        }
                    },
                    onDismiss = { velocity -> dismissSheet(velocity) },
                )
            }
        }

        explain?.let { kind ->
            AccessExplainDialog(
                kind = kind,
                onConfirm = {
                    explainName = null
                    openAccessSettings(kind)
                },
                onDismiss = { explainName = null },
            )
        }
    }
}

/** Today's date in the user's language and order ("Tuesday, 9 December"), refreshed at midnight and on return. */
@Composable
private fun rememberDateText(): String {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { today = LocalDate.now() }
    LaunchedEffect(today) {
        val now = LocalDateTime.now()
        val midnight = today.plusDays(1).atStartOfDay()
        val wait = java.time.Duration.between(now, midnight).toMillis().coerceAtLeast(1_000L)
        delay(wait + 500L)
        today = LocalDate.now(ZoneId.systemDefault())
    }
    val locale = LocalConfiguration.current.locales[0]
    return remember(today, locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM")
        DateTimeFormatter.ofPattern(pattern, locale).format(today)
    }
}
