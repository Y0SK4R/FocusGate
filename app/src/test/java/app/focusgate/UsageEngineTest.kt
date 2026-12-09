package app.focusgate

import app.focusgate.core.UsageEngine
import app.focusgate.core.UsageState
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsageEngineTest {

    private val start = UsageEngine.fresh(at(9, 0), UTC)

    private fun apply(s: UsageState, vararg events: app.focusgate.core.UsageEvent, caps: Map<String, Long> = emptyMap()) =
        events.fold(s) { acc, e -> UsageEngine.apply(acc, e, UTC, caps) }

    @Test
    fun `counts time while an app is in front`() {
        val s = apply(start, resumed(at(10, 0), "a"))
        val later = UsageEngine.advanceTo(s, at(10, 0, 30), UTC)
        assertEquals(30 * SEC, later.usedMs["a"])
    }

    @Test
    fun `switching away pauses the count and coming back resumes it`() {
        var s = apply(start, resumed(at(10, 0), "a"), paused(at(10, 0, 30), "a"), resumed(at(10, 0, 30), "home"))
        s = UsageEngine.advanceTo(s, at(10, 0, 50), UTC)
        assertEquals(30 * SEC, s.usedMs["a"])
        assertEquals(20 * SEC, s.usedMs["home"])

        s = apply(s, paused(at(10, 0, 50), "home"), resumed(at(10, 0, 50), "a"))
        s = UsageEngine.advanceTo(s, at(10, 1, 20), UTC)
        assertEquals(60 * SEC, s.usedMs["a"])
    }

    @Test
    fun `screen off pauses the count`() {
        var s = apply(start, resumed(at(10, 0), "a"), screenOff(at(10, 0, 20)))
        s = UsageEngine.advanceTo(s, at(10, 5), UTC)
        assertEquals(20 * SEC, s.usedMs["a"])
        assertNull(s.countingPackage)

        s = apply(s, screenOn(at(10, 5)), keyguardShown(at(10, 5)))
        s = UsageEngine.advanceTo(s, at(10, 6), UTC)
        assertEquals("a is still the foreground app but the lock screen is up", 20 * SEC, s.usedMs["a"])

        s = apply(s, keyguardHidden(at(10, 6)))
        s = UsageEngine.advanceTo(s, at(10, 6, 10), UTC)
        assertEquals(30 * SEC, s.usedMs["a"])
    }

    @Test
    fun `usage stops at the limit so time on the gate is never counted`() {
        val caps = mapOf("a" to 60 * SEC)
        val s = apply(start, resumed(at(10, 0), "a"), caps = caps)
        val later = UsageEngine.advanceTo(s, at(10, 5), UTC, caps)
        assertEquals(60 * SEC, later.usedMs["a"])
    }

    @Test
    fun `a session that crosses midnight only counts its time after midnight`() {
        var s = UsageEngine.fresh(at(23, 0), UTC)
        s = apply(s, resumed(at(23, 59, 30), "a"))
        s = UsageEngine.advanceTo(s, at(23, 59, 50), UTC)
        assertEquals(20 * SEC, s.usedMs["a"])

        s = UsageEngine.advanceTo(s, at(0, 0, 45, day = 9), UTC)
        assertEquals("budget reset at midnight; only the 45s after it count", 45 * SEC, s.usedMs["a"])
        assertEquals(at(0, 0, day = 9), s.dayStartMs)
    }

    @Test
    fun `an app left open across several midnights resets each day`() {
        var s = UsageEngine.fresh(at(20, 0), UTC)
        s = apply(s, resumed(at(20, 0), "a"))
        s = UsageEngine.advanceTo(s, at(6, 0, 0, day = 10), UTC)
        assertEquals(6 * 60 * MIN, s.usedMs["a"])
        assertEquals(at(0, 0, day = 10), s.dayStartMs)
    }

    @Test
    fun `local midnight follows the timezone and handles a 23 hour DST day`() {
        val ams = ZoneId.of("Europe/Amsterdam")
        // 2026-03-29: clocks go forward at 02:00, so the local day is 23 hours long.
        val dayStart = UsageEngine.startOfDay(at(12, 0, day = 29, month = 3, zone = ams), ams)
        var s = UsageEngine.fresh(dayStart, ams)
        s = UsageEngine.apply(s, resumed(dayStart, "a"), ams)
        s = UsageEngine.advanceTo(s, dayStart + 23 * 60 * MIN, ams)
        assertEquals("exactly at the next local midnight", at(0, 0, day = 30, month = 3, zone = ams), s.dayStartMs)
        assertEquals(emptyMap<String, Long>(), s.usedMs)
    }

    @Test
    fun `two activities of one app count once and stay in front until both pause`() {
        var s = apply(start, resumed(at(10, 0), "a", "One"), resumed(at(10, 0, 10), "a", "Two"), paused(at(10, 0, 10), "a", "One"))
        s = UsageEngine.advanceTo(s, at(10, 0, 30), UTC)
        assertEquals(30 * SEC, s.usedMs["a"])
        assertEquals("a", s.foregroundPackage)
    }

    @Test
    fun `device shutdown closes everything`() {
        var s = apply(start, resumed(at(10, 0), "a"))
        s = apply(s, app.focusgate.core.UsageEvent(at(10, 0, 30), app.focusgate.core.EventKind.DeviceShutdown))
        s = UsageEngine.advanceTo(s, at(11, 0), UTC)
        assertEquals(30 * SEC, s.usedMs["a"])
        assertNull(s.foregroundPackage)
    }

    @Test
    fun `a change of timezone re-anchors the day instead of corrupting it`() {
        val s = apply(start, resumed(at(10, 0), "a"))
        val tokyo = ZoneId.of("Asia/Tokyo")
        val moved = UsageEngine.advanceTo(s, at(10, 0, 30), tokyo)
        assertEquals(UsageEngine.startOfDay(s.cursorMs, tokyo), moved.dayStartMs)
    }
}
