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

        if (!prefs.isSignedIn() || prefs.selectedVin.isBlank()) {
            val launch = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            context.startActivity(launch)
            return
        }

        if (!prefs.busyAction.isNullOrBlank()) {
            return
        }

        val needsConfirm = (commandAction == RemoteCommandWorker.ACTION_UNLOCK && prefs.confirmUnlock) ||
            (commandAction == RemoteCommandWorker.ACTION_CLIMATE && prefs.confirmClimate)

        if (needsConfirm) {
            val activeConfirm = prefs.getActiveConfirmationAction()
            if (activeConfirm != commandAction) {
                prefs.setPendingConfirmation(commandAction)
                prefs.lastStatusMessage = if (commandAction == RemoteCommandWorker.ACTION_UNLOCK) {
                    context.getString(R.string.confirm_unlock_hint)
                } else {
                    context.getString(R.string.confirm_climate_hint)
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
                if (prefs.isClimateRunning()) {
                    context.getString(R.string.status_stopping_climate)
                } else {
                    context.getString(R.string.status_starting_climate)
                }
            }
            RemoteCommandWorker.ACTION_HAZARDS -> context.getString(R.string.status_triggering_hazards)
            RemoteCommandWorker.ACTION_LOCK -> context.getString(R.string.status_locking)
            RemoteCommandWorker.ACTION_UNLOCK -> context.getString(R.string.status_unlocking)
            RemoteCommandWorker.ACTION_REFRESH -> context.getString(R.string.status_refreshing)
            else -> context.getString(R.string.btn_sending)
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

        private const val COLOR_TEXT_DARK = 0xFFF8FAFC.toInt()
        private const val COLOR_BTN_TEXT_DARK = 0xFFF1F5F9.toInt()
        private const val COLOR_STATUS_DARK = 0xFF94A3B8.toInt()
        private const val COLOR_ICON_CLIMATE_DARK = 0xFF38BDF8.toInt()
        private const val COLOR_ICON_HAZARD_DARK = 0xFFF59E0B.toInt()
        private const val COLOR_ICON_LOCK_DARK = 0xFF34D399.toInt()
        private const val COLOR_ICON_UNLOCK_DARK = 0xFFF87171.toInt()
        private const val COLOR_ICON_REFRESH_DARK = 0xFFCBD5E1.toInt()

        private const val COLOR_TEXT_LIGHT = 0xFF12161E.toInt()
        private const val COLOR_BTN_TEXT_LIGHT = 0xFF12161E.toInt()
        private const val COLOR_STATUS_LIGHT = 0xFF545E6E.toInt()
        private const val COLOR_ICON_CLIMATE_LIGHT = 0xFF0284C7.toInt()
        private const val COLOR_ICON_HAZARD_LIGHT = 0xFFD97706.toInt()
        private const val COLOR_ICON_LOCK_LIGHT = 0xFF059669.toInt()
        private const val COLOR_ICON_UNLOCK_LIGHT = 0xFFD60A1C.toInt()
        private const val COLOR_ICON_REFRESH_LIGHT = 0xFF12161E.toInt()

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
            val isLight = prefs.shouldUseLightWidget(context)

            views.setInt(
                R.id.widgetRoot4x2,
                "setBackgroundResource",
                if (isLight) R.drawable.bg_widget_container_light else R.drawable.bg_widget_container,
            )
            views.setImageViewResource(
                R.id.ivWidgetLogo4x2,
                if (isLight) R.drawable.logo_toyota_light else R.drawable.logo_toyota_dark,
            )

            val signedIn = prefs.isSignedIn() && prefs.selectedVin.isNotBlank()
            val carName = if (signedIn) prefs.effectiveVehicleName else context.getString(R.string.widget_setup_title)
            views.setTextViewText(R.id.tvCarName, carName)
            views.setTextColor(R.id.tvCarName, if (isLight) COLOR_TEXT_LIGHT else COLOR_TEXT_DARK)

            val busy = prefs.busyAction
            val pendingConfirm = prefs.getActiveConfirmationAction()
            val climateRunning = prefs.isClimateRunning()

            val statusText = buildHeaderStatus(context, prefs, signedIn, climateRunning)
            views.setTextViewText(R.id.tvStatus, statusText)
            views.setTextColor(R.id.tvStatus, if (isLight) COLOR_STATUS_LIGHT else COLOR_STATUS_DARK)
            views.setInt(R.id.btnRefresh, "setColorFilter", if (isLight) COLOR_ICON_REFRESH_LIGHT else COLOR_ICON_REFRESH_DARK)

            val btnTextColor = if (isLight) COLOR_BTN_TEXT_LIGHT else COLOR_BTN_TEXT_DARK

            // Climate tile
            val climateLabel = when {
                busy == RemoteCommandWorker.ACTION_CLIMATE -> context.getString(R.string.btn_sending)
                pendingConfirm == RemoteCommandWorker.ACTION_CLIMATE -> context.getString(R.string.btn_confirm_climate)
                climateRunning -> context.getString(R.string.btn_stop_climate)
                else -> context.getString(R.string.btn_climate_temp, "%.0f°".format(prefs.climateTempC))
            }
            val climateBg = when {
                busy == RemoteCommandWorker.ACTION_CLIMATE ->
                    if (isLight) R.drawable.bg_widget_btn_busy_light else R.drawable.bg_widget_btn_busy
                pendingConfirm == RemoteCommandWorker.ACTION_CLIMATE ->
                    if (isLight) R.drawable.bg_widget_btn_confirm_light else R.drawable.bg_widget_btn_confirm
                climateRunning ->
                    if (isLight) R.drawable.bg_widget_btn_active_climate_light else R.drawable.bg_widget_btn_active_climate
                else ->
                    if (isLight) R.drawable.bg_widget_btn_default_light else R.drawable.bg_widget_btn_default
            }
            views.setTextViewText(R.id.tvBtnClimate, climateLabel)
            views.setTextColor(R.id.tvBtnClimate, btnTextColor)
            views.setInt(R.id.ivClimate4x2, "setColorFilter", if (isLight) COLOR_ICON_CLIMATE_LIGHT else COLOR_ICON_CLIMATE_DARK)
            views.setInt(R.id.btnClimate, "setBackgroundResource", climateBg)

            // Hazards tile
            val hazardsLabel = when (busy) {
                RemoteCommandWorker.ACTION_HAZARDS -> context.getString(R.string.btn_flashing)
                else -> context.getString(R.string.btn_hazards)
            }
            val hazardsBg = when (busy) {
                RemoteCommandWorker.ACTION_HAZARDS ->
                    if (isLight) R.drawable.bg_widget_btn_confirm_light else R.drawable.bg_widget_btn_confirm
                else ->
                    if (isLight) R.drawable.bg_widget_btn_default_light else R.drawable.bg_widget_btn_default
            }
            views.setTextViewText(R.id.tvBtnHazards, hazardsLabel)
            views.setTextColor(R.id.tvBtnHazards, btnTextColor)
            views.setInt(R.id.ivHazard4x2, "setColorFilter", if (isLight) COLOR_ICON_HAZARD_LIGHT else COLOR_ICON_HAZARD_DARK)
            views.setInt(R.id.btnHazards, "setBackgroundResource", hazardsBg)

            // Lock tile
            val lockLabel = when (busy) {
                RemoteCommandWorker.ACTION_LOCK -> context.getString(R.string.btn_locking)
                else -> context.getString(R.string.btn_lock)
            }
            val lockBg = when {
                busy == RemoteCommandWorker.ACTION_LOCK ->
                    if (isLight) R.drawable.bg_widget_btn_busy_light else R.drawable.bg_widget_btn_busy
                prefs.lockedState == true ->
                    if (isLight) R.drawable.bg_widget_btn_active_lock_light else R.drawable.bg_widget_btn_active_lock
                else ->
                    if (isLight) R.drawable.bg_widget_btn_default_light else R.drawable.bg_widget_btn_default
            }
            views.setTextViewText(R.id.tvBtnLock, lockLabel)
            views.setTextColor(R.id.tvBtnLock, btnTextColor)
            views.setInt(R.id.ivLock4x2, "setColorFilter", if (isLight) COLOR_ICON_LOCK_LIGHT else COLOR_ICON_LOCK_DARK)
            views.setInt(R.id.btnLock, "setBackgroundResource", lockBg)

            // Unlock tile
            val unlockLabel = when {
                busy == RemoteCommandWorker.ACTION_UNLOCK -> context.getString(R.string.btn_unlocking)
                pendingConfirm == RemoteCommandWorker.ACTION_UNLOCK -> context.getString(R.string.btn_confirm)
                else -> context.getString(R.string.btn_unlock)
            }
            val unlockBg = when {
                busy == RemoteCommandWorker.ACTION_UNLOCK ->
                    if (isLight) R.drawable.bg_widget_btn_busy_light else R.drawable.bg_widget_btn_busy
                pendingConfirm == RemoteCommandWorker.ACTION_UNLOCK ->
                    if (isLight) R.drawable.bg_widget_btn_confirm_light else R.drawable.bg_widget_btn_confirm
                prefs.lockedState == false ->
                    if (isLight) R.drawable.bg_widget_btn_active_unlock_light else R.drawable.bg_widget_btn_active_unlock
                else ->
                    if (isLight) R.drawable.bg_widget_btn_default_light else R.drawable.bg_widget_btn_default
            }
            views.setTextViewText(R.id.tvBtnUnlock, unlockLabel)
            views.setTextColor(R.id.tvBtnUnlock, btnTextColor)
            views.setInt(R.id.ivUnlock4x2, "setColorFilter", if (isLight) COLOR_ICON_UNLOCK_LIGHT else COLOR_ICON_UNLOCK_DARK)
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
            context: Context,
            prefs: WidgetPreferences,
            signedIn: Boolean,
            climateRunning: Boolean,
        ): String {
            if (!signedIn) return context.getString(R.string.widget_tap_to_sign_in)
            val recentMsg = prefs.lastStatusMessage
            val ageMs = System.currentTimeMillis() - prefs.lastStatusTimeMs
            if (recentMsg.isNotBlank() && (prefs.busyAction != null || prefs.getActiveConfirmationAction() != null || ageMs < 90_000L)) {
                return recentMsg
            }
            val parts = mutableListOf<String>()
            when (prefs.lockedState) {
                true -> parts.add(context.getString(R.string.state_locked))
                false -> parts.add(context.getString(R.string.state_unlocked))
                null -> Unit
            }
            if (climateRunning) {
                parts.add(context.getString(R.string.state_ac_on))
            }
            if (prefs.lastStatusTimeMs > 0L) {
                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(prefs.lastStatusTimeMs))
                parts.add(timeStr)
            }
            return if (parts.isEmpty()) context.getString(R.string.state_ready) else parts.joinToString(" • ")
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
