package app.focusgate

import app.focusgate.core.LimitedApp
import app.focusgate.core.UsageTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageTrackerTest {

    private val limitA = listOf(LimitedApp("a", "App A", 60 * SEC))

    private fun tracker(source: FakeSource, clock: FakeClock, initial: app.focusgate.core.UsageState? = null) =
        UsageTracker(source, clock, zone = { UTC }, initial = initial)

    @Test
    fun `the one-minute scenario - 30s, away 20s, back - gates after 30 more seconds without another app switch`() {
        val t0 = at(14, 0)
        val source = FakeSource(
            listOf(
                resumed(t0, "a"),
                paused(t0 + 30 * SEC, "a"), resumed(t0 + 30 * SEC, "home"),
                paused(t0 + 50 * SEC, "home"), resumed(t0 + 50 * SEC, "a"),
            ),
        )
        val clock = FakeClock(t0 + 30 * SEC)
        val tracker = tracker(source, clock)

        assertEquals(30 * SEC, tracker.poll(limitA).rows.single().usedMs)

        clock.nowMs = t0 + 50 * SEC // back from the 20 second absence
        val back = tracker.poll(limitA)
        assertEquals("the 20s away did not count", 30 * SEC, back.rows.single().usedMs)
        assertFalse(back.rows.single().isExhausted)

        clock.nowMs = t0 + 79 * SEC
        assertFalse("29s after returning: not yet", tracker.poll(limitA).rows.single().isExhausted)

        clock.nowMs = t0 + 80 * SEC
        val gated = tracker.poll(limitA)
        assertTrue("30s after returning: gate time", gated.rows.single().isExhausted)
        assertEquals(setOf("a"), gated.exhaustedPackages)
        assertEquals("a", gated.foregroundPackage)
    }

    @Test
    fun `a restart picks up exactly where the last state left off`() {
        val t0 = at(14, 0)
        val source = FakeSource(listOf(resumed(t0, "a")))
        val clock = FakeClock(t0 + 10 * SEC)
        val first = tracker(source, clock)
        first.poll(limitA)
        val saved = first.currentState()!!

        // The process dies; 30 more seconds pass with the app still in front and no new events.
        clock.nowMs = t0 + 40 * SEC
        val second = tracker(source, clock, initial = saved)
        assertEquals("no double counting, no lost time", 40 * SEC, second.poll(limitA).rows.single().usedMs)
    }

    @Test
    fun `a fresh install mid-day rebuilds today's usage from the event history`() {
        val t0 = at(9, 0)
        val source = FakeSource(
            listOf(
                resumed(t0, "a"), paused(t0 + 5 * MIN, "a"),
                resumed(t0 + 10 * MIN, "a"), paused(t0 + 12 * MIN, "a"),
            ),
        )
        val clock = FakeClock(at(15, 0))
        val snap = tracker(source, clock).poll(listOf(LimitedApp("a", "App A", 30 * MIN)))
        assertEquals(7 * MIN, snap.rows.single().usedMs)
    }

    @Test
    fun `usage from yesterday does not leak into today`() {
        val source = FakeSource(listOf(resumed(at(22, 0, day = 7), "a"), paused(at(22, 30, day = 7), "a")))
        val clock = FakeClock(at(8, 0))
        assertEquals(0L, tracker(source, clock).poll(limitA).rows.single().usedMs)
    }

    @Test
    fun `midnight rollover with a controllable clock resets the budget and splits the open session`() {
        val source = FakeSource(listOf(resumed(at(23, 58), "a")))
        val clock = FakeClock(at(23, 59, 30))
        val tracker = tracker(source, clock)
        val limit = listOf(LimitedApp("a", "App A", 10 * MIN))

        assertEquals(90 * SEC, tracker.poll(limit).rows.single().usedMs)

        clock.nowMs = at(0, 0, 40, day = 9)
        assertEquals("only the 40s since midnight", 40 * SEC, tracker.poll(limit).rows.single().usedMs)

        // A restart straddling midnight behaves the same.
        val restarted = tracker(source, FakeClock(at(0, 1, 0, day = 9)), initial = tracker.currentState())
        assertEquals(60 * SEC, restarted.poll(limit).rows.single().usedMs)
    }

    @Test
    fun `an exhausted app at 23-59 is usable again after midnight`() {
        val source = FakeSource(listOf(resumed(at(23, 0), "a")))
        val clock = FakeClock(at(23, 59))
        val tracker = tracker(source, clock)
        assertTrue(tracker.poll(limitA).rows.single().isExhausted)

        clock.nowMs = at(0, 0, 10, day = 9)
        assertFalse(tracker.poll(limitA).rows.single().isExhausted)
    }

    @Test
    fun `locking the screen pauses the count and unlocking resumes it`() {
        val t0 = at(14, 0)
        val source = FakeSource(listOf(resumed(t0, "a"), screenOff(t0 + 20 * SEC), keyguardShown(t0 + 20 * SEC)))
        val clock = FakeClock(t0 + 5 * MIN)
        val tracker = tracker(source, clock)
        val limit = listOf(LimitedApp("a", "App A", 10 * MIN))
        assertEquals(20 * SEC, tracker.poll(limit).rows.single().usedMs)

        source.add(screenOn(t0 + 5 * MIN), keyguardHidden(t0 + 5 * MIN + 2 * SEC))
        clock.nowMs = t0 + 5 * MIN + 12 * SEC
        assertEquals(30 * SEC, tracker.poll(limit).rows.single().usedMs)
    }

    @Test
    fun `polling twice does not apply the same events twice`() {
        val t0 = at(14, 0)
        val source = FakeSource(listOf(resumed(t0, "a"), paused(t0 + 10 * SEC, "a")))
        val clock = FakeClock(t0 + 20 * SEC)
        val tracker = tracker(source, clock)
        repeat(5) { assertEquals(10 * SEC, tracker.poll(limitA).rows.single().usedMs) }
    }

    @Test
    fun `an app with no limit still reports usage so the picker can show already used today`() {
        val t0 = at(14, 0)
        val source = FakeSource(listOf(resumed(t0, "b"), paused(t0 + 3 * MIN, "b")))
        val snap = tracker(source, FakeClock(t0 + 4 * MIN)).poll(limitA)
        assertEquals(3 * MIN, snap.usedTodayMs["b"])
    }
}
