package se.lexuslinkwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import se.lexuslinkwidget.MainActivity
import se.lexuslinkwidget.R
import se.lexuslinkwidget.data.WidgetPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LexusWidgetUpdater {

    // Palette constants for Dark (Obsidian & Champagne Gold) vs Light (Lexus Sonic Silver)
    private const val COLOR_TEXT_DARK = 0xFFF8FAFC.toInt()
    private const val COLOR_BTN_TEXT_DARK = 0xFFF1F5F9.toInt()
    private const val COLOR_STATUS_DARK = 0xFFC8A96E.toInt()
    private const val COLOR_ICON_CAR_DARK = 0xFFC8A96E.toInt()
    private const val COLOR_ICON_CLIMATE_DARK = 0xFF64D2FF.toInt()
    private const val COLOR_ICON_HAZARD_DARK = 0xFFF59E0B.toInt()
    private const val COLOR_ICON_LOCK_DARK = 0xFF34D399.toInt()
    private const val COLOR_ICON_UNLOCK_DARK = 0xFFE5C07B.toInt()
    private const val COLOR_ICON_REFRESH_DARK = 0xFFC8A96E.toInt()

    private const val COLOR_TEXT_LIGHT = 0xFF12151C.toInt()
    private const val COLOR_BTN_TEXT_LIGHT = 0xFF1A1E26.toInt()
    private const val COLOR_STATUS_LIGHT = 0xFF7A5E2F.toInt()
    private const val COLOR_ICON_CAR_LIGHT = 0xFF1A1E26.toInt()
    private const val COLOR_ICON_CLIMATE_LIGHT = 0xFF0284C7.toInt()
    private const val COLOR_ICON_HAZARD_LIGHT = 0xFFD97706.toInt()
    private const val COLOR_ICON_LOCK_LIGHT = 0xFF059669.toInt()
    private const val COLOR_ICON_UNLOCK_LIGHT = 0xFF7A5E2F.toInt()
    private const val COLOR_ICON_REFRESH_LIGHT = 0xFF1A1E26.toInt()

    fun updateAllWidgets(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val prefs = WidgetPreferences(context)
        update1x1Widgets(context, manager, prefs)
        update2x1Widgets(context, manager, prefs)
        update4x2Widgets(context, manager, prefs)
    }

    fun update1x1Widgets(
        context: Context,
        manager: AppWidgetManager = AppWidgetManager.getInstance(context),
        prefs: WidgetPreferences = WidgetPreferences(context),
        widgetIds: IntArray? = null,
    ) {
        val ids = widgetIds ?: manager.getAppWidgetIds(
            ComponentName(context, LexusClimate1x1WidgetProvider::class.java),
        )
        if (ids.isEmpty()) return
        val views = build1x1Views(context, prefs)
        for (id in ids) {
            manager.updateAppWidget(id, views)
        }
    }

    fun update2x1Widgets(
        context: Context,
        manager: AppWidgetManager = AppWidgetManager.getInstance(context),
        prefs: WidgetPreferences = WidgetPreferences(context),
        widgetIds: IntArray? = null,
    ) {
        val ids = widgetIds ?: manager.getAppWidgetIds(
            ComponentName(context, LexusClimateHazard2x1WidgetProvider::class.java),
        )
        if (ids.isEmpty()) return
        val views = build2x1Views(context, prefs)
        for (id in ids) {
            manager.updateAppWidget(id, views)
        }
    }

    fun update4x2Widgets(
        context: Context,
        manager: AppWidgetManager = AppWidgetManager.getInstance(context),
        prefs: WidgetPreferences = WidgetPreferences(context),
        widgetIds: IntArray? = null,
    ) {
        val ids = widgetIds ?: manager.getAppWidgetIds(
            ComponentName(context, LexusControl4x2WidgetProvider::class.java),
        )
        if (ids.isEmpty()) return
        val views = build4x2Views(context, prefs)
        for (id in ids) {
            manager.updateAppWidget(id, views)
        }
    }

    // --- 1x1 Climate-only widget ---

    private fun build1x1Views(context: Context, prefs: WidgetPreferences): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_lexus_1x1)
        val isLight = prefs.shouldUseLightWidget(context)
        val signedIn = prefs.isSignedIn() && prefs.selectedVin.isNotBlank()
        val busy = prefs.busyAction
        val pendingConfirm = prefs.getActiveConfirmationAction()
        val climateRunning = prefs.isClimateRunning()

        val carName = if (signedIn) prefs.effectiveVehicleName else "Lexus"
        val label = when {
            !signedIn -> context.getString(R.string.widget_compact_setup)
            busy == RemoteCommandWorker.ACTION_CLIMATE -> context.getString(R.string.widget_compact_busy)
            pendingConfirm == RemoteCommandWorker.ACTION_CLIMATE -> context.getString(R.string.widget_compact_confirm)
            climateRunning -> context.getString(R.string.widget_compact_stop)
            else -> "%.0f°".format(prefs.climateTempC)
        }
        val statusText = buildCompactStatus(context, prefs, signedIn, climateRunning, busy, pendingConfirm)
        val bg = when {
            busy == RemoteCommandWorker.ACTION_CLIMATE ->
                if (isLight) R.drawable.bg_widget_single_busy_light else R.drawable.bg_widget_single_busy
            pendingConfirm == RemoteCommandWorker.ACTION_CLIMATE ->
                if (isLight) R.drawable.bg_widget_single_confirm_light else R.drawable.bg_widget_single_confirm
            climateRunning ->
                if (isLight) R.drawable.bg_widget_single_active_climate_light else R.drawable.bg_widget_single_active_climate
            else ->
                if (isLight) R.drawable.bg_widget_container_light else R.drawable.bg_widget_container
        }

        views.setTextViewText(R.id.tvCarName1x1, carName)
        views.setTextViewText(R.id.tvBtnClimate1x1, label)
        views.setTextViewText(R.id.tvStatus1x1, statusText)
        views.setTextColor(R.id.tvCarName1x1, if (isLight) COLOR_TEXT_LIGHT else COLOR_TEXT_DARK)
        views.setTextColor(R.id.tvBtnClimate1x1, if (isLight) COLOR_TEXT_LIGHT else COLOR_TEXT_DARK)
        views.setTextColor(R.id.tvStatus1x1, if (isLight) COLOR_STATUS_LIGHT else COLOR_STATUS_DARK)
        views.setInt(R.id.ivCar1x1, "setColorFilter", if (isLight) COLOR_ICON_CAR_LIGHT else COLOR_ICON_CAR_DARK)
        views.setInt(R.id.ivClimate1x1, "setColorFilter", if (isLight) COLOR_ICON_CLIMATE_LIGHT else COLOR_ICON_CLIMATE_DARK)
        views.setInt(R.id.btnClimate1x1, "setBackgroundResource", bg)
        views.setOnClickPendingIntent(
            R.id.btnClimate1x1,
            actionPendingIntent(context, LexusWidgetActionReceiver.INTENT_CLIMATE, 111),
        )
        return views
    }

    internal fun buildCompactStatus(
        context: Context,
        prefs: WidgetPreferences,
        signedIn: Boolean,
        climateRunning: Boolean,
        busy: String?,
        pendingConfirm: String?,
    ): String {
        if (!signedIn) return context.getString(R.string.widget_tap_to_sign_in)
        if (busy != null) return context.getString(R.string.btn_sending)
        if (pendingConfirm == RemoteCommandWorker.ACTION_CLIMATE) {
            return context.getString(R.string.widget_compact_tap_again)
        }
        val recentMsg = prefs.lastStatusMessage
        val ageMs = System.currentTimeMillis() - prefs.lastStatusTimeMs
        if (recentMsg.isNotBlank() && ageMs < 45_000L) {
            return recentMsg
        }
        val lockStr = when (prefs.lockedState) {
            true -> context.getString(R.string.state_locked)
            false -> context.getString(R.string.state_unlocked)
            null -> null
        }
        val parts = buildList {
            if (lockStr != null) add(lockStr)
            if (climateRunning) add("AC")
        }
        return when {
            parts.isNotEmpty() -> parts.joinToString(" • ")
            climateRunning -> context.getString(R.string.state_ac_on)
            else -> context.getString(R.string.state_ready)
        }
    }

    // --- 2x1 Climate + Hazard widget ---

    private fun build2x1Views(context: Context, prefs: WidgetPreferences): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_lexus_2x1)
        val isLight = prefs.shouldUseLightWidget(context)
        val signedIn = prefs.isSignedIn() && prefs.selectedVin.isNotBlank()
        val busy = prefs.busyAction
        val pendingConfirm = prefs.getActiveConfirmationAction()
        val climateRunning = prefs.isClimateRunning()

        views.setInt(
            R.id.widgetRoot2x1,
            "setBackgroundResource",
            if (isLight) R.drawable.bg_widget_container_light else R.drawable.bg_widget_container,
        )

        val climateLabel = when {
            !signedIn -> context.getString(R.string.widget_compact_setup)
            busy == RemoteCommandWorker.ACTION_CLIMATE -> context.getString(R.string.widget_compact_busy)
            pendingConfirm == RemoteCommandWorker.ACTION_CLIMATE -> context.getString(R.string.widget_compact_confirm)
            climateRunning -> context.getString(R.string.widget_compact_stop)
            else -> "%.0f°".format(prefs.climateTempC)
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
        views.setTextViewText(R.id.tvBtnClimate2x1, climateLabel)
        views.setTextColor(R.id.tvBtnClimate2x1, if (isLight) COLOR_TEXT_LIGHT else COLOR_TEXT_DARK)
        views.setInt(R.id.ivClimate2x1, "setColorFilter", if (isLight) COLOR_ICON_CLIMATE_LIGHT else COLOR_ICON_CLIMATE_DARK)
        views.setInt(R.id.btnClimate2x1, "setBackgroundResource", climateBg)

        val hazardLabel = when (busy) {
            RemoteCommandWorker.ACTION_HAZARDS -> context.getString(R.string.btn_flashing)
            else -> context.getString(R.string.btn_hazard_short)
        }
        val hazardBg = when (busy) {
            RemoteCommandWorker.ACTION_HAZARDS ->
                if (isLight) R.drawable.bg_widget_btn_confirm_light else R.drawable.bg_widget_btn_confirm
            else ->
                if (isLight) R.drawable.bg_widget_btn_default_light else R.drawable.bg_widget_btn_default
        }
        views.setTextViewText(R.id.tvBtnHazards2x1, hazardLabel)
        views.setTextColor(R.id.tvBtnHazards2x1, if (isLight) COLOR_TEXT_LIGHT else COLOR_TEXT_DARK)
        views.setInt(R.id.ivHazard2x1, "setColorFilter", if (isLight) COLOR_ICON_HAZARD_LIGHT else COLOR_ICON_HAZARD_DARK)
        views.setInt(R.id.btnHazards2x1, "setBackgroundResource", hazardBg)

        views.setOnClickPendingIntent(
            R.id.btnClimate2x1,
            actionPendingIntent(context, LexusWidgetActionReceiver.INTENT_CLIMATE, 121),
        )
        views.setOnClickPendingIntent(
            R.id.btnHazards2x1,
            actionPendingIntent(context, LexusWidgetActionReceiver.INTENT_HAZARDS, 122),
        )
        return views
    }

    // --- 4x2 Full Control widget ---

    private fun build4x2Views(context: Context, prefs: WidgetPreferences): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_lexus_4x2)
        val isLight = prefs.shouldUseLightWidget(context)

        views.setInt(
            R.id.widgetRoot4x2,
            "setBackgroundResource",
            if (isLight) R.drawable.bg_widget_container_light else R.drawable.bg_widget_container,
        )
        views.setImageViewResource(
            R.id.ivWidgetLogo4x2,
            if (isLight) R.drawable.logo_lexus_light else R.drawable.logo_lexus_dark,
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
        views.setOnClickPendingIntent(
            R.id.btnRefresh,
            actionPendingIntent(context, LexusWidgetActionReceiver.INTENT_REFRESH, 140),
        )
        views.setOnClickPendingIntent(
            R.id.btnClimate,
            actionPendingIntent(context, LexusWidgetActionReceiver.INTENT_CLIMATE, 141),
        )
        views.setOnClickPendingIntent(
            R.id.btnHazards,
            actionPendingIntent(context, LexusWidgetActionReceiver.INTENT_HAZARDS, 142),
        )
        views.setOnClickPendingIntent(
            R.id.btnLock,
            actionPendingIntent(context, LexusWidgetActionReceiver.INTENT_LOCK, 143),
        )
        views.setOnClickPendingIntent(
            R.id.btnUnlock,
            actionPendingIntent(context, LexusWidgetActionReceiver.INTENT_UNLOCK, 144),
        )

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
        val intent = Intent(context, LexusWidgetActionReceiver::class.java).apply {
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
