package se.toyotalexuswidget.data

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import se.toyotalexuswidget.api.ClimateStartOptions
import se.toyotalexuswidget.api.SeatMode
import se.toyotalexuswidget.api.TokenBundle
import se.toyotalexuswidget.api.TokenStore
import se.toyotalexuswidget.api.VehicleBrand
import se.toyotalexuswidget.api.VehicleCapabilities
import se.toyotalexuswidget.api.VehicleConstants
import se.toyotalexuswidget.api.VehicleLiveStatus
import se.toyotalexuswidget.api.VehicleSummary
import se.toyotalexuswidget.update.AppUpdateChecker
import se.toyotalexuswidget.update.AppUpdateInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppThemeMode(val wireValue: String, val nightMode: Int) {
    SYSTEM("system", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
    DARK("dark", AppCompatDelegate.MODE_NIGHT_YES),
    LIGHT("light", AppCompatDelegate.MODE_NIGHT_NO),
    ;

    fun applyNightMode() {
        AppCompatDelegate.setDefaultNightMode(nightMode)
    }

    companion object {
        fun fromWire(value: String?): AppThemeMode =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}

enum class BrandStyleOverride(val wireValue: String) {
    AUTO("auto"),
    LEXUS("lexus"),
    TOYOTA("toyota"),
    ;

    companion object {
        fun fromWire(value: String?): BrandStyleOverride =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: AUTO
    }
}

class WidgetPreferences(context: Context) : TokenStore {

    private val appContext = context.applicationContext

    private val securePrefs: SharedPreferences by lazy {
        try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                "unified_vehicle_secure_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (_: Exception) {
            appContext.getSharedPreferences("unified_vehicle_secure_prefs_fallback", Context.MODE_PRIVATE)
        }
    }

    private val uiPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences("unified_vehicle_ui_prefs", Context.MODE_PRIVATE)
    }

    // --- TokenStore implementation ---

    override fun getTokenBundle(): TokenBundle? {
        val access = securePrefs.getString(KEY_ACCESS_TOKEN, null) ?: return null
        val refresh = securePrefs.getString(KEY_REFRESH_TOKEN, null) ?: return null
        val uuid = securePrefs.getString(KEY_UUID, null) ?: return null
        val expiresAt = securePrefs.getLong(KEY_EXPIRES_AT, 0L)
        return TokenBundle(access, refresh, uuid, expiresAt)
    }

    override fun saveTokenBundle(bundle: TokenBundle) {
        securePrefs.edit()
            .putString(KEY_ACCESS_TOKEN, bundle.accessToken)
            .putString(KEY_REFRESH_TOKEN, bundle.refreshToken)
            .putString(KEY_UUID, bundle.uuid)
            .putLong(KEY_EXPIRES_AT, bundle.expiresAtEpochMs)
            .apply()
    }

    override fun getEmail(): String = securePrefs.getString(KEY_EMAIL, "") ?: ""

    override fun getPassword(): String = securePrefs.getString(KEY_PASSWORD, "") ?: ""

    override fun getActiveBrand(): VehicleBrand = selectedVehicleBrand

    fun saveCredentials(email: String, password: String) {
        securePrefs.edit()
            .putString(KEY_EMAIL, email.trim())
            .putString(KEY_PASSWORD, password)
            .apply()
    }

    fun isSignedIn(): Boolean =
        getEmail().isNotBlank() && (getTokenBundle() != null || getPassword().isNotBlank())

    fun signOut() {
        securePrefs.edit().clear().apply()
        uiPrefs.edit()
            .remove(KEY_SELECTED_VIN)
            .remove(KEY_SELECTED_NAME)
            .remove(KEY_LOCKED_STATE)
            .remove(KEY_CLIMATE_STATE)
            .remove(KEY_CLIMATE_STARTED_AT)
            .remove(KEY_STATUS_MESSAGE)
            .remove(KEY_BUSY_ACTION)
            .remove(KEY_CONFIRM_ACTION)
            .remove(KEY_CONFIRM_UNTIL)
            .apply()
    }

    // --- Active vehicle & automatic brand detection ---

    var selectedVin: String
        get() = uiPrefs.getString(KEY_SELECTED_VIN, "") ?: ""
        set(value) = uiPrefs.edit().putString(KEY_SELECTED_VIN, value).apply()

    var selectedVehicleBrand: VehicleBrand
        get() = VehicleBrand.fromCode(uiPrefs.getString(KEY_SELECTED_BRAND, VehicleBrand.LEXUS.code))
            ?: VehicleBrand.LEXUS
        set(value) = uiPrefs.edit().putString(KEY_SELECTED_BRAND, value.code).apply()

    var brandStyleOverride: BrandStyleOverride
        get() = BrandStyleOverride.fromWire(uiPrefs.getString(KEY_BRAND_STYLE_OVERRIDE, BrandStyleOverride.AUTO.wireValue))
        set(value) = uiPrefs.edit().putString(KEY_BRAND_STYLE_OVERRIDE, value.wireValue).apply()

    /** Effective visual brand used by UI theme, fonts, logos, and widgets. */
    val effectiveVisualBrand: VehicleBrand
        get() = when (brandStyleOverride) {
            BrandStyleOverride.LEXUS -> VehicleBrand.LEXUS
            BrandStyleOverride.TOYOTA -> VehicleBrand.TOYOTA
            BrandStyleOverride.AUTO -> selectedVehicleBrand
        }

    var selectedVehicleName: String
        get() = uiPrefs.getString(KEY_SELECTED_NAME, effectiveVisualBrand.displayLabel)
            ?: effectiveVisualBrand.displayLabel
        set(value) = uiPrefs.edit().putString(KEY_SELECTED_NAME, value).apply()

    fun getCustomVehicleName(vin: String = selectedVin): String {
        if (vin.isBlank()) return ""
        return uiPrefs.getString("$KEY_CUSTOM_NAME_PREFIX$vin", "")?.trim().orEmpty()
    }

    fun setCustomVehicleName(name: String, vin: String = selectedVin) {
        if (vin.isBlank()) return
        val cleaned = name.trim()
        val editor = uiPrefs.edit()
        if (cleaned.isBlank()) {
            editor.remove("$KEY_CUSTOM_NAME_PREFIX$vin")
        } else {
            editor.putString("$KEY_CUSTOM_NAME_PREFIX$vin", cleaned)
        }
        editor.apply()
    }

    val effectiveVehicleName: String
        get() {
            val vin = selectedVin
            val custom = getCustomVehicleName(vin)
            if (custom.isNotBlank()) return custom
            val apiName = selectedVehicleName.trim()
            if (apiName.isNotBlank() &&
                !apiName.equals("null", ignoreCase = true) &&
                (vin.isBlank() || !apiName.equals(vin, ignoreCase = true))
            ) {
                return apiName
            }
            val label = selectedVehicleBrand.displayLabel
            return if (vin.isNotBlank()) "$label (${vin.takeLast(6)})" else label
        }

    fun saveSelectedVehicle(vehicle: VehicleSummary) {
        uiPrefs.edit()
            .putString(KEY_SELECTED_VIN, vehicle.vin)
            .putString(KEY_SELECTED_BRAND, vehicle.brand.code)
            .putString(KEY_SELECTED_NAME, vehicle.displayName)
            .putBoolean(KEY_CAP_LOCK, vehicle.capabilities.doorLockUnlock)
            .putBoolean(KEY_CAP_CLIMATE, vehicle.capabilities.climate)
            .putBoolean(KEY_CAP_HAZARD, vehicle.capabilities.hazardLights)
            .putBoolean(KEY_CAP_FRONT_DEFROST, vehicle.capabilities.frontDefroster)
            .putBoolean(KEY_CAP_REAR_DEFOG, vehicle.capabilities.rearDefogger)
            .putBoolean(KEY_CAP_STEERING, vehicle.capabilities.steeringHeater)
            .putBoolean(KEY_CAP_DRIVER_SEAT, vehicle.capabilities.driverSeatHeater)
            .putBoolean(KEY_CAP_PASSENGER_SEAT, vehicle.capabilities.passengerSeatHeater)
            .putBoolean(KEY_CAP_DRIVER_SEAT_VENT, vehicle.capabilities.driverSeatVentilation)
            .putBoolean(KEY_CAP_PASSENGER_SEAT_VENT, vehicle.capabilities.passengerSeatVentilation)
            .apply()
    }

    fun getSavedCapabilities(): VehicleCapabilities = VehicleCapabilities(
        doorLockUnlock = uiPrefs.getBoolean(KEY_CAP_LOCK, true),
        climate = uiPrefs.getBoolean(KEY_CAP_CLIMATE, true),
        hazardLights = uiPrefs.getBoolean(KEY_CAP_HAZARD, true),
        frontDefroster = uiPrefs.getBoolean(KEY_CAP_FRONT_DEFROST, false),
        rearDefogger = uiPrefs.getBoolean(KEY_CAP_REAR_DEFOG, false),
        steeringHeater = uiPrefs.getBoolean(KEY_CAP_STEERING, false),
        driverSeatHeater = uiPrefs.getBoolean(KEY_CAP_DRIVER_SEAT, false),
        passengerSeatHeater = uiPrefs.getBoolean(KEY_CAP_PASSENGER_SEAT, false),
        driverSeatVentilation = uiPrefs.getBoolean(KEY_CAP_DRIVER_SEAT_VENT, false),
        passengerSeatVentilation = uiPrefs.getBoolean(KEY_CAP_PASSENGER_SEAT_VENT, false),
    )

    // --- Climate defaults ---

    var climateTempC: Double
        get() = uiPrefs.getFloat(KEY_CLIMATE_TEMP, 21.0f).toDouble()
        set(value) = uiPrefs.edit().putFloat(KEY_CLIMATE_TEMP, value.toFloat()).apply()

    var climateFrontDefrost: Boolean
        get() = uiPrefs.getBoolean(KEY_CLIMATE_FRONT_DEFROST, false)
        set(value) = uiPrefs.edit().putBoolean(KEY_CLIMATE_FRONT_DEFROST, value).apply()

    var climateRearDefog: Boolean
        get() = uiPrefs.getBoolean(KEY_CLIMATE_REAR_DEFOG, false)
        set(value) = uiPrefs.edit().putBoolean(KEY_CLIMATE_REAR_DEFOG, value).apply()

    var climateSteeringHeater: Boolean
        get() = uiPrefs.getBoolean(KEY_CLIMATE_STEERING, false)
        set(value) = uiPrefs.edit().putBoolean(KEY_CLIMATE_STEERING, value).apply()

    var driverSeatMode: SeatMode
        get() = SeatMode.fromWire(uiPrefs.getString(KEY_DRIVER_SEAT, null))
        set(value) = uiPrefs.edit().putString(KEY_DRIVER_SEAT, value.wireValue).apply()

    var passengerSeatMode: SeatMode
        get() = SeatMode.fromWire(uiPrefs.getString(KEY_PASSENGER_SEAT, null))
        set(value) = uiPrefs.edit().putString(KEY_PASSENGER_SEAT, value.wireValue).apply()

    fun getClimateStartOptions(): ClimateStartOptions {
        val caps = getSavedCapabilities()
        val sendSeats = selectedVehicleBrand == VehicleBrand.LEXUS || caps.hasSeatControls
        return ClimateStartOptions(
            temperatureC = climateTempC,
            frontDefroster = climateFrontDefrost,
            rearDefogger = climateRearDefog,
            steeringHeater = climateSteeringHeater,
            driverSeatMode = if (sendSeats) driverSeatMode else SeatMode.OFF,
            passengerSeatMode = if (sendSeats) passengerSeatMode else SeatMode.OFF,
            saveSettings = false,
        )
    }

    // --- Safety preferences ---

    var confirmUnlock: Boolean
        get() = uiPrefs.getBoolean(KEY_CONFIRM_UNLOCK, true)
        set(value) = uiPrefs.edit().putBoolean(KEY_CONFIRM_UNLOCK, value).apply()

    var confirmClimate: Boolean
        get() = uiPrefs.getBoolean(KEY_CONFIRM_CLIMATE, false)
        set(value) = uiPrefs.edit().putBoolean(KEY_CONFIRM_CLIMATE, value).apply()

    // --- Live widget state ---

    var lastStatusMessage: String
        get() = uiPrefs.getString(KEY_STATUS_MESSAGE, "") ?: ""
        set(value) = uiPrefs.edit()
            .putString(KEY_STATUS_MESSAGE, value)
            .putLong(KEY_STATUS_TIME, System.currentTimeMillis())
            .apply()

    var lastStatusTimeMs: Long
        get() = uiPrefs.getLong(KEY_STATUS_TIME, 0L)
        set(value) = uiPrefs.edit().putLong(KEY_STATUS_TIME, value).apply()

    var busyAction: String?
        get() = uiPrefs.getString(KEY_BUSY_ACTION, null)
        set(value) = uiPrefs.edit().putString(KEY_BUSY_ACTION, value).apply()

    var lockedState: Boolean?
        get() = when (uiPrefs.getInt(KEY_LOCKED_STATE, -1)) {
            1 -> true
            0 -> false
            else -> null
        }
        set(value) {
            val encoded = when (value) {
                true -> 1
                false -> 0
                null -> -1
            }
            uiPrefs.edit().putInt(KEY_LOCKED_STATE, encoded).apply()
        }

    var climateState: String?
        get() = uiPrefs.getString(KEY_CLIMATE_STATE, null)
        set(value) = uiPrefs.edit().putString(KEY_CLIMATE_STATE, value).apply()

    var climateStartedAtMs: Long
        get() = uiPrefs.getLong(KEY_CLIMATE_STARTED_AT, 0L)
        set(value) = uiPrefs.edit().putLong(KEY_CLIMATE_STARTED_AT, value).apply()

    var climateDurationMin: Int
        get() = uiPrefs.getInt(KEY_CLIMATE_DURATION_MIN, DEFAULT_CLIMATE_DURATION_MIN)
        set(value) = uiPrefs.edit().putInt(KEY_CLIMATE_DURATION_MIN, value).apply()

    fun markClimateStarted(nowMs: Long = System.currentTimeMillis(), durationMin: Int? = null) {
        val editor = uiPrefs.edit()
            .putString(KEY_CLIMATE_STATE, "running")
            .putLong(KEY_CLIMATE_STARTED_AT, nowMs)
        if (durationMin != null && durationMin > 0) {
            editor.putInt(KEY_CLIMATE_DURATION_MIN, durationMin)
        }
        editor.apply()
    }

    fun markClimateStopped() {
        uiPrefs.edit()
            .putString(KEY_CLIMATE_STATE, "stopped")
            .putLong(KEY_CLIMATE_STARTED_AT, 0L)
            .apply()
    }

    fun isClimateRunning(nowMs: Long = System.currentTimeMillis()): Boolean {
        val state = climateState?.lowercase() ?: return false
        if (state !in setOf("running", "starting")) return false
        val startedAt = climateStartedAtMs
        if (startedAt > 0L) {
            val maxRunMs = (climateDurationMin.coerceIn(5, 30) + 1) * 60_000L
            if (nowMs - startedAt > maxRunMs) {
                markClimateStopped()
                return false
            }
        }
        return true
    }

    fun saveLiveStatus(status: VehicleLiveStatus) {
        if (status.locked != null) {
            lockedState = status.locked
        }
        if (status.climateDurationMinutes != null && status.climateDurationMinutes > 0) {
            climateDurationMin = status.climateDurationMinutes
        }
        if (status.climateStatus != null) {
            val normalized = status.climateStatus.lowercase()
            if (normalized in setOf("stopped", "stopping")) {
                markClimateStopped()
            } else if (normalized in setOf("running", "starting")) {
                climateState = status.climateStatus
                if (climateStartedAtMs == 0L) {
                    climateStartedAtMs = status.lastUpdatedEpochMs
                }
            } else {
                climateState = status.climateStatus
            }
        }
        lastStatusTimeMs = status.lastUpdatedEpochMs
    }

    // --- App update & upstream EU API watcher ---

    override fun getClientVersion(): String {
        val override = clientVersionOverride
        return if (override.isNotBlank() && AppUpdateChecker.isValidSemver(override)) {
            override
        } else {
            VehicleConstants.CLIENT_VERSION
        }
    }

    var clientVersionOverride: String
        get() = uiPrefs.getString(KEY_CLIENT_VERSION_OVERRIDE, "")?.trim().orEmpty()
        set(value) {
            val cleaned = value.trim()
            val editor = uiPrefs.edit()
            if (cleaned.isBlank() || !AppUpdateChecker.isValidSemver(cleaned)) {
                editor.remove(KEY_CLIENT_VERSION_OVERRIDE)
            } else {
                editor.putString(KEY_CLIENT_VERSION_OVERRIDE, cleaned)
            }
            editor.apply()
        }

    var upstreamClientVersion: String
        get() = uiPrefs.getString(KEY_UPSTREAM_CLIENT_VERSION, "")?.trim().orEmpty()
        set(value) = uiPrefs.edit().putString(KEY_UPSTREAM_CLIENT_VERSION, value.trim()).apply()

    var lastUpdateCheckMs: Long
        get() = uiPrefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        set(value) = uiPrefs.edit().putLong(KEY_LAST_UPDATE_CHECK, value).apply()

    var lastNotifiedAppVersion: String
        get() = uiPrefs.getString(KEY_LAST_NOTIFIED_APP_VER, "") ?: ""
        set(value) = uiPrefs.edit().putString(KEY_LAST_NOTIFIED_APP_VER, value).apply()

    var lastNotifiedUpstreamVersion: String
        get() = uiPrefs.getString(KEY_LAST_NOTIFIED_UPSTREAM_VER, "") ?: ""
        set(value) = uiPrefs.edit().putString(KEY_LAST_NOTIFIED_UPSTREAM_VER, value).apply()

    var askedNotificationPermission: Boolean
        get() = uiPrefs.getBoolean(KEY_ASKED_NOTIF_PERM, false)
        set(value) = uiPrefs.edit().putBoolean(KEY_ASKED_NOTIF_PERM, value).apply()

    fun saveAvailableAppUpdate(info: AppUpdateInfo) {
        uiPrefs.edit()
            .putString(KEY_UPD_VERSION, info.versionName)
            .putString(KEY_UPD_ASSET, info.assetName)
            .putString(KEY_UPD_URL, info.downloadUrl)
            .putString(KEY_UPD_PAGE, info.releasePageUrl)
            .putString(KEY_UPD_NOTES, info.releaseNotes)
            .apply()
    }

    fun getAvailableAppUpdate(): AppUpdateInfo? {
        val version = uiPrefs.getString(KEY_UPD_VERSION, "")?.trim().orEmpty()
        val url = uiPrefs.getString(KEY_UPD_URL, "")?.trim().orEmpty()
        if (version.isBlank() || url.isBlank()) return null
        return AppUpdateInfo(
            versionName = version,
            assetName = uiPrefs.getString(KEY_UPD_ASSET, "ToyotaLexusWidget-$version.apk")
                ?: "ToyotaLexusWidget-$version.apk",
            downloadUrl = url,
            releasePageUrl = uiPrefs.getString(KEY_UPD_PAGE, "") ?: "",
            releaseNotes = uiPrefs.getString(KEY_UPD_NOTES, "") ?: "",
        )
    }

    fun clearAvailableAppUpdate() {
        uiPrefs.edit()
            .remove(KEY_UPD_VERSION)
            .remove(KEY_UPD_ASSET)
            .remove(KEY_UPD_URL)
            .remove(KEY_UPD_PAGE)
            .remove(KEY_UPD_NOTES)
            .apply()
    }

    // --- Double-tap confirmation state ---

    fun setPendingConfirmation(action: String, durationMs: Long = 5_500L) {
        uiPrefs.edit()
            .putString(KEY_CONFIRM_ACTION, action)
            .putLong(KEY_CONFIRM_UNTIL, System.currentTimeMillis() + durationMs)
            .apply()
    }

    fun getActiveConfirmationAction(nowMs: Long = System.currentTimeMillis()): String? {
        val action = uiPrefs.getString(KEY_CONFIRM_ACTION, null) ?: return null
        val until = uiPrefs.getLong(KEY_CONFIRM_UNTIL, 0L)
        return if (until > nowMs) action else null
    }

    fun clearPendingConfirmation() {
        uiPrefs.edit()
            .remove(KEY_CONFIRM_ACTION)
            .remove(KEY_CONFIRM_UNTIL)
            .apply()
    }

    // --- Appearance / theme preferences ---

    var themeMode: AppThemeMode
        get() = AppThemeMode.fromWire(uiPrefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.wireValue))
        set(value) = uiPrefs.edit().putString(KEY_THEME_MODE, value.wireValue).apply()

    var widgetMatchesTheme: Boolean
        get() = uiPrefs.getBoolean(KEY_WIDGET_MATCH_THEME, true)
        set(value) = uiPrefs.edit().putBoolean(KEY_WIDGET_MATCH_THEME, value).apply()

    fun shouldUseLightWidget(context: Context): Boolean {
        if (!widgetMatchesTheme) return false
        return when (themeMode) {
            AppThemeMode.LIGHT -> true
            AppThemeMode.DARK -> false
            AppThemeMode.SYSTEM -> {
                val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightMask != Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    // --- Diagnostics log (last 20 entries) ---

    fun appendLog(entry: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val existing = getLogs().toMutableList()
        existing.add(0, "[$ts] $entry")
        val trimmed = existing.take(20).joinToString("\n")
        uiPrefs.edit().putString(KEY_ACTIVITY_LOG, trimmed).apply()
    }

    fun getLogs(): List<String> {
        val raw = uiPrefs.getString(KEY_ACTIVITY_LOG, "") ?: ""
        return if (raw.isBlank()) emptyList() else raw.split("\n")
    }

    fun clearLogs() {
        uiPrefs.edit().remove(KEY_ACTIVITY_LOG).apply()
    }

    companion object {
        private const val DEFAULT_CLIMATE_DURATION_MIN = 20

        private const val KEY_EMAIL = "email"
        private const val KEY_PASSWORD = "password"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_UUID = "uuid"
        private const val KEY_EXPIRES_AT = "expires_at"

        private const val KEY_SELECTED_VIN = "selected_vin"
        private const val KEY_SELECTED_BRAND = "selected_brand"
        private const val KEY_SELECTED_NAME = "selected_name"
        private const val KEY_CUSTOM_NAME_PREFIX = "custom_name_"
        private const val KEY_BRAND_STYLE_OVERRIDE = "brand_style_override"

        private const val KEY_CAP_LOCK = "cap_lock"
        private const val KEY_CAP_CLIMATE = "cap_climate"
        private const val KEY_CAP_HAZARD = "cap_hazard"
        private const val KEY_CAP_FRONT_DEFROST = "cap_front_defrost"
        private const val KEY_CAP_REAR_DEFOG = "cap_rear_defog"
        private const val KEY_CAP_STEERING = "cap_steering"
        private const val KEY_CAP_DRIVER_SEAT = "cap_driver_seat"
        private const val KEY_CAP_PASSENGER_SEAT = "cap_passenger_seat"
        private const val KEY_CAP_DRIVER_SEAT_VENT = "cap_driver_seat_vent"
        private const val KEY_CAP_PASSENGER_SEAT_VENT = "cap_passenger_seat_vent"

        private const val KEY_CLIMATE_TEMP = "climate_temp"
        private const val KEY_CLIMATE_FRONT_DEFROST = "climate_front_defrost"
        private const val KEY_CLIMATE_REAR_DEFOG = "climate_rear_defog"
        private const val KEY_CLIMATE_STEERING = "climate_steering"
        private const val KEY_DRIVER_SEAT = "driver_seat_heater"
        private const val KEY_PASSENGER_SEAT = "passenger_seat_heater"

        private const val KEY_CONFIRM_UNLOCK = "confirm_unlock"
        private const val KEY_CONFIRM_CLIMATE = "confirm_climate"

        private const val KEY_STATUS_MESSAGE = "status_message"
        private const val KEY_STATUS_TIME = "status_time"
        private const val KEY_BUSY_ACTION = "busy_action"
        private const val KEY_LOCKED_STATE = "locked_state"
        private const val KEY_CLIMATE_STATE = "climate_state"
        private const val KEY_CLIMATE_STARTED_AT = "climate_started_at"
        private const val KEY_CLIMATE_DURATION_MIN = "climate_duration_min"

        private const val KEY_CLIENT_VERSION_OVERRIDE = "client_version_override"
        private const val KEY_UPSTREAM_CLIENT_VERSION = "upstream_client_version"
        private const val KEY_LAST_UPDATE_CHECK = "last_update_check"
        private const val KEY_LAST_NOTIFIED_APP_VER = "last_notified_app_ver"
        private const val KEY_LAST_NOTIFIED_UPSTREAM_VER = "last_notified_upstream_ver"
        private const val KEY_ASKED_NOTIF_PERM = "asked_notif_perm"
        private const val KEY_UPD_VERSION = "upd_version"
        private const val KEY_UPD_ASSET = "upd_asset"
        private const val KEY_UPD_URL = "upd_url"
        private const val KEY_UPD_PAGE = "upd_page"
        private const val KEY_UPD_NOTES = "upd_notes"

        private const val KEY_CONFIRM_ACTION = "confirm_action"
        private const val KEY_CONFIRM_UNTIL = "confirm_until"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_WIDGET_MATCH_THEME = "widget_match_theme"
        private const val KEY_ACTIVITY_LOG = "activity_log"
    }
}
