import SwiftUI

struct HomeView: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var vpn = VPNController.shared
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var repo = ServerRepository.shared
    @ObservedObject private var router = Router.shared

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(spacing: 14) {
                HomeHeader()
                ServiceSwitch()
                PowerSection()
                if settings.service == .proxy || vpn.currentMode == .proxy && vpn.isOn {
                    ProxyHomeCard()
                } else {
                    if let summary = vpn.lastSummary, !vpn.isOn {
                        SessionSummaryCard(record: summary)
                    }
                    LocationCard()
                    if vpn.phase == .connected {
                        LiveCard()
                    }
                    RouteMapCard()
                    RecentRow()
                    SmartConnect()
                    FastestList()
                }
                Text(verbatim: T("No ads") + " · " + T("No account needed") + " · " + T("No time limits"))
                    .font(.system(size: 12))
                    .foregroundColor(pal.subtext)
                    .padding(.top, 4)
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 110)
        }
        .refreshable { await repo.refresh() }
        .task {
            await repo.refreshIfStale()
            await ProtonServers.shared.refreshIfStale()
        }
    }
}

// MARK: Header

struct HomeHeader: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var vpn = VPNController.shared
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var router = Router.shared

    private var status: (String, Color) {
        if vpn.pausedUntil != nil { return (T("Paused"), pal.warn) }
        switch vpn.phase {
        case .connected:
            if vpn.currentMode == .proxy { return (T("Proxy on"), pal.good) }
            return (T("Protected") + (vpn.current.map { " · " + $0.countryName } ?? ""), pal.good)
        case .connecting: return (T("Connecting…"), pal.warn)
        default: return (T("Free VPN") + " · " + T("no sign-up"), pal.subtext)
        }
    }

    var body: some View {
        HStack(spacing: 12) {
            ShiningMark(tile: true)
                .frame(width: 44, height: 44)
                .shadow(color: pal.accent3.opacity(0.35), radius: 10)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: "Openlane")
                    .font(.system(size: 24, weight: .bold, design: .rounded))
                    .foregroundStyle(LinearGradient(colors: [pal.accent, pal.accent2, pal.accent3], startPoint: .leading, endPoint: .trailing))
                HStack(spacing: 6) {
                    Circle().fill(status.1).frame(width: 7, height: 7)
                    Text(verbatim: status.0).font(.system(size: 12, weight: .medium)).foregroundColor(pal.subtext).lineLimit(1)
                }
            }
            Spacer()
            CircleIconButton(system: pal.dark ? "sun.max.fill" : "moon.fill") {
                settings.appearance = pal.dark ? .light : .dark
            }
            CircleIconButton(system: "paintpalette.fill") {
                router.tab = .settings
            }
        }
        .padding(.top, 8)
    }
}

struct CircleIconButton: View {
    @Environment(\.palette) private var pal
    let system: String
    var action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: system)
                .font(.system(size: 16, weight: .semibold))
                .foregroundColor(pal.accent2)
                .frame(width: 40, height: 40)
                .background(Circle().fill(pal.faint))
                .overlay(Circle().stroke(pal.line, lineWidth: 0.8))
        }
        .buttonStyle(PressScale())
    }
}

// MARK: Service switch

struct ServiceSwitch: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var vpn = VPNController.shared
    @Namespace private var ns

    var body: some View {
        HStack(spacing: 4) {
            ForEach(ServiceMode.allCases) { m in
                let on = settings.service == m
                Button {
                    guard settings.service != m else { return }
                    if vpn.isOn { vpn.disconnect() }
                    withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) { settings.service = m }
                } label: {
                    VStack(spacing: 4) {
                        Image(systemName: m.icon).font(.system(size: 15, weight: .semibold))
                        LText(m.label).font(.system(size: 12, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.75)
                    }
                    .foregroundColor(on ? (pal.dark ? .black : .white) : pal.subtext)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background {
                        if on {
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .fill(LinearGradient(colors: [pal.accent, pal.accent2], startPoint: .topLeading, endPoint: .bottomTrailing))
                                .matchedGeometryEffect(id: "svc", in: ns)
                                .shadow(color: pal.accent.opacity(0.35), radius: 10, y: 3)
                        }
                    }
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("service-\(m.rawValue)")
            }
        }
        .padding(5)
        .background(RoundedRectangle(cornerRadius: 20, style: .continuous).fill(pal.faint))
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(pal.line, lineWidth: 0.8))
    }
}

// MARK: Power button and status

struct PowerSection: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var vpn = VPNController.shared
    @ObservedObject private var settings = AppSettings.shared

    private var proxyMode: Bool { settings.service == .proxy }

    private var title: String {
        if vpn.pausedUntil != nil { return "Paused" }
        switch vpn.phase {
        case .connected: return proxyMode ? "Proxy on" : "Protected"
        case .connecting: return "Connecting…"
        case .disconnecting: return "Disconnecting…"
        case .failed: return proxyMode ? "Proxy off" : "Not protected"
        case .idle: return proxyMode ? "Proxy off" : "Not protected"
        }
    }

    var body: some View {
        VStack(spacing: 10) {
            PowerButton(phase: vpn.phase) { vpn.toggle() }
                .frame(width: 190, height: 190)
                .padding(.top, 6)
                .accessibilityIdentifier("power")
            LText(title)
                .font(.system(size: 28, weight: .bold))
                .foregroundColor(vpn.phase == .connected ? pal.good : pal.text)
            subline
        }
        .padding(.vertical, 6)
    }

    @ViewBuilder private var subline: some View {
        if let until = vpn.pausedUntil {
            TimelineView(.periodic(from: .now, by: 1)) { tl in
                Text(verbatim: T("Back on in") + " " + Fmt.clock(until.timeIntervalSince(tl.date)))
                    .font(.system(size: 15, weight: .medium).monospacedDigit()).foregroundColor(pal.subtext)
            }
        } else {
            switch vpn.phase {
            case .connected:
                TimelineView(.periodic(from: .now, by: 1)) { tl in
                    Text(verbatim: Fmt.clock(tl.date.timeIntervalSince(vpn.connectedAt ?? tl.date)))
                        .font(.system(size: 16, weight: .semibold).monospacedDigit()).kerning(1.5).foregroundColor(pal.subtext)
                }
            case .connecting:
                Text(verbatim: vpn.attemptText ?? T("Connecting…")).font(.system(size: 14)).foregroundColor(pal.subtext)
                    .multilineTextAlignment(.center)
            case .failed(let msg):
                Text(verbatim: T(msg)).font(.system(size: 14, weight: .medium)).foregroundColor(pal.bad)
                    .multilineTextAlignment(.center).padding(.horizontal, 20)
            default:
                LText(proxyMode ? "Tap to send every app through your proxy" : "Tap to connect")
                    .font(.system(size: 14)).foregroundColor(pal.subtext)
            }
        }
    }
}

/// The big round button: bright brand colours always (never a dim red), a turning arc while
/// connecting, a soft glow when protected.
struct PowerButton: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared
    let phase: VPNPhase
    var action: () -> Void
    @State private var spin = false

    var body: some View {
        Button(action: action) {
            ZStack {
                Circle()
                    .fill(RadialGradient(colors: [glowColor.opacity(phase == .connected ? 0.45 : 0.22), .clear], center: .center, startRadius: 40, endRadius: 110))
                    .scaleEffect(1.25)
                Circle()
                    .stroke(AngularGradient(colors: [pal.accent, pal.accent2, pal.accent3, pal.accent], center: .center), lineWidth: 3)
                    .opacity(0.9)
                if phase == .connecting || phase == .disconnecting {
                    Circle()
                        .trim(from: 0, to: 0.28)
                        .stroke(Color.white.opacity(0.9), style: StrokeStyle(lineWidth: 4, lineCap: .round))
                        .rotationEffect(.degrees(spin ? 360 : 0))
                        .animation(.linear(duration: 1.1).repeatForever(autoreverses: false), value: spin)
                        .onAppear { spin = true }
                        .onDisappear { spin = false }
                }
                Circle()
                    .fill(innerFill)
                    .padding(22)
                    .shadow(color: glowColor.opacity(0.5), radius: phase == .connected ? 24 : 10)
                Circle()
                    .stroke(Color.white.opacity(pal.dark ? 0.25 : 0.6), lineWidth: 1)
                    .padding(22)
                Image(systemName: "power")
                    .font(.system(size: 54, weight: .medium))
                    .foregroundColor(phase == .connected ? Color(hex: 0x0B1220) : .white)
            }
        }
        .buttonStyle(PressScale())
        .disabled(phase == .disconnecting)
    }

    private var glowColor: Color { phase == .connected ? pal.accent : pal.accent2 }

    private var innerFill: some ShapeStyle {
        if phase == .connected {
            return LinearGradient(colors: [pal.accent, pal.accent2], startPoint: .topLeading, endPoint: .bottomTrailing)
        }
        return LinearGradient(colors: [pal.accent2, pal.accent3], startPoint: .topLeading, endPoint: .bottomTrailing)
    }
}
