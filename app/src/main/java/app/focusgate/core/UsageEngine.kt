package app.focusgate.core

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

/** Time source. Production uses [WallClock]; tests use a fake so midnight can be crossed without touching the phone. */
fun interface Clock {
    fun nowMs(): Long
}

object WallClock : Clock {
    override fun nowMs(): Long = System.currentTimeMillis()
}

enum class EventKind { Resumed, Paused, ScreenOn, ScreenOff, KeyguardShown, KeyguardHidden, DeviceShutdown }

/** One entry from Android's usage event stream, reduced to what FocusGate needs. */
data class UsageEvent(
    val timeMs: Long,
    val kind: EventKind,
    val pkg: String = "",
    val cls: String = "",
)

@Serializable
data class ActivityRef(val pkg: String, val cls: String)

/**
 * Everything needed to resume counting after the process dies.
 *
 * [cursorMs]    time up to which usage has been accounted.
 * [watermarkMs] timestamp of the last event applied (the next query starts just after it).
 * [usedMs]      active foreground time today, per package. Reset at local midnight.
 */
@Serializable
data class UsageState(
    val dayStartMs: Long = 0L,
    val cursorMs: Long = 0L,
    val watermarkMs: Long = 0L,
    val usedMs: Map<String, Long> = emptyMap(),
    val resumed: List<ActivityRef> = emptyList(),
    val screenOn: Boolean = true,
    val keyguardShown: Boolean = false,
) {
    /** Package of the most recently resumed activity that has not been paused since. */
    val foregroundPackage: String? get() = resumed.lastOrNull()?.pkg

    /** The screen is on and unlocked, so whatever is in front is actually being used. */
    val isActive: Boolean get() = screenOn && !keyguardShown

    /** The package that earns usage time right now, or null (screen off, locked, nothing in front). */
    val countingPackage: String? get() = if (isActive) foregroundPackage else null
}

/**
 * Pure usage accounting. No Android, no clock: callers pass timestamps, which is what makes
 * midnight rollover, lock and app-switch behaviour testable.
 */
object UsageEngine {

    fun startOfDay(ms: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

    private fun nextDayStart(dayStartMs: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(dayStartMs).atZone(zone).toLocalDate().plusDays(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()

    /** A blank state whose accounting begins at [fromMs]. */
    fun fresh(fromMs: Long, zone: ZoneId): UsageState = UsageState(
        dayStartMs = startOfDay(fromMs, zone),
        cursorMs = fromMs,
        watermarkMs = fromMs - 1,
    )

    /**
     * Accounts the interval [state.cursorMs, tMs) to the counting package, splitting at local midnight
     * so a session that crosses midnight only contributes its post-midnight part to the new day.
     *
     * [capsMs] holds each limited app's limit: usage for it stops growing once the limit is reached, so
     * time spent staring at the gate is never counted as use.
     */
    fun advanceTo(
        state: UsageState,
        tMs: Long,
        zone: ZoneId,
        capsMs: Map<String, Long> = emptyMap(),
    ): UsageState {
        if (tMs <= state.cursorMs) return state

        var cursor = state.cursorMs
        var dayStart = state.dayStartMs
        var used = state.usedMs

        // Timezone or manual clock change: the stored day no longer matches the calendar.
        val expectedDay = startOfDay(cursor, zone)
        if (expectedDay != dayStart) {
            dayStart = expectedDay
            used = emptyMap()
        }

        val counting = state.countingPackage
        while (cursor < tMs) {
            val nextMidnight = nextDayStart(dayStart, zone)
            val end = minOf(tMs, nextMidnight)
            if (counting != null && end > cursor) {
                val current = used[counting] ?: 0L
                val cap = maxOf(capsMs[counting] ?: Long.MAX_VALUE, current)
                val updated = minOf(current + (end - cursor), cap)
                if (updated != current) used = used + (counting to updated)
            }
            cursor = end
            if (cursor == nextMidnight) {
                dayStart = nextMidnight
                used = emptyMap()
            }
        }
        return state.copy(dayStartMs = dayStart, cursorMs = cursor, usedMs = used)
    }

    /** Accounts time up to the event, then applies the event's state change. */
    fun apply(
        state: UsageState,
        event: UsageEvent,
        zone: ZoneId,
        capsMs: Map<String, Long> = emptyMap(),
    ): UsageState {
        val s = advanceTo(state, event.timeMs, zone, capsMs)
        val ref = ActivityRef(event.pkg, event.cls)
        val next = when (event.kind) {
            EventKind.Resumed -> s.copy(resumed = s.resumed.filterNot { it == ref } + ref)
            EventKind.Paused -> s.copy(resumed = s.resumed.filterNot { it == ref })
            EventKind.ScreenOn -> s.copy(screenOn = true)
            EventKind.ScreenOff -> s.copy(screenOn = false)
            EventKind.KeyguardShown -> s.copy(keyguardShown = true)
            EventKind.KeyguardHidden -> s.copy(keyguardShown = false)
            EventKind.DeviceShutdown -> s.copy(resumed = emptyList(), screenOn = false)
        }
        return next.copy(watermarkMs = maxOf(next.watermarkMs, event.timeMs))
    }
}
