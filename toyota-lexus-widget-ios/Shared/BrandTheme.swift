import SwiftUI

public struct BrandPalette: Sendable {
    public let brand: VehicleBrand
    public let isDark: Bool

    public let surface: Color
    public let card: Color
    public let cardElevated: Color
    public let panel: Color
    public let cardStroke: Color
    public let divider: Color

    public let accent: Color
    public let accentBright: Color
    public let accentSubtle: Color
    public let onPrimaryButton: Color

    public let textPrimary: Color
    public let textSecondary: Color
    public let wordmark: Color
    public let sectionLabel: Color

    public let widgetBg: Color
    public let widgetTile: Color
    public let widgetActiveTile: Color
    public let widgetActiveAccent: Color
    public let hazardAccent: Color

    public var logoImageName: String {
        switch (brand, isDark) {
        case (.lexus, true): return "BrandLogoLexusDark"
        case (.lexus, false): return "BrandLogoLexusLight"
        case (.toyota, true): return "BrandLogoToyotaDark"
        case (.toyota, false): return "BrandLogoToyotaLight"
        }
    }

    // MARK: - Brand Typography (Nobel for Lexus, Univers LT Pro for Toyota)

    public func boldFont(size: CGFloat) -> Font {
        switch brand {
        case .lexus: return .custom("Nobel-Bold", size: size)
        case .toyota: return .custom("UniversLTPro-65Bold", size: size)
        }
    }

    public func regularFont(size: CGFloat) -> Font {
        switch brand {
        case .lexus: return .custom("Nobel-Book", size: size)
        case .toyota: return .custom("UniversLTPro-Condensed", size: size)
        }
    }

    public func lightFont(size: CGFloat) -> Font {
        switch brand {
        case .lexus: return .custom("Nobel-Light", size: size)
        case .toyota: return .custom("UniversLTPro-45Light", size: size)
        }
    }

    public func pillFont(size: CGFloat) -> Font {
        switch brand {
        case .lexus: return .custom("Nobel-Book", size: size)
        case .toyota: return .custom("UniversLTPro-BoldCond", size: size)
        }
    }

    public static func resolve(brand: VehicleBrand, isDark: Bool) -> BrandPalette {
        switch (brand, isDark) {
        case (.lexus, true):
            return BrandPalette(
                brand: .lexus,
                isDark: true,
                surface: Color(hex: 0x0D0E12),
                card: Color(hex: 0x15171D),
                cardElevated: Color(hex: 0x1C1F27),
                panel: Color(hex: 0x101217),
                cardStroke: Color(hex: 0x282C38),
                divider: Color(hex: 0x222530),
                accent: Color(hex: 0xC8A97E),
                accentBright: Color(hex: 0xE0C398),
                accentSubtle: Color(hex: 0x262018),
                onPrimaryButton: Color(hex: 0x12110E),
                textPrimary: Color(hex: 0xF5F6F8),
                textSecondary: Color(hex: 0x9BA2B2),
                wordmark: Color(hex: 0xF5F6F8),
                sectionLabel: Color(hex: 0xC8A97E),
                widgetBg: Color(hex: 0x12141A),
                widgetTile: Color(hex: 0x1B1E27),
                widgetActiveTile: Color(hex: 0x2B2318),
                widgetActiveAccent: Color(hex: 0xE0C398),
                hazardAccent: Color(hex: 0xF5A623)
            )

        case (.lexus, false):
            return BrandPalette(
                brand: .lexus,
                isDark: false,
                surface: Color(hex: 0xE8EAEF),
                card: Color(hex: 0xF7F8FA),
                cardElevated: Color(hex: 0xEFF1F5),
                panel: Color(hex: 0xE2E5EC),
                cardStroke: Color(hex: 0xCDD2DC),
                divider: Color(hex: 0xD8DCE4),
                accent: Color(hex: 0x1D2129),
                accentBright: Color(hex: 0x7A5E35),
                accentSubtle: Color(hex: 0xE5DFD5),
                onPrimaryButton: Color(hex: 0xFFFFFF),
                textPrimary: Color(hex: 0x14171F),
                textSecondary: Color(hex: 0x555D6E),
                wordmark: Color(hex: 0x14171F),
                sectionLabel: Color(hex: 0x7A5E35),
                widgetBg: Color(hex: 0xECEEF2),
                widgetTile: Color(hex: 0xF8F9FB),
                widgetActiveTile: Color(hex: 0xE8DFD0),
                widgetActiveAccent: Color(hex: 0x7A5E35),
                hazardAccent: Color(hex: 0xC97A00)
            )

        case (.toyota, true):
            return BrandPalette(
                brand: .toyota,
                isDark: true,
                surface: Color(hex: 0x0E1014),
                card: Color(hex: 0x16191F),
                cardElevated: Color(hex: 0x1E222B),
                panel: Color(hex: 0x111419),
                cardStroke: Color(hex: 0x2A2F3A),
                divider: Color(hex: 0x232833),
                accent: Color(hex: 0xEB0A1E),
                accentBright: Color(hex: 0xFF4757),
                accentSubtle: Color(hex: 0x2B1418),
                onPrimaryButton: Color(hex: 0xFFFFFF),
                textPrimary: Color(hex: 0xF5F6F8),
                textSecondary: Color(hex: 0x9CA3B2),
                wordmark: Color(hex: 0xF5F6F8),
                sectionLabel: Color(hex: 0xFF4757),
                widgetBg: Color(hex: 0x13161C),
                widgetTile: Color(hex: 0x1C2029),
                widgetActiveTile: Color(hex: 0x33151A),
                widgetActiveAccent: Color(hex: 0xFF4757),
                hazardAccent: Color(hex: 0xF5A623)
            )

        case (.toyota, false):
            return BrandPalette(
                brand: .toyota,
                isDark: false,
                surface: Color(hex: 0xE9ECEF),
                card: Color(hex: 0xF8F9FA),
                cardElevated: Color(hex: 0xEFF2F5),
                panel: Color(hex: 0xE2E6EA),
                cardStroke: Color(hex: 0xCED4DA),
                divider: Color(hex: 0xD8DDE2),
                accent: Color(hex: 0xEB0A1E),
                accentBright: Color(hex: 0xC40818),
                accentSubtle: Color(hex: 0xFBE5E7),
                onPrimaryButton: Color(hex: 0xFFFFFF),
                textPrimary: Color(hex: 0x16191E),
                textSecondary: Color(hex: 0x58606E),
                wordmark: Color(hex: 0x16191E),
                sectionLabel: Color(hex: 0xC40818),
                widgetBg: Color(hex: 0xEDF0F3),
                widgetTile: Color(hex: 0xF9FAFB),
                widgetActiveTile: Color(hex: 0xFCE4E6),
                widgetActiveAccent: Color(hex: 0xC40818),
                hazardAccent: Color(hex: 0xC97A00)
            )
        }
    }

    public static func widgetIsDark(store: SharedStore, systemColorScheme: ColorScheme) -> Bool {
        if !store.widgetMatchesTheme { return true }
        switch store.themeMode {
        case .dark: return true
        case .light: return false
        case .system: return systemColorScheme == .dark
        }
    }
}

public extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}
