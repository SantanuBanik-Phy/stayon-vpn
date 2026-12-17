import SwiftUI

/// A frosted card (or a solid one when the glass effect is off or the theme is Plain).
struct GlassCard<Content: View>: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared
    var padding: CGFloat = 16
    var radius: CGFloat = 22
    @ViewBuilder var content: () -> Content

    var body: some View {
        content()
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(background)
            .overlay(RoundedRectangle(cornerRadius: radius, style: .continuous).stroke(pal.line.opacity(pal.dark ? 1 : 0.9), lineWidth: 0.8))
            .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
    }

    @ViewBuilder private var background: some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        if settings.glassOn && !pal.isPlain {
            ZStack {
                shape.fill(.ultraThinMaterial)
                shape.fill((pal.dark ? Color.white : Color.white).opacity(pal.dark ? settings.glassOpacity * 0.6 : 0.35 + settings.glassOpacity))
            }
            .environment(\.colorScheme, pal.dark ? .dark : .light)
        } else {
            shape.fill(pal.card)
        }
    }
}

/// "SMART CONNECT" style section title with a small accent bar.
struct SectionTitle: View {
    @Environment(\.palette) private var pal
    let text: String
    var trailing: AnyView?

    init(_ text: String, trailing: AnyView? = nil) {
        self.text = text
        self.trailing = trailing
    }

    var body: some View {
        HStack(spacing: 8) {
            RoundedRectangle(cornerRadius: 2).fill(pal.accent2).frame(width: 3, height: 13)
            Text(verbatim: T(text).uppercased())
                .font(.system(size: 12, weight: .bold))
                .kerning(1.1)
                .foregroundColor(pal.accent2)
            Spacer()
            if let t = trailing { t }
        }
        .padding(.horizontal, 4)
        .padding(.top, 8)
    }
}

/// A round icon in a soft circle.
struct IconBadge: View {
    @Environment(\.palette) private var pal
    let system: String
    var color: Color?
    var size: CGFloat = 40

    var body: some View {
        let c = color ?? pal.accent2
        ZStack {
            Circle().fill(c.opacity(pal.dark ? 0.18 : 0.12))
            Image(systemName: system)
                .font(.system(size: size * 0.42, weight: .semibold))
                .foregroundColor(c)
        }
        .frame(width: size, height: size)
    }
}

/// Small stat tile (Time / Used / Download / Upload).
struct MiniStat: View {
    @Environment(\.palette) private var pal
    let icon: String
    let label: String
    let value: String
    var color: Color?

    var body: some View {
        HStack(spacing: 10) {
            IconBadge(system: icon, color: color, size: 30)
            VStack(alignment: .leading, spacing: 2) {
                LText(label).font(.system(size: 11)).foregroundColor(pal.subtext)
                Text(verbatim: value).font(.system(size: 15, weight: .semibold).monospacedDigit()).foregroundColor(pal.text)
                    .lineLimit(1).minimumScaleFactor(0.7)
            }
            Spacer(minLength: 0)
        }
        .padding(10)
        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(pal.faint))
    }
}

/// A capsule button used for actions inside cards.
struct PillButton: View {
    @Environment(\.palette) private var pal
    let title: String
    var icon: String?
    var filled = false
    var action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let i = icon { Image(systemName: i).font(.system(size: 13, weight: .semibold)) }
                LText(title).font(.system(size: 14, weight: .semibold)).lineLimit(1)
            }
            .padding(.vertical, 10)
            .frame(maxWidth: .infinity)
            .foregroundColor(filled ? .white : pal.accent2)
            .background(
                Capsule().fill(filled
                    ? AnyShapeStyle(LinearGradient(colors: [pal.accent2, pal.accent3], startPoint: .leading, endPoint: .trailing))
                    : AnyShapeStyle(pal.accent2.opacity(pal.dark ? 0.16 : 0.1)))
            )
        }
        .buttonStyle(PressScale())
    }
}

/// Buttons shrink a little while pressed.
struct PressScale: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.96 : 1)
            .animation(.spring(response: 0.25, dampingFraction: 0.7), value: configuration.isPressed)
    }
}

/// A row in a settings-like list.
struct RowLabel: View {
    @Environment(\.palette) private var pal
    let icon: String
    let title: String
    var subtitle: String?
    var color: Color?

    var body: some View {
        HStack(spacing: 12) {
            IconBadge(system: icon, color: color, size: 34)
            VStack(alignment: .leading, spacing: 2) {
                LText(title).font(.system(size: 15, weight: .semibold)).foregroundColor(pal.text)
                if let s = subtitle {
                    LText(s).font(.system(size: 12)).foregroundColor(pal.subtext).fixedSize(horizontal: false, vertical: true)
                }
            }
            Spacer(minLength: 0)
        }
    }
}

/// A toggle row.
struct ToggleRow: View {
    @Environment(\.palette) private var pal
    let icon: String
    let title: String
    var subtitle: String?
    @Binding var isOn: Bool

    var body: some View {
        Toggle(isOn: $isOn) {
            RowLabel(icon: icon, title: title, subtitle: subtitle)
        }
        .tint(pal.accent)
    }
}

/// A segmented chooser with the app's look.
struct Segmented<Option: Hashable>: View {
    @Environment(\.palette) private var pal
    let options: [Option]
    @Binding var selection: Option
    let label: (Option) -> String
    var icon: ((Option) -> String?)?

    var body: some View {
        HStack(spacing: 4) {
            ForEach(options, id: \.self) { o in
                let on = o == selection
                Button {
                    withAnimation(.spring(response: 0.3, dampingFraction: 0.8)) { selection = o }
                } label: {
                    HStack(spacing: 5) {
                        if let i = icon?(o) { Image(systemName: i).font(.system(size: 12, weight: .semibold)) }
                        Text(verbatim: T(label(o))).font(.system(size: 13, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.8)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 9)
                    .foregroundColor(on ? (pal.dark ? .black : .white) : pal.subtext)
                    .background(
                        Capsule().fill(on ? AnyShapeStyle(LinearGradient(colors: [pal.accent, pal.accent2], startPoint: .leading, endPoint: .trailing))
                                          : AnyShapeStyle(Color.clear))
                    )
                }
                .buttonStyle(.plain)
            }
        }
        .padding(4)
        .background(Capsule().fill(pal.faint))
    }
}

/// Ping bars + number.
struct PingBadge: View {
    @Environment(\.palette) private var pal
    let ms: Int?

    var body: some View {
        let c: Color = ms == nil ? pal.subtext : (ms! < 120 ? pal.good : (ms! < 250 ? pal.warn : pal.bad))
        let bars = ms == nil ? 0 : (ms! < 120 ? 4 : (ms! < 250 ? 3 : (ms! < 400 ? 2 : 1)))
        HStack(spacing: 4) {
            HStack(alignment: .bottom, spacing: 1.5) {
                ForEach(0..<4, id: \.self) { i in
                    RoundedRectangle(cornerRadius: 1)
                        .fill(i < bars ? c : pal.line)
                        .frame(width: 3, height: CGFloat(4 + i * 3))
                }
            }
            Text(verbatim: ms.map { "\($0) ms" } ?? "—").font(.system(size: 12, weight: .semibold).monospacedDigit()).foregroundColor(c)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .background(Capsule().fill(c.opacity(0.14)))
    }
}

/// A short message at the bottom of the screen.
struct ToastView: View {
    @Environment(\.palette) private var pal
    let text: String

    var body: some View {
        Text(verbatim: T(text))
            .font(.system(size: 14, weight: .medium))
            .foregroundColor(pal.dark ? .black : .white)
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(Capsule().fill(pal.dark ? Color.white.opacity(0.92) : Color.black.opacity(0.85)))
            .padding(.horizontal, 24)
    }
}

enum Fmt {
    static func bytes(_ b: UInt64) -> String {
        let d = Double(b)
        if d < 1024 { return "\(b) B" }
        if d < 1024 * 1024 { return String(format: "%.0f KB", d / 1024) }
        if d < 1024 * 1024 * 1024 { return String(format: "%.1f MB", d / 1024 / 1024) }
        return String(format: "%.2f GB", d / 1024 / 1024 / 1024)
    }

    static func rate(_ bps: Double) -> String {
        if bps < 1000 { return String(format: "%.0f bps", bps) }
        if bps < 1_000_000 { return String(format: "%.0f kbps", bps / 1000) }
        return String(format: "%.1f Mbps", bps / 1_000_000)
    }

    static func clock(_ secs: TimeInterval) -> String {
        let s = max(0, Int(secs))
        return String(format: "%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
    }

    static func duration(_ secs: TimeInterval) -> String {
        let s = Int(secs)
        if s < 60 { return "\(s) s" }
        if s < 3600 { return "\(s / 60) min" }
        return "\(s / 3600) h \((s / 60) % 60) min"
    }

    static func ago(_ date: Date?) -> String {
        guard let d = date else { return "never" }
        let s = Int(Date().timeIntervalSince(d))
        if s < 60 { return "just now" }
        if s < 3600 { return "\(s / 60) min ago" }
        if s < 86400 { return "\(s / 3600) h ago" }
        return "\(s / 86400) d ago"
    }
}
