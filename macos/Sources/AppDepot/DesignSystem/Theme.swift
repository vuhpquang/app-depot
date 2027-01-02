// DesignSystem/Theme.swift — App Depot's one source of design tokens. The palette is the Android tablet's
// (Theme.kt: depot green, Material 3 Expressive roles), so the two apps read as one.
import AppKit
import SwiftUI

enum Theme {
    /// Depot green: #2E7D5B in light, #6FCF9F in dark.
    static let accent = Palette.primary

    /// Every colour of the main window, per appearance; `high` replaces it when Increase Contrast is on.
    enum Palette {
        static let background = dynamic(0xF7FAF8, 0x111513)
        /// The floating list panel.
        static let panel = dynamic(0xEDF2EE, 0x1A201D)
        /// Cards and tiles.
        static let card = dynamic(0xEDF2EE, 0x1B211E)
        /// Fields and unselected segments, on the panel.
        static let well = dynamic(0xE1E8E3, 0x29302C)
        static let line = dynamic(0xD5DDD7, 0x2B322E, high: (0x707973, 0x8A938C))
        static let text = dynamic(0x181D1A, 0xE3E8E4, high: (0x000000, 0xFFFFFF))
        static let secondary = dynamic(0x4A544E, 0xA9B3AC, high: (0x2B332E, 0xD3DBD5))
        /// The app shown, in the list.
        static let selection = dynamic(0xCDEBD9, 0x2F463A)
        static let primary = dynamic(0x2E7D5B, 0x6FCF9F, high: (0x1B5A3F, 0x8FE6BA))
        static let onPrimary = dynamic(0xFFFFFF, 0x003824)
        /// Primary as text on a light or dark ground.
        static let primaryText = dynamic(0x256B4D, 0x6FCF9F, high: (0x0F4A31, 0x9BEFC4))
        /// The quieter button.
        static let tonal = dynamic(0xCDEBD9, 0x2F463A)
        static let onTonal = dynamic(0x0A2A1A, 0xD0E8DA)
        /// The card with the pending updates, and the tile with the new version.
        static let stage = dynamic(0xA6EFC8, 0x00512F)
        static let onStage = dynamic(0x00391F, 0xC2F5D8)
        /// The app's banner and the burst behind its icon.
        static let band = dynamic(0xCDEBD9, 0x1E3329)
        static let burst = dynamic(0x8FE0B4, 0x0A6A43)
        static let track = dynamic(0xB4D6C4, 0x37503F)
        static let danger = dynamic(0xA4262C, 0xFF9A92)

        private static func dynamic(_ light: UInt32, _ dark: UInt32, high: (UInt32, UInt32)? = nil) -> Color {
            Color(nsColor: NSColor(name: nil) { appearance in
                let match = appearance.bestMatch(from: [.aqua, .darkAqua, .accessibilityHighContrastAqua, .accessibilityHighContrastDarkAqua])
                let hex = switch match {
                case .darkAqua: dark
                case .accessibilityHighContrastAqua: high?.0 ?? light
                case .accessibilityHighContrastDarkAqua: high?.1 ?? dark
                default: light
                }
                return NSColor(srgbRed: CGFloat(hex >> 16 & 0xFF) / 255, green: CGFloat(hex >> 8 & 0xFF) / 255, blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
            })
        }
    }

    enum Spacing {
        static let xxs: CGFloat = 2
        static let xs: CGFloat = 4
        static let s: CGFloat = 8
        static let m: CGFloat = 12
        static let l: CGFloat = 16
        static let xl: CGFloat = 24
        static let xxl: CGFloat = 32
    }

    enum Radius {
        static let icon: CGFloat = 12
        static let card: CGFloat = 16
        /// Where two connected pieces meet (the filter, the tiles, a split button).
        static let joint: CGFloat = 6
        static let row: CGFloat = 12
        static let tile: CGFloat = 14
        /// The updates card: its rows' radius plus the padding around them.
        static let stage: CGFloat = 18
        static let panel: CGFloat = 18
        static let banner: CGFloat = 26
        /// Tiles and cards of the detail.
        static let block: CGFloat = 22
    }

    enum Size {
        static let slimIcon: CGFloat = 28
        static let rowIcon: CGFloat = 40
        static let tileIcon: CGFloat = 46
        static let bannerIcon: CGFloat = 90
        static let burst: CGFloat = 156
        static let bannerIconCompact: CGFloat = 68
        static let burstCompact: CGFloat = 116

        static let sidebar: CGFloat = 284
        /// Room for the window buttons at the top of the panel; the unified title bar is as tall.
        static let titleBar: CGFloat = 52
        static let row: CGFloat = 40
        static let field: CGFloat = 32
        static let segment: CGFloat = 30
        static let smallButton: CGFloat = 26
        static let stageButton: CGFloat = 34
        static let button: CGFloat = 38
        static let gridColumns = 3
        static let banner: CGFloat = 200
        static let progressWidth: CGFloat = 340
        static let progressHeight: CGFloat = 10
        static let historyWidth: CGFloat = 236
        /// From here on the history has its own column beside What's new.
        static let twoColumns: CGFloat = 640
        static let bullet: CGFloat = 5
        static let badge: CGFloat = 20
        /// The longest line of release notes.
        static let measure: CGFloat = 620

        static let windowWidth: CGFloat = 1060
        static let windowHeight: CGFloat = 700
        static let windowMinWidth: CGFloat = 780
        static let windowMinHeight: CGFloat = 520
        static let menuWidth: CGFloat = 320
        /// The QR code in "Send to phone" (its white tile adds `Spacing.l` on each side).
        static let qrCode: CGFloat = 200
        static let sheetWidth: CGFloat = 360
        static let noteWidth: CGFloat = 260
    }

    /// The one switch for movement: `motion(_:)` turns it off with Reduce Motion.
    enum Motion {
        static let standard = Animation.smooth(duration: 0.25)
        static let quick = Animation.easeOut(duration: 0.12)
    }

    /// Fills shared with the sheets (system colours, per appearance).
    enum Fill {
        static let separator = Color(nsColor: .separatorColor)
        /// Behind a QR code in both appearances: scanners need dark modules on a light ground.
        static let qrTile = Color.white
        static let qrInk = Color.black
    }

    /// The three sizes macOS has no text style for; they follow the text style they are nearest to.
    enum TextRole {
        case bannerTitle, tileValue, reading, button

        var size: CGFloat {
            switch self {
            case .bannerTitle: 34
            case .tileValue: 28
            case .reading, .button: 14
            }
        }
        var weight: Font.Weight {
            switch self {
            case .bannerTitle, .tileValue: .bold
            case .button: .semibold
            case .reading: .regular
            }
        }
        var style: Font.TextStyle {
            switch self {
            case .bannerTitle: .largeTitle
            case .tileValue: .title
            case .reading, .button: .body
            }
        }
    }
}

private struct RoleFont: ViewModifier {
    @ScaledMetric private var size: CGFloat
    private let role: Theme.TextRole

    init(_ role: Theme.TextRole) {
        self.role = role
        _size = ScaledMetric(wrappedValue: role.size, relativeTo: role.style)
    }

    func body(content: Content) -> some View { content.font(.system(size: size, weight: role.weight)) }
}

private struct MotionModifier<V: Equatable>: ViewModifier {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let animation: Animation
    let value: V

    func body(content: Content) -> some View { content.animation(reduceMotion ? nil : animation, value: value) }
}

extension View {
    func textRole(_ role: Theme.TextRole) -> some View { modifier(RoleFont(role)) }

    /// Animates changes of `value`, unless Reduce Motion is on. No other animation in the app.
    func motion<V: Equatable>(_ value: V, _ animation: Animation = Theme.Motion.standard) -> some View {
        modifier(MotionModifier(animation: animation, value: value))
    }
}
