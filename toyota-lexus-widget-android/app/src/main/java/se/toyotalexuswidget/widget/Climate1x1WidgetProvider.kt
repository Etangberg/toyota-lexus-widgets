package se.toyotalexuswidget.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context

class Climate1x1WidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        UnifiedWidgetUpdater.update1x1Widgets(
            context = context,
            manager = appWidgetManager,
            widgetIds = appWidgetIds,
        )
    }
}
