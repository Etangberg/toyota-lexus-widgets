import Foundation

public struct TokenBundle: Codable, Equatable, Sendable {
    public let accessToken: String
    public let refreshToken: String
    public let uuid: String
    public let expiresAtEpochSeconds: TimeInterval

    public init(accessToken: String, refreshToken: String, uuid: String, expiresAtEpochSeconds: TimeInterval) {
        self.accessToken = accessToken
        self.refreshToken = refreshToken
        self.uuid = uuid
        self.expiresAtEpochSeconds = expiresAtEpochSeconds
    }

    public func isValid(now: Date = Date()) -> Bool {
        !accessToken.isEmpty && !uuid.isEmpty && expiresAtEpochSeconds > now.timeIntervalSince1970 + 60
    }
}

public struct VehicleCapabilities: Codable, Equatable, Sendable {
    public var doorLockUnlock: Bool = true
    public var climate: Bool = true
    public var hazardLights: Bool = true
    public var frontDefroster: Bool = false
    public var rearDefogger: Bool = false
    public var steeringHeater: Bool = false
    public var driverSeatHeater: Bool = false
    public var passengerSeatHeater: Bool = false
    public var driverSeatVentilation: Bool = false
    public var passengerSeatVentilation: Bool = false

    public var hasSeatControls: Bool {
        driverSeatHeater || passengerSeatHeater || driverSeatVentilation || passengerSeatVentilation
    }
}

public struct VehicleSummary: Codable, Equatable, Identifiable, Sendable {
    public var id: String { vin }
    public let vin: String
    public let brand: VehicleBrand
    public let displayName: String
    public let modelYear: String?
    public let registrationNumber: String?
    public let capabilities: VehicleCapabilities

    public init(
        vin: String,
        brand: VehicleBrand,
        displayName: String,
        modelYear: String?,
        registrationNumber: String?,
        capabilities: VehicleCapabilities
    ) {
        self.vin = vin
        self.brand = brand
        self.displayName = displayName
        self.modelYear = modelYear
        self.registrationNumber = registrationNumber
        self.capabilities = capabilities
    }
}

public struct ClimateStartOptions: Codable, Equatable, Sendable {
    public var temperatureC: Double = 21.0
    public var frontDefroster: Bool = false
    public var rearDefogger: Bool = false
    public var steeringHeater: Bool = false
    public var driverSeatMode: SeatMode = .off
    public var passengerSeatMode: SeatMode = .off
    public var saveSettings: Bool = false
}

public struct VehicleLiveStatus: Codable, Equatable, Sendable {
    public var locked: Bool?
    public var climateStatus: String?
    public var currentTempC: Double?
    public var targetTempC: Double?
    public var climateDurationMinutes: Int?
    public var lastUpdated: Date = Date()
}

public struct CommandResult: Equatable, Sendable {
    public let success: Bool
    public let message: String
    public let returnCode: String?
}

public enum VehicleApiError: LocalizedError, Sendable {
    case authenticationFailed(String)
    case apiError(code: Int, message: String)
    case networkError(String)
    case storageError(String)

    public var errorDescription: String? {
        switch self {
        case .authenticationFailed(let msg): return msg
        case .apiError(let code, let msg): return "API error (\(code)): \(msg)"
        case .networkError(let msg): return "Network error: \(msg)"
        case .storageError(let msg): return msg
        }
    }
}
