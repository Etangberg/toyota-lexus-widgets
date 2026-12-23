package se.mytoyotawidget

import android.app.Application
import se.mytoyotawidget.data.WidgetPreferences

class ToyotaWidgetApp : Application() {
    override fun onCreate() {
        super.onCreate()
        WidgetPreferences(this).themeMode.applyNightMode()
    }
}
