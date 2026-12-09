package app.focusgate.core

import java.time.ZoneId

/** Where usage events come from. Production reads UsageStatsManager; tests feed a list. */
fun interface EventSource {
    /** Events with fromMs <= timeMs < toMs, in any order. */
    fun events(fromMs: Long, toMs: Long): List<UsageEvent>
}

/** An app the user limited. */
data class LimitedApp(val pkg: String, val label: String, val limitMs: Long)

/** One row of the Today screen. */
data class AppRow(val pkg: String, val label: String, val limitMs: Long, val usedMs: Long) {
    val remainingMs: Long get() = (limitMs - usedMs).coerceAtLeast(0L)
    val isExhausted: Boolean get() = usedMs >= limitMs
    val fraction: Float get() = if (limitMs <= 0) 1f else (usedMs.toFloat() / limitMs).coerceIn(0f, 1f)
}

/** A point-in-time view derived from [UsageState] and the configured limits. */
data class Snapshot(
    val rows: List<AppRow> = emptyList(),
    val foregroundPackage: String? = null,
    val isActive: Boolean = false,
    /** Active time today for every app, limited or not (used to say "already used today" when picking an app). */
    val usedTodayMs: Map<String, Long> = emptyMap(),
) {
    val exhaustedPackages: Set<String> get() = rows.filter { it.isExhausted }.map { it.pkg }.toSet()
}

/**
 * Keeps [UsageState] current by replaying the usage event stream. Because events carry timestamps, time spent
 * while FocusGate's process was dead is still counted correctly on the next [poll].
 *
 * Not thread-safe: callers serialise access.
 */
class UsageTracker(
    private val source: EventSource,
    private val clock: Clock,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    initial: UsageState? = null,
    private val lookbackMs: Long = 6 * 60 * 60 * 1000L,
) {
    private var state: UsageState? = initial

    /** The state as of the last poll, for persistence. */
    fun currentState(): UsageState? = state

    fun poll(limits: List<LimitedApp>): Snapshot {
        val now = clock.nowMs()
        val z = zone()
        val caps = limits.associate { it.pkg to it.limitMs }

        var s: UsageState
        val from: Long
        val existing = state
        if (existing == null) {
            // Start a little before midnight so we learn which app was already in front when the day began.
            val begin = UsageEngine.startOfDay(now, z) - lookbackMs
            s = UsageEngine.fresh(begin, z)
            from = begin
        } else {
            s = existing
            from = existing.watermarkMs + 1
        }

        val events = source.events(from, now + 1).sortedBy { it.timeMs }
        for (e in events) s = UsageEngine.apply(s, e, z, caps)
        s = UsageEngine.advanceTo(s, now, z, caps)

        state = s
        return snapshotOf(s, limits)
    }

    companion object {
        fun snapshotOf(s: UsageState, limits: List<LimitedApp>): Snapshot = Snapshot(
            rows = limits.map { AppRow(it.pkg, it.label, it.limitMs, s.usedMs[it.pkg] ?: 0L) },
            foregroundPackage = s.foregroundPackage,
            isActive = s.isActive,
            usedTodayMs = s.usedMs,
        )
    }
}
