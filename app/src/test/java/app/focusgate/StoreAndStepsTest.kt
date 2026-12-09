package app.focusgate

import app.focusgate.core.ActivityRef
import app.focusgate.core.LimitedApp
import app.focusgate.core.UsageState
import app.focusgate.data.FocusStore
import app.focusgate.ui.LimitRules
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoreAndStepsTest {

    private fun tempDir(): File = Files.createTempDirectory("focusgate-test").toFile().also { it.deleteOnExit() }

    @Test
    fun `limits and usage survive a restart`() {
        val dir = tempDir()
        val store = FocusStore(dir)
        store.saveLimits(listOf(LimitedApp("a", "App A", 20 * MIN), LimitedApp("b", "App B", 90 * MIN)))
        val state = UsageState(
            dayStartMs = at(0, 0), cursorMs = at(10, 0), watermarkMs = at(9, 59),
            usedMs = mapOf("a" to 5 * MIN), resumed = listOf(ActivityRef("a", "Main")),
            screenOn = true, keyguardShown = false,
        )
        store.saveUsage(state)

        val reopened = FocusStore(dir)
        assertEquals(listOf(LimitedApp("a", "App A", 20 * MIN), LimitedApp("b", "App B", 90 * MIN)), reopened.loadLimits())
        assertEquals(state, reopened.loadUsage())
    }

    @Test
    fun `a corrupt file is treated as empty instead of crashing`() {
        val dir = tempDir()
        File(dir, "limits.json").writeText("{ not json")
        File(dir, "usage.json").writeText("")
        val store = FocusStore(dir)
        assertEquals(emptyList<LimitedApp>(), store.loadLimits())
        assertNull(store.loadUsage())
    }

    @Test
    fun `wheel limits accept one minute up to 23 hours 59 minutes and nothing else`() {
        assertEquals(false, LimitRules.isValid(0, 0))
        assertEquals(true, LimitRules.isValid(0, 1))
        assertEquals(true, LimitRules.isValid(0, 30))
        assertEquals(true, LimitRules.isValid(1, 0))
        assertEquals(true, LimitRules.isValid(23, 59))
        assertEquals(false, LimitRules.isValid(24, 0))
        assertEquals(false, LimitRules.isValid(-1, 30))
    }

    @Test
    fun `wheel values convert to milliseconds and back without drifting`() {
        assertEquals(30 * 60_000L, LimitRules.millis(0, 30))
        assertEquals(90 * 60_000L, LimitRules.millis(1, 30))
        // The same limit, read back from storage, lands on the same wheel position.
        for (minutes in listOf(1, 5, 30, 59, 60, 61, 125, 23 * 60 + 59)) {
            val ms = LimitRules.millis(minutes / 60, minutes % 60)
            assertEquals(minutes, LimitRules.minutesFromMillis(ms))
        }
    }

    @Test
    fun `a new limit starts at half an hour and odd stored values round up into range`() {
        assertEquals(LimitRules.DEFAULT_MINUTES, LimitRules.minutesFromMillis(null))
        assertEquals(1, LimitRules.minutesFromMillis(1L))          // under a minute still means one minute
        assertEquals(1, LimitRules.minutesFromMillis(60_000L))
        assertEquals(2, LimitRules.minutesFromMillis(60_001L))     // never rounds a limit down
        assertEquals(LimitRules.MAX_TOTAL_MINUTES, LimitRules.minutesFromMillis(48 * 3_600_000L))
    }
}
