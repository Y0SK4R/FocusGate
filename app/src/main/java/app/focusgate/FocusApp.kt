package app.focusgate

import android.app.Application
import android.content.pm.ApplicationInfo
import android.util.Log

class FocusApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Diagnostics.enabled = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
}

/**
 * Timing logs for on-device verification. Only active in debuggable builds, and they name packages only (never
 * content), so a release build writes nothing.
 */
object Diagnostics {
    const val TAG = "FocusGate"

    @Volatile
    var enabled = false

    fun log(message: String) {
        if (enabled) Log.i(TAG, message)
    }
}
