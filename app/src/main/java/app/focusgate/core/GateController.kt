package app.focusgate.core

/**
 * Decides which app, if any, should have the gate in front of it. Holds the one piece of state that prevents a loop:
 * after "Back to home" the limited app may still look like it is in front for a moment (the launcher's resume event has
 * not arrived yet), and the gate must not pop straight back up.
 */
class GateController(private val homeGraceMs: Long = 3_000L) {

    private var dismissedPkg: String? = null
    private var dismissedAtMs: Long = 0L

    /** Call when the user taps "Back to home" on the gate for [pkg]. */
    @Synchronized
    fun onBackToHome(pkg: String, nowMs: Long) {
        dismissedPkg = pkg
        dismissedAtMs = nowMs
    }

    /**
     * @param foreground package currently in front, or null
     * @param isActive screen on and unlocked
     * @param exhausted packages whose daily limit has been reached
     * @return the package to gate right now, or null for no gate
     */
    @Synchronized
    fun decide(foreground: String?, isActive: Boolean, exhausted: Set<String>, nowMs: Long): String? {
        if (!isActive || foreground == null) {
            dismissedPkg = null
            return null
        }
        if (foreground != dismissedPkg) dismissedPkg = null // the user left: opening it again gates again
        if (foreground !in exhausted) return null
        if (foreground == dismissedPkg) {
            // Still in front right after "Back to home": hold off briefly, then give up waiting and gate again.
            if (nowMs - dismissedAtMs < homeGraceMs) return null
            dismissedPkg = null
        }
        return foreground
    }
}
