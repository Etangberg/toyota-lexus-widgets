import AppIntents
import SwiftUI
import WidgetKit

// MARK: - Shared Timeline Provider

struct VehicleWidgetEntry: TimelineEntry {
    let date: Date
    let isSignedIn: Bool
    let brand: VehicleBrand
    let vehicleName: String
    let climateRunning: Bool
    let climateTempC: Double
    let locked: Bool?
    let busyAction: String?
    let confirmAction: String?
    let statusMessage: String
}

struct VehicleTimelineProvider: TimelineProvider {
    func placeholder(in context: Context) -> VehicleWidgetEntry {
        VehicleWidgetEntry(
            date: Date(),
            isSignedIn: true,
            brand: .lexus,
            vehicleName: "NX 450h+",
            climateRunning: false,
            climateTempC: 21.0,
            locked: true,
            busyAction: nil,
            confirmAction: nil,
            statusMessage: ""
        )
    }

    func getSnapshot(in context: Context, completion: @escaping (VehicleWidgetEntry) -> Void) {
        completion(currentEntry())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<VehicleWidgetEntry>) -> Void) {
        let entry = currentEntry()
        // Re-check auto-expiry & status every 15 minutes
        let nextRefresh = Calendar.current.date(byAdding: .minute, value: 15, to: Date()) ?? Date().addingTimeInterval(900)
        completion(Timeline(entries: [entry], policy: .after(nextRefresh)))
    }

    private func currentEntry() -> VehicleWidgetEntry {
        let store = SharedStore.shared
        return VehicleWidgetEntry(
            date: Date(),
            isSignedIn: store.isSignedIn && !store.selectedVin.isEmpty,
            brand: store.effectiveVisualBrand,
            vehicleName: store.effectiveVehicleName,
            climateRunning: store.isClimateRunning(),
            climateTempC: store.climateTempC,
            locked: store.lockedState,
            busyAction: store.busyAction,
            confirmAction: store.activeConfirmationAction(),
            statusMessage: store.lastStatusMessage
        )
    }
}

// MARK: - 1. Small Climate Widget (systemSmall)

struct ClimateSmallWidgetView: View {
    let entry: VehicleWidgetEntry
    @Environment(\.colorScheme) private var systemScheme

    private var palette: BrandPalette {
        let isDark = BrandPalette.widgetIsDark(store: .shared, systemColorScheme: systemScheme)
        return BrandPalette.resolve(brand: entry.brand, isDark: isDark)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Image(palette.logoImageName)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 24, height: 16)
                Text(entry.isSignedIn ? entry.vehicleName : String(localized: "widget_setup_title"))
                    .font(palette.boldFont(size: 12))
                    .foregroundStyle(palette.textPrimary)
                    .lineLimit(1)
                Spacer(minLength: 0)
            }

            if entry.isSignedIn {
                Text(statusLine)
                    .font(palette.regularFont(size: 11))
                    .foregroundStyle(entry.climateRunning ? palette.widgetActiveAccent : palette.textSecondary)
                    .lineLimit(1)
            } else {
                Text("widget_tap_to_sign_in")
                    .font(palette.regularFont(size: 11))
                    .foregroundStyle(palette.textSecondary)
            }

            Spacer(minLength: 2)

            if entry.isSignedIn {
                Button(intent: ToggleClimateIntent()) {
                    VStack(spacing: 4) {
                        Image(systemName: entry.climateRunning ? "snowflake.circle.fill" : "snowflake")
                            .font(.system(size: 22, weight: .semibold))
                            .foregroundStyle(entry.climateRunning ? palette.widgetActiveAccent : palette.textPrimary)
                        Text(climateButtonTitle)
                            .font(palette.boldFont(size: 12))
                            .foregroundStyle(entry.climateRunning ? palette.widgetActiveAccent : palette.textPrimary)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .padding(.vertical, 8)
                    .background(
                        entry.climateRunning ? palette.widgetActiveTile : palette.widgetTile,
                        in: RoundedRectangle(cornerRadius: 14)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 14)
                            .stroke(entry.climateRunning ? palette.widgetActiveAccent.opacity(0.6) : palette.cardStroke, lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)
            }
        }
        .padding(2)
        .containerBackground(for: .widget) {
            palette.widgetBg
        }
    }

    private var statusLine: String {
        var parts: [String] = []
        if let locked = entry.locked {
            parts.append(locked ? String(localized: "state_locked") : String(localized: "state_unlocked"))
        }
        parts.append(entry.climateRunning ? String(localized: "state_ac_on") : String(localized: "state_ready"))
        return parts.joined(separator: " • ")
    }

    private var climateButtonTitle: String {
        if entry.busyAction == "climate" { return String(localized: "btn_sending") }
        if entry.confirmAction == "climate" { return String(localized: "btn_confirm_climate") }
        if entry.climateRunning { return String(localized: "btn_stop_climate") }
        return String(format: "%.0f°C", entry.climateTempC)
    }
}

struct ClimateSmallWidget: Widget {
    let kind: String = "ClimateSmallWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: VehicleTimelineProvider()) { entry in
            ClimateSmallWidgetView(entry: entry)
        }
        .configurationDisplayName(String(localized: "widget_small_name"))
        .description(String(localized: "widget_small_desc"))
        .supportedFamilies([.systemSmall])
    }
}

// MARK: - 2. Medium Climate & Hazard Widget (systemMedium)

struct ClimateHazardMediumWidgetView: View {
    let entry: VehicleWidgetEntry
    @Environment(\.colorScheme) private var systemScheme

    private var palette: BrandPalette {
        let isDark = BrandPalette.widgetIsDark(store: .shared, systemColorScheme: systemScheme)
        return BrandPalette.resolve(brand: entry.brand, isDark: isDark)
    }

    var body: some View {
        VStack(spacing: 10) {
            widgetHeader(entry: entry, palette: palette)

            if entry.isSignedIn {
                HStack(spacing: 10) {
                    Button(intent: ToggleClimateIntent()) {
                        widgetTile(
                            palette: palette,
                            icon: entry.climateRunning ? "snowflake.circle.fill" : "snowflake",
                            title: climateTitle,
                            isActive: entry.climateRunning,
                            accentOverride: nil
                        )
                    }
                    .buttonStyle(.plain)

                    Button(intent: FlashHazardsIntent()) {
                        widgetTile(
                            palette: palette,
                            icon: "exclamationmark.triangle.fill",
                            title: entry.busyAction == "hazard" ? String(localized: "btn_flashing") : String(localized: "btn_hazards"),
                            isActive: entry.busyAction == "hazard",
                            accentOverride: palette.hazardAccent
                        )
                    }
                    .buttonStyle(.plain)
                }
            } else {
                Spacer()
                Text("widget_tap_to_sign_in")
                    .font(palette.regularFont(size: 13))
                    .foregroundStyle(palette.textSecondary)
                Spacer()
            }
        }
        .padding(2)
        .containerBackground(for: .widget) {
            palette.widgetBg
        }
    }

    private var climateTitle: String {
        if entry.busyAction == "climate" { return String(localized: "btn_sending") }
        if entry.confirmAction == "climate" { return String(localized: "btn_confirm_climate") }
        if entry.climateRunning { return String(localized: "btn_stop_climate") }
        return String(format: String(localized: "btn_climate_temp"), String(format: "%.0f°", entry.climateTempC))
    }
}

struct ClimateHazardMediumWidget: Widget {
    let kind: String = "ClimateHazardMediumWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: VehicleTimelineProvider()) { entry in
            ClimateHazardMediumWidgetView(entry: entry)
        }
        .configurationDisplayName(String(localized: "widget_medium_2btn_name"))
        .description(String(localized: "widget_medium_2btn_desc"))
        .supportedFamilies([.systemMedium])
    }
}

// MARK: - 3. Medium Full Control 4-Button Widget (systemMedium)

struct FullControlMediumWidgetView: View {
    let entry: VehicleWidgetEntry
    @Environment(\.colorScheme) private var systemScheme

    private var palette: BrandPalette {
        let isDark = BrandPalette.widgetIsDark(store: .shared, systemColorScheme: systemScheme)
        return BrandPalette.resolve(brand: entry.brand, isDark: isDark)
    }

    var body: some View {
        VStack(spacing: 10) {
            widgetHeader(entry: entry, palette: palette)

            if entry.isSignedIn {
                HStack(spacing: 8) {
                    Button(intent: ToggleClimateIntent()) {
                        widgetTile(
                            palette: palette,
                            icon: entry.climateRunning ? "snowflake.circle.fill" : "snowflake",
                            title: climateShortTitle,
                            isActive: entry.climateRunning,
                            accentOverride: nil
                        )
                    }
                    .buttonStyle(.plain)

                    Button(intent: FlashHazardsIntent()) {
                        widgetTile(
                            palette: palette,
                            icon: "exclamationmark.triangle.fill",
                            title: entry.busyAction == "hazard" ? "…" : String(localized: "btn_hazard_short"),
                            isActive: entry.busyAction == "hazard",
                            accentOverride: palette.hazardAccent
                        )
                    }
                    .buttonStyle(.plain)

                    Button(intent: LockDoorsIntent()) {
                        widgetTile(
                            palette: palette,
                            icon: "lock.fill",
                            title: entry.busyAction == "lock" ? "…" : String(localized: "btn_lock"),
                            isActive: entry.locked == true,
                            accentOverride: nil
                        )
                    }
                    .buttonStyle(.plain)

                    Button(intent: UnlockDoorsIntent()) {
                        widgetTile(
                            palette: palette,
                            icon: "lock.open.fill",
                            title: unlockTitle,
                            isActive: entry.locked == false || entry.confirmAction == "unlock",
                            accentOverride: entry.confirmAction == "unlock" ? palette.hazardAccent : nil
                        )
                    }
                    .buttonStyle(.plain)
                }
            } else {
                Spacer()
                Text("widget_tap_to_sign_in")
                    .font(palette.regularFont(size: 13))
                    .foregroundStyle(palette.textSecondary)
                Spacer()
            }
        }
        .padding(2)
        .containerBackground(for: .widget) {
            palette.widgetBg
        }
    }

    private var climateShortTitle: String {
        if entry.busyAction == "climate" { return "…" }
        if entry.confirmAction == "climate" { return String(localized: "btn_confirm") }
        if entry.climateRunning { return String(localized: "widget_compact_stop") }
        return String(format: "%.0f°C", entry.climateTempC)
    }

    private var unlockTitle: String {
        if entry.busyAction == "unlock" { return "…" }
        if entry.confirmAction == "unlock" { return String(localized: "btn_confirm") }
        return String(localized: "btn_unlock")
    }
}

struct FullControlMediumWidget: Widget {
    let kind: String = "FullControlMediumWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: VehicleTimelineProvider()) { entry in
            FullControlMediumWidgetView(entry: entry)
        }
        .configurationDisplayName(String(localized: "widget_medium_4btn_name"))
        .description(String(localized: "widget_medium_4btn_desc"))
        .supportedFamilies([.systemMedium])
    }
}

// MARK: - Shared Widget Header & Tile Helpers

@ViewBuilder
private func widgetHeader(entry: VehicleWidgetEntry, palette: BrandPalette) -> some View {
    HStack(spacing: 8) {
        Image(palette.logoImageName)
            .resizable()
            .scaledToFit()
            .frame(width: 26, height: 17)

        VStack(alignment: .leading, spacing: 1) {
            Text(entry.isSignedIn ? entry.vehicleName : String(localized: "widget_setup_title"))
                .font(palette.boldFont(size: 13))
                .foregroundStyle(palette.textPrimary)
                .lineLimit(1)
            if entry.isSignedIn {
                Text(headerSubtitle(entry: entry))
                    .font(palette.regularFont(size: 10))
                    .foregroundStyle(entry.climateRunning ? palette.widgetActiveAccent : palette.textSecondary)
                    .lineLimit(1)
            }
        }

        Spacer(minLength: 4)

        if entry.isSignedIn {
            Button(intent: RefreshVehicleStatusIntent()) {
                Image(systemName: "arrow.clockwise")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.accentBright)
                    .frame(width: 26, height: 26)
                    .background(palette.widgetTile, in: Circle())
                    .overlay(Circle().stroke(palette.cardStroke, lineWidth: 1))
            }
            .buttonStyle(.plain)
        }
    }
}

private func headerSubtitle(entry: VehicleWidgetEntry) -> String {
    if !entry.statusMessage.isEmpty && entry.busyAction != nil {
        return entry.statusMessage
    }
    var parts: [String] = []
    if let locked = entry.locked {
        parts.append(locked ? String(localized: "state_locked") : String(localized: "state_unlocked"))
    }
    parts.append(entry.climateRunning ? String(localized: "state_ac_on") : String(localized: "state_ready"))
    return parts.joined(separator: " • ")
}

@ViewBuilder
private func widgetTile(
    palette: BrandPalette,
    icon: String,
    title: String,
    isActive: Bool,
    accentOverride: Color?
) -> some View {
    let activeColor = accentOverride ?? palette.widgetActiveAccent
    VStack(spacing: 6) {
        Image(systemName: icon)
            .font(.system(size: 18, weight: .semibold))
            .foregroundStyle(isActive ? activeColor : palette.textPrimary)
        Text(title)
            .font(palette.boldFont(size: 11))
            .foregroundStyle(isActive ? activeColor : palette.textPrimary)
            .lineLimit(1)
            .minimumScaleFactor(0.8)
    }
    .frame(maxWidth: .infinity, maxHeight: .infinity)
    .padding(.horizontal, 4)
    .padding(.vertical, 10)
    .background(isActive ? palette.widgetActiveTile : palette.widgetTile, in: RoundedRectangle(cornerRadius: 14))
    .overlay(
        RoundedRectangle(cornerRadius: 14)
            .stroke(isActive ? activeColor.opacity(0.6) : palette.cardStroke, lineWidth: 1)
    )
}

// MARK: - Widget Bundle Entry Point

@main
struct ToyotaLexusWidgetBundle: WidgetBundle {
    var body: some Widget {
        ClimateSmallWidget()
        ClimateHazardMediumWidget()
        FullControlMediumWidget()
    }
}
