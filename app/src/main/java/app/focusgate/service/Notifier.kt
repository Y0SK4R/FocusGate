package app.focusgate.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.focusgate.MainActivity
import app.focusgate.R
import app.focusgate.data.ProtectionLevel
import app.focusgate.ui.DurationFormat

object Notifier {
    private const val CHANNEL_PROTECTION = "protection"
    private const val CHANNEL_REMINDERS = "reminders"
    const val PROTECTION_ID = 1
    private const val REMINDER_ID = 2

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_PROTECTION,
                context.getString(R.string.channel_protection),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { setShowBadge(false) },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_REMINDERS,
                context.getString(R.string.channel_reminders),
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The ongoing notice Android requires for the background watcher; it also says whether protection works. */
    fun protection(context: Context, level: ProtectionLevel, limitedApps: Int): Notification {
        val (title, text) = when (level) {
            ProtectionLevel.Gate ->
                context.getString(R.string.notif_active_title) to
                    context.resources.getQuantityString(R.plurals.notif_active_text, limitedApps, limitedApps)
            ProtectionLevel.ReminderOnly ->
                context.getString(R.string.notif_reminder_title) to context.getString(R.string.notif_reminder_text)
            ProtectionLevel.Off ->
                context.getString(R.string.notif_nousage_title) to context.getString(R.string.notif_nousage_text)
        }
        return NotificationCompat.Builder(context, CHANNEL_PROTECTION)
            .setSmallIcon(R.drawable.ic_stat_gate)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context))
            .build()
    }

    /** Used when the gate can't be shown (no overlay permission): a plain reminder, labelled as such. */
    @SuppressLint("MissingPermission")
    fun postReminder(context: Context, label: String, limitMs: Long) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val sentence = context.getString(
            R.string.gate_message,
            DurationFormat.spoken(context.resources, limitMs),
            label,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_gate)
            .setContentTitle(context.getString(R.string.notif_reminder_limit_title, label))
            .setContentText(sentence)
            .setStyle(NotificationCompat.BigTextStyle().bigText(sentence))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        nm.notify(REMINDER_ID, n)
    }
}
