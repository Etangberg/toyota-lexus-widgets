import Foundation

public enum VehicleConstants {
    // Since 2026-12-16, Toyota/Lexus EU API gateway requires x-osname and validates app version.
    // clientVersion is also used as the HMAC-SHA256 key for x-client-ref.
    public static let clientVersion = "2.26.1"
    public static let clientOsName = "iOS"
    public static let apiKey = "tTZipv6liF74PwMfk9Ed68AQ0bISswwf3iHQdqcF"
    public static let channel = "ONEAPP"
    public static let regionEU = "EU"
    public static let userAgent = "ToyotaLexusWidget-iOS/1.0"

    public static let defaultApiBaseURL = "https://ctpa-oneapi.tceu-ctp-prd.toyotaconnectedeurope.io"
    public static let defaultAuthBaseURL = "https://b2c-login.toyota-europe.com"

    // Shared Toyota / Lexus Connected Europe OAuth realm (tme)
    public static let oauthClientID = "oneapp"
    public static let oauthRedirectURI = "com.toyota.oneapp:/oauth2Callback"
    public static let oauthBasicAuth = "basic b25lYXBwOm9uZWFwcA=="

    public static let authenticatePath =
        "/json/realms/root/realms/tme/authenticate?authIndexType=service&authIndexValue=oneapp"
    public static let authorizePath =
        "/oauth2/realms/root/realms/tme/authorize"
        + "?client_id=oneapp"
        + "&scope=openid+profile+write"
        + "&response_type=code"
        + "&redirect_uri=com.toyota.oneapp:/oauth2Callback"
        + "&code_challenge=plain"
        + "&code_challenge_method=plain"
    public static let accessTokenPath = "/oauth2/realms/root/realms/tme/access_token"

    // Endpoints (2026 Toyota/Lexus Connected Europe)
    public static let endpointVehicles = "/v2/vehicle/guid"
    public static let endpointVehicleStatus = "/v1/vehicle/status"
    public static let endpointRefreshStatus = "/v1/remote/status"
    public static let endpointClimateStatus = "/v1/vehicle/climate-status"
    public static let endpointRefreshClimateStatus = "/v1/remote/refresh-climate-status"
    public static let endpointClimateControl = "/v2/remote/climate-control"
    public static let endpointRemoteCommand = "/v1/global/remote/command"

    // App Group identifier (rewritten automatically by SideStore/AltStore via ALTAppGroups)
    public static let defaultAppGroupID = "group.se.toyotalexuswidget.shared"

    // Upstream API version watcher
    public static let pytoyodaConstURL =
        "https://raw.githubusercontent.com/pytoyoda/pytoyoda/main/pytoyoda/const.py"
}

public enum VehicleBrand: String, Codable, CaseIterable, Sendable {
    case lexus = "L"
    case toyota = "T"

    public var code: String { rawValue }

    public var displayLabel: String {
        switch self {
        case .lexus: return "Lexus"
        case .toyota: return "Toyota"
        }
    }

    public var wordmark: String {
        switch self {
        case .lexus: return "LEXUS"
        case .toyota: return "TOYOTA"
        }
    }

    public var subtitle: String {
        switch self {
        case .lexus: return "LINK WIDGET"
        case .toyota: return "MYTOYOTA WIDGET"
        }
    }

    public var alternateIconName: String {
        switch self {
        case .lexus: return "LexusIcon"
        case .toyota: return "ToyotaIcon"
        }
    }

    private static let lexusWMIPrefixes: Set<String> = ["JTJ", "JTH", "2T2", "58A", "JT6", "JT8"]

    public static func fromCode(_ code: String?) -> VehicleBrand? {
        switch code?.trimmingCharacters(in: .whitespacesAndNewlines).uppercased() {
        case "L", "LEXUS": return .lexus
        case "T", "TOYOTA": return .toyota
        default: return nil
        }
    }

    public static func detect(
        vin: String,
        apiBrand: String? = nil,
        modelName: String? = nil,
        queriedBrand: VehicleBrand? = nil
    ) -> VehicleBrand {
        if let explicit = fromCode(apiBrand) {
            return explicit
        }
        let upperVin = vin.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        if upperVin.count >= 3 {
            let prefix = String(upperVin.prefix(3))
            if lexusWMIPrefixes.contains(prefix) {
                return .lexus
            }
        }
        let upperModel = (modelName ?? "").uppercased()
        if upperModel.contains("LEXUS") { return .lexus }
        if upperModel.contains("TOYOTA") { return .toyota }
        return queriedBrand ?? .toyota
    }
}

public enum RemoteCommandType: String, Codable, Sendable {
    case doorLock = "door-lock"
    case doorUnlock = "door-unlock"
    case hazardOn = "hazard-on"
    case hazardOff = "hazard-off"
}

public enum SeatMode: String, Codable, CaseIterable, Identifiable, Sendable {
    case off = "off"
    case heater = "heater"
    case ventilation = "ventilation"

    public var id: String { rawValue }

    public var wireValue: String? {
        switch self {
        case .off: return nil
        case .heater: return "heater"
        case .ventilation: return "ventilation"
        }
    }

    public var localizedLabel: String {
        switch self {
        case .off: return String(localized: "seat_off")
        case .heater: return String(localized: "seat_heater")
        case .ventilation: return String(localized: "seat_ventilation")
        }
    }
}

public enum AppThemeMode: String, Codable, CaseIterable, Identifiable, Sendable {
    case system
    case dark
    case light

    public var id: String { rawValue }
}

public enum BrandStyleOverride: String, Codable, CaseIterable, Identifiable, Sendable {
    case auto
    case lexus
    case toyota

    public var id: String { rawValue }
}
