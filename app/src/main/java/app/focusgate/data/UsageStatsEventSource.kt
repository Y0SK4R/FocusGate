package app.focusgate.data

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import app.focusgate.core.EventKind
import app.focusgate.core.EventSource
import app.focusgate.core.UsageEvent

/** Reads the system usage event stream (needs the "Usage access" special permission). */
class UsageStatsEventSource(private val usm: UsageStatsManager) : EventSource {

    override fun events(fromMs: Long, toMs: Long): List<UsageEvent> {
        val stream = usm.queryEvents(fromMs, toMs) ?: return emptyList()
        val out = ArrayList<UsageEvent>()
        val e = UsageEvents.Event()
        while (stream.hasNextEvent()) {
            stream.getNextEvent(e)
            val kind = when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> EventKind.Resumed
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> EventKind.Paused
                UsageEvents.Event.SCREEN_INTERACTIVE -> EventKind.ScreenOn
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> EventKind.ScreenOff
                UsageEvents.Event.KEYGUARD_SHOWN -> EventKind.KeyguardShown
                UsageEvents.Event.KEYGUARD_HIDDEN -> EventKind.KeyguardHidden
                UsageEvents.Event.DEVICE_SHUTDOWN -> EventKind.DeviceShutdown
                else -> continue
            }
            out += UsageEvent(e.timeStamp, kind, e.packageName.orEmpty(), e.className.orEmpty())
        }
        return out
    }
}
