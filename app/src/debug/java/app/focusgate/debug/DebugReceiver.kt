package app.focusgate.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.focusgate.core.LimitedApp
import app.focusgate.data.AppCatalog
import app.focusgate.data.FocusRuntime
import app.focusgate.service.MonitorService

/**
 * Debug-only hooks for scripted device checks (see .claude/skills/focusgate-device-check):
 *
 *   adb shell am broadcast -a app.focusgate.debug.SET_LIMIT -n app.focusgate/.debug.DebugReceiver --es pkg <package> --el ms 60000
 *   adb shell am broadcast -a app.focusgate.debug.REMOVE_LIMIT -n app.focusgate/.debug.DebugReceiver --es pkg <package>
 *   adb shell am broadcast -a app.focusgate.debug.DUMP -n app.focusgate/.debug.DebugReceiver
 *
 * Results are logged under the FocusGate tag.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val runtime = FocusRuntime.get(context)
        when (intent.action) {
            "app.focusgate.debug.SET_LIMIT" -> {
                val pkg = intent.getStringExtra("pkg") ?: return
                val ms = intent.getLongExtra("ms", 60_000L)
                val label = AppCatalog.label(context, pkg) ?: pkg
                runtime.setLimit(LimitedApp(pkg, label, ms))
                Log.i(TAG, "DEBUG set limit pkg=$pkg label=$label ms=$ms")
                startWatcher(context)
            }
            "app.focusgate.debug.START" -> startWatcher(context)
            "app.focusgate.debug.REMOVE_LIMIT" -> {
                val pkg = intent.getStringExtra("pkg") ?: return
                runtime.removeLimit(pkg)
                Log.i(TAG, "DEBUG removed limit pkg=$pkg")
            }
            "app.focusgate.debug.DUMP" -> {
                val snap = runtime.snapshot.value
                Log.i(TAG, "DEBUG dump limits=${runtime.limits.value} fg=${snap.foregroundPackage} active=${snap.isActive}")
                snap.rows.forEach { Log.i(TAG, "DEBUG row pkg=${it.pkg} used=${it.usedMs} limit=${it.limitMs}") }
            }
        }
    }

    /** The service is not exported, so adb cannot start it; the app starts it itself (allowed while FocusGate is visible). */
    private fun startWatcher(context: Context) {
        runCatching { MonitorService.start(context) }
            .onFailure { Log.i(TAG, "DEBUG could not start service: ${it.message}") }
    }

    private companion object {
        const val TAG = "FocusGate"
    }
}
