import SwiftUI

enum AppTab: String, CaseIterable, Identifiable {
    case vpn, locations, tools, settings
    var id: String { rawValue }
    var label: String {
        switch self {
        case .vpn: return "VPN"
        case .locations: return "Locations"
        case .tools: return "Tools"
        case .settings: return "Settings"
        }
    }
    var icon: String {
        switch self {
        case .vpn: return "shield.lefthalf.filled"
        case .locations: return "globe.asia.australia.fill"
        case .tools: return "wrench.and.screwdriver.fill"
        case .settings: return "gearshape.fill"
        }
    }
}

/// Text of a profile file to confirm before saving.
struct IncomingFile: Identifiable, Equatable {
    let id = UUID()
    var name: String
    var text: String
}

/// Sub-screens opened from Home and the tabs.
enum Route: String, Identifiable {
    case map, proton, proxy, details, wgImport
    var id: String { rawValue }
}

/// What's shown: the four tabs with Openlane's floating bar, the intro animation and the welcome tour.
@MainActor
final class Router: ObservableObject {
    static let shared = Router()
    @Published var tab: AppTab
    @Published var sheet: Route?
    /// A WireGuard file opened from Files, Mail or Share, waiting for the person to confirm it.
    @Published var incomingFile: IncomingFile?

    private init() {
        let d = UserDefaults.standard
        tab = AppTab(rawValue: d.string(forKey: "OLTab") ?? "") ?? .vpn
        sheet = Route(rawValue: d.string(forKey: "OLSheet") ?? "")
    }
}

struct RootView: View {
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var i18n = I18n.shared
    @ObservedObject private var router = Router.shared
    @ObservedObject private var vpn = VPNController.shared
    @Environment(\.colorScheme) private var systemScheme
    @State private var introDone = UserDefaults.standard.object(forKey: "OLIntro") != nil ? !UserDefaults.standard.bool(forKey: "OLIntro") : false

    private var dark: Bool {
        switch settings.appearance {
        case .auto: return systemScheme == .dark
        case .dark: return true
        case .light: return false
        }
    }

    var body: some View {
        let pal = Palette.make(settings.style, dark: dark)
        ZStack {
            Backdrop(tint: backdropTint(pal))
            ZStack(alignment: .bottom) {
                Group {
                    switch router.tab {
                    case .vpn: HomeView()
                    case .locations: LocationsView()
                    case .tools: ToolsView()
                    case .settings: SettingsView()
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .transition(.opacity)
                TabBar()
                    .padding(.horizontal, 16)
                    .padding(.bottom, 4)
            }
            if let t = vpn.toast {
                VStack {
                    Spacer()
                    ToastView(text: t).padding(.bottom, 96)
                }
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .task(id: t) {
                    try? await Task.sleep(nanoseconds: 3_200_000_000)
                    if vpn.toast == t { vpn.toast = nil }
                }
            }
            if !settings.onboarded && introDone {
                WelcomeView().transition(.opacity)
            }
            if !introDone {
                IntroView { withAnimation(.easeOut(duration: 0.35)) { introDone = true } }
                    .transition(.opacity)
            }
        }
        .environment(\.palette, pal)
        .preferredColorScheme(dark ? .dark : .light)
        .tint(pal.accent2)
        .id(i18n.lang)
        .sheet(item: $router.sheet) { route in
            Group {
                switch route {
                case .map: MapScreen()
                case .proton: NavigationStack { ProtonView() }
                case .proxy: NavigationStack { ProxyView() }
                case .details: ConnectionDetailsSheet().presentationDetents([.medium, .large])
                case .wgImport: WgImportSheet(file: router.incomingFile)
                }
            }
            .environment(\.palette, pal)
            .preferredColorScheme(dark ? .dark : .light)
            .tint(pal.accent2)
        }
        .onOpenURL { url in openFile(url) }
        .animation(.easeInOut(duration: 0.25), value: router.tab)
        .animation(.spring(response: 0.35, dampingFraction: 0.85), value: vpn.toast)
    }

    /// The first glow follows the VPN state (green when protected, amber while connecting).
    private func backdropTint(_ pal: Palette) -> Color? {
        guard pal.glowAlpha > 0 else { return nil }
        switch vpn.phase {
        case .connected: return pal.accent
        case .connecting: return Color.amber
        default: return nil
        }
    }

    private func openFile(_ url: URL) {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url), data.count < 256 * 1024 else { return }
        let text = String(decoding: data, as: UTF8.self)
        router.incomingFile = IncomingFile(name: url.lastPathComponent, text: text)
        router.sheet = .wgImport
    }
}

/// Openlane's floating tab bar.
struct TabBar: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var router = Router.shared
    @Namespace private var ns

    var body: some View {
        HStack(spacing: 4) {
            ForEach(AppTab.allCases) { tab in
                let on = router.tab == tab
                Button {
                    router.tab = tab
                } label: {
                    VStack(spacing: 3) {
                        Image(systemName: tab.icon).font(.system(size: 17, weight: .semibold))
                        LText(tab.label).font(.system(size: 11, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.8)
                    }
                    .foregroundColor(on ? pal.accent : pal.subtext)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                    .background {
                        if on {
                            RoundedRectangle(cornerRadius: 18, style: .continuous)
                                .fill(pal.accent.opacity(pal.dark ? 0.16 : 0.12))
                                .matchedGeometryEffect(id: "tab", in: ns)
                        }
                    }
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("tab-\(tab.rawValue)")
            }
        }
        .padding(6)
        .background(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .fill(.ultraThinMaterial)
                .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(pal.card.opacity(pal.dark ? 0.55 : 0.7)))
                .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(pal.line, lineWidth: 0.8))
                .shadow(color: .black.opacity(pal.dark ? 0.35 : 0.08), radius: 16, y: 6)
        )
        .animation(.spring(response: 0.35, dampingFraction: 0.8), value: router.tab)
    }
}
