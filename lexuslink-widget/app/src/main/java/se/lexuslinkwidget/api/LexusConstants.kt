package se.lexuslinkwidget.api

object LexusConstants {
    // Since 2026-12-16, Toyota/Lexus's EU API gateway requires x-osname and rejects older app versions (e.g. 2.14.0).
    // CLIENT_VERSION is also used as the HMAC-SHA256 key for x-client-ref.
    const val CLIENT_VERSION = "2.26.1"
    const val CLIENT_OS_NAME = "Android"
    const val API_KEY = "tTZipv6liF74PwMfk9Ed68AQ0bISswwf3iHQdqcF"
    const val CHANNEL = "ONEAPP"
    const val BRAND_LEXUS = "L"
    const val REGION_EU = "EU"
    const val USER_AGENT = "okhttp/4.10.0"

    const val DEFAULT_API_BASE_URL = "https://ctpa-oneapi.tceu-ctp-prd.toyotaconnectedeurope.io"
    const val DEFAULT_AUTH_BASE_URL = "https://b2c-login.toyota-europe.com"

    // Lexus Link+ / MyToyota Europe shared OAuth realm (tme)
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

    // Endpoints (aligned with 2026 Toyota/Lexus Connected Services Europe migrations)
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
    const val RELEASE_ASSET_PREFIX = "LexusLinkWidget-"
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
        /**
         * Resolves stored preference values into valid V2 climate-control write modes.
         * Legacy level values ("low", "medium", "high") saved by earlier versions are
         * automatically migrated to HEATER because POST /v2/remote/climate-control
         * rejects levels with HTTP 400 (CTP-REMOTE-40005 / "Invalid seat options").
         */
        fun fromWire(value: String?): SeatMode = when (value?.trim()?.lowercase()) {
            "heater", "low", "medium", "high" -> HEATER
            "ventilation" -> VENTILATION
            else -> OFF
        }
    }
}
