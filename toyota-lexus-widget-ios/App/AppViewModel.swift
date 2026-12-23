import Foundation
import SwiftUI
import UIKit

@MainActor
public final class AppViewModel: ObservableObject {

    public let store: SharedStore
    public let api: VehicleApiClient

    @Published public var selectedTab: AppTab = .vehicle
    @Published public var isSignedIn: Bool = false
    @Published public var email: String = ""
    @Published public var password: String = ""

    @Published public var vehicles: [VehicleSummary] = []
    @Published public var selectedVin: String = ""
    @Published public var selectedBrand: VehicleBrand = .lexus
    @Published public var customVehicleName: String = ""

    @Published public var climateTempC: Double = 21.0
    @Published public var frontDefrost: Bool = false
    @Published public var rearDefog: Bool = false
    @Published public var steeringHeater: Bool = false
    @Published public var driverSeatMode: SeatMode = .off
    @Published public var passengerSeatMode: SeatMode = .off

    @Published public var confirmUnlock: Bool = true
    @Published public var confirmClimate: Bool = false

    @Published public var themeMode: AppThemeMode = .system
    @Published public var brandStyleOverride: BrandStyleOverride = .auto
    @Published public var widgetMatchesTheme: Bool = true

    @Published public var isBusy: Bool = false
    @Published public var statusBanner: String = ""
    @Published public var logs: [String] = []
    @Published public var activeClientVersion: String = VehicleConstants.clientVersion
    @Published public var upstreamClientVersion: String = ""

    public enum AppTab: Hashable {
        case vehicle
        case widgets
        case remote
        case account
    }

    public init(store: SharedStore = .shared) {
        self.store = store
        self.api = VehicleApiClient(tokenStore: store)
        reloadFromStore()
        self.selectedTab = isSignedIn ? .vehicle : .account
    }

    public var effectiveBrand: VehicleBrand {
        switch brandStyleOverride {
        case .lexus: return .lexus
        case .toyota: return .toyota
        case .auto: return selectedBrand
        }
    }

    public var effectiveVehicleName: String {
        store.effectiveVehicleName
    }

    public var activeVehicle: VehicleSummary? {
        vehicles.first { $0.vin == selectedVin }
    }

    public var showSeatClimateSection: Bool {
        selectedBrand == .lexus || (activeVehicle?.capabilities.hasSeatControls ?? store.selectedVehicleCapabilities.hasSeatControls)
    }

    public var preferredColorScheme: ColorScheme? {
        switch themeMode {
        case .system: return nil
        case .dark: return .dark
        case .light: return .light
        }
    }

    public func reloadFromStore() {
        isSignedIn = store.isSignedIn
        email = store.getEmail()
        vehicles = store.savedVehicles
        selectedVin = store.selectedVin
        selectedBrand = store.selectedVehicleBrand
        customVehicleName = store.getCustomVehicleName()

        climateTempC = store.climateTempC
        frontDefrost = store.climateFrontDefrost
        rearDefog = store.climateRearDefog
        steeringHeater = store.climateSteeringHeater
        driverSeatMode = store.driverSeatMode
        passengerSeatMode = store.passengerSeatMode

        confirmUnlock = store.confirmUnlock
        confirmClimate = store.confirmClimate

        themeMode = store.themeMode
        brandStyleOverride = store.brandStyleOverride
        widgetMatchesTheme = store.widgetMatchesTheme

        activeClientVersion = store.getClientVersion()
        upstreamClientVersion = store.upstreamClientVersion
        logs = store.getLogs()

        if statusBanner.isEmpty {
            statusBanner = isSignedIn
                ? String(format: String(localized: "status_connected"), store.effectiveVehicleName)
                : String(localized: "banner_initial")
        }
    }

    public func onLaunch() async {
        if isSignedIn {
            await loadVehicles(silent: true, switchToVehicleTab: false)
        }
    }

    public func signIn() async {
        let trimmedEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedEmail.isEmpty, !password.isEmpty else {
            statusBanner = String(localized: "toast_enter_credentials")
            return
        }
        isBusy = true
        statusBanner = String(localized: "status_signing_in")
        do {
            store.saveCredentials(email: trimmedEmail, password: password)
            _ = try await api.login(email: trimmedEmail, password: password)
            store.appendLog("Signed in as \(trimmedEmail) (Toyota/Lexus EU)")
            isSignedIn = true
            await loadVehicles(silent: false, switchToVehicleTab: true)
        } catch {
            let msg = error.localizedDescription
            store.appendLog("Sign-in error: \(msg)")
            statusBanner = msg
            isBusy = false
            logs = store.getLogs()
        }
    }

    public func signOut() {
        store.signOut()
        password = ""
        vehicles = []
        selectedVin = ""
        customVehicleName = ""
        isSignedIn = false
        statusBanner = String(localized: "banner_initial")
        store.appendLog("Signed out")
        logs = store.getLogs()
    }

    public func loadVehicles(silent: Bool, switchToVehicleTab: Bool) async {
        if !silent {
            isBusy = true
            statusBanner = String(localized: "status_loading_vehicles")
        }
        do {
            let fetched = try await api.getVehicles()
            vehicles = fetched
            store.savedVehicles = fetched

            guard !fetched.isEmpty else {
                statusBanner = String(localized: "status_no_vehicles")
                isBusy = false
                logs = store.getLogs()
                return
            }

            let target = fetched.first { $0.vin == store.selectedVin } ?? fetched[0]
            selectVehicle(target)
            statusBanner = String(format: String(localized: "status_connected"), store.effectiveVehicleName)
            store.appendLog("Loaded \(fetched.count) vehicle(s); selected \(store.effectiveVehicleName) (\(target.brand.displayLabel))")
            if switchToVehicleTab {
                selectedTab = .vehicle
            }
        } catch {
            let msg = error.localizedDescription
            store.appendLog("Load vehicles error: \(msg)")
            if !silent {
                statusBanner = msg
            }
        }
        isBusy = false
        logs = store.getLogs()
    }

    public func selectVehicle(_ vehicle: VehicleSummary) {
        store.saveSelectedVehicle(vehicle)
        selectedVin = vehicle.vin
        selectedBrand = vehicle.brand
        customVehicleName = store.getCustomVehicleName(vin: vehicle.vin)
        syncAlternateAppIconIfSupported()
    }

    public func saveCustomName() {
        guard !selectedVin.isEmpty else { return }
        store.setCustomVehicleName(customVehicleName, vin: selectedVin)
        let effective = store.effectiveVehicleName
        let msg = customVehicleName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? String(format: String(localized: "toast_vehicle_name_reset"), effective)
            : String(format: String(localized: "toast_vehicle_name_saved"), effective)
        statusBanner = msg
        store.appendLog(msg)
        logs = store.getLogs()
    }

    public func updateThemeMode(_ mode: AppThemeMode) {
        themeMode = mode
        store.themeMode = mode
    }

    public func toggleQuickTheme(currentlyDark: Bool) {
        updateThemeMode(currentlyDark ? .light : .dark)
    }

    public func updateBrandStyleOverride(_ override: BrandStyleOverride) {
        brandStyleOverride = override
        store.brandStyleOverride = override
        syncAlternateAppIconIfSupported()
    }

    public func updateWidgetMatchesTheme(_ match: Bool) {
        widgetMatchesTheme = match
        store.widgetMatchesTheme = match
    }

    public func persistClimateSettings() {
        store.climateTempC = climateTempC
        store.climateFrontDefrost = frontDefrost
        store.climateRearDefog = rearDefog
        store.climateSteeringHeater = steeringHeater
        store.driverSeatMode = driverSeatMode
        store.passengerSeatMode = passengerSeatMode
    }

    public func persistSafetySettings() {
        store.confirmUnlock = confirmUnlock
        store.confirmClimate = confirmClimate
    }

    public func syncAlternateAppIconIfSupported() {
        guard UIApplication.shared.supportsAlternateIcons else { return }
        let desiredIcon: String? = isSignedIn || brandStyleOverride != .auto
            ? effectiveBrand.alternateIconName
            : nil
        if UIApplication.shared.alternateIconName != desiredIcon {
            UIApplication.shared.setAlternateIconName(desiredIcon) { _ in }
        }
    }

    // MARK: - Direct Remote Commands

    public func runRemoteAction(_ progressText: String, action: @escaping (String) async throws -> String) async {
        guard isSignedIn, !selectedVin.isEmpty else {
            statusBanner = String(localized: "toast_sign_in_first")
            return
        }
        isBusy = true
        statusBanner = progressText
        do {
            let msg = try await action(selectedVin)
            store.lastStatusMessage = msg
            store.appendLog(msg)
            statusBanner = msg
            store.reloadWidgets()
        } catch {
            let err = error.localizedDescription
            store.appendLog("Error: \(err)")
            statusBanner = err
        }
        isBusy = false
        logs = store.getLogs()
    }

    public func startClimate() async {
        persistClimateSettings()
        await runRemoteAction(String(localized: "status_starting_climate")) { [api, store] vin in
            let res = try await api.startClimate(vin: vin, options: store.getClimateStartOptions())
            if res.success { store.markClimateStarted() }
            return res.message
        }
    }

    public func stopClimate() async {
        await runRemoteAction(String(localized: "status_stopping_climate")) { [api, store] vin in
            let res = try await api.stopClimate(vin: vin)
            if res.success { store.markClimateStopped() }
            return res.message
        }
    }

    public func sendRemote(_ cmd: RemoteCommandType, progressKey: String) async {
        await runRemoteAction(String(localized: String.LocalizationValue(progressKey))) { [api, store] vin in
            let res = try await api.sendRemoteCommand(vin: vin, command: cmd)
            if res.success {
                if cmd == .doorLock { store.lockedState = true }
                if cmd == .doorUnlock { store.lockedState = false }
            }
            return res.message
        }
    }

    public func refreshLiveStatus() async {
        await runRemoteAction(String(localized: "status_refreshing")) { [api, store] vin in
            let live = try await api.fetchLiveStatus(vin: vin, wakeVehicle: true)
            store.saveLiveStatus(live)
            let lockStr: String
            switch live.locked {
            case true?: lockStr = String(localized: "state_locked")
            case false?: lockStr = String(localized: "state_unlocked")
            case nil: lockStr = "Lock: ?"
            }
            let acStr = live.climateStatus ?? "?"
            let tempStr = live.currentTempC.map { String(format: " (%.1f°C)", $0) } ?? ""
            return "\(lockStr) • AC: \(acStr)\(tempStr)"
        }
    }

    // MARK: - Upstream API Version Check

    public func checkUpstreamApiVersion() async {
        isBusy = true
        statusBanner = String(localized: "status_checking_api")
        if let ver = await api.fetchUpstreamClientVersion() {
            store.upstreamClientVersion = ver
            upstreamClientVersion = ver
            let msg = ver != activeClientVersion
                ? String(format: String(localized: "upstream_api_changed"), ver)
                : String(localized: "api_up_to_date")
            statusBanner = msg
            store.appendLog("API check: \(msg)")
        } else {
            statusBanner = "Could not reach pytoyoda"
        }
        isBusy = false
        logs = store.getLogs()
    }

    public func applyUpstreamApiVersion() {
        guard SharedStore.isValidSemver(upstreamClientVersion) else { return }
        store.clientVersionOverride = upstreamClientVersion
        activeClientVersion = store.getClientVersion()
        let msg = String(format: String(localized: "toast_api_version_applied"), activeClientVersion)
        statusBanner = msg
        store.appendLog(msg)
        logs = store.getLogs()
    }

    public func resetApiVersion() {
        store.clientVersionOverride = ""
        activeClientVersion = store.getClientVersion()
        let msg = String(format: String(localized: "toast_api_version_reset"), activeClientVersion)
        statusBanner = msg
        store.appendLog(msg)
        logs = store.getLogs()
    }

    public func clearLogs() {
        store.clearLogs()
        logs = []
    }
}
