package se.toyotalexuswidget.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import se.toyotalexuswidget.MainActivity
import se.toyotalexuswidget.R

object AppUpdateNotifier {

    const val EXTRA_FOCUS_UPDATES = "focus_updates"

    private const val CHANNEL_ID = "lexus_widget_updates"
    private const val NOTIF_ID_APP_UPDATE = 4001
    private const val NOTIF_ID_UPSTREAM_API = 4002
    private const val NOTIF_ID_API_ERROR = 4003

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel_updates_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_updates_desc)
        }
        manager.createNotificationChannel(channel)
    }

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun notifyAppUpdate(context: Context, versionName: String, releaseNotes: String) {
        if (!canNotify(context)) return
        ensureChannel(context)
        val body = if (releaseNotes.isNotBlank()) {
            releaseNotes.lines().firstOrNull { it.isNotBlank() }?.take(120)
                ?: context.getString(R.string.notif_app_update_body, versionName)
        } else {
            context.getString(R.string.notif_app_update_body, versionName)
        }
        postNotification(
            context = context,
            id = NOTIF_ID_APP_UPDATE,
            title = context.getString(R.string.notif_app_update_title, versionName),
            body = body,
        )
    }

    fun notifyUpstreamApiChange(context: Context, upstreamVersion: String) {
        if (!canNotify(context)) return
        ensureChannel(context)
        postNotification(
            context = context,
            id = NOTIF_ID_UPSTREAM_API,
            title = context.getString(R.string.notif_upstream_api_title, upstreamVersion),
            body = context.getString(R.string.notif_upstream_api_body, upstreamVersion),
        )
    }

    fun notifyApiBreakage(context: Context, httpCode: Int, detail: String) {
        if (!canNotify(context)) return
        ensureChannel(context)
        postNotification(
            context = context,
            id = NOTIF_ID_API_ERROR,
            title = context.getString(R.string.notif_api_breakage_title, httpCode),
            body = detail.take(160),
        )
    }

    private fun postNotification(context: Context, id: Int, title: String, body: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FOCUS_UPDATES, true)
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_car)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notif)
        } catch (_: SecurityException) {
            // Permission may have been revoked between check and notify.
        }
    }
}
