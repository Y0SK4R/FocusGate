package app.focusgate.data

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat

/** The three accesses FocusGate can hold, read live from Android (never cached, so revocation shows up at once). */
data class Access(
    val usageAccess: Boolean,
    val overlay: Boolean,
    val notifications: Boolean,
) {
    /** What protection can actually do with the access granted. */
    val level: ProtectionLevel
        get() = when {
            !usageAccess -> ProtectionLevel.Off
            !overlay -> ProtectionLevel.ReminderOnly
            else -> ProtectionLevel.Gate
        }
}

enum class ProtectionLevel {
    /** Cannot see which app is in use: nothing works. */
    Off,

    /** Can count time but cannot cover the app: only a notification is possible. */
    ReminderOnly,

    /** Counts time and shows the gate over the limited app. */
    Gate,
}

object Permissions {

    fun read(context: Context): Access = Access(
        usageAccess = hasUsageAccess(context),
        overlay = Settings.canDrawOverlays(context),
        notifications = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, "android.permission.POST_NOTIFICATIONS") ==
            PackageManager.PERMISSION_GRANTED,
    )

    @Suppress("DEPRECATION")
    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun usageAccessSettings(context: Context): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun overlaySettings(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun notificationSettings(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
