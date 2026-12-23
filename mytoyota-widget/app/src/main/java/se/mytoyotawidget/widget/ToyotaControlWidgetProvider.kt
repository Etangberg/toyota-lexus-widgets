package se.mytoyotawidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import se.mytoyotawidget.MainActivity
import se.mytoyotawidget.R
import se.mytoyotawidget.data.WidgetPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ToyotaControlWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val prefs = WidgetPreferences(context)
        for (widgetId in appWidgetIds) {
            val views = buildRemoteViews(context, prefs)
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        val commandAction = when (action) {
            INTENT_CLIMATE -> RemoteCommandWorker.ACTION_CLIMATE
            INTENT_HAZARDS -> RemoteCommandWorker.ACTION_HAZARDS
            INTENT_LOCK -> RemoteCommandWorker.ACTION_LOCK
            INTENT_UNLOCK -> RemoteCommandWorker.ACTION_UNLOCK
            INTENT_REFRESH -> RemoteCommandWorker.ACTION_REFRESH
            else -> return
        }

        val prefs = WidgetPreferences(context)

        // If user hasn't signed in or selected a vehicle yet, open the app setup screen.
        if (!prefs.isSignedIn() || prefs.selectedVin.isBlank()) {
            val launch = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            context.startActivity(launch)
            return
        }

        // Prevent duplicate in-flight commands.
        if (!prefs.busyAction.isNullOrBlank()) {
            return
        }

        // Optional double-tap confirmation for Unlock / Climate to prevent pocket taps.
        val needsConfirm = (commandAction == RemoteCommandWorker.ACTION_UNLOCK && prefs.confirmUnlock) ||
            (commandAction == RemoteCommandWorker.ACTION_CLIMATE && prefs.confirmClimate)

        if (needsConfirm) {
            val activeConfirm = prefs.getActiveConfirmationAction()
            if (activeConfirm != commandAction) {
                prefs.setPendingConfirmation(commandAction)
                prefs.lastStatusMessage = if (commandAction == RemoteCommandWorker.ACTION_UNLOCK) {
                    "Tap Unlock again to confirm"
                } else {
                    "Tap Climate again to confirm"
                }
                updateAllWidgets(context)
                RemoteCommandWorker.scheduleConfirmReset(context)
                return
            }
            prefs.clearPendingConfirmation()
        } else {
            prefs.clearPendingConfirmation()
        }

        prefs.busyAction = commandAction
        prefs.lastStatusMessage = when (commandAction) {
            RemoteCommandWorker.ACTION_CLIMATE -> {
                if (prefs.isClimateRunning()) "Stopping climate…" else "Starting climate…"
            }
            RemoteCommandWorker.ACTION_HAZARDS -> "Triggering hazards…"
            RemoteCommandWorker.ACTION_LOCK -> "Locking doors…"
            RemoteCommandWorker.ACTION_UNLOCK -> "Unlocking doors…"
            RemoteCommandWorker.ACTION_REFRESH -> "Refreshing status…"
            else -> "Sending…"
        }
        updateAllWidgets(context)
        RemoteCommandWorker.enqueueCommand(context, commandAction)
    }

    companion object {
        const val INTENT_CLIMATE = "se.mytoyotawidget.action.CLIMATE"
        const val INTENT_HAZARDS = "se.mytoyotawidget.action.HAZARDS"
        const val INTENT_LOCK = "se.mytoyotawidget.action.LOCK"
        const val INTENT_UNLOCK = "se.mytoyotawidget.action.UNLOCK"
        const val INTENT_REFRESH = "se.mytoyotawidget.action.REFRESH"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, ToyotaControlWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            val prefs = WidgetPreferences(context)
            val views = buildRemoteViews(context, prefs)
            for (id in ids) {
                manager.updateAppWidget(id, views)
            }
        }

        private fun buildRemoteViews(context: Context, prefs: WidgetPreferences): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_toyota_4x2)

            val signedIn = prefs.isSignedIn() && prefs.selectedVin.isNotBlank()
            val carName = if (signedIn) prefs.effectiveVehicleName else "MyToyota Setup"
            views.setTextViewText(R.id.tvCarName, carName)

            val busy = prefs.busyAction
            val pendingConfirm = prefs.getActiveConfirmationAction()
            val climateRunning = prefs.isClimateRunning()

            val statusText = buildHeaderStatus(prefs, signedIn, climateRunning)
            views.setTextViewText(R.id.tvStatus, statusText)

            // Climate tile
            val climateLabel = when {
                busy == RemoteCommandWorker.ACTION_CLIMATE -> "Sending…"
                pendingConfirm == RemoteCommandWorker.ACTION_CLIMATE -> "Confirm AC?"
                climateRunning -> "Stop Climate"
                else -> "Climate ${"%.0f°".format(prefs.climateTempC)}"
            }
            val climateBg = when {
                busy == RemoteCommandWorker.ACTION_CLIMATE -> R.drawable.bg_widget_btn_busy
                pendingConfirm == RemoteCommandWorker.ACTION_CLIMATE -> R.drawable.bg_widget_btn_confirm
                climateRunning -> R.drawable.bg_widget_btn_active_climate
                else -> R.drawable.bg_widget_btn_default
            }
            views.setTextViewText(R.id.tvBtnClimate, climateLabel)
            views.setInt(R.id.btnClimate, "setBackgroundResource", climateBg)

            // Hazards tile
            val hazardsLabel = when (busy) {
                RemoteCommandWorker.ACTION_HAZARDS -> "Flashing…"
                else -> "Hazards"
            }
            val hazardsBg = when (busy) {
                RemoteCommandWorker.ACTION_HAZARDS -> R.drawable.bg_widget_btn_confirm
                else -> R.drawable.bg_widget_btn_default
            }
            views.setTextViewText(R.id.tvBtnHazards, hazardsLabel)
            views.setInt(R.id.btnHazards, "setBackgroundResource", hazardsBg)

            // Lock tile
            val lockLabel = when (busy) {
                RemoteCommandWorker.ACTION_LOCK -> "Locking…"
                else -> "Lock"
            }
            val lockBg = when {
                busy == RemoteCommandWorker.ACTION_LOCK -> R.drawable.bg_widget_btn_busy
                prefs.lockedState == true -> R.drawable.bg_widget_btn_active_lock
                else -> R.drawable.bg_widget_btn_default
            }
            views.setTextViewText(R.id.tvBtnLock, lockLabel)
            views.setInt(R.id.btnLock, "setBackgroundResource", lockBg)

            // Unlock tile
            val unlockLabel = when {
                busy == RemoteCommandWorker.ACTION_UNLOCK -> "Unlocking…"
                pendingConfirm == RemoteCommandWorker.ACTION_UNLOCK -> "Confirm?"
                else -> "Unlock"
            }
            val unlockBg = when {
                busy == RemoteCommandWorker.ACTION_UNLOCK -> R.drawable.bg_widget_btn_busy
                pendingConfirm == RemoteCommandWorker.ACTION_UNLOCK -> R.drawable.bg_widget_btn_confirm
                prefs.lockedState == false -> R.drawable.bg_widget_btn_active_unlock
                else -> R.drawable.bg_widget_btn_default
            }
            views.setTextViewText(R.id.tvBtnUnlock, unlockLabel)
            views.setInt(R.id.btnUnlock, "setBackgroundResource", unlockBg)

            // Wire click handlers
            views.setOnClickPendingIntent(R.id.headerTitleArea, openAppPendingIntent(context))
            views.setOnClickPendingIntent(R.id.btnRefresh, actionPendingIntent(context, INTENT_REFRESH, 100))
            views.setOnClickPendingIntent(R.id.btnClimate, actionPendingIntent(context, INTENT_CLIMATE, 101))
            views.setOnClickPendingIntent(R.id.btnHazards, actionPendingIntent(context, INTENT_HAZARDS, 102))
            views.setOnClickPendingIntent(R.id.btnLock, actionPendingIntent(context, INTENT_LOCK, 103))
            views.setOnClickPendingIntent(R.id.btnUnlock, actionPendingIntent(context, INTENT_UNLOCK, 104))

            return views
        }

        private fun buildHeaderStatus(
            prefs: WidgetPreferences,
            signedIn: Boolean,
            climateRunning: Boolean,
        ): String {
            if (!signedIn) return "Tap to sign in"
            val recentMsg = prefs.lastStatusMessage
            val ageMs = System.currentTimeMillis() - prefs.lastStatusTimeMs
            if (recentMsg.isNotBlank() && (prefs.busyAction != null || prefs.getActiveConfirmationAction() != null || ageMs < 90_000L)) {
                return recentMsg
            }
            val parts = mutableListOf<String>()
            when (prefs.lockedState) {
                true -> parts.add("Locked")
                false -> parts.add("Unlocked")
                null -> Unit
            }
            if (climateRunning) {
                parts.add("AC On")
            }
            if (prefs.lastStatusTimeMs > 0L) {
                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(prefs.lastStatusTimeMs))
                parts.add(timeStr)
            }
            return if (parts.isEmpty()) "Ready" else parts.joinToString(" • ")
        }

        private fun actionPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, ToyotaControlWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun openAppPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(
                context,
                200,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
