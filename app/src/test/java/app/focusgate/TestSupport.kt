package app.focusgate

import app.focusgate.core.Clock
import app.focusgate.core.EventKind
import app.focusgate.core.EventSource
import app.focusgate.core.UsageEvent
import java.time.LocalDateTime
import java.time.ZoneId

val UTC: ZoneId = ZoneId.of("UTC")

/** Epoch millis for a wall-clock moment on [day] (2026-12-08 by default) in [zone]. */
fun at(h: Int, m: Int, s: Int = 0, day: Int = 8, month: Int = 12, zone: ZoneId = UTC): Long =
    LocalDateTime.of(2026, month, day, h, m, s).atZone(zone).toInstant().toEpochMilli()

/** A clock the test moves by hand, so midnight can be crossed without touching a real phone clock. */
class FakeClock(var nowMs: Long) : Clock {
    override fun nowMs(): Long = nowMs
}

/** Serves a fixed event list the way UsageStatsManager does: only events inside the requested range. */
class FakeSource(events: List<UsageEvent> = emptyList()) : EventSource {
    private val all = events.toMutableList()
    var queries = 0
        private set

    fun add(vararg e: UsageEvent) {
        all += e
    }

    override fun events(fromMs: Long, toMs: Long): List<UsageEvent> {
        queries++
        return all.filter { it.timeMs in fromMs until toMs }
    }
}

fun resumed(t: Long, pkg: String, cls: String = "Main") = UsageEvent(t, EventKind.Resumed, pkg, cls)
fun paused(t: Long, pkg: String, cls: String = "Main") = UsageEvent(t, EventKind.Paused, pkg, cls)
fun screenOff(t: Long) = UsageEvent(t, EventKind.ScreenOff)
fun screenOn(t: Long) = UsageEvent(t, EventKind.ScreenOn)
fun keyguardShown(t: Long) = UsageEvent(t, EventKind.KeyguardShown)
fun keyguardHidden(t: Long) = UsageEvent(t, EventKind.KeyguardHidden)

const val SEC = 1_000L
const val MIN = 60_000L
