package app.focusgate.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.focusgate.core.AppRow
import app.focusgate.core.LimitedApp
import app.focusgate.data.Access
import app.focusgate.data.AppCatalog
import app.focusgate.data.FocusRuntime
import app.focusgate.data.InstalledApp
import app.focusgate.data.Permissions
import app.focusgate.service.MonitorService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the protection card should say. */
enum class ProtectionState {
    Active, Idle,

    /** No overlay permission: a notification replaces the gate. */
    ReminderOnly,

    /** No overlay permission AND notifications are blocked: time is counted but nothing can interrupt the user. */
    CountingOnly,
    NoUsageAccess, Stopped,
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val runtime = FocusRuntime.get(app)

    private val _access = MutableStateFlow(Permissions.read(app))
    val access: StateFlow<Access> = _access.asStateFlow()

    val limits: StateFlow<List<LimitedApp>> = runtime.limits

    /** Limited apps with today's usage, A to Z. Limit edits show at once; usage follows the next poll. */
    val rows: StateFlow<List<AppRow>> = combine(runtime.limits, runtime.snapshot) { limits, snap ->
        limits.map { l ->
            AppRow(l.pkg, l.label, l.limitMs, snap.rows.firstOrNull { it.pkg == l.pkg }?.usedMs ?: 0L)
        }.sortedBy { it.label.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val usedToday: StateFlow<Map<String, Long>> = runtime.snapshot
        .map { it.usedTodayMs }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val protection: StateFlow<ProtectionState> =
        combine(_access, runtime.limits, MonitorService.running) { access, limits, running ->
            when {
                !access.usageAccess -> ProtectionState.NoUsageAccess
                !access.overlay ->
                    if (access.notifications) ProtectionState.ReminderOnly else ProtectionState.CountingOnly
                limits.isEmpty() -> ProtectionState.Idle
                !running -> ProtectionState.Stopped
                else -> ProtectionState.Active
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProtectionState.Idle)

    /** "Reduce glass effects": plain tinted panels instead of backdrop blur. Kept on this phone, like everything else. */
    private val prefs = app.getSharedPreferences("focusgate_ui", Context.MODE_PRIVATE)
    private val _simplifyGlass = MutableStateFlow(prefs.getBoolean(KEY_SIMPLIFY_GLASS, false))
    val simplifyGlass: StateFlow<Boolean> = _simplifyGlass.asStateFlow()

    fun setSimplifyGlass(value: Boolean) {
        _simplifyGlass.value = value
        prefs.edit().putBoolean(KEY_SIMPLIFY_GLASS, value).apply()
    }

    private val _installed = MutableStateFlow<List<InstalledApp>?>(null)
    val installedApps: StateFlow<List<InstalledApp>?> = _installed.asStateFlow()

    init {
        // Whenever the set of limits changes (add, edit, undo), make sure the watcher is running to enforce it.
        viewModelScope.launch { runtime.limits.collect { ensureServiceRunning() } }
    }

    /** Re-read permissions and catch usage up. Call whenever the app comes to the front. */
    fun refresh() {
        _access.value = Permissions.read(getApplication())
        ensureServiceRunning()
        pollOnce()
    }

    fun ensureServiceRunning() {
        if (runtime.limits.value.isNotEmpty() && !MonitorService.running.value) {
            runCatching { MonitorService.start(getApplication()) }
        }
    }

    fun loadApps() {
        if (_installed.value != null) return
        viewModelScope.launch(Dispatchers.IO) { _installed.value = AppCatalog.load(getApplication()) }
    }

    fun saveLimit(pkg: String, label: String, limitMs: Long) {
        runtime.setLimit(LimitedApp(pkg, label, limitMs))
        ensureServiceRunning()
        pollOnce()
    }

    fun removeLimit(pkg: String) {
        runtime.removeLimit(pkg)
    }

    private fun pollOnce() {
        viewModelScope.launch(Dispatchers.IO) {
            if (Permissions.hasUsageAccess(getApplication())) runCatching { runtime.poll() }
        }
    }

    private companion object {
        const val KEY_SIMPLIFY_GLASS = "simplify_glass"
    }
}
