import SwiftUI

struct ToolsView: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var router = Router.shared

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 14) {
                LText("Tools").font(.system(size: 30, weight: .bold)).foregroundColor(pal.text).padding(.top, 8)
                ProtectionCard()
                SpeedTestCard()
                IPCard()
                WeeklyCard()
                HistoryCard()
                SectionTitle("More")
                GlassCard(padding: 6) {
                    VStack(spacing: 0) {
                        navRow("checkmark.shield.fill", "Proton VPN", "Your login, plan and WireGuard files") { router.sheet = .proton }
                        Divider().overlay(pal.line).padding(.leading, 56)
                        navRow("network", "Proxy", "HTTP or SOCKS5, for Proxy only mode") { router.sheet = .proxy }
                        Divider().overlay(pal.line).padding(.leading, 56)
                        navRow("map.fill", "World map", "Every place you can connect to") { router.sheet = .map }
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 110)
        }
    }

    private func navRow(_ icon: String, _ title: String, _ sub: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack {
                RowLabel(icon: icon, title: title, subtitle: sub)
                Image(systemName: "chevron.right").foregroundColor(pal.subtext)
            }
            .padding(10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: Protection score

struct ProtectionCard: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var vpn = VPNController.shared
    @ObservedObject private var settings = AppSettings.shared

    private struct Check: Identifiable {
        var id: String
        var title: String
        var ok: Bool
        var points: Int
        var fix: (() -> Void)?
    }

    private var checks: [Check] {
        let on = vpn.phase == .connected
        let proxy = vpn.currentMode == .proxy
        let strong = on && !proxy && (vpn.current?.wg == true || vpn.current?.proton == true)
        return [
            Check(id: "tunnel", title: on && !proxy ? "Encrypted tunnel" : (on ? "Proxy only (no encryption)" : "VPN is off"),
                  ok: on && !proxy, points: on ? (proxy ? 15 : 40) : 0, fix: on ? nil : { vpn.connect() }),
            Check(id: "exit", title: "Exit address verified", ok: vpn.exitVerified, points: vpn.exitVerified ? 10 : 0, fix: nil),
            Check(id: "engine", title: strong ? "Modern encryption (WireGuard / Proton)" : "Volunteer server encryption",
                  ok: strong, points: strong ? 10 : (on && !proxy ? 5 : 0), fix: nil),
            Check(id: "kill", title: "Kill switch", ok: settings.killSwitch, points: settings.killSwitch ? 15 : 0,
                  fix: { settings.killSwitch = true }),
            Check(id: "always", title: "Always-on VPN", ok: settings.alwaysOn, points: settings.alwaysOn ? 15 : 0,
                  fix: { settings.alwaysOn = true }),
            Check(id: "dns", title: "Ad & tracker blocking DNS", ok: settings.dnsMode != .server, points: settings.dnsMode != .server ? 10 : 0,
                  fix: { settings.dnsMode = .adblock }),
        ]
    }

    var body: some View {
        let list = checks
        let score = min(100, list.reduce(0) { $0 + $1.points })
        let grade = score >= 90 ? "Excellent" : (score >= 70 ? "Good" : (score >= 40 ? "Fair" : "At risk"))
        let color = score >= 70 ? pal.good : (score >= 40 ? pal.warn : pal.bad)
        let fixes = list.filter { !$0.ok && $0.fix != nil }
        GlassCard {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 16) {
                    ZStack {
                        Circle().stroke(pal.faint, lineWidth: 9)
                        Circle().trim(from: 0, to: CGFloat(score) / 100)
                            .stroke(AngularGradient(colors: [color.opacity(0.6), color], center: .center), style: StrokeStyle(lineWidth: 9, lineCap: .round))
                            .rotationEffect(.degrees(-90))
                        Text(verbatim: "\(score)").font(.system(size: 24, weight: .bold).monospacedDigit()).foregroundColor(pal.text)
                    }
                    .frame(width: 78, height: 78)
                    .animation(.spring(), value: score)
                    VStack(alignment: .leading, spacing: 4) {
                        LText("Protection score").font(.system(size: 12)).foregroundColor(pal.subtext)
                        LText(grade).font(.system(size: 22, weight: .bold)).foregroundColor(color)
                        Text(verbatim: fixes.isEmpty ? T("All set") : T(fixes.count == 1 ? "1 quick fix below" : "\(fixes.count) quick fixes below"))
                            .font(.system(size: 12)).foregroundColor(pal.subtext)
                    }
                    Spacer()
                }
                VStack(spacing: 8) {
                    ForEach(list) { c in
                        HStack(spacing: 10) {
                            Image(systemName: c.ok ? "checkmark.circle.fill" : "exclamationmark.circle.fill")
                                .foregroundColor(c.ok ? pal.good : pal.warn)
                            LText(c.title).font(.system(size: 14)).foregroundColor(pal.text)
                            Spacer()
                            if !c.ok, let f = c.fix {
                                Button { withAnimation { f() } } label: {
                                    LText("Fix").font(.system(size: 13, weight: .bold)).foregroundColor(pal.accent2)
                                        .padding(.horizontal, 12).padding(.vertical, 5)
                                        .background(Capsule().fill(pal.accent2.opacity(0.14)))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
            }
        }
    }
}

// MARK: Speed test

struct SpeedTestCard: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var test = SpeedTest.shared

    var body: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    RowLabel(icon: "speedometer", title: "Speed test", subtitle: "Through the VPN when it's on (Cloudflare's speed servers)")
                }
                HStack(spacing: 8) {
                    metric("Ping", test.pingMs.map { "\($0) ms" }, active: test.stage == .ping)
                    metric("Download", test.stage == .download ? String(format: "%.1f", test.live) : test.downMbps.map { String(format: "%.1f", $0) },
                           unit: "Mbps", active: test.stage == .download)
                    metric("Upload", test.stage == .upload ? String(format: "%.1f", test.live) : test.upMbps.map { String(format: "%.1f", $0) },
                           unit: "Mbps", active: test.stage == .upload)
                }
                if case .failed(let why) = test.stage {
                    Text(verbatim: why).font(.system(size: 12)).foregroundColor(pal.bad)
                }
                PillButton(title: test.running ? "Stop" : (test.stage == .done ? "Run again" : "Start speed test"),
                           icon: test.running ? "stop.fill" : "play.fill", filled: !test.running) {
                    if test.running { test.cancel() } else { test.start() }
                }
            }
        }
    }

    private func metric(_ label: String, _ value: String?, unit: String? = nil, active: Bool) -> some View {
        VStack(spacing: 4) {
            LText(label).font(.system(size: 11)).foregroundColor(pal.subtext)
            Text(verbatim: value ?? "—").font(.system(size: 22, weight: .bold).monospacedDigit()).foregroundColor(active ? pal.accent : pal.text)
            if let u = unit { Text(verbatim: u).font(.system(size: 10)).foregroundColor(pal.subtext) }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(active ? pal.accent.opacity(0.12) : pal.faint))
    }
}

// MARK: IP check

struct IPCard: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var vpn = VPNController.shared
    @State private var info: ExitInfo?
    @State private var checking = false

    var body: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 10) {
                RowLabel(icon: "eye.fill", title: "What websites see", subtitle: "Your public address right now")
                if let i = info ?? vpn.exit {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(verbatim: i.ip).font(.system(size: 20, weight: .bold).monospacedDigit()).foregroundColor(pal.text)
                        Text(verbatim: [Countries.flag(i.countryCode) + " " + i.place, i.org].filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(.system(size: 13)).foregroundColor(pal.subtext)
                    }
                }
                PillButton(title: checking ? "Checking…" : "Check my IP", icon: "arrow.clockwise") {
                    checking = true
                    Task {
                        info = await Geo.lookup()
                        checking = false
                    }
                }
            }
        }
    }
}

// MARK: Weekly stats

struct WeeklyCard: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var history = History.shared

    var body: some View {
        let week = history.week()
        let maxS = max(week.map { $0.day.seconds }.max() ?? 0, 60)
        let total = history.weekSeconds
        let prev = history.previousWeekSeconds
        VStack(alignment: .leading, spacing: 8) {
            SectionTitle("This week")
            GlassCard {
                VStack(alignment: .leading, spacing: 14) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            LText("Today").font(.system(size: 12)).foregroundColor(pal.subtext)
                            Text(verbatim: Fmt.bytes(history.todayBytes)).font(.system(size: 20, weight: .bold)).foregroundColor(pal.text)
                        }
                        Spacer()
                        VStack(alignment: .trailing, spacing: 2) {
                            LText("This month").font(.system(size: 12)).foregroundColor(pal.subtext)
                            Text(verbatim: Fmt.bytes(history.monthBytes)).font(.system(size: 20, weight: .bold)).foregroundColor(pal.text)
                        }
                    }
                    HStack(alignment: .bottom, spacing: 10) {
                        ForEach(Array(week.enumerated()), id: \.offset) { _, d in
                            VStack(spacing: 6) {
                                RoundedRectangle(cornerRadius: 6, style: .continuous)
                                    .fill(d.isToday
                                          ? AnyShapeStyle(LinearGradient(colors: [pal.accent, pal.accent2], startPoint: .top, endPoint: .bottom))
                                          : AnyShapeStyle(pal.accent2.opacity(0.35)))
                                    .frame(height: max(6, 90 * CGFloat(d.day.seconds / maxS)))
                                Text(verbatim: d.label).font(.system(size: 10)).foregroundColor(d.isToday ? pal.accent : pal.subtext)
                            }
                            .frame(maxWidth: .infinity)
                        }
                    }
                    .frame(height: 110, alignment: .bottom)
                    HStack {
                        Text(verbatim: T("Time protected · 7 days") + ": " + Fmt.duration(total)).font(.system(size: 12, weight: .semibold)).foregroundColor(pal.text)
                        Spacer()
                        if prev > 0 {
                            let pct = Int(((total - prev) / prev * 100).rounded())
                            Text(verbatim: T(pct >= 0 ? "Up \(pct)% on the week before" : "Down \(-pct)% on the week before"))
                                .font(.system(size: 11)).foregroundColor(pct >= 0 ? pal.good : pal.warn)
                        }
                    }
                    LText("Counted on this phone only, for the VPN and proxy-only mode.").font(.system(size: 11)).foregroundColor(pal.subtext)
                }
            }
        }
    }
}

// MARK: History

struct HistoryCard: View {
    @Environment(\.palette) private var pal
    @ObservedObject private var history = History.shared

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionTitle("Recent connections", trailing: history.sessions.isEmpty ? nil : AnyView(
                Button { withAnimation { history.clear() } } label: {
                    LText("Clear history").font(.system(size: 12, weight: .semibold)).foregroundColor(pal.accent2)
                }
            ))
            GlassCard(padding: 6) {
                if history.sessions.isEmpty {
                    LText("Your recent connections show up here. They never leave this iPhone.")
                        .font(.system(size: 13)).foregroundColor(pal.subtext).padding(10)
                } else {
                    VStack(spacing: 0) {
                        let total = history.sessions.reduce(0) { $0 + $1.duration }
                        Text(verbatim: T("\(history.sessions.count) sessions · \(Fmt.duration(total)) protected"))
                            .font(.system(size: 12)).foregroundColor(pal.subtext)
                            .frame(maxWidth: .infinity, alignment: .leading).padding(10)
                        ForEach(history.sessions.prefix(10)) { s in
                            HStack(spacing: 10) {
                                Text(verbatim: s.countryCode.isEmpty ? "🧭" : Countries.flag(s.countryCode)).font(.system(size: 22))
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(verbatim: s.place).font(.system(size: 14, weight: .semibold)).foregroundColor(pal.text)
                                    Text(verbatim: s.start.formatted(date: .abbreviated, time: .shortened) + " · " + s.server)
                                        .font(.system(size: 11)).foregroundColor(pal.subtext).lineLimit(1)
                                }
                                Spacer()
                                VStack(alignment: .trailing, spacing: 1) {
                                    Text(verbatim: Fmt.duration(s.duration)).font(.system(size: 13, weight: .semibold)).foregroundColor(pal.text)
                                    Text(verbatim: Fmt.bytes(s.bytes)).font(.system(size: 11)).foregroundColor(pal.subtext)
                                }
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 8)
                        }
                    }
                }
            }
        }
    }
}
