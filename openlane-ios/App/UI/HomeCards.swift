import SwiftUI

// MARK: Location

struct LocationCard: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var vpn = VPNController.shared
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var repo = ServerRepository.shared
    @ObservedObject private var router = Router.shared

    private var target: Target { Target.decode(settings.lastTarget) }

    private var selectedTitle: String {
        switch target {
        case .best: return settings.service == .proton ? T("Fastest Proton server") : T("Fastest location")
        case .country(let c): return Countries.name(c)
        case .proton(let c): return c.map { Countries.name($0) } ?? T("Fastest Proton server")
        case .single(let id):
            if id.hasPrefix("wg:") { return WgProfiles.shared.entries.first { "wg:" + $0.id == id }?.name ?? "WireGuard" }
            return repo.find(id)?.countryName ?? ProtonServers.shared.byId(id)?.countryName ?? T("Fastest location")
        }
    }

    private var selectedFlag: String? {
        switch target {
        case .country(let c): return Countries.flag(c)
        case .proton(let c): return c.map { Countries.flag($0) }
        case .single(let id): return (repo.find(id) ?? ProtonServers.shared.byId(id)).map(\.flag)
        default: return nil
        }
    }

    var body: some View {
        GlassCard {
            if (vpn.phase == .connected || vpn.phase == .connecting), let s = vpn.current {
                VStack(spacing: 14) {
                    HStack(spacing: 12) {
                        Text(verbatim: s.flag).font(.system(size: 30))
                            .frame(width: 46, height: 46)
                            .background(Circle().fill(pal.faint))
                        VStack(alignment: .leading, spacing: 2) {
                            LText(vpn.phase == .connected ? "Connected location" : "Connecting to").font(.system(size: 12)).foregroundColor(pal.subtext)
                            Text(verbatim: s.city.isEmpty ? s.countryName : "\(s.countryName) · \(s.city)")
                                .font(.system(size: 18, weight: .bold)).foregroundColor(pal.text).lineLimit(1)
                            Text(verbatim: s.shortName + " · " + s.protoLabel).font(.system(size: 12)).foregroundColor(pal.subtext).lineLimit(1)
                        }
                        Spacer(minLength: 4)
                        PingBadge(ms: repo.livePing[s.id] ?? ProtonServers.shared.ping[s.name] ?? (s.pingMs > 0 ? s.pingMs : nil))
                    }
                    .contentShape(Rectangle())
                    .onTapGesture { router.tab = .locations }
                    HStack(spacing: 10) {
                        PillButton(title: "Next server", icon: "forward.end.fill") { vpn.nextServer() }
                        Menu {
                            Button { vpn.pause(minutes: 5) } label: { Label(T("5 min"), systemImage: "pause.fill") }
                            Button { vpn.pause(minutes: 15) } label: { Label(T("15 min"), systemImage: "pause.fill") }
                            Button { vpn.pause(minutes: 60) } label: { Label(T("1 hour"), systemImage: "pause.fill") }
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: "pause.fill").font(.system(size: 13, weight: .semibold))
                                LText("Pause").font(.system(size: 14, weight: .semibold))
                            }
                            .padding(.vertical, 10)
                            .frame(maxWidth: .infinity)
                            .foregroundColor(pal.accent2)
                            .background(Capsule().fill(pal.accent2.opacity(pal.dark ? 0.16 : 0.1)))
                        }
                    }
                }
            } else {
                Button { router.tab = .locations } label: {
                    HStack(spacing: 12) {
                        if let f = selectedFlag {
                            Text(verbatim: f).font(.system(size: 28)).frame(width: 46, height: 46).background(Circle().fill(pal.faint))
                        } else {
                            IconBadge(system: "bolt.fill", color: pal.warn, size: 46)
                        }
                        VStack(alignment: .leading, spacing: 2) {
                            LText("Selected location").font(.system(size: 12)).foregroundColor(pal.subtext)
                            Text(verbatim: selectedTitle).font(.system(size: 18, weight: .bold)).foregroundColor(pal.text).lineLimit(1)
                            LText(settings.service == .proton ? "Your Proton login or WireGuard files" : "Picked by speed, ping and load")
                                .font(.system(size: 12)).foregroundColor(pal.subtext).lineLimit(1)
                        }
                        Spacer(minLength: 4)
                        HStack(spacing: 2) {
                            LText("Change").font(.system(size: 14, weight: .semibold))
                            Image(systemName: "chevron.right").font(.system(size: 12, weight: .bold))
                        }
                        .foregroundColor(pal.accent2)
                    }
                }
                .buttonStyle(.plain)
            }
        }
    }
}

// MARK: Live numbers

struct LiveCard: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var vpn = VPNController.shared
    @ObservedObject private var router = Router.shared

    var body: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 10) {
                    IconBadge(system: vpn.exitVerified ? "checkmark.seal.fill" : "network", color: vpn.exitVerified ? pal.good : pal.accent2, size: 36)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: T("Your IP") + "  " + (vpn.exit?.ip ?? "…"))
                            .font(.system(size: 15, weight: .semibold).monospacedDigit()).foregroundColor(pal.text).lineLimit(1)
                        Text(verbatim: [vpn.exit?.place ?? "", vpn.exit?.org ?? ""].filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(.system(size: 12)).foregroundColor(pal.subtext).lineLimit(1)
                    }
                    Spacer(minLength: 4)
                    if vpn.exitVerified {
                        LText("Verified").font(.system(size: 11, weight: .bold)).foregroundColor(pal.good)
                            .padding(.horizontal, 8).padding(.vertical, 4)
                            .background(Capsule().fill(pal.good.opacity(0.15)))
                    }
                }
                TimelineView(.periodic(from: .now, by: 1)) { tl in
                    let secs = tl.date.timeIntervalSince(vpn.connectedAt ?? tl.date)
                    VStack(spacing: 8) {
                        HStack(spacing: 8) {
                            MiniStat(icon: "clock.fill", label: "Time", value: Fmt.clock(secs), color: pal.accent3)
                            MiniStat(icon: "chart.pie.fill", label: "Used", value: Fmt.bytes(vpn.stats.rx + vpn.stats.tx), color: pal.warn)
                        }
                        HStack(spacing: 8) {
                            MiniStat(icon: "arrow.down", label: "Download", value: Fmt.rate(vpn.downBps), color: pal.good)
                            MiniStat(icon: "arrow.up", label: "Upload", value: Fmt.rate(vpn.upBps), color: pal.accent2)
                        }
                    }
                }
                Sparkline(values: vpn.spark).frame(height: 36)
            }
        }
        .onTapGesture { router.sheet = .details }
    }
}

struct Sparkline: View {
    @Environment(\.palette) private var pal
    let values: [Double]

    var body: some View {
        GeometryReader { geo in
            let maxV = max(values.max() ?? 1, 1)
            let pts: [CGPoint] = values.enumerated().map { i, v in
                CGPoint(x: geo.size.width * CGFloat(i) / CGFloat(max(values.count - 1, 1)),
                        y: geo.size.height * (1 - CGFloat(v / maxV) * 0.9))
            }
            ZStack {
                Path { p in
                    guard let first = pts.first else { return }
                    p.move(to: CGPoint(x: first.x, y: geo.size.height))
                    for pt in pts { p.addLine(to: pt) }
                    p.addLine(to: CGPoint(x: pts.last!.x, y: geo.size.height))
                    p.closeSubpath()
                }
                .fill(LinearGradient(colors: [pal.accent.opacity(0.35), pal.accent.opacity(0)], startPoint: .top, endPoint: .bottom))
                Path { p in
                    guard let first = pts.first else { return }
                    p.move(to: first)
                    for pt in pts.dropFirst() { p.addLine(to: pt) }
                }
                .stroke(LinearGradient(colors: [pal.accent, pal.accent2], startPoint: .leading, endPoint: .trailing),
                        style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
            }
        }
        .animation(.easeInOut(duration: 0.5), value: values)
    }
}

struct SessionSummaryCard: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var vpn = VPNController.shared
    let record: SessionRecord

    var body: some View {
        GlassCard {
            HStack(spacing: 12) {
                IconBadge(system: "checkmark.shield.fill", color: pal.good, size: 40)
                VStack(alignment: .leading, spacing: 2) {
                    LText("Session summary").font(.system(size: 12)).foregroundColor(pal.subtext)
                    Text(verbatim: T("\(Fmt.duration(record.duration)) protected · \(Fmt.bytes(record.bytes))"))
                        .font(.system(size: 16, weight: .bold)).foregroundColor(pal.text)
                    Text(verbatim: (record.countryCode.isEmpty ? "" : Countries.flag(record.countryCode) + " ") + record.place)
                        .font(.system(size: 12)).foregroundColor(pal.subtext)
                }
                Spacer()
                Button { withAnimation { vpn.dismissSummary() } } label: {
                    Image(systemName: "xmark").font(.system(size: 13, weight: .bold)).foregroundColor(pal.subtext)
                        .frame(width: 30, height: 30).background(Circle().fill(pal.faint))
                }
                .buttonStyle(.plain)
            }
        }
    }
}

// MARK: Route map

/// Dot-matrix world map with "you are here" and an arc to the server (moving dashes while connected).
struct WorldDots: View {
    @Environment(\.palette) private var pal
    var from: String?
    var to: String?
    var pins: [String] = []
    var animate = false

    static func xy(_ lat: Double, _ lon: Double) -> CGPoint {
        CGPoint(x: (lon + 180) / 360, y: (WorldMapData.topLat - lat) / WorldMapData.spanLat)
    }

    static func point(_ code: String?) -> CGPoint? {
        guard let c = code?.uppercased(), let ll = WorldMapData.centres[c == "UK" ? "GB" : c] else { return nil }
        return xy(ll.0, ll.1)
    }

    var body: some View {
        TimelineView(.animation(minimumInterval: 1 / 24, paused: !animate)) { tl in
            Canvas { ctx, size in
                let cw = size.width / CGFloat(WorldMapData.cols)
                let ch = size.height / CGFloat(WorldMapData.rows)
                let dot = min(cw, ch) * 0.55
                let land = pal.dark ? Color.white.opacity(0.22) : Color(hex: 0x3557D6, alpha: 0.18)
                var dots = Path()
                for (r, row) in WorldMapData.land.enumerated() {
                    for (c, ch1) in row.enumerated() where ch1 == "1" {
                        dots.addEllipse(in: CGRect(x: CGFloat(c) * cw + (cw - dot) / 2, y: CGFloat(r) * ch + (ch - dot) / 2, width: dot, height: dot))
                    }
                }
                ctx.fill(dots, with: .color(land))
                func at(_ p: CGPoint) -> CGPoint { CGPoint(x: p.x * size.width, y: p.y * size.height) }
                for code in pins {
                    guard let p = Self.point(code) else { continue }
                    let q = at(p)
                    ctx.fill(Path(ellipseIn: CGRect(x: q.x - 3, y: q.y - 3, width: 6, height: 6)), with: .color(pal.accent))
                }
                if let a = Self.point(from).map(at) {
                    if let b = Self.point(to).map(at), from?.uppercased() != to?.uppercased() {
                        let mid = CGPoint(x: (a.x + b.x) / 2, y: min(a.y, b.y) - abs(a.x - b.x) * 0.25 - 10)
                        var arc = Path()
                        arc.move(to: a)
                        arc.addQuadCurve(to: b, control: mid)
                        let phase = CGFloat(tl.date.timeIntervalSinceReferenceDate * 18).truncatingRemainder(dividingBy: 12)
                        ctx.stroke(arc, with: .linearGradient(Gradient(colors: [pal.accent2, pal.accent]), startPoint: a, endPoint: b),
                                   style: StrokeStyle(lineWidth: 2, lineCap: .round, dash: animate ? [6, 6] : [], dashPhase: -phase))
                        ctx.fill(Path(ellipseIn: CGRect(x: b.x - 9, y: b.y - 9, width: 18, height: 18)), with: .color(pal.accent.opacity(0.25)))
                        ctx.fill(Path(ellipseIn: CGRect(x: b.x - 4.5, y: b.y - 4.5, width: 9, height: 9)), with: .color(pal.accent))
                    }
                    ctx.fill(Path(ellipseIn: CGRect(x: a.x - 9, y: a.y - 9, width: 18, height: 18)), with: .color(pal.accent2.opacity(0.25)))
                    ctx.fill(Path(ellipseIn: CGRect(x: a.x - 4.5, y: a.y - 4.5, width: 9, height: 9)), with: .color(pal.accent2))
                }
            }
        }
    }
}

struct RouteMapCard: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var vpn = VPNController.shared
    @ObservedObject private var router = Router.shared

    var body: some View {
        let here = Countries.here
        let there = vpn.phase == .connected ? vpn.current?.countryCode : nil
        GlassCard(padding: 12) {
            VStack(alignment: .leading, spacing: 8) {
                WorldDots(from: here, to: there, animate: there != nil)
                    .aspectRatio(96.0 / 40.0, contentMode: .fit)
                HStack(spacing: 6) {
                    Text(verbatim: Countries.flag(here) + " " + Countries.shortName(here)).font(.system(size: 12, weight: .semibold)).foregroundColor(pal.text)
                    Text(verbatim: there != nil ? "→ " + Countries.flag(there!) + " " + Countries.shortName(there!) + distance(here, there!)
                                                : T("You are here · pick a place and connect"))
                        .font(.system(size: 12)).foregroundColor(pal.subtext).lineLimit(1)
                    Spacer()
                    Image(systemName: "arrow.up.left.and.arrow.down.right").font(.system(size: 12, weight: .bold)).foregroundColor(pal.accent2)
                }
            }
        }
        .onTapGesture { router.sheet = .map }
    }

    private func distance(_ a: String, _ b: String) -> String {
        guard let p = WorldMapData.centres[a], let q = WorldMapData.centres[b] else { return "" }
        let r = 6371.0
        let dLat = (q.0 - p.0) * .pi / 180
        let dLon = (q.1 - p.1) * .pi / 180
        let h = sin(dLat / 2) * sin(dLat / 2) + cos(p.0 * .pi / 180) * cos(q.0 * .pi / 180) * sin(dLon / 2) * sin(dLon / 2)
        let km = 2 * r * asin(min(1, sqrt(h)))
        return km < 50 ? "" : "  ≈ \(Int(km).formatted()) km"
    }
}

// MARK: Recent + smart connect

struct RecentRow: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var history = History.shared
    @ObservedObject private var vpn = VPNController.shared

    private var codes: [String] {
        var out = settings.pinned
        for s in history.sessions where !s.countryCode.isEmpty && !out.contains(s.countryCode) { out.append(s.countryCode) }
        return Array(out.prefix(8))
    }

    var body: some View {
        if !codes.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                SectionTitle("Recent")
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(codes, id: \.self) { c in
                            let pinned = settings.pinned.contains(c)
                            Button {
                                let t: Target = settings.service == .proton ? .proton(c) : .country(c)
                                vpn.reconnect(to: t, mode: settings.service == .proxy ? .free : settings.service)
                            } label: {
                                HStack(spacing: 6) {
                                    Text(verbatim: Countries.flag(c))
                                    Text(verbatim: Countries.shortName(c)).font(.system(size: 13, weight: .semibold))
                                    if pinned { Image(systemName: "pin.fill").font(.system(size: 10)).foregroundColor(pal.accent) }
                                }
                                .foregroundColor(pal.text)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(Capsule().fill(pal.faint))
                                .overlay(Capsule().stroke(pal.line, lineWidth: 0.8))
                            }
                            .buttonStyle(PressScale())
                            .contextMenu {
                                Button { settings.togglePin(c) } label: {
                                    Label(T(pinned ? "Unpin" : "Pin"), systemImage: pinned ? "pin.slash" : "pin")
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 2)
                }
                LText("Long-press a place to pin it").font(.system(size: 11)).foregroundColor(pal.subtext).padding(.leading, 4)
            }
        }
    }
}

struct SmartConnect: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var repo = ServerRepository.shared
    @ObservedObject private var proton = ProtonServers.shared
    @ObservedObject private var vpn = VPNController.shared

    private var isProton: Bool { settings.service == .proton }
    private var have: Set<String> { isProton ? Set(proton.countries.map(\.code)) : Set(repo.servers.map(\.countryCode)) }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionTitle("Smart connect")
            HStack(spacing: 8) {
                tile("Streaming", "play.tv.fill", [Color(hex: 0xFF6B8B), Color(hex: 0xFF9F5A)]) {
                    let cc = ["US", "GB", "JP", "CA"].first { have.contains($0) }
                    go(cc, say: cc.map { "Streaming: " + Countries.name($0) } ?? "Streaming")
                }
                tile("Gaming", "gamecontroller.fill", [Color(hex: 0x3FE6C8), Color(hex: 0x1FB8F0)]) {
                    if isProton {
                        go(nil, say: "Gaming")
                    } else {
                        let best = repo.servers.compactMap { s -> (Server, Int)? in
                            guard let p = repo.livePing[s.id] ?? (s.pingMs > 0 ? s.pingMs : nil) else { return nil }
                            return (s, p)
                        }.min { $0.1 < $1.1 }
                        if let b = best {
                            vpn.toast = "Gaming: \(Countries.name(b.0.countryCode)), \(b.1) ms"
                            vpn.reconnect(to: .single(b.0.id), mode: .free)
                        } else {
                            go(nil, say: "Gaming")
                        }
                    }
                }
                tile("Privacy", "lock.shield.fill", [Color(hex: 0x8C7DFF), Color(hex: 0x4A2EE0)]) {
                    settings.killSwitch = true
                    settings.dnsMode = .adblock
                    vpn.toast = T("Privacy: kill switch and ad & tracker blocking on")
                    vpn.reconnect(to: isProton ? .proton(nil) : .best, mode: isProton ? .proton : .free)
                }
                tile("Near me", "location.fill", [Color(hex: 0xFFD166), Color(hex: 0xF0369E)]) {
                    let cc = nearest(Countries.here, in: have)
                    go(cc, say: cc.map { "Near me: " + Countries.name($0) } ?? "Near me")
                }
            }
        }
    }

    private func go(_ cc: String?, say: String) {
        vpn.toast = T(say)
        if isProton {
            vpn.reconnect(to: .proton(cc), mode: .proton)
        } else {
            vpn.reconnect(to: cc.map { .country($0) } ?? .best, mode: .free)
        }
    }

    private func nearest(_ home: String, in codes: Set<String>) -> String? {
        guard let h = WorldMapData.centres[home] else { return codes.first }
        return codes.min { a, b in
            let pa = WorldMapData.centres[a] ?? (0, 0)
            let pb = WorldMapData.centres[b] ?? (0, 0)
            return hypot(pa.0 - h.0, pa.1 - h.1) < hypot(pb.0 - h.0, pb.1 - h.1)
        }
    }

    private func tile(_ title: String, _ icon: String, _ colors: [Color], action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 8) {
                ZStack {
                    Circle().fill(LinearGradient(colors: colors, startPoint: .topLeading, endPoint: .bottomTrailing))
                    Image(systemName: icon).font(.system(size: 18, weight: .semibold)).foregroundColor(.white)
                }
                .frame(width: 44, height: 44)
                .shadow(color: colors[0].opacity(0.4), radius: 8, y: 3)
                LText(title).font(.system(size: 12, weight: .semibold)).foregroundColor(pal.text).lineLimit(1).minimumScaleFactor(0.8)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 12)
            .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(pal.faint))
        }
        .buttonStyle(PressScale())
    }
}

// MARK: Fastest in home country

struct FastestList: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var repo = ServerRepository.shared
    @ObservedObject private var vpn = VPNController.shared

    var body: some View {
        let code = settings.homeCountry
        let list = repo.servers.filter { $0.countryCode == code }.sorted { repo.rank($0) > repo.rank($1) }.prefix(5)
        VStack(alignment: .leading, spacing: 8) {
            SectionTitle("Fastest in \(Countries.name(code))", trailing: AnyView(
                Menu {
                    ForEach(ServerRepository.featured, id: \.self) { c in
                        Button(Countries.flag(c) + " " + Countries.name(c)) { settings.homeCountry = c }
                    }
                } label: {
                    Image(systemName: "slider.horizontal.3").font(.system(size: 13, weight: .bold)).foregroundColor(pal.accent2)
                }
            ))
            if settings.service == .free {
                if list.isEmpty {
                    GlassCard {
                        HStack(spacing: 12) {
                            Text(verbatim: Countries.flag(code)).font(.system(size: 26))
                            VStack(alignment: .leading, spacing: 2) {
                                Text(verbatim: T("\(Countries.name(code)) is offline for now")).font(.system(size: 15, weight: .semibold)).foregroundColor(pal.text)
                                LText("Free servers there come and go. Openlane remembers them for a week.").font(.system(size: 12)).foregroundColor(pal.subtext)
                            }
                        }
                    }
                } else {
                    GlassCard(padding: 6) {
                        VStack(spacing: 0) {
                            ForEach(Array(list.enumerated()), id: \.element.id) { i, s in
                                Button { vpn.reconnect(to: .single(s.id), mode: .free) } label: {
                                    HStack(spacing: 10) {
                                        Text(verbatim: s.flag).font(.system(size: 22))
                                        VStack(alignment: .leading, spacing: 1) {
                                            Text(verbatim: s.shortName).font(.system(size: 14, weight: .semibold)).foregroundColor(pal.text)
                                            Text(verbatim: "\(s.proto.label) · \(String(format: "%.0f", s.speedMbps)) Mbps · \(s.sessions) " + T("users"))
                                                .font(.system(size: 11)).foregroundColor(pal.subtext)
                                        }
                                        Spacer()
                                        PingBadge(ms: repo.livePing[s.id] ?? (s.pingMs > 0 ? s.pingMs : nil))
                                    }
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 9)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                if i < list.count - 1 { Divider().overlay(pal.line).padding(.leading, 44) }
                            }
                        }
                    }
                }
            }
        }
        .task(id: code) {
            let l = repo.servers.filter { $0.countryCode == code }
            if !l.isEmpty { await repo.measurePing(l) }
        }
    }
}

// MARK: Proxy on Home

struct ProxyHomeCard: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var router = Router.shared

    var body: some View {
        VStack(spacing: 12) {
            GlassCard {
                Button { router.sheet = .proxy } label: {
                    HStack(spacing: 12) {
                        IconBadge(system: "network", color: pal.accent2, size: 46)
                        VStack(alignment: .leading, spacing: 2) {
                            if settings.proxy.isSet {
                                Text(verbatim: T("\(settings.proxy.kind.label) proxy")).font(.system(size: 16, weight: .bold)).foregroundColor(pal.text)
                                Text(verbatim: "\(settings.proxy.host):\(settings.proxy.port)" + (settings.proxy.username.isEmpty ? "" : " · " + T("with login")))
                                    .font(.system(size: 12)).foregroundColor(pal.subtext)
                            } else {
                                LText("No proxy yet").font(.system(size: 16, weight: .bold)).foregroundColor(pal.text)
                                LText("Add an HTTP or SOCKS5 proxy, then tap the button above.").font(.system(size: 12)).foregroundColor(pal.subtext)
                            }
                        }
                        Spacer()
                        Image(systemName: "pencil").font(.system(size: 16, weight: .bold)).foregroundColor(pal.accent)
                    }
                }
                .buttonStyle(.plain)
            }
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: "info.circle").font(.system(size: 13)).foregroundColor(pal.subtext)
                LText("Proxy only changes the address apps are seen from. Unlike the VPN it adds no encryption of its own, so it's best with HTTPS sites and apps (most are). On iPhone it covers apps that use the system proxy, like Safari.")
                    .font(.system(size: 12)).foregroundColor(pal.subtext)
            }
            .padding(.horizontal, 6)
        }
    }
}
