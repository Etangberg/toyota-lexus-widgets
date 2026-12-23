package se.toyotalexuswidget.api

object VehicleConstants {
    // Since 2026-12-16, Toyota/Lexus EU API gateway requires x-osname and rejects older app versions.
    // CLIENT_VERSION is also used as the HMAC-SHA256 key for x-client-ref.
    const val CLIENT_VERSION = "2.26.1"
    const val CLIENT_OS_NAME = "Android"
    const val API_KEY = "tTZipv6liF74PwMfk9Ed68AQ0bISswwf3iHQdqcF"
    const val CHANNEL = "ONEAPP"
    const val REGION_EU = "EU"
    const val USER_AGENT = "okhttp/4.10.0"

    const val DEFAULT_API_BASE_URL = "https://ctpa-oneapi.tceu-ctp-prd.toyotaconnectedeurope.io"
    const val DEFAULT_AUTH_BASE_URL = "https://b2c-login.toyota-europe.com"

    // Shared Toyota / Lexus Connected Europe OAuth realm (tme)
    const val OAUTH_CLIENT_ID = "oneapp"
    const val OAUTH_REDIRECT_URI = "com.toyota.oneapp:/oauth2Callback"
    const val OAUTH_BASIC_AUTH = "basic b25lYXBwOm9uZWFwcA=="

    const val AUTHENTICATE_PATH =
        "/json/realms/root/realms/tme/authenticate?authIndexType=service&authIndexValue=oneapp"
    const val AUTHORIZE_PATH =
        "/oauth2/realms/root/realms/tme/authorize" +
            "?client_id=oneapp" +
            "&scope=openid+profile+write" +
            "&response_type=code" +
            "&redirect_uri=com.toyota.oneapp:/oauth2Callback" +
            "&code_challenge=plain" +
            "&code_challenge_method=plain"
    const val ACCESS_TOKEN_PATH = "/oauth2/realms/root/realms/tme/access_token"

    // Endpoints (2026 Toyota/Lexus Connected Europe)
    const val ENDPOINT_VEHICLES = "/v2/vehicle/guid"
    const val ENDPOINT_VEHICLE_STATUS = "/v1/vehicle/status"
    const val ENDPOINT_REFRESH_STATUS = "/v1/remote/status"
    const val ENDPOINT_CLIMATE_STATUS = "/v1/vehicle/climate-status"
    const val ENDPOINT_REFRESH_CLIMATE_STATUS = "/v1/remote/refresh-climate-status"
    const val ENDPOINT_CLIMATE_CONTROL = "/v2/remote/climate-control"
    const val ENDPOINT_REMOTE_COMMAND = "/v1/global/remote/command"

    // GitHub Releases self-update & upstream pytoyoda API watcher
    const val GITHUB_OWNER = "Etangberg"
    const val GITHUB_REPO = "toyota-lexus-widgets"
    const val RELEASE_ASSET_PREFIX = "ToyotaLexusWidget-"
}

enum class VehicleBrand(val code: String, val displayLabel: String) {
    LEXUS("L", "Lexus"),
    TOYOTA("T", "Toyota"),
    ;

    companion object {
        private val LEXUS_WMI_PREFIXES = setOf("JTJ", "JTH", "2T2", "58A", "JT6", "JT8")

        fun fromCode(code: String?): VehicleBrand? = when (code?.trim()?.uppercase()) {
            "L", "LEXUS" -> LEXUS
            "T", "TOYOTA" -> TOYOTA
            else -> null
        }

        fun detect(
            vin: String,
            apiBrand: String? = null,
            modelName: String? = null,
            queriedBrand: VehicleBrand? = null,
        ): VehicleBrand {
            fromCode(apiBrand)?.let { return it }
            val vinUpper = vin.trim().uppercase()
            if (vinUpper.length >= 3 && vinUpper.substring(0, 3) in LEXUS_WMI_PREFIXES) {
                return LEXUS
            }
            val modelUpper = modelName?.trim()?.uppercase().orEmpty()
            if (modelUpper.contains("LEXUS")) return LEXUS
            if (modelUpper.contains("TOYOTA")) return TOYOTA
            return queriedBrand ?: TOYOTA
        }
    }
}

enum class RemoteCommandType(val wireValue: String) {
    DOOR_LOCK("door-lock"),
    DOOR_UNLOCK("door-unlock"),
    HAZARD_ON("hazard-on"),
    HAZARD_OFF("hazard-off"),
}

enum class SeatMode(val wireValue: String?) {
    OFF(null),
    HEATER("heater"),
    VENTILATION("ventilation"),
    ;

    companion object {
        fun fromWire(value: String?): SeatMode = when (value?.trim()?.lowercase()) {
            "heater", "low", "medium", "high" -> HEATER
            "ventilation" -> VENTILATION
            else -> OFF
        }
    }
}
