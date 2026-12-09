package app.focusgate.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.focusgate.Diagnostics
import app.focusgate.data.FocusRuntime

/** Brings the watcher back after a reboot or an app update, if any limits are set. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (FocusRuntime.get(context).limits.value.isEmpty()) return
        runCatching { MonitorService.start(context) }
            .onFailure { Diagnostics.log("BOOT start refused: ${it.message}") }
    }
}
