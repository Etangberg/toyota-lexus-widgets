import SwiftUI

public struct MainTabView: View {
    @ObservedObject var viewModel: AppViewModel
    @Environment(\.colorScheme) private var systemScheme

    private var isDark: Bool {
        switch viewModel.themeMode {
        case .dark: return true
        case .light: return false
        case .system: return systemScheme == .dark
        }
    }

    private var palette: BrandPalette {
        BrandPalette.resolve(brand: viewModel.effectiveBrand, isDark: isDark)
    }

    public var body: some View {
        VStack(spacing: 0) {
            brandHeader
            Divider().overlay(palette.cardStroke)

            ScrollView {
                VStack(spacing: 14) {
                    if !viewModel.isSignedIn && viewModel.selectedTab != .account {
                        signedOutPromptCard
                    } else {
                        switch viewModel.selectedTab {
                        case .vehicle: vehicleAndClimateTab
                        case .widgets: widgetsTab
                        case .remote: remoteAndLogTab
                        case .account: accountTab
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 14)
                .padding(.bottom, 24)
            }
            .background(palette.surface)

            Divider().overlay(palette.cardStroke)
            bottomTabBar
        }
        .background(palette.surface.ignoresSafeArea())
        .tint(palette.accent)
        .animation(.easeInOut(duration: 0.2), value: viewModel.effectiveBrand)
        .animation(.easeInOut(duration: 0.2), value: isDark)
    }

    // MARK: - Brand Header

    private var brandHeader: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Image(palette.logoImageName)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 36, height: 24)

                VStack(alignment: .leading, spacing: 1) {
                    Text(viewModel.effectiveBrand.wordmark)
                        .font(palette.boldFont(size: 17))
                        .tracking(4.0)
                        .foregroundStyle(palette.wordmark)
                    Text(viewModel.effectiveBrand.subtitle)
                        .font(palette.lightFont(size: 10))
                        .tracking(2.2)
                        .foregroundStyle(palette.textSecondary)
                }

                Spacer(minLength: 6)

                Button {
                    viewModel.selectedTab = viewModel.isSignedIn ? .vehicle : .account
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "car.fill")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(palette.accentBright)
                        Text(viewModel.isSignedIn && !viewModel.selectedVin.isEmpty
                             ? viewModel.effectiveVehicleName
                             : "\(viewModel.effectiveBrand.displayLabel) EU")
                            .font(palette.pillFont(size: 11))
                            .lineLimit(1)
                            .foregroundStyle(palette.textPrimary)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(palette.cardElevated, in: Capsule())
                    .overlay(Capsule().stroke(palette.cardStroke, lineWidth: 1))
                }
                .buttonStyle(.plain)

                Button {
                    viewModel.toggleQuickTheme(currentlyDark: isDark)
                } label: {
                    Image(systemName: isDark ? "sun.max.fill" : "moon.stars.fill")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.accentBright)
                        .frame(width: 32, height: 32)
                        .background(palette.cardElevated, in: Circle())
                        .overlay(Circle().stroke(palette.cardStroke, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }

            HStack(spacing: 8) {
                if viewModel.isBusy {
                    ProgressView()
                        .scaleEffect(0.75)
                        .tint(palette.accent)
                }
                Text(viewModel.statusBanner)
                    .font(palette.regularFont(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(2)
            }
        }
        .padding(.horizontal, 18)
        .padding(.top, 10)
        .padding(.bottom, 12)
        .background(palette.card)
    }

    // MARK: - Signed Out Prompt

    private var signedOutPromptCard: some View {
        brandCard {
            VStack(spacing: 14) {
                Image(palette.logoImageName)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 64, height: 42)
                Text("signed_out_tab_hint")
                    .font(palette.regularFont(size: 13))
                    .multilineTextAlignment(.center)
                    .foregroundStyle(palette.textSecondary)
                primaryButton(title: String(localized: "btn_go_to_account")) {
                    viewModel.selectedTab = .account
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
        }
    }

    // MARK: - Tab 1: Vehicle & Climate

    private var vehicleAndClimateTab: some View {
        VStack(spacing: 14) {
            brandCard {
                VStack(alignment: .leading, spacing: 10) {
                    sectionHeader("section_vehicle_climate")

                    if viewModel.vehicles.count > 1 {
                        Menu {
                            ForEach(viewModel.vehicles) { vehicle in
                                Button {
                                    viewModel.selectVehicle(vehicle)
                                } label: {
                                    Text("\(vehicle.displayName) • \(vehicle.brand.displayLabel)")
                                }
                            }
                        } label: {
                            HStack {
                                Text(viewModel.effectiveVehicleName)
                                    .font(palette.boldFont(size: 18))
                                    .foregroundStyle(palette.textPrimary)
                                Spacer()
                                Image(systemName: "chevron.up.chevron.down")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundStyle(palette.accentBright)
                            }
                            .padding(12)
                            .background(palette.panel, in: RoundedRectangle(cornerRadius: 12))
                        }
                    } else {
                        Text(viewModel.effectiveVehicleName)
                            .font(palette.boldFont(size: 19))
                            .foregroundStyle(palette.textPrimary)
                    }

                    Text(vehicleMetadataSummary)
                        .font(palette.regularFont(size: 12))
                        .foregroundStyle(palette.textSecondary)

                    HStack(spacing: 8) {
                        TextField(String(localized: "hint_custom_vehicle_name"), text: $viewModel.customVehicleName)
                            .textFieldStyle(.plain)
                            .font(palette.regularFont(size: 14))
                            .foregroundStyle(palette.textPrimary)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .background(palette.panel, in: RoundedRectangle(cornerRadius: 10))
                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardStroke, lineWidth: 1))
                            .submitLabel(.done)
                            .onSubmit { viewModel.saveCustomName() }

                        tonalButton(title: String(localized: "btn_save")) {
                            viewModel.saveCustomName()
                        }
                    }
                }
            }

            // Comfort & Climate card
            brandCard {
                VStack(alignment: .leading, spacing: 12) {
                    sectionHeader("section_comfort")

                    VStack(spacing: 6) {
                        Text("label_target_temp")
                            .font(palette.regularFont(size: 10))
                            .textCase(.uppercase)
                            .tracking(1.4)
                            .foregroundStyle(palette.textSecondary)

                        Text(String(format: "%.1f °C", viewModel.climateTempC))
                            .font(palette.lightFont(size: 42))
                            .foregroundStyle(palette.textPrimary)

                        Slider(value: $viewModel.climateTempC, in: 16.0...28.0, step: 0.5) { _ in
                            viewModel.persistClimateSettings()
                        }
                        .tint(palette.accent)

                        HStack {
                            Text("16°C")
                            Spacer()
                            Text("28°C")
                        }
                        .font(palette.regularFont(size: 11))
                        .foregroundStyle(palette.textSecondary)
                    }
                    .padding(14)
                    .background(palette.panel, in: RoundedRectangle(cornerRadius: 14))

                    Toggle(String(localized: "label_front_defrost"), isOn: $viewModel.frontDefrost)
                        .onChange(of: viewModel.frontDefrost) { _, _ in viewModel.persistClimateSettings() }
                    Divider().overlay(palette.divider)

                    Toggle(String(localized: "label_rear_defog"), isOn: $viewModel.rearDefog)
                        .onChange(of: viewModel.rearDefog) { _, _ in viewModel.persistClimateSettings() }
                    Divider().overlay(palette.divider)

                    Toggle(String(localized: "label_steering_heater"), isOn: $viewModel.steeringHeater)
                        .onChange(of: viewModel.steeringHeater) { _, _ in viewModel.persistClimateSettings() }

                    if viewModel.showSeatClimateSection {
                        Divider().overlay(palette.divider)
                        HStack {
                            Text("label_driver_seat")
                                .font(palette.regularFont(size: 14))
                                .foregroundStyle(palette.textPrimary)
                            Spacer()
                            Picker("", selection: $viewModel.driverSeatMode) {
                                ForEach(SeatMode.allCases) { mode in
                                    Text(mode.localizedLabel).tag(mode)
                                }
                            }
                            .pickerStyle(.menu)
                            .onChange(of: viewModel.driverSeatMode) { _, _ in viewModel.persistClimateSettings() }
                        }

                        HStack {
                            Text("label_passenger_seat")
                                .font(palette.regularFont(size: 14))
                                .foregroundStyle(palette.textPrimary)
                            Spacer()
                            Picker("", selection: $viewModel.passengerSeatMode) {
                                ForEach(SeatMode.allCases) { mode in
                                    Text(mode.localizedLabel).tag(mode)
                                }
                            }
                            .pickerStyle(.menu)
                            .onChange(of: viewModel.passengerSeatMode) { _, _ in viewModel.persistClimateSettings() }
                        }
                    }
                }
                .font(palette.regularFont(size: 14))
                .foregroundStyle(palette.textPrimary)
            }

            // Safety Card
            brandCard {
                VStack(alignment: .leading, spacing: 10) {
                    sectionHeader("section_safety")
                    Toggle(String(localized: "label_confirm_unlock"), isOn: $viewModel.confirmUnlock)
                        .onChange(of: viewModel.confirmUnlock) { _, _ in viewModel.persistSafetySettings() }
                    Divider().overlay(palette.divider)
                    Toggle(String(localized: "label_confirm_climate"), isOn: $viewModel.confirmClimate)
                        .onChange(of: viewModel.confirmClimate) { _, _ in viewModel.persistSafetySettings() }
                }
                .font(palette.regularFont(size: 14))
                .foregroundStyle(palette.textPrimary)
            }
        }
    }

    private var vehicleMetadataSummary: String {
        guard let v = viewModel.activeVehicle else {
            return "\(viewModel.selectedBrand.displayLabel) • VIN …\(viewModel.selectedVin.suffix(6))"
        }
        var meta: [String] = [v.brand.displayLabel]
        if let y = v.modelYear, !y.isEmpty { meta.append(y) }
        if let r = v.registrationNumber, !r.isEmpty { meta.append(r) }
        meta.append("VIN …\(v.vin.suffix(6))")

        var caps: [String] = []
        if v.capabilities.climate { caps.append("Climate") }
        if v.capabilities.doorLockUnlock { caps.append("Lock/Unlock") }
        if v.capabilities.hazardLights { caps.append("Hazards") }
        if v.capabilities.steeringHeater { caps.append("Steering") }
        if v.capabilities.hasSeatControls { caps.append("Seats") }
        let capLine = caps.isEmpty ? String(localized: "caps_fallback") : caps.joined(separator: " • ")
        return "\(meta.joined(separator: " • "))\n\(capLine)"
    }

    // MARK: - Tab 2: Home Screen Widgets

    private var widgetsTab: some View {
        brandCard {
            VStack(alignment: .leading, spacing: 14) {
                sectionHeader("section_widgets")
                Text("section_widgets_subtitle")
                    .font(palette.regularFont(size: 13))
                    .foregroundStyle(palette.textSecondary)

                widgetPreviewTile(
                    badge: "Small",
                    title: String(localized: "widget_small_name"),
                    desc: String(localized: "widget_small_desc")
                )

                widgetPreviewTile(
                    badge: "Medium",
                    title: String(localized: "widget_medium_2btn_name"),
                    desc: String(localized: "widget_medium_2btn_desc")
                )

                widgetPreviewTile(
                    badge: "Medium 4×",
                    title: String(localized: "widget_medium_4btn_name"),
                    desc: String(localized: "widget_medium_4btn_desc")
                )

                VStack(alignment: .leading, spacing: 6) {
                    Text("ios_widget_howto_title")
                        .font(palette.boldFont(size: 13))
                        .foregroundStyle(palette.textPrimary)
                    Text("ios_widget_howto_body")
                        .font(palette.regularFont(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.panel, in: RoundedRectangle(cornerRadius: 12))
            }
        }
    }

    private func widgetPreviewTile(badge: String, title: String, desc: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 10) {
                Text(badge)
                    .font(palette.boldFont(size: 11))
                    .foregroundStyle(palette.accentBright)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 4)
                    .background(palette.accentSubtle, in: Capsule())
                Text(title)
                    .font(palette.boldFont(size: 14))
                    .foregroundStyle(palette.textPrimary)
                Spacer()
                Image(palette.logoImageName)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 24, height: 16)
            }
            Text(desc)
                .font(palette.regularFont(size: 12))
                .foregroundStyle(palette.textSecondary)
        }
        .padding(14)
        .background(palette.panel, in: RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardStroke, lineWidth: 1))
    }

    // MARK: - Tab 3: Remote & Activity Log

    private var remoteAndLogTab: some View {
        VStack(spacing: 14) {
            brandCard {
                VStack(alignment: .leading, spacing: 10) {
                    sectionHeader("section_test_controls")

                    HStack(spacing: 10) {
                        primaryButton(title: String(localized: "btn_start_climate"), systemImage: "snowflake") {
                            Task { await viewModel.startClimate() }
                        }
                        outlineButton(title: String(localized: "btn_stop_climate")) {
                            Task { await viewModel.stopClimate() }
                        }
                    }

                    HStack(spacing: 10) {
                        tonalButton(title: String(localized: "btn_hazards_on"), systemImage: "exclamationmark.triangle.fill", fullWidth: true) {
                            Task { await viewModel.sendRemote(.hazardOn, progressKey: "status_triggering_hazards") }
                        }
                        outlineButton(title: String(localized: "btn_hazards_off")) {
                            Task { await viewModel.sendRemote(.hazardOff, progressKey: "status_stopping_hazards") }
                        }
                    }

                    HStack(spacing: 10) {
                        tonalButton(title: String(localized: "btn_lock"), systemImage: "lock.fill", fullWidth: true) {
                            Task { await viewModel.sendRemote(.doorLock, progressKey: "status_locking") }
                        }
                        outlineButton(title: String(localized: "btn_unlock"), systemImage: "lock.open.fill") {
                            Task { await viewModel.sendRemote(.doorUnlock, progressKey: "status_unlocking") }
                        }
                    }

                    outlineButton(title: String(localized: "btn_refresh_status"), systemImage: "arrow.clockwise") {
                        Task { await viewModel.refreshLiveStatus() }
                    }
                }
            }

            brandCard {
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        sectionHeader("section_log")
                        Spacer()
                        Button(String(localized: "btn_clear")) {
                            viewModel.clearLogs()
                        }
                        .font(palette.regularFont(size: 12))
                        .foregroundStyle(palette.textSecondary)
                    }

                    Text(viewModel.logs.isEmpty ? String(localized: "log_empty") : viewModel.logs.joined(separator: "\n"))
                        .font(.system(size: 11, design: .monospaced))
                        .foregroundStyle(palette.textSecondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(12)
                        .background(palette.panel, in: RoundedRectangle(cornerRadius: 12))
                }
            }
        }
    }

    // MARK: - Tab 4: Account, Appearance & API Status

    private var accountTab: some View {
        VStack(spacing: 14) {
            brandCard {
                VStack(alignment: .leading, spacing: 10) {
                    sectionHeader("section_account")

                    Text(viewModel.isSignedIn
                         ? String(format: String(localized: "badge_signed_in"), viewModel.email, viewModel.selectedBrand.displayLabel)
                         : String(localized: "badge_signed_out"))
                        .font(palette.regularFont(size: 12))
                        .foregroundStyle(palette.textSecondary)

                    TextField(String(localized: "hint_email"), text: $viewModel.email)
                        .keyboardType(.emailAddress)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .font(palette.regularFont(size: 14))
                        .foregroundStyle(palette.textPrimary)
                        .padding(12)
                        .background(palette.panel, in: RoundedRectangle(cornerRadius: 10))
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardStroke, lineWidth: 1))

                    SecureField(String(localized: "hint_password"), text: $viewModel.password)
                        .font(palette.regularFont(size: 14))
                        .foregroundStyle(palette.textPrimary)
                        .padding(12)
                        .background(palette.panel, in: RoundedRectangle(cornerRadius: 10))
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardStroke, lineWidth: 1))

                    HStack(spacing: 10) {
                        primaryButton(title: String(localized: "btn_sign_in")) {
                            Task { await viewModel.signIn() }
                        }
                        .disabled(viewModel.isBusy)

                        if viewModel.isSignedIn {
                            outlineButton(title: String(localized: "btn_sign_out")) {
                                viewModel.signOut()
                            }
                        }
                    }
                }
            }

            // Appearance & Brand Style
            brandCard {
                VStack(alignment: .leading, spacing: 12) {
                    sectionHeader("section_appearance")

                    VStack(alignment: .leading, spacing: 6) {
                        Text("label_theme_mode")
                            .font(palette.regularFont(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        Picker("", selection: Binding(
                            get: { viewModel.themeMode },
                            set: { viewModel.updateThemeMode($0) }
                        )) {
                            Text("theme_system").tag(AppThemeMode.system)
                            Text("theme_dark").tag(AppThemeMode.dark)
                            Text("theme_light").tag(AppThemeMode.light)
                        }
                        .pickerStyle(.segmented)
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text("label_brand_style")
                            .font(palette.regularFont(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        Picker("", selection: Binding(
                            get: { viewModel.brandStyleOverride },
                            set: { viewModel.updateBrandStyleOverride($0) }
                        )) {
                            Text("brand_auto").tag(BrandStyleOverride.auto)
                            Text("brand_lexus").tag(BrandStyleOverride.lexus)
                            Text("brand_toyota").tag(BrandStyleOverride.toyota)
                        }
                        .pickerStyle(.segmented)
                    }

                    Toggle(String(localized: "label_widget_match_theme"), isOn: Binding(
                        get: { viewModel.widgetMatchesTheme },
                        set: { viewModel.updateWidgetMatchesTheme($0) }
                    ))
                    .font(palette.regularFont(size: 14))
                    .foregroundStyle(palette.textPrimary)
                }
            }

            // Upstream EU API Version Watcher
            brandCard {
                VStack(alignment: .leading, spacing: 10) {
                    sectionHeader("section_api_status")
                    Text("iOS v1.0.0 • EU API header: \(viewModel.activeClientVersion)")
                        .font(palette.regularFont(size: 12))
                        .foregroundStyle(palette.textSecondary)

                    if !viewModel.upstreamClientVersion.isEmpty && viewModel.upstreamClientVersion != viewModel.activeClientVersion {
                        tonalButton(
                            title: String(format: String(localized: "btn_apply_api_version"), viewModel.upstreamClientVersion),
                            fullWidth: true
                        ) {
                            viewModel.applyUpstreamApiVersion()
                        }
                    }

                    HStack(spacing: 10) {
                        outlineButton(title: String(localized: "btn_check_api")) {
                            Task { await viewModel.checkUpstreamApiVersion() }
                        }
                        if viewModel.activeClientVersion != VehicleConstants.clientVersion {
                            outlineButton(title: String(localized: "btn_reset_api_version")) {
                                viewModel.resetApiVersion()
                            }
                        }
                    }
                }
            }
        }
    }

    // MARK: - Bottom Tab Bar

    private var bottomTabBar: some View {
        HStack(spacing: 0) {
            tabBarButton(.vehicle, title: String(localized: "nav_vehicle"), icon: "snowflake")
            tabBarButton(.widgets, title: String(localized: "nav_widgets"), icon: "square.grid.2x2")
            tabBarButton(.remote, title: String(localized: "nav_remote"), icon: "antenna.radiowaves.left.and.right")
            tabBarButton(.account, title: String(localized: "nav_account"), icon: "person.crop.circle")
        }
        .padding(.top, 8)
        .padding(.bottom, 6)
        .background(palette.card)
    }

    private func tabBarButton(_ tab: AppViewModel.AppTab, title: String, icon: String) -> some View {
        let active = viewModel.selectedTab == tab
        return Button {
            viewModel.selectedTab = tab
        } label: {
            VStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.system(size: 17, weight: active ? .semibold : .regular))
                Text(title)
                    .font(palette.regularFont(size: 11))
            }
            .foregroundStyle(active ? palette.accentBright : palette.textSecondary)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 4)
        }
        .buttonStyle(.plain)
    }

    // MARK: - Reusable Brand Styled Components

    private func brandCard<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading) {
            content()
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(palette.cardStroke, lineWidth: 1))
    }

    private func sectionHeader(_ key: LocalizedStringKey) -> some View {
        Text(key)
            .font(palette.boldFont(size: 11))
            .textCase(.uppercase)
            .tracking(1.6)
            .foregroundStyle(palette.sectionLabel)
    }

    private func primaryButton(title: String, systemImage: String? = nil, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let systemImage {
                    Image(systemName: systemImage).font(.system(size: 13, weight: .semibold))
                }
                Text(title).font(palette.boldFont(size: 13))
            }
            .foregroundStyle(palette.onPrimaryButton)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 12)
            .background(palette.accent, in: RoundedRectangle(cornerRadius: 12))
        }
        .buttonStyle(.plain)
    }

    private func tonalButton(title: String, systemImage: String? = nil, fullWidth: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let systemImage {
                    Image(systemName: systemImage).font(.system(size: 13, weight: .semibold))
                }
                Text(title).font(palette.boldFont(size: 13))
            }
            .foregroundStyle(palette.accentBright)
            .frame(maxWidth: fullWidth ? .infinity : nil)
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(palette.accentSubtle, in: RoundedRectangle(cornerRadius: 12))
        }
        .buttonStyle(.plain)
    }

    private func outlineButton(title: String, systemImage: String? = nil, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let systemImage {
                    Image(systemName: systemImage).font(.system(size: 13, weight: .medium))
                }
                Text(title).font(palette.regularFont(size: 13))
            }
            .foregroundStyle(palette.textPrimary)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 12)
            .background(palette.cardElevated, in: RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardStroke, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }
}
