package se.toyotalexuswidget.widget

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import se.toyotalexuswidget.R
import se.toyotalexuswidget.api.VehicleApiClient
import se.toyotalexuswidget.api.VehicleApiException
import se.toyotalexuswidget.api.RemoteCommandType
import se.toyotalexuswidget.data.WidgetPreferences
import se.toyotalexuswidget.update.AppUpdateNotifier
import java.util.concurrent.TimeUnit

class RemoteCommandWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val action = inputData.getString(KEY_ACTION) ?: return Result.failure()
        val prefs = WidgetPreferences(applicationContext)

        if (action == ACTION_CLEAR_CONFIRM) {
            if (prefs.getActiveConfirmationAction() == null) {
                prefs.clearPendingConfirmation()
                UnifiedWidgetUpdater.updateAllWidgets(applicationContext)
            }
            return Result.success()
        }

        val vin = prefs.selectedVin
        if (!prefs.isSignedIn() || vin.isBlank()) {
            if (action != ACTION_POLL_CLIMATE) {
                prefs.busyAction = null
                prefs.lastStatusMessage = applicationContext.getString(R.string.widget_tap_to_sign_in)
                UnifiedWidgetUpdater.updateAllWidgets(applicationContext)
                showToast(applicationContext.getString(R.string.toast_open_to_sign_in))
            }
            return Result.failure()
        }

        val api = VehicleApiClient(prefs)

        if (action == ACTION_POLL_CLIMATE) {
            return runClimateFollowUpPoll(api, prefs, vin)
        }

        try {
            when (action) {
                ACTION_CLIMATE -> {
                    val locallyRunning = prefs.isClimateRunning()
                    if (locallyRunning) {
                        // Verify true live state first so opening the car door does not waste a tap sending STOP.
                        val live = api.fetchClimateStatus(vin, wakeClimate = true, wakeDelayMs = 2_000L)
                        prefs.saveLiveStatus(live)
                        val carReportsStopped = live.climateStatus?.lowercase() in setOf("stopped", "stopping")
                        if (carReportsStopped) {
                            prefs.markClimateStopped()
                            cancelClimatePolls(applicationContext)
                            val msg = applicationContext.getString(R.string.status_climate_already_off)
                            prefs.lastStatusMessage = msg
                            prefs.appendLog("Widget Climate: synced (car already stopped)")
                            showToast(msg)
                        } else {
                            val res = api.stopClimate(vin)
                            if (res.success) {
                                prefs.markClimateStopped()
                                cancelClimatePolls(applicationContext)
                                prefs.lastStatusMessage = "${res.message} ✓"
                            } else {
                                prefs.lastStatusMessage = res.message
                            }
                            prefs.appendLog("Widget Climate: ${res.message}")
                            showToast(res.message)
                        }
                    } else {
                        val res = api.startClimate(vin, prefs.getClimateStartOptions())
                        if (res.success) {
                            prefs.markClimateStarted()
                            scheduleClimatePoll(applicationContext, step = 0)
                            prefs.lastStatusMessage = "${res.message} ✓"
                        } else {
                            prefs.lastStatusMessage = res.message
                        }
                        prefs.appendLog("Widget Climate: ${res.message}")
                        showToast(res.message)
                    }
                }

                ACTION_HAZARDS -> {
                    val res = api.sendRemoteCommand(vin, RemoteCommandType.HAZARD_ON)
                    prefs.lastStatusMessage = if (res.success) "Hazards on (60s) ✓" else res.message
                    prefs.appendLog("Widget Hazards: ${res.message}")
                    showToast(res.message)
                }

                ACTION_LOCK -> {
                    val res = api.sendRemoteCommand(vin, RemoteCommandType.DOOR_LOCK)
                    if (res.success) {
                        prefs.lockedState = true
                        prefs.lastStatusMessage = "Doors locked ✓"
                    } else {
                        prefs.lastStatusMessage = res.message
                    }
                    prefs.appendLog("Widget Lock: ${res.message}")
                    showToast(res.message)
                }

                ACTION_UNLOCK -> {
                    val res = api.sendRemoteCommand(vin, RemoteCommandType.DOOR_UNLOCK)
                    if (res.success) {
                        prefs.lockedState = false
                        prefs.lastStatusMessage = "Doors unlocked ✓"
                    } else {
                        prefs.lastStatusMessage = res.message
                    }
                    prefs.appendLog("Widget Unlock: ${res.message}")
                    showToast(res.message)
                }

                ACTION_REFRESH -> {
                    val live = api.fetchLiveStatus(vin, wakeVehicle = true)
                    prefs.saveLiveStatus(live)
                    if (!prefs.isClimateRunning()) {
                        cancelClimatePolls(applicationContext)
                    }
                    val parts = buildList {
                        when (live.locked) {
                            true -> add(applicationContext.getString(R.string.state_locked))
                            false -> add(applicationContext.getString(R.string.state_unlocked))
                            null -> Unit
                        }
                        if (!live.climateStatus.isNullOrBlank()) {
                            add("AC ${live.climateStatus}")
                        }
                        live.currentTempC?.let { add("%.0f°C".format(it)) }
                    }
                    val summary = if (parts.isEmpty()) {
                        applicationContext.getString(R.string.status_refreshed)
                    } else {
                        parts.joinToString(" • ")
                    }
                    prefs.lastStatusMessage = summary
                    prefs.appendLog("Widget Refresh: $summary")
                }
            }
        } catch (e: Exception) {
            val errorMsg = e.message?.take(70) ?: "Command failed"
            prefs.lastStatusMessage = errorMsg
            prefs.appendLog("Widget $action error: ${e.message}")
            if (e is VehicleApiException && (e.httpCode == 403 || e.httpCode == 400)) {
                AppUpdateNotifier.notifyApiBreakage(applicationContext, e.httpCode, e.message ?: errorMsg)
            }
            showToast(e.message ?: errorMsg, longDuration = true)
            return Result.failure()
        } finally {
            prefs.busyAction = null
            UnifiedWidgetUpdater.updateAllWidgets(applicationContext)
        }

        return Result.success()
    }

    private suspend fun runClimateFollowUpPoll(
        api: VehicleApiClient,
        prefs: WidgetPreferences,
        vin: String,
    ): Result {
        val step = inputData.getInt(KEY_POLL_STEP, 0)
        if (!prefs.isClimateRunning()) {
            UnifiedWidgetUpdater.updateAllWidgets(applicationContext)
            return Result.success()
        }
        try {
            val live = api.fetchClimateStatus(vin, wakeClimate = true, wakeDelayMs = 2_500L)
            prefs.saveLiveStatus(live)
            if (live.climateStatus?.lowercase() in setOf("stopped", "stopping") || !prefs.isClimateRunning()) {
                prefs.markClimateStopped()
                prefs.appendLog("Climate auto-sync: stopped")
                UnifiedWidgetUpdater.updateAllWidgets(applicationContext)
                return Result.success()
            }
        } catch (_: Exception) {
            // Best-effort background check; keep polling within the 20-minute window.
        }
        UnifiedWidgetUpdater.updateAllWidgets(applicationContext)
        val nextStep = step + 1
        if (nextStep < POLL_DELAYS_MINUTES.size && prefs.isClimateRunning()) {
            scheduleClimatePoll(applicationContext, nextStep)
        }
        return Result.success()
    }

    private fun showToast(message: String, longDuration: Boolean = false) {
        Handler(Looper.getMainLooper()).post {
            val duration = if (longDuration) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
            Toast.makeText(applicationContext, message, duration).show()
        }
    }

    companion object {
        const val KEY_ACTION = "action"
        const val KEY_POLL_STEP = "poll_step"
        const val ACTION_CLIMATE = "climate"
        const val ACTION_HAZARDS = "hazards"
        const val ACTION_LOCK = "lock"
        const val ACTION_UNLOCK = "unlock"
        const val ACTION_REFRESH = "refresh"
        const val ACTION_CLEAR_CONFIRM = "clear_confirm"
        const val ACTION_POLL_CLIMATE = "poll_climate"

        private const val WORK_CLIMATE_POLL = "unified_climate_followup_poll"

        // Follow-up checks after starting climate: +3m, +7m, +12m, +17m, +21m.
        private val POLL_DELAYS_MINUTES = longArrayOf(3L, 4L, 5L, 5L, 4L)

        fun enqueueCommand(context: Context, action: String) {
            val request = OneTimeWorkRequestBuilder<RemoteCommandWorker>()
                .setInputData(Data.Builder().putString(KEY_ACTION, action).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "unified_remote_cmd",
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        fun scheduleClimatePoll(context: Context, step: Int = 0) {
            if (step !in POLL_DELAYS_MINUTES.indices) return
            val delayMin = POLL_DELAYS_MINUTES[step]
            val request = OneTimeWorkRequestBuilder<RemoteCommandWorker>()
                .setInputData(
                    Data.Builder()
                        .putString(KEY_ACTION, ACTION_POLL_CLIMATE)
                        .putInt(KEY_POLL_STEP, step)
                        .build(),
                )
                .setInitialDelay(delayMin, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_CLIMATE_POLL,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        fun cancelClimatePolls(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_CLIMATE_POLL)
        }

        fun scheduleConfirmReset(context: Context, delayMs: Long = 5_800L) {
            val request = OneTimeWorkRequestBuilder<RemoteCommandWorker>()
                .setInputData(Data.Builder().putString(KEY_ACTION, ACTION_CLEAR_CONFIRM).build())
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "unified_confirm_reset",
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}
