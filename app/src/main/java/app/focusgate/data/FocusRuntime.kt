package app.focusgate.data

import android.app.usage.UsageStatsManager
import android.content.Context
import app.focusgate.core.AppRow
import app.focusgate.core.LimitedApp
import app.focusgate.core.Snapshot
import app.focusgate.core.UsageTracker
import app.focusgate.core.WallClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The one place limits and usage live while the process is alive. The monitor service and the UI share it, so the
 * Today screen and the gate can never disagree.
 */
class FocusRuntime private constructor(context: Context) {

    private val store = FocusStore(context.filesDir)
    private val lock = Any()

    private val tracker = UsageTracker(
        source = UsageStatsEventSource(context.getSystemService(UsageStatsManager::class.java)),
        clock = WallClock,
        initial = store.loadUsage(),
    )

    private val _limits = MutableStateFlow(store.loadLimits())
    val limits: StateFlow<List<LimitedApp>> = _limits.asStateFlow()

    private val _snapshot = MutableStateFlow(
        Snapshot(rows = _limits.value.map { AppRow(it.pkg, it.label, it.limitMs, 0L) }),
    )
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    private var lastPersistedAtMs = 0L

    fun setLimit(limit: LimitedApp) {
        synchronized(lock) {
            val next = _limits.value.filterNot { it.pkg == limit.pkg } + limit
            store.saveLimits(next)
            _limits.value = next
        }
    }

    fun removeLimit(pkg: String) {
        synchronized(lock) {
            val next = _limits.value.filterNot { it.pkg == pkg }
            store.saveLimits(next)
            _limits.value = next
        }
    }

    /**
     * Catches usage up to now and returns the result. Blocking (it reads the usage event stream), so call it off the
     * main thread. Safe to call from several places; calls are serialised.
     */
    fun poll(): Snapshot = synchronized(lock) {
        val limits = _limits.value
        val snap = tracker.poll(limits)
        _snapshot.value = snap
        persistIfDue()
        snap
    }

    /** Writes usage to disk now (screen off, service stopping). */
    fun flush() = synchronized(lock) {
        tracker.currentState()?.let { store.saveUsage(it) }
        lastPersistedAtMs = System.currentTimeMillis()
    }

    private fun persistIfDue() {
        val now = System.currentTimeMillis()
        if (now - lastPersistedAtMs >= PERSIST_EVERY_MS) {
            tracker.currentState()?.let { store.saveUsage(it) }
            lastPersistedAtMs = now
        }
    }

    companion object {
        private const val PERSIST_EVERY_MS = 5_000L

        @Volatile
        private var instance: FocusRuntime? = null

        fun get(context: Context): FocusRuntime =
            instance ?: synchronized(this) {
                instance ?: FocusRuntime(context.applicationContext).also { instance = it }
            }
    }
}
