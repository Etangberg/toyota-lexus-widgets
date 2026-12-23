import AppIntents
import Foundation
import WidgetKit

// MARK: - Interactive Widget & Siri Shortcuts AppIntents (iOS 17+)

public struct ToggleClimateIntent: AppIntent {
    public static var title: LocalizedStringResource = "Toggle Vehicle Climate"
    public static var description = IntentDescription("Start or stop remote climate control on your Toyota or Lexus.")

    public init() {}

    public func perform() async throws -> some IntentResult & ProvidesDialog {
        let store = SharedStore.shared
        guard store.isSignedIn, !store.selectedVin.isEmpty else {
            return .result(dialog: "Öppna Toyota & Lexus Widget och logga in först.")
        }

        if store.confirmClimate && store.activeConfirmationAction() != "climate" {
            store.setPendingConfirmation("climate")
            store.lastStatusMessage = String(localized: "confirm_climate_hint")
            return .result(dialog: "Tryck på Klimat igen för att bekräfta.")
        }
        store.clearPendingConfirmation()

        let vin = store.selectedVin
        let api = VehicleApiClient(tokenStore: store)
        store.busyAction = "climate"
        defer { store.busyAction = nil }

        do {
            if store.isClimateRunning() {
                // Verify with the car first in case opening a door already turned climate off.
                let live = try await api.fetchClimateStatus(vin: vin, wakeClimate: true, wakeDelaySeconds: 2)
                store.saveLiveStatus(live)
                if !store.isClimateRunning() {
                    let msg = String(localized: "status_climate_already_off")
                    store.lastStatusMessage = msg
                    store.appendLog(msg)
                    return .result(dialog: IntentDialog(stringLiteral: msg))
                }
                let res = try await api.stopClimate(vin: vin)
                if res.success {
                    store.markClimateStopped()
                }
                store.lastStatusMessage = res.message
                store.appendLog(res.message)
                return .result(dialog: IntentDialog(stringLiteral: res.message))
            } else {
                let res = try await api.startClimate(vin: vin, options: store.getClimateStartOptions())
                if res.success {
                    store.markClimateStarted()
                }
                store.lastStatusMessage = res.message
                store.appendLog(res.message)
                return .result(dialog: IntentDialog(stringLiteral: res.message))
            }
        } catch {
            let err = error.localizedDescription
            store.lastStatusMessage = err
            store.appendLog("Climate error: \(err)")
            return .result(dialog: IntentDialog(stringLiteral: err))
        }
    }
}

public struct FlashHazardsIntent: AppIntent {
    public static var title: LocalizedStringResource = "Flash Hazard Lights"
    public static var description = IntentDescription("Flash your vehicle hazard lights for 60 seconds.")

    public init() {}

    public func perform() async throws -> some IntentResult & ProvidesDialog {
        let store = SharedStore.shared
        guard store.isSignedIn, !store.selectedVin.isEmpty else {
            return .result(dialog: "Öppna Toyota & Lexus Widget och logga in först.")
        }
        store.clearPendingConfirmation()
        store.busyAction = "hazard"
        defer { store.busyAction = nil }

        let api = VehicleApiClient(tokenStore: store)
        do {
            let res = try await api.sendRemoteCommand(vin: store.selectedVin, command: .hazardOn)
            store.lastStatusMessage = res.message
            store.appendLog(res.message)
            return .result(dialog: IntentDialog(stringLiteral: res.message))
        } catch {
            let err = error.localizedDescription
            store.lastStatusMessage = err
            store.appendLog("Hazard error: \(err)")
            return .result(dialog: IntentDialog(stringLiteral: err))
        }
    }
}

public struct LockDoorsIntent: AppIntent {
    public static var title: LocalizedStringResource = "Lock Vehicle Doors"
    public static var description = IntentDescription("Lock your Toyota or Lexus doors remotely.")

    public init() {}

    public func perform() async throws -> some IntentResult & ProvidesDialog {
        let store = SharedStore.shared
        guard store.isSignedIn, !store.selectedVin.isEmpty else {
            return .result(dialog: "Öppna Toyota & Lexus Widget och logga in först.")
        }
        store.clearPendingConfirmation()
        store.busyAction = "lock"
        defer { store.busyAction = nil }

        let api = VehicleApiClient(tokenStore: store)
        do {
            let res = try await api.sendRemoteCommand(vin: store.selectedVin, command: .doorLock)
            if res.success { store.lockedState = true }
            store.lastStatusMessage = res.message
            store.appendLog(res.message)
            return .result(dialog: IntentDialog(stringLiteral: res.message))
        } catch {
            let err = error.localizedDescription
            store.lastStatusMessage = err
            store.appendLog("Lock error: \(err)")
            return .result(dialog: IntentDialog(stringLiteral: err))
        }
    }
}

public struct UnlockDoorsIntent: AppIntent {
    public static var title: LocalizedStringResource = "Unlock Vehicle Doors"
    public static var description = IntentDescription("Unlock your Toyota or Lexus doors remotely.")

    public init() {}

    public func perform() async throws -> some IntentResult & ProvidesDialog {
        let store = SharedStore.shared
        guard store.isSignedIn, !store.selectedVin.isEmpty else {
            return .result(dialog: "Öppna Toyota & Lexus Widget och logga in först.")
        }
        if store.confirmUnlock && store.activeConfirmationAction() != "unlock" {
            store.setPendingConfirmation("unlock")
            store.lastStatusMessage = String(localized: "confirm_unlock_hint")
            return .result(dialog: "Tryck på Lås upp igen för att bekräfta.")
        }
        store.clearPendingConfirmation()
        store.busyAction = "unlock"
        defer { store.busyAction = nil }

        let api = VehicleApiClient(tokenStore: store)
        do {
            let res = try await api.sendRemoteCommand(vin: store.selectedVin, command: .doorUnlock)
            if res.success { store.lockedState = false }
            store.lastStatusMessage = res.message
            store.appendLog(res.message)
            return .result(dialog: IntentDialog(stringLiteral: res.message))
        } catch {
            let err = error.localizedDescription
            store.lastStatusMessage = err
            store.appendLog("Unlock error: \(err)")
            return .result(dialog: IntentDialog(stringLiteral: err))
        }
    }
}

public struct RefreshVehicleStatusIntent: AppIntent {
    public static var title: LocalizedStringResource = "Refresh Vehicle Status"
    public static var description = IntentDescription("Wake your vehicle and sync door lock & climate status.")

    public init() {}

    public func perform() async throws -> some IntentResult & ProvidesDialog {
        let store = SharedStore.shared
        guard store.isSignedIn, !store.selectedVin.isEmpty else {
            return .result(dialog: "Öppna Toyota & Lexus Widget och logga in först.")
        }
        store.clearPendingConfirmation()
        store.busyAction = "refresh"
        defer { store.busyAction = nil }

        let api = VehicleApiClient(tokenStore: store)
        do {
            let live = try await api.fetchLiveStatus(vin: store.selectedVin, wakeVehicle: true, wakeDelaySeconds: 2)
            store.saveLiveStatus(live)
            let msg = String(localized: "status_refreshed")
            store.lastStatusMessage = msg
            store.appendLog(msg)
            return .result(dialog: IntentDialog(stringLiteral: msg))
        } catch {
            let err = error.localizedDescription
            store.lastStatusMessage = err
            store.appendLog("Refresh error: \(err)")
            return .result(dialog: IntentDialog(stringLiteral: err))
        }
    }
}

public struct VehicleShortcutsProvider: AppShortcutsProvider {
    public static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: ToggleClimateIntent(),
            phrases: [
                "Starta klimat i \(.applicationName)",
                "Start car climate with \(.applicationName)",
            ],
            shortTitle: "Starta/stoppa klimat",
            systemImageName: "snowflake"
        )
        AppShortcut(
            intent: LockDoorsIntent(),
            phrases: [
                "Lås bilen med \(.applicationName)",
                "Lock car with \(.applicationName)",
            ],
            shortTitle: "Lås bilen",
            systemImageName: "lock.fill"
        )
        AppShortcut(
            intent: FlashHazardsIntent(),
            phrases: [
                "Blinka med bilen i \(.applicationName)",
                "Flash hazards with \(.applicationName)",
            ],
            shortTitle: "Varningsblinkers",
            systemImageName: "exclamationmark.triangle.fill"
        )
    }
}
