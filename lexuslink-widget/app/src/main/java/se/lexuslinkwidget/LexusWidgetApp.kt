package se.lexuslinkwidget

import android.app.Application
import se.lexuslinkwidget.data.WidgetPreferences

class LexusWidgetApp : Application() {
    override fun onCreate() {
        super.onCreate()
        WidgetPreferences(this).themeMode.applyNightMode()
    }
}
