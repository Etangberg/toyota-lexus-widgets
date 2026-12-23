import CryptoKit
import Foundation
import WidgetKit

public protocol VehicleTokenStore: AnyObject, Sendable {
    func getTokenBundle() -> TokenBundle?
    func saveTokenBundle(_ bundle: TokenBundle)
    func getEmail() -> String
    func getPassword() -> String
    func getClientVersion() -> String
    func getActiveBrand() -> VehicleBrand
}

private struct SecureVaultPayload: Codable {
    var email: String = ""
    var password: String = ""
    var tokenBundle: TokenBundle? = nil
}

public final class SharedStore: VehicleTokenStore, @unchecked Sendable {

    public static let shared = SharedStore()

    public let appGroupID: String
    private let defaults: UserDefaults
    private let lock = NSLock()

    public init() {
        let resolvedGroup: String = {
            if let groups = Bundle.main.object(forInfoDictionaryKey: "ALTAppGroups") as? [String],
               let first = groups.first(where: { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }) {
                return first
            }
            return VehicleConstants.defaultAppGroupID
        }()
        self.appGroupID = resolvedGroup
        self.defaults = UserDefaults(suiteName: resolvedGroup) ?? .standard
    }

    // MARK: - Encrypted Vault in Shared App Group Container

    private var containerURL: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: appGroupID)
    }

    private func loadOrCreateVaultKey() -> SymmetricKey {
        if let existingB64 = defaults.string(forKey: Keys.vaultKey),
           let keyData = Data(base64Encoded: existingB64),
           keyData.count == 32 {
            return SymmetricKey(data: keyData)
        }
        let newKey = SymmetricKey(size: .bits256)
        let raw = newKey.withUnsafeBytes { Data($0) }
        defaults.set(raw.base64EncodedString(), forKey: Keys.vaultKey)
        return newKey
    }

    private func readVault() -> SecureVaultPayload {
        lock.lock()
        defer { lock.unlock() }

        let key = loadOrCreateVaultKey()
        let encryptedData: Data?
        if let dir = containerURL {
            let fileURL = dir.appendingPathComponent("vehicle_vault.bin")
            encryptedData = try? Data(contentsOf: fileURL)
        } else {
            encryptedData = defaults.data(forKey: Keys.vaultFallbackData)
        }

        guard let blob = encryptedData,
              let plain = try? VehicleCrypto.open(blob, key: key),
              let payload = try? JSONDecoder().decode(SecureVaultPayload.self, from: plain)
        else {
            return SecureVaultPayload()
        }
        return payload
    }

    private func writeVault(_ payload: SecureVaultPayload) {
        lock.lock()
        defer { lock.unlock() }

        let key = loadOrCreateVaultKey()
        guard let plain = try? JSONEncoder().encode(payload),
              let sealed = try? VehicleCrypto.seal(plain, key: key)
        else {
            return
        }

        if let dir = containerURL {
            let fileURL = dir.appendingPathComponent("vehicle_vault.bin")
            try? sealed.write(to: fileURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        } else {
            defaults.set(sealed, forKey: Keys.vaultFallbackData)
        }
    }

    // MARK: - VehicleTokenStore

    public func getTokenBundle() -> TokenBundle? {
        readVault().tokenBundle
    }

    public func saveTokenBundle(_ bundle: TokenBundle) {
        var vault = readVault()
        vault.tokenBundle = bundle
        writeVault(vault)
    }

    public func getEmail() -> String {
        readVault().email
    }

    public func getPassword() -> String {
        readVault().password
    }

    public func saveCredentials(email: String, password: String) {
        var vault = readVault()
        vault.email = email.trimmingCharacters(in: .whitespacesAndNewlines)
        vault.password = password
        writeVault(vault)
    }

    public func getClientVersion() -> String {
        let override = clientVersionOverride
        return Self.isValidSemver(override) ? override : VehicleConstants.clientVersion
    }

    public func getActiveBrand() -> VehicleBrand {
        selectedVehicleBrand
    }

    public var isSignedIn: Bool {
        let vault = readVault()
        return !vault.email.isEmpty && (vault.tokenBundle != nil || !vault.password.isEmpty)
    }

    public func signOut() {
        writeVault(SecureVaultPayload())
        defaults.removeObject(forKey: Keys.selectedVin)
        defaults.removeObject(forKey: Keys.selectedName)
        defaults.removeObject(forKey: Keys.savedVehicles)
        defaults.removeObject(forKey: Keys.lockedState)
        defaults.removeObject(forKey: Keys.climateState)
        defaults.removeObject(forKey: Keys.climateStartedAt)
        defaults.removeObject(forKey: Keys.statusMessage)
        defaults.removeObject(forKey: Keys.busyAction)
        defaults.removeObject(forKey: Keys.confirmAction)
        defaults.removeObject(forKey: Keys.confirmUntil)
        reloadWidgets()
    }

    // MARK: - Vehicle & Automatic Brand Detection

    public var selectedVin: String {
        get { defaults.string(forKey: Keys.selectedVin) ?? "" }
        set { defaults.set(newValue, forKey: Keys.selectedVin) }
    }

    public var selectedVehicleBrand: VehicleBrand {
        get { VehicleBrand.fromCode(defaults.string(forKey: Keys.selectedBrand)) ?? .lexus }
        set { defaults.set(newValue.code, forKey: Keys.selectedBrand) }
    }

    public var brandStyleOverride: BrandStyleOverride {
        get { BrandStyleOverride(rawValue: defaults.string(forKey: Keys.brandStyleOverride) ?? "auto") ?? .auto }
        set {
            defaults.set(newValue.rawValue, forKey: Keys.brandStyleOverride)
            reloadWidgets()
        }
    }

    public var effectiveVisualBrand: VehicleBrand {
        switch brandStyleOverride {
        case .lexus: return .lexus
        case .toyota: return .toyota
        case .auto: return selectedVehicleBrand
        }
    }

    public var selectedVehicleName: String {
        get { defaults.string(forKey: Keys.selectedName) ?? effectiveVisualBrand.displayLabel }
        set { defaults.set(newValue, forKey: Keys.selectedName) }
    }

    public func getCustomVehicleName(vin: String? = nil) -> String {
        let target = vin ?? selectedVin
        guard !target.isEmpty else { return "" }
        return (defaults.string(forKey: "\(Keys.customNamePrefix)\(target)") ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    public func setCustomVehicleName(_ name: String, vin: String? = nil) {
        let target = vin ?? selectedVin
        guard !target.isEmpty else { return }
        let cleaned = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let key = "\(Keys.customNamePrefix)\(target)"
        if cleaned.isEmpty {
            defaults.removeObject(forKey: key)
        } else {
            defaults.set(cleaned, forKey: key)
        }
        reloadWidgets()
    }

    public var effectiveVehicleName: String {
        let vin = selectedVin
        let custom = getCustomVehicleName(vin: vin)
        if !custom.isEmpty { return custom }
        let apiName = selectedVehicleName.trimmingCharacters(in: .whitespacesAndNewlines)
        if !apiName.isEmpty && apiName.lowercased() != "null" && (vin.isEmpty || apiName.caseInsensitiveCompare(vin) != .orderedSame) {
            return apiName
        }
        let label = selectedVehicleBrand.displayLabel
        return vin.isEmpty ? label : "\(label) (\(vin.suffix(6)))"
    }

    public var savedVehicles: [VehicleSummary] {
        get {
            guard let data = defaults.data(forKey: Keys.savedVehicles),
                  let list = try? JSONDecoder().decode([VehicleSummary].self, from: data)
            else { return [] }
            return list
        }
        set {
            if let data = try? JSONEncoder().encode(newValue) {
                defaults.set(data, forKey: Keys.savedVehicles)
            }
        }
    }

    public var selectedVehicleCapabilities: VehicleCapabilities {
        get {
            guard let data = defaults.data(forKey: Keys.selectedCapabilities),
                  let caps = try? JSONDecoder().decode(VehicleCapabilities.self, from: data)
            else { return VehicleCapabilities() }
            return caps
        }
        set {
            if let data = try? JSONEncoder().encode(newValue) {
                defaults.set(data, forKey: Keys.selectedCapabilities)
            }
        }
    }

    public func saveSelectedVehicle(_ vehicle: VehicleSummary) {
        selectedVin = vehicle.vin
        selectedVehicleBrand = vehicle.brand
        selectedVehicleName = vehicle.displayName
        selectedVehicleCapabilities = vehicle.capabilities
        reloadWidgets()
    }

    // MARK: - Climate Options

    public var climateTempC: Double {
        get {
            let v = defaults.double(forKey: Keys.climateTemp)
            return v >= 16.0 && v <= 28.0 ? v : 21.0
        }
        set {
            defaults.set(newValue, forKey: Keys.climateTemp)
            reloadWidgets()
        }
    }

    public var climateFrontDefrost: Bool {
        get { defaults.bool(forKey: Keys.climateFrontDefrost) }
        set { defaults.set(newValue, forKey: Keys.climateFrontDefrost) }
    }

    public var climateRearDefog: Bool {
        get { defaults.bool(forKey: Keys.climateRearDefog) }
        set { defaults.set(newValue, forKey: Keys.climateRearDefog) }
    }

    public var climateSteeringHeater: Bool {
        get { defaults.bool(forKey: Keys.climateSteeringHeater) }
        set { defaults.set(newValue, forKey: Keys.climateSteeringHeater) }
    }

    public var driverSeatMode: SeatMode {
        get { SeatMode(rawValue: defaults.string(forKey: Keys.driverSeatMode) ?? "off") ?? .off }
        set { defaults.set(newValue.rawValue, forKey: Keys.driverSeatMode) }
    }

    public var passengerSeatMode: SeatMode {
        get { SeatMode(rawValue: defaults.string(forKey: Keys.passengerSeatMode) ?? "off") ?? .off }
        set { defaults.set(newValue.rawValue, forKey: Keys.passengerSeatMode) }
    }

    public func getClimateStartOptions() -> ClimateStartOptions {
        let sendSeats = selectedVehicleBrand == .lexus || selectedVehicleCapabilities.hasSeatControls
        return ClimateStartOptions(
            temperatureC: climateTempC,
            frontDefroster: climateFrontDefrost,
            rearDefogger: climateRearDefog,
            steeringHeater: climateSteeringHeater,
            driverSeatMode: sendSeats ? driverSeatMode : .off,
            passengerSeatMode: sendSeats ? passengerSeatMode : .off,
            saveSettings: false
        )
    }

    // MARK: - Safety & Appearance

    public var confirmUnlock: Bool {
        get { defaults.object(forKey: Keys.confirmUnlock) as? Bool ?? true }
        set { defaults.set(newValue, forKey: Keys.confirmUnlock) }
    }

    public var confirmClimate: Bool {
        get { defaults.bool(forKey: Keys.confirmClimate) }
        set { defaults.set(newValue, forKey: Keys.confirmClimate) }
    }

    public var themeMode: AppThemeMode {
        get { AppThemeMode(rawValue: defaults.string(forKey: Keys.themeMode) ?? "system") ?? .system }
        set {
            defaults.set(newValue.rawValue, forKey: Keys.themeMode)
            reloadWidgets()
        }
    }

    public var widgetMatchesTheme: Bool {
        get { defaults.object(forKey: Keys.widgetMatchesTheme) as? Bool ?? true }
        set {
            defaults.set(newValue, forKey: Keys.widgetMatchesTheme)
            reloadWidgets()
        }
    }

    // MARK: - Live Vehicle State

    public var lockedState: Bool? {
        get {
            guard defaults.object(forKey: Keys.lockedState) != nil else { return nil }
            return defaults.bool(forKey: Keys.lockedState)
        }
        set {
            if let val = newValue {
                defaults.set(val, forKey: Keys.lockedState)
            } else {
                defaults.removeObject(forKey: Keys.lockedState)
            }
        }
    }

    public var climateState: String? {
        get { defaults.string(forKey: Keys.climateState) }
        set { defaults.set(newValue, forKey: Keys.climateState) }
    }

    public var climateStartedAt: TimeInterval {
        get { defaults.double(forKey: Keys.climateStartedAt) }
        set { defaults.set(newValue, forKey: Keys.climateStartedAt) }
    }

    public var climateDurationMin: Int {
        get {
            let v = defaults.integer(forKey: Keys.climateDurationMin)
            return v > 0 ? v : 20
        }
        set { defaults.set(newValue, forKey: Keys.climateDurationMin) }
    }

    public var lastStatusMessage: String {
        get { defaults.string(forKey: Keys.statusMessage) ?? "" }
        set {
            defaults.set(newValue, forKey: Keys.statusMessage)
            defaults.set(Date().timeIntervalSince1970, forKey: Keys.statusTime)
        }
    }

    public var lastStatusTime: Date? {
        let ts = defaults.double(forKey: Keys.statusTime)
        return ts > 0 ? Date(timeIntervalSince1970: ts) : nil
    }

    public var busyAction: String? {
        get { defaults.string(forKey: Keys.busyAction) }
        set {
            defaults.set(newValue, forKey: Keys.busyAction)
            reloadWidgets()
        }
    }

    public func markClimateStarted(durationMin: Int? = nil) {
        climateState = "running"
        climateStartedAt = Date().timeIntervalSince1970
        if let d = durationMin, d > 0 {
            climateDurationMin = d
        }
        reloadWidgets()
    }

    public func markClimateStopped() {
        climateState = "stopped"
        climateStartedAt = 0
        reloadWidgets()
    }

    public func isClimateRunning(now: Date = Date()) -> Bool {
        guard let st = climateState?.lowercased(), st == "running" || st == "starting" else {
            return false
        }
        if climateStartedAt > 0 {
            let maxRunSeconds = Double(min(max(climateDurationMin, 5), 30) + 1) * 60.0
            if now.timeIntervalSince1970 - climateStartedAt > maxRunSeconds {
                markClimateStopped()
                return false
            }
        }
        return true
    }

    public func saveLiveStatus(_ status: VehicleLiveStatus) {
        if let locked = status.locked {
            lockedState = locked
        }
        if let dur = status.climateDurationMinutes, dur > 0 {
            climateDurationMin = dur
        }
        if let cs = status.climateStatus {
            let lower = cs.lowercased()
            if lower == "stopped" || lower == "stopping" {
                climateState = "stopped"
                climateStartedAt = 0
            } else if lower == "running" || lower == "starting" {
                climateState = cs
                if climateStartedAt == 0 {
                    climateStartedAt = status.lastUpdated.timeIntervalSince1970
                }
            } else {
                climateState = cs
            }
        }
        defaults.set(status.lastUpdated.timeIntervalSince1970, forKey: Keys.statusTime)
        reloadWidgets()
    }

    // MARK: - Double-tap Confirmation Window

    public func setPendingConfirmation(_ action: String, durationSeconds: TimeInterval = 6.0) {
        defaults.set(action, forKey: Keys.confirmAction)
        defaults.set(Date().timeIntervalSince1970 + durationSeconds, forKey: Keys.confirmUntil)
        reloadWidgets()
    }

    public func activeConfirmationAction(now: Date = Date()) -> String? {
        guard let action = defaults.string(forKey: Keys.confirmAction),
              defaults.double(forKey: Keys.confirmUntil) > now.timeIntervalSince1970
        else { return nil }
        return action
    }

    public func clearPendingConfirmation() {
        defaults.removeObject(forKey: Keys.confirmAction)
        defaults.removeObject(forKey: Keys.confirmUntil)
        reloadWidgets()
    }

    // MARK: - API Version Override

    public var clientVersionOverride: String {
        get { defaults.string(forKey: Keys.clientVersionOverride) ?? "" }
        set {
            let cleaned = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
            if Self.isValidSemver(cleaned) {
                defaults.set(cleaned, forKey: Keys.clientVersionOverride)
            } else {
                defaults.removeObject(forKey: Keys.clientVersionOverride)
            }
        }
    }

    public var upstreamClientVersion: String {
        get { defaults.string(forKey: Keys.upstreamClientVersion) ?? "" }
        set { defaults.set(newValue.trimmingCharacters(in: .whitespacesAndNewlines), forKey: Keys.upstreamClientVersion) }
    }

    public static func isValidSemver(_ value: String) -> Bool {
        value.range(of: #"^\d+\.\d+\.\d+$"#, options: .regularExpression) != nil
    }

    // MARK: - Activity Log

    public func appendLog(_ message: String) {
        let formatter = DateFormatter()
        formatter.dateFormat = "HH:mm:ss"
        let line = "[\(formatter.string(from: Date()))] \(message)"
        var current = getLogs()
        current.insert(line, at: 0)
        defaults.set(Array(current.prefix(25)), forKey: Keys.activityLog)
    }

    public func getLogs() -> [String] {
        defaults.stringArray(forKey: Keys.activityLog) ?? []
    }

    public func clearLogs() {
        defaults.removeObject(forKey: Keys.activityLog)
    }

    public func reloadWidgets() {
        WidgetCenter.shared.reloadAllTimelines()
    }

    private enum Keys {
        static let vaultKey = "vault_aes_key_b64"
        static let vaultFallbackData = "vault_fallback_blob"
        static let selectedVin = "selected_vin"
        static let selectedBrand = "selected_brand"
        static let selectedName = "selected_name"
        static let selectedCapabilities = "selected_capabilities"
        static let savedVehicles = "saved_vehicles"
        static let customNamePrefix = "custom_name_"
        static let brandStyleOverride = "brand_style_override"
        static let climateTemp = "climate_temp"
        static let climateFrontDefrost = "climate_front_defrost"
        static let climateRearDefog = "climate_rear_defog"
        static let climateSteeringHeater = "climate_steering_heater"
        static let driverSeatMode = "driver_seat_mode"
        static let passengerSeatMode = "passenger_seat_mode"
        static let confirmUnlock = "confirm_unlock"
        static let confirmClimate = "confirm_climate"
        static let themeMode = "theme_mode"
        static let widgetMatchesTheme = "widget_matches_theme"
        static let lockedState = "locked_state"
        static let climateState = "climate_state"
        static let climateStartedAt = "climate_started_at"
        static let climateDurationMin = "climate_duration_min"
        static let statusMessage = "status_message"
        static let statusTime = "status_time"
        static let busyAction = "busy_action"
        static let confirmAction = "confirm_action"
        static let confirmUntil = "confirm_until"
        static let clientVersionOverride = "client_version_override"
        static let upstreamClientVersion = "upstream_client_version"
        static let activityLog = "activity_log"
    }
}
