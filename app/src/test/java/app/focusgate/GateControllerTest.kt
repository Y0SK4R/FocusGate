package app.focusgate

import app.focusgate.core.GateController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GateControllerTest {

    private val exhausted = setOf("a")

    @Test
    fun `gates an exhausted app that is in front`() {
        val gate = GateController()
        assertEquals("a", gate.decide("a", true, exhausted, 0))
        assertNull(gate.decide("b", true, exhausted, 0))
        assertNull(gate.decide(null, true, exhausted, 0))
    }

    @Test
    fun `no gate while the screen is off or locked`() {
        assertNull(GateController().decide("a", false, exhausted, 0))
    }

    @Test
    fun `back to home does not bounce straight back into the gate`() {
        val gate = GateController(homeGraceMs = 3_000)
        assertEquals("a", gate.decide("a", true, exhausted, 0))

        gate.onBackToHome("a", 100)
        // The launcher has not reported yet: a still looks like the foreground app.
        assertNull(gate.decide("a", true, exhausted, 400))
        assertNull(gate.decide("a", true, exhausted, 1_400))
        // The launcher arrives.
        assertNull(gate.decide("home", true, exhausted, 1_800))
    }

    @Test
    fun `reopening the limited app after going home gates again`() {
        val gate = GateController()
        gate.onBackToHome("a", 100)
        assertNull(gate.decide("a", true, exhausted, 200))
        assertNull(gate.decide("home", true, exhausted, 1_000))
        assertEquals("a", gate.decide("a", true, exhausted, 20_000))
    }

    @Test
    fun `if home never arrives the gate comes back instead of leaving the app open`() {
        val gate = GateController(homeGraceMs = 3_000)
        gate.onBackToHome("a", 0)
        assertNull(gate.decide("a", true, exhausted, 2_900))
        assertEquals("a", gate.decide("a", true, exhausted, 3_100))
    }

    @Test
    fun `locking the phone clears a pending dismissal`() {
        val gate = GateController()
        gate.onBackToHome("a", 0)
        assertNull(gate.decide("a", false, exhausted, 500))
        assertEquals("a", gate.decide("a", true, exhausted, 600))
    }
}
