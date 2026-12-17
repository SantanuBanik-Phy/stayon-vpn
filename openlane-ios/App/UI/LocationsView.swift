import SwiftUI

struct LocationsView: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var repo = ServerRepository.shared
    @ObservedObject private var proton = ProtonServers.shared
    @ObservedObject private var account = ProtonAccount.shared
    @ObservedObject private var wg = WgProfiles.shared
    @ObservedObject private var vpn = VPNController.shared
    @ObservedObject private var router = Router.shared
    @State private var query = ""
    @State private var expanded: String?
    @State private var provider: ServiceMode = AppSettings.shared.service == .proton ? .proton : .free

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        LText("Locations").font(.system(size: 30, weight: .bold)).foregroundColor(pal.text)
                        Text(verbatim: subtitle).font(.system(size: 12)).foregroundColor(pal.subtext).lineLimit(2)
                    }
                    Spacer()
                    CircleIconButton(system: "map.fill") { router.sheet = .map }
                    CircleIconButton(system: "arrow.clockwise") {
                        Task {
                            if provider == .proton { await proton.refresh(); await proton.measure() } else { await repo.refresh(); await repo.measurePing() }
                        }
                    }
                }
                .padding(.top, 8)
                Segmented(options: [ServiceMode.free, ServiceMode.proton], selection: $provider, label: { $0.label }, icon: { $0.icon })
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass").foregroundColor(pal.subtext)
                    TextField(T("Search countries"), text: $query)
                        .textInputAutocapitalization(.never)
                        .disableAutocorrection(true)
                        .foregroundColor(pal.text)
                    if !query.isEmpty {
                        Button { query = "" } label: { Image(systemName: "xmark.circle.fill").foregroundColor(pal.subtext) }
                    }
                }
                .padding(12)
                .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(pal.faint))
                if provider == .free { freeList } else { protonList }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 110)
        }
        .refreshable {
            if provider == .proton { await proton.refresh() } else { await repo.refresh() }
        }
        .task {
            await repo.refreshIfStale()
            if repo.livePing.isEmpty { await repo.measurePing() }
        }
        .task(id: provider) {
            if provider == .proton && proton.ping.isEmpty { await proton.measure() }
        }
    }

    private var subtitle: String {
        if provider == .proton {
            return T("\(proton.countryCount) countries · Proton VPN")
        }
        if repo.loading && repo.servers.isEmpty { return T("Loading free servers…") }
        let countries = Set(repo.servers.map(\.countryCode)).count
        return T("\(repo.servers.count) free servers in \(countries) countries · updated \(Fmt.ago(repo.updatedAt))")
    }

    private func matches(_ code: String) -> Bool {
        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
        if q.isEmpty { return true }
        return Countries.name(code).lowercased().contains(q) || code.lowercased() == q
            || (Locale(identifier: "en").localizedString(forRegionCode: code) ?? "").lowercased().contains(q)
    }

    private func connect(_ t: Target, _ mode: ServiceMode) {
        settings.service = mode
        vpn.reconnect(to: t, mode: mode)
        router.tab = .vpn
    }

    // MARK: Free

    @ViewBuilder private var freeList: some View {
        if let err = repo.error {
            Text(verbatim: T(err)).font(.system(size: 13)).foregroundColor(pal.warn)
        }
        GlassCard(padding: 6) {
            Button { connect(.best, .free) } label: {
                HStack(spacing: 12) {
                    IconBadge(system: "bolt.fill", color: pal.warn, size: 40)
                    VStack(alignment: .leading, spacing: 2) {
                        LText("Fastest location").font(.system(size: 15, weight: .semibold)).foregroundColor(pal.text)
                        LText("Picked by speed, ping and load").font(.system(size: 12)).foregroundColor(pal.subtext)
                    }
                    Spacer()
                    Image(systemName: "chevron.right").foregroundColor(pal.subtext)
                }
                .padding(10)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        let groups = repo.countries.filter { matches($0.code) }
        let offline = ServerRepository.featured.filter { c in !groups.contains { $0.code == c } && matches(c) }
        if repo.servers.isEmpty && repo.loading {
            HStack { Spacer(); ProgressView(); Spacer() }.padding(30)
        }
        GlassCard(padding: 6) {
            VStack(spacing: 0) {
                ForEach(groups) { g in
                    countryRow(code: g.code, count: g.count, ping: g.bestPing)
                    if expanded == g.code {
                        ForEach(repo.servers.filter { $0.countryCode == g.code }.sorted { repo.rank($0) > repo.rank($1) }) { s in
                            serverRow(s)
                        }
                    }
                    Divider().overlay(pal.line).padding(.leading, 56)
                }
                ForEach(offline, id: \.self) { c in
                    HStack(spacing: 12) {
                        Text(verbatim: Countries.flag(c)).font(.system(size: 26)).frame(width: 40)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(verbatim: Countries.name(c)).font(.system(size: 15, weight: .semibold)).foregroundColor(pal.text.opacity(0.6))
                            LText("Offline for now · Openlane keeps looking").font(.system(size: 12)).foregroundColor(pal.subtext)
                        }
                        Spacer()
                    }
                    .padding(10)
                }
            }
        }
    }

    private func countryRow(code: String, count: Int, ping: Int?) -> some View {
        HStack(spacing: 12) {
            Button { connect(.country(code), .free) } label: {
                HStack(spacing: 12) {
                    Text(verbatim: Countries.flag(code)).font(.system(size: 26)).frame(width: 40)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: Countries.name(code)).font(.system(size: 15, weight: .semibold)).foregroundColor(pal.text)
                        Text(verbatim: T(count == 1 ? "1 server" : "\(count) servers")).font(.system(size: 12)).foregroundColor(pal.subtext)
                    }
                    Spacer()
                    PingBadge(ms: ping)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            Button {
                withAnimation(.spring(response: 0.3, dampingFraction: 0.85)) { expanded = expanded == code ? nil : code }
                if expanded == code {
                    Task { await repo.measurePing(repo.servers.filter { $0.countryCode == code }) }
                }
            } label: {
                Image(systemName: "chevron.down")
                    .rotationEffect(.degrees(expanded == code ? 180 : 0))
                    .foregroundColor(pal.subtext)
                    .frame(width: 30, height: 30)
            }
            .buttonStyle(.plain)
        }
        .padding(10)
        .contextMenu {
            Button { settings.togglePin(code) } label: {
                Label(T(settings.pinned.contains(code) ? "Unpin" : "Pin"), systemImage: "pin")
            }
        }
    }

    private func serverRow(_ s: Server) -> some View {
        Button { connect(.single(s.id), .free) } label: {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: s.shortName).font(.system(size: 14, weight: .semibold)).foregroundColor(pal.text)
                    Text(verbatim: "\(s.proto.label) · \(String(format: "%.0f", s.speedMbps)) Mbps · \(s.sessions) " + T("users") + (s.lastSeen.map { " · " + T("seen") + " " + T(Fmt.ago($0)) } ?? ""))
                        .font(.system(size: 11)).foregroundColor(pal.subtext).lineLimit(1)
                }
                Spacer()
                PingBadge(ms: repo.livePing[s.id] ?? (s.pingMs > 0 ? s.pingMs : nil))
            }
            .padding(.vertical, 8)
            .padding(.leading, 62)
            .padding(.trailing, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    // MARK: Proton

    @ViewBuilder private var protonList: some View {
        if !account.hasLogin && wg.entries.isEmpty {
            GlassCard {
                VStack(alignment: .leading, spacing: 10) {
                    RowLabel(icon: "person.badge.key.fill", title: "Add your Proton login",
                             subtitle: "Free plan: 10 countries including Singapore and Japan. Paid plans: every country, including India, UK and Bangladesh.")
                    PillButton(title: "Set up Proton VPN", icon: "arrow.right", filled: true) { router.sheet = .proton }
                }
            }
        }
        if !wg.entries.isEmpty {
            SectionTitle("WireGuard files")
            GlassCard(padding: 6) {
                VStack(spacing: 0) {
                    ForEach(wg.entries) { e in
                        Button { connect(.single("wg:" + e.id), .proton) } label: {
                            HStack(spacing: 12) {
                                Text(verbatim: e.countryCode.isEmpty ? "🔐" : Countries.flag(e.countryCode)).font(.system(size: 24)).frame(width: 40)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(verbatim: e.name).font(.system(size: 15, weight: .semibold)).foregroundColor(pal.text)
                                    Text(verbatim: "WireGuard · \(e.host)").font(.system(size: 12)).foregroundColor(pal.subtext).lineLimit(1)
                                }
                                Spacer()
                                Image(systemName: "bolt.horizontal.fill").foregroundColor(pal.good)
                            }
                            .padding(10)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        SectionTitle(account.plan == .paid ? "All \(proton.countryCount) Proton countries" : "Proton countries")
        GlassCard(padding: 6) {
            VStack(spacing: 0) {
                Button { connect(.proton(nil), .proton) } label: {
                    HStack(spacing: 12) {
                        IconBadge(system: "bolt.fill", color: pal.warn, size: 40)
                        LText("Fastest Proton server").font(.system(size: 15, weight: .semibold)).foregroundColor(pal.text)
                        Spacer()
                        if proton.pinging { ProgressView().scaleEffect(0.8) }
                    }
                    .padding(10)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                ForEach(proton.countries.filter { matches($0.code) }) { g in
                    Divider().overlay(pal.line).padding(.leading, 56)
                    Button { connect(.proton(g.code), .proton) } label: {
                        HStack(spacing: 12) {
                            Text(verbatim: Countries.flag(g.code)).font(.system(size: 26)).frame(width: 40)
                            VStack(alignment: .leading, spacing: 2) {
                                HStack(spacing: 6) {
                                    Text(verbatim: Countries.name(g.code)).font(.system(size: 15, weight: .semibold)).foregroundColor(pal.text)
                                    Text(verbatim: g.paidOnly ? "PLUS" : "FREE")
                                        .font(.system(size: 9, weight: .heavy))
                                        .foregroundColor(g.paidOnly ? pal.accent3 : pal.good)
                                        .padding(.horizontal, 5).padding(.vertical, 2)
                                        .background(Capsule().fill((g.paidOnly ? pal.accent3 : pal.good).opacity(0.15)))
                                }
                                Text(verbatim: T(g.servers.count == 1 ? "1 server" : "\(g.servers.count) servers") + (g.cities.isEmpty ? "" : " · " + g.cities.prefix(3).joined(separator: ", ")))
                                    .font(.system(size: 12)).foregroundColor(pal.subtext).lineLimit(1)
                            }
                            Spacer()
                            PingBadge(ms: g.bestPing)
                        }
                        .padding(10)
                        .contentShape(Rectangle())
                        .opacity(g.paidOnly && account.plan == .free ? 0.5 : 1)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}
