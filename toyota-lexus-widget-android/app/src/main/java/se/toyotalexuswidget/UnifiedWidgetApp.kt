package se.toyotalexuswidget

import android.app.Application
import se.toyotalexuswidget.data.WidgetPreferences

class UnifiedWidgetApp : Application() {
    override fun onCreate() {
        super.onCreate()
        WidgetPreferences(this).themeMode.applyNightMode()
    }
}
