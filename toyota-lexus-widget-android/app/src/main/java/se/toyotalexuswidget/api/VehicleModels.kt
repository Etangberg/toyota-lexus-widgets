package se.toyotalexuswidget.api

data class TokenBundle(
    val accessToken: String,
    val refreshToken: String,
    val uuid: String,
    val expiresAtEpochMs: Long,
) {
    fun isValid(nowMs: Long = System.currentTimeMillis()): Boolean =
        accessToken.isNotBlank() && uuid.isNotBlank() && expiresAtEpochMs > nowMs + 60_000L
}

data class VehicleCapabilities(
    val doorLockUnlock: Boolean,
    val climate: Boolean,
    val hazardLights: Boolean,
    val frontDefroster: Boolean,
    val rearDefogger: Boolean,
    val steeringHeater: Boolean,
    val driverSeatHeater: Boolean,
    val passengerSeatHeater: Boolean,
    val driverSeatVentilation: Boolean = false,
    val passengerSeatVentilation: Boolean = false,
) {
    val hasSeatControls: Boolean
        get() = driverSeatHeater || passengerSeatHeater || driverSeatVentilation || passengerSeatVentilation
}

data class VehicleSummary(
    val vin: String,
    val brand: VehicleBrand,
    val displayName: String,
    val modelYear: String?,
    val registrationNumber: String?,
    val capabilities: VehicleCapabilities,
)

data class ClimateStartOptions(
    val temperatureC: Double = 21.0,
    val frontDefroster: Boolean = false,
    val rearDefogger: Boolean = false,
    val steeringHeater: Boolean = false,
    val driverSeatMode: SeatMode = SeatMode.OFF,
    val passengerSeatMode: SeatMode = SeatMode.OFF,
    val saveSettings: Boolean = false,
)

data class VehicleLiveStatus(
    val locked: Boolean?,
    val climateStatus: String?,
    val currentTempC: Double?,
    val targetTempC: Double?,
    val climateDurationMinutes: Int? = null,
    val lastUpdatedEpochMs: Long = System.currentTimeMillis(),
)

data class CommandResult(
    val success: Boolean,
    val message: String,
    val returnCode: String? = null,
)

class VehicleAuthException(message: String, cause: Throwable? = null) : Exception(message, cause)

class VehicleApiException(
    message: String,
    val httpCode: Int = 0,
    cause: Throwable? = null,
) : Exception(message, cause)
