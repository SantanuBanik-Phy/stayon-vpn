import SwiftUI

extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(.sRGB,
                  red: Double((hex >> 16) & 0xFF) / 255,
                  green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255,
                  opacity: alpha)
    }

    static let mint = Color(hex: 0x3DF5C8)
    static let azure = Color(hex: 0x4C7DFF)
    static let amber = Color(hex: 0xFFB547)
    static let coral = Color(hex: 0xFF5C7A)
    static let violet = Color(hex: 0x8B5CF6)
}

/// Everything a theme changes: the backdrop, the glow blobs and the accent colours (same values as Android).
struct Palette: Equatable {
    var style: ThemeStyle
    var dark: Bool
    var base: [Color]
    var glow: [Color]
    var accent: Color
    var accent2: Color
    var accent3: Color
    var glowAlpha: Double

    var gradient: [Color] { [accent, accent2, accent3] }
    var text: Color { dark ? Color(hex: 0xE9ECFA) : Color(hex: 0x12152B) }
    var subtext: Color { dark ? Color(hex: 0xADB4D3) : Color(hex: 0x555B78) }
    var faint: Color { dark ? Color.white.opacity(0.08) : Color.black.opacity(0.06) }
    var line: Color { dark ? Color.white.opacity(0.12) : Color(hex: 0xDCE0EE) }
    var good: Color { dark ? Color(hex: 0x3DF5C8) : Color(hex: 0x0E9F7E) }
    var warn: Color { dark ? Color(hex: 0xFFB547) : Color(hex: 0xC77700) }
    var bad: Color { dark ? Color(hex: 0xFF5C7A) : Color(hex: 0xD0294A) }
    var isPlain: Bool { style == .plain }

    /// Solid card colour (when the glass effect is off, and under glass in light mode).
    var card: Color {
        if isPlain { return dark ? Color(hex: 0x1A1B21) : Color(hex: 0xF4F5F8) }
        return dark ? Color(hex: 0x141B36) : Color.white
    }

    static func make(_ style: ThemeStyle, dark: Bool) -> Palette {
        func p(_ base: [UInt32], _ glow: [UInt32], _ acc: [UInt32], _ alpha: Double? = nil) -> Palette {
            Palette(style: style, dark: dark, base: base.map { Color(hex: $0) }, glow: glow.map { Color(hex: $0) },
                    accent: Color(hex: acc[0]), accent2: Color(hex: acc[1]), accent3: Color(hex: acc[2]),
                    glowAlpha: alpha ?? (dark ? 0.55 : 0.36))
        }
        if dark {
            switch style {
            case .aurora: return p([0x050817, 0x0A0F2C, 0x120B2E], [0x8B5CF6, 0x4C7DFF, 0xFF4FA3, 0x8B5CF6], [0x3DF5C8, 0x4C7DFF, 0x8B5CF6])
            case .plain: return p([0x0F1014, 0x0F1014, 0x0F1014], [0x0F1014, 0x0F1014, 0x0F1014, 0x0F1014], [0x2FD9B9, 0x4C7DFF, 0x8B5CF6], 0)
            case .midnight: return p([0x000000, 0x000000, 0x04050B], [0x1E3A8A, 0x0891B2, 0x4C1D95, 0x1E40AF], [0x22E4FF, 0x3B82F6, 0x8B5CF6], 0.32)
            case .ocean: return p([0x021526, 0x03233C, 0x052E4C], [0x0077B6, 0x00B4D8, 0x48CAE4, 0x023E8A], [0x2EF2E0, 0x38BDF8, 0x6366F1])
            case .sunset: return p([0x170A1F, 0x2A0D2C, 0x3A1222], [0xFF6B6B, 0xFF8E3C, 0xD63384, 0x7B2CBF], [0xFFB86B, 0xFF5E8A, 0xB44CFF])
            case .emerald: return p([0x03130C, 0x072319, 0x0A2B1D], [0x10B981, 0x14B8A6, 0x84CC16, 0x0F766E], [0x6CFFB0, 0x2DD4BF, 0xC6F432])
            case .royal: return p([0x0D0905, 0x191108, 0x140E22], [0xD4A017, 0xB45309, 0x6D28D9, 0xA16207], [0xFFD37A, 0xF59E0B, 0xC084FC], 0.45)
            case .neon: return p([0x0A0014, 0x12001F, 0x00101A], [0xFF00C8, 0x00E5FF, 0x7C3AED, 0xFF2BD6], [0xFF3FD8, 0x00F0FF, 0xF9F871], 0.5)
            case .frost: return p([0x06121F, 0x0A1A2E, 0x0E1F38], [0x38BDF8, 0x818CF8, 0x7DD3FC, 0x6366F1], [0x7DD3FC, 0x60A5FA, 0xA78BFA], 0.42)
            case .blossom: return p([0x1A0A16, 0x240C1F, 0x1F0D24], [0xF472B6, 0xC084FC, 0xFB923C, 0xFB7185], [0xF9A8D4, 0xD8B4FE, 0xFDBA74], 0.45)
            }
        }
        switch style {
        case .aurora: return p([0xEFF3FF, 0xF4F0FF, 0xEAF7FF], [0x8B5CF6, 0x4C7DFF, 0xFF4FA3, 0x8B5CF6], [0x00866E, 0x3557D6, 0x7C3AED])
        case .plain: return p([0xFFFFFF, 0xFFFFFF, 0xFFFFFF], [0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF], [0x0FB5A0, 0x3366FF, 0x7C4DFF], 0)
        case .midnight: return p([0xF3F5FA, 0xECEFF6, 0xF4F4FA], [0x93C5FD, 0x67E8F9, 0xC4B5FD, 0x93C5FD], [0x0E7490, 0x1D4ED8, 0x6D28D9], 0.3)
        case .ocean: return p([0xE6F7FB, 0xE9F5FF, 0xEAF2FF], [0x38BDF8, 0x22D3EE, 0x93C5FD, 0x60A5FA], [0x0F8C83, 0x0369A1, 0x4F46E5])
        case .sunset: return p([0xFFF3EC, 0xFFEFF3, 0xFFF1E6], [0xFF8A80, 0xFFB074, 0xF472B6, 0xC084FC], [0xD9480F, 0xE11D48, 0x9333EA])
        case .emerald: return p([0xECFDF5, 0xEFFBF6, 0xF3FCE8], [0x34D399, 0x2DD4BF, 0xBEF264, 0x5EEAD4], [0x047857, 0x0F766E, 0x4D7C0F])
        case .royal: return p([0xFFF9EB, 0xFFF6E5, 0xF7F1FF], [0xFCD34D, 0xFDBA74, 0xC4B5FD, 0xFDE68A], [0xA16207, 0xB45309, 0x7E22CE])
        case .neon: return p([0xFDF0FF, 0xF0FBFF, 0xFBF2FF], [0xF0ABFC, 0x67E8F9, 0xC4B5FD, 0xF9A8D4], [0xC026D3, 0x0891B2, 0x7C3AED])
        case .frost: return p([0xE8F4FF, 0xEEF6FF, 0xF2F8FF], [0x7DD3FC, 0xA5B4FC, 0xBAE6FD, 0x93C5FD], [0x0369A1, 0x2563EB, 0x7C3AED])
        case .blossom: return p([0xFFF1F5, 0xFDF2FF, 0xFFF7ED], [0xF472B6, 0xC084FC, 0xFDBA74, 0xFB7185], [0xDB2777, 0x9333EA, 0xF97316])
        }
    }
}

private struct PaletteKey: EnvironmentKey {
    static let defaultValue = Palette.make(.aurora, dark: true)
}

extension EnvironmentValues {
    var palette: Palette {
        get { self[PaletteKey.self] }
        set { self[PaletteKey.self] = newValue }
    }
}

/// The aurora backdrop: the theme's gradient with slow, soft glow blobs.
struct Backdrop: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared
    var tint: Color?

    var body: some View {
        ZStack {
            LinearGradient(colors: pal.base, startPoint: .top, endPoint: .bottom)
            if pal.glowAlpha > 0 {
                if settings.motion {
                    TimelineView(.animation(minimumInterval: 1 / 20)) { tl in
                        blobs(t: tl.date.timeIntervalSinceReferenceDate)
                    }
                } else {
                    blobs(t: 0)
                }
            }
        }
        .ignoresSafeArea()
    }

    private func blobs(t: Double) -> some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            ZStack {
                blob(tint ?? pal.glow[0], size: w * 1.1, x: w * (0.15 + 0.08 * sin(t / 7)), y: h * (0.12 + 0.04 * cos(t / 9)))
                blob(pal.glow[1], size: w * 0.95, x: w * (0.95 + 0.06 * cos(t / 8)), y: h * (0.38 + 0.05 * sin(t / 6)))
                blob(pal.glow[2], size: w * 0.9, x: w * (0.1 + 0.07 * sin(t / 10)), y: h * (0.78 + 0.04 * cos(t / 7)))
                blob(pal.glow[3], size: w * 0.7, x: w * (0.85 + 0.05 * sin(t / 11)), y: h * (0.95 + 0.03 * cos(t / 8)))
            }
        }
    }

    private func blob(_ c: Color, size: CGFloat, x: CGFloat, y: CGFloat) -> some View {
        Circle()
            .fill(RadialGradient(colors: [c.opacity(pal.glowAlpha), c.opacity(0)], center: .center, startRadius: 0, endRadius: size / 2))
            .frame(width: size, height: size)
            .position(x: x, y: y)
    }
}
