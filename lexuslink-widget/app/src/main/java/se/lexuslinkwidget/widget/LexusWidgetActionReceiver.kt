package se.lexuslinkwidget.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import se.lexuslinkwidget.MainActivity
import se.lexuslinkwidget.R
import se.lexuslinkwidget.data.WidgetPreferences

class LexusWidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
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
                LexusWidgetUpdater.updateAllWidgets(context)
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
        LexusWidgetUpdater.updateAllWidgets(context)
        RemoteCommandWorker.enqueueCommand(context, commandAction)
    }

    companion object {
        const val INTENT_CLIMATE = "se.lexuslinkwidget.action.CLIMATE"
        const val INTENT_HAZARDS = "se.lexuslinkwidget.action.HAZARDS"
        const val INTENT_LOCK = "se.lexuslinkwidget.action.LOCK"
        const val INTENT_UNLOCK = "se.lexuslinkwidget.action.UNLOCK"
        const val INTENT_REFRESH = "se.lexuslinkwidget.action.REFRESH"
    }
}
