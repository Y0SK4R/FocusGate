package app.focusgate.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import android.graphics.drawable.Drawable

/** An installed app the user could limit. */
data class InstalledApp(val pkg: String, val label: String)

/**
 * Apps FocusGate never gates, so you can always reach the home screen, Settings and make or take a call (including
 * emergency calls). They are hidden from the picker and ignored by the gate even if a limit were somehow stored.
 */
object ProtectedApps {
    private val fixed = setOf(
        "com.android.settings",
        "com.samsung.android.settings",
        "com.android.systemui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.android.incallui",
        "com.android.emergency",
        "com.samsung.android.emergency",
        "com.samsung.android.app.telephonyui",
        "com.samsung.android.app.contacts",
        "com.android.contacts",
    )

    fun resolve(context: Context): Set<String> {
        val pm = context.packageManager
        val set = HashSet(fixed)
        set += context.packageName
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .forEach { set += it.activityInfo.packageName }
        runCatching {
            (context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).defaultDialerPackage
        }.getOrNull()?.let { set += it }
        return set
    }
}

object AppCatalog {

    /** Launchable apps, A to Z, minus [ProtectedApps]. */
    fun load(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val protected = ProtectedApps.resolve(context)
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .asSequence()
            .map { it.activityInfo.packageName to it }
            .filter { (pkg, _) -> pkg !in protected }
            .distinctBy { (pkg, _) -> pkg }
            .map { (pkg, info) -> InstalledApp(pkg, info.loadLabel(pm).toString()) }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    fun label(context: Context, pkg: String): String? = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    fun icon(context: Context, pkg: String): Drawable? = try {
        context.packageManager.getApplicationIcon(pkg)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
}
