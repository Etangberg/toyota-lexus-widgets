package se.lexuslinkwidget.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context

class LexusClimateHazard2x1WidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        LexusWidgetUpdater.update2x1Widgets(
            context = context,
            manager = appWidgetManager,
            widgetIds = appWidgetIds,
        )
    }
}
