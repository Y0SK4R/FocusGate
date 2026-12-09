package app.focusgate.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.focusgate.Diagnostics
import app.focusgate.core.GateController
import app.focusgate.core.WallClock
import app.focusgate.data.FocusRuntime
import app.focusgate.data.Permissions
import app.focusgate.data.ProtectedApps
import app.focusgate.data.ProtectionLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The always-on watcher. While the screen is on it checks once a second which app is in front, adds that time to the
 * app's daily total, and puts the gate over the app once its limit is used up. While the screen is off it sleeps.
 */
class MonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())
    private val gate = GateController()
    private val interactive = MutableStateFlow(true)

    private lateinit var runtime: FocusRuntime
    private lateinit var overlay: GateOverlay
    private var loop: Job? = null

    private var protectedApps: Set<String> = emptySet()
    private var notificationKey: String? = null
    private var lastForeground: String? = null
    private var remindedPkg: String? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> interactive.value = true
                Intent.ACTION_SCREEN_OFF -> {
                    interactive.value = false
                    scope.launch { runtime.flush() }
                    main.post { overlay.hide() }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        runtime = FocusRuntime.get(this)
        Notifier.ensureChannels(this)
        overlay = GateOverlay(this) { pkg -> goHome(pkg) }
        protectedApps = ProtectedApps.resolve(this)

        val level = Permissions.read(this).level
        updateNotification(level, runtime.limits.value.size, first = true)

        interactive.value = getSystemService(PowerManager::class.java).isInteractive
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        _running.value = true
        Diagnostics.log("SERVICE created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (loop?.isActive != true) loop = scope.launch { runLoop() }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _running.value = false
        runCatching { unregisterReceiver(screenReceiver) }
        main.removeCallbacksAndMessages(null)
        overlay.hide()
        runtime.flush()
        scope.cancel()
        Diagnostics.log("SERVICE destroyed")
        super.onDestroy()
    }

    private suspend fun runLoop() {
        while (scope.isActive) {
            interactive.first { it } // sleeps here while the screen is off
            try {
                tick()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diagnostics.log("TICK failed: ${e::class.java.simpleName}: ${e.message}")
            }
            delay(TICK_MS)
        }
    }

    private suspend fun tick() {
        val limits = runtime.limits.value
        if (limits.isEmpty()) {
            withContext(Dispatchers.Main.immediate) { overlay.hide() }
            stopSelf()
            return
        }

        val access = Permissions.read(this)
        updateNotification(access.level, limits.size)

        if (!access.usageAccess) {
            // Revoked: nothing can be counted. Keep watching so protection resumes as soon as access returns.
            withContext(Dispatchers.Main.immediate) { overlay.hide() }
            remindedPkg = null
            delay(NO_ACCESS_TICK_MS - TICK_MS)
            return
        }

        val snapshot = runtime.poll()
        if (snapshot.foregroundPackage != lastForeground) {
            lastForeground = snapshot.foregroundPackage
            Diagnostics.log("FG pkg=${snapshot.foregroundPackage} active=${snapshot.isActive}")
        }

        val exhausted = snapshot.exhaustedPackages - protectedApps
        val target = gate.decide(snapshot.foregroundPackage, snapshot.isActive, exhausted, WallClock.nowMs())
        val row = target?.let { pkg -> snapshot.rows.firstOrNull { it.pkg == pkg } }

        withContext(Dispatchers.Main.immediate) {
            when {
                row == null -> {
                    overlay.hide()
                    remindedPkg = null
                }
                access.overlay -> {
                    if (!overlay.isShowing) {
                        Diagnostics.log("GATE needed pkg=${row.pkg} used=${row.usedMs} limit=${row.limitMs}")
                    }
                    overlay.show(row.pkg, row.label, row.limitMs)
                }
                remindedPkg != row.pkg -> {
                    remindedPkg = row.pkg
                    Diagnostics.log("REMINDER pkg=${row.pkg} (overlay not allowed)")
                    Notifier.postReminder(this@MonitorService, row.label, row.limitMs)
                }
            }
        }
    }

    /** "Back to home": start the launcher first, then let the gate go, so the limited app is never exposed. */
    private fun goHome(pkg: String) {
        Diagnostics.log("HOME tapped pkg=$pkg")
        gate.onBackToHome(pkg, WallClock.nowMs())
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        overlay.hideAfterHome(HOME_HANDOFF_MS)
    }

    private fun updateNotification(level: ProtectionLevel, count: Int, first: Boolean = false) {
        val key = "$level:$count"
        if (key == notificationKey) return
        notificationKey = key
        val notification = Notifier.protection(this, level, count)
        if (first) {
            val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            ServiceCompat.startForeground(this, Notifier.PROTECTION_ID, notification, type)
        } else {
            getSystemService(android.app.NotificationManager::class.java).notify(Notifier.PROTECTION_ID, notification)
        }
    }

    companion object {
        private const val TICK_MS = 1_000L
        private const val NO_ACCESS_TICK_MS = 3_000L
        private const val HOME_HANDOFF_MS = 350L

        private val _running = MutableStateFlow(false)

        /** True while the watcher is alive. The Today screen uses it to say whether protection is really on. */
        val running: StateFlow<Boolean> = _running.asStateFlow()

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
        }
    }
}
