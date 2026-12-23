package se.toyotalexuswidget.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import se.toyotalexuswidget.BuildConfig
import se.toyotalexuswidget.data.WidgetPreferences
import java.util.concurrent.TimeUnit

class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = WidgetPreferences(applicationContext)
        val result = AppUpdateChecker.checkForUpdates(
            currentAppVersion = BuildConfig.VERSION_NAME,
            activeClientVersion = prefs.getClientVersion(),
        )

        prefs.lastUpdateCheckMs = System.currentTimeMillis()

        val appUpdate = result.appUpdate
        if (appUpdate != null) {
            prefs.saveAvailableAppUpdate(appUpdate)
            if (prefs.lastNotifiedAppVersion != appUpdate.versionName) {
                AppUpdateNotifier.notifyAppUpdate(
                    applicationContext,
                    appUpdate.versionName,
                    appUpdate.releaseNotes,
                )
                prefs.lastNotifiedAppVersion = appUpdate.versionName
                prefs.appendLog("Update available: v${appUpdate.versionName}")
            }
        } else if (result.error == null) {
            prefs.clearAvailableAppUpdate()
        }

        val upstream = result.upstreamClientVersion
        if (upstream != null) {
            prefs.upstreamClientVersion = upstream
            if (result.upstreamClientVersionNewer && prefs.lastNotifiedUpstreamVersion != upstream) {
                AppUpdateNotifier.notifyUpstreamApiChange(applicationContext, upstream)
                prefs.lastNotifiedUpstreamVersion = upstream
                prefs.appendLog("Upstream EU API updated CLIENT_VERSION to $upstream")
            }
        }

        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "lexus_daily_update_check"

        fun scheduleDaily(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
