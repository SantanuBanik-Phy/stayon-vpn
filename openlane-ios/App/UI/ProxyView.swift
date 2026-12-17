import SwiftUI

/// Proxy set-up for "Proxy only" mode: type, address, port and an optional login, with a live test.
struct ProxyView: View {
    @Environment(\.palette) private var pal
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var settings = AppSettings.shared
    @ObservedObject private var vpn = VPNController.shared

    @State private var kind: ProxyType = .http
    @State private var host = ""
    @State private var port = ""
    @State private var user = ""
    @State private var pass = ""
    @State private var showPass = false
    @State private var testing = false
    @State private var result: ProxyCheck.Result?
    @State private var error: String?

    static let passwordKey = "proxy.password"

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                GlassCard {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 12) {
                            IconBadge(system: "arrow.triangle.branch", color: Color(hex: 0x22C3EE), size: 44)
                            VStack(alignment: .leading, spacing: 2) {
                                LText("Proxy only").font(.system(size: 17, weight: .bold)).foregroundColor(pal.text)
                                Text(verbatim: settings.proxy.isSet ? T("Saved: \(settings.proxy.summary)") : T("No proxy saved yet"))
                                    .font(.system(size: 12)).foregroundColor(pal.subtext)
                            }
                        }
                        LText("Save an HTTP or SOCKS5 proxy here. On Home, pick Proxy only to send your browsing through it without a VPN server.")
                            .font(.system(size: 13)).foregroundColor(pal.subtext).fixedSize(horizontal: false, vertical: true)
                    }
                }

                SectionTitle("Proxy type")
                Segmented(options: ProxyType.allCases, selection: $kind, label: { $0.label })

                SectionTitle("Proxy address")
                GlassCard {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 10) {
                            input(icon: "server.rack") {
                                TextField(T("1.2.3.4, proxy.example.com, or paste a link"), text: $host)
                                    .keyboardType(.URL)
                                    .textInputAutocapitalization(.never)
                                    .autocorrectionDisabled()
                                    .accessibilityIdentifier("proxy-host")
                                    .onChange(of: host) { v in if v.contains("://") || v.contains("@") { parse(v) } }
                            }
                            input(icon: "number") {
                                TextField(T("Port"), text: $port)
                                    .keyboardType(.numberPad)
                                    .accessibilityIdentifier("proxy-port")
                            }
                            .frame(width: 110)
                        }
                        Button {
                            if let s = UIPasteboard.general.string { parse(s) }
                        } label: {
                            Label(T("Paste proxy"), systemImage: "doc.on.clipboard")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundColor(pal.accent2)
                        }
                        input(icon: "person.fill") {
                            TextField(T("Username (optional)"), text: $user)
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                                .accessibilityIdentifier("proxy-user")
                        }
                        input(icon: "key.fill") {
                            Group {
                                if showPass { TextField(T("Password (optional)"), text: $pass) }
                                else { SecureField(T("Password (optional)"), text: $pass) }
                            }
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .accessibilityIdentifier("proxy-pass")
                            Button { showPass.toggle() } label: {
                                Image(systemName: showPass ? "eye.slash" : "eye").foregroundColor(pal.subtext)
                            }
                            .accessibilityLabel(T(showPass ? "Hide password" : "Show password"))
                        }
                        if kind == .socks5 && !user.isEmpty {
                            LText("iPhone can't log in to a SOCKS5 proxy for the whole phone. Use an HTTP proxy for one that needs a login, or a SOCKS5 proxy without one.")
                                .font(.system(size: 12)).foregroundColor(pal.warn).fixedSize(horizontal: false, vertical: true)
                        }
                        LText("Formats you can paste: host:port, user:pass@host:port, http://… or socks5://…")
                            .font(.system(size: 11)).foregroundColor(pal.subtext)
                    }
                }

                if let r = result {
                    GlassCard {
                        HStack(spacing: 12) {
                            IconBadge(system: "checkmark.circle.fill", color: pal.good, size: 38)
                            VStack(alignment: .leading, spacing: 2) {
                                LText("The proxy works").font(.system(size: 15, weight: .semibold)).foregroundColor(pal.text)
                                Text(verbatim: T("Exit address \(r.ip)  \(Countries.flag(r.countryCode)) \(Countries.name(r.countryCode))  ·  \(r.ms) ms"))
                                    .font(.system(size: 12)).foregroundColor(pal.subtext)
                            }
                        }
                    }
                }
                if let e = error {
                    GlassCard {
                        HStack(spacing: 12) {
                            IconBadge(system: "xmark.octagon.fill", color: pal.bad, size: 38)
                            Text(verbatim: e).font(.system(size: 13)).foregroundColor(pal.text).fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }

                HStack(spacing: 10) {
                    PillButton(title: testing ? "Testing…" : "Test proxy", icon: "bolt.horizontal.fill") { test() }
                        .disabled(testing || !valid)
                        .accessibilityIdentifier("proxy-test")
                    PillButton(title: "Save & use", icon: "checkmark", filled: true) { save() }
                        .disabled(!valid)
                        .opacity(valid ? 1 : 0.5)
                        .accessibilityIdentifier("proxy-save")
                }
                if settings.proxy.isSet {
                    Button(role: .destructive) {
                        if vpn.currentMode == .proxy && vpn.phase != .idle { vpn.disconnect() }
                        settings.proxy = ProxyConfig()
                        Keychain.set(nil, for: Self.passwordKey)
                        load()
                        vpn.toast = T("Proxy removed")
                    } label: {
                        LText("Remove saved proxy").font(.system(size: 14, weight: .semibold)).frame(maxWidth: .infinity)
                    }
                    .padding(.top, 4)
                }
                LText("Your proxy login stays on this phone. In proxy-only mode the proxy sees which sites you visit (not the content of HTTPS pages). Apps that ignore the iPhone's proxy setting go direct.")
                    .font(.system(size: 11)).foregroundColor(pal.subtext).padding(.horizontal, 4).padding(.bottom, 24)
            }
            .padding(16)
        }
        .background(Backdrop(tint: nil).ignoresSafeArea())
        .navigationTitle(T("Proxy"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) { Button(T("Done")) { dismiss() } }
        }
        .onAppear { load() }
    }

    private var draft: ProxyConfig {
        var p = ProxyConfig()
        p.type = kind.rawValue
        p.host = host.trimmingCharacters(in: .whitespacesAndNewlines)
        p.port = Int(port) ?? 0
        p.username = user.trimmingCharacters(in: .whitespacesAndNewlines)
        return p
    }

    private var valid: Bool {
        let p = draft
        return !p.host.isEmpty && !p.host.contains(" ") && (1...65535).contains(p.port)
    }

    private func input<C: View>(icon: String, @ViewBuilder _ content: () -> C) -> some View {
        HStack(spacing: 8) {
            Image(systemName: icon).foregroundColor(pal.accent2).frame(width: 18)
            content()
        }
        .font(.system(size: 15))
        .foregroundColor(pal.text)
        .padding(.horizontal, 12)
        .padding(.vertical, 12)
        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(pal.faint))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(pal.line, lineWidth: 0.8))
    }

    private func load() {
        let p = settings.proxy
        kind = p.kind
        host = p.host
        port = p.isSet ? String(p.port) : ""
        user = p.username
        pass = Keychain.get(Self.passwordKey) ?? ""
    }

    /// Reads host:port, user:pass@host:port, http://… or socks5://… into the fields.
    private func parse(_ raw: String) {
        guard let parsed = Self.parseLink(raw) else { return }
        kind = parsed.kind
        host = parsed.host
        if parsed.port > 0 { port = String(parsed.port) }
        if let u = parsed.user { user = u }
        if let p = parsed.pass { pass = p }
    }

    static func parseLink(_ raw: String) -> (kind: ProxyType, host: String, port: Int, user: String?, pass: String?)? {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !s.isEmpty else { return nil }
        var kind: ProxyType = .http
        if let r = s.range(of: "://") {
            let scheme = s[..<r.lowerBound].lowercased()
            kind = scheme.hasPrefix("socks") ? .socks5 : .http
            s = String(s[r.upperBound...])
        }
        if let slash = s.firstIndex(of: "/") { s = String(s[..<slash]) }
        var user: String?
        var pass: String?
        if let at = s.lastIndex(of: "@") {
            let cred = s[..<at]
            s = String(s[s.index(after: at)...])
            if let colon = cred.firstIndex(of: ":") {
                user = String(cred[..<colon]).removingPercentEncoding
                pass = String(cred[cred.index(after: colon)...]).removingPercentEncoding
            } else {
                user = String(cred).removingPercentEncoding
            }
        }
        var host = s
        var port = 0
        if let colon = s.lastIndex(of: ":"), !s.hasSuffix("]") {
            host = String(s[..<colon])
            port = Int(s[s.index(after: colon)...]) ?? 0
        }
        host = host.trimmingCharacters(in: CharacterSet(charactersIn: "[]"))
        guard !host.isEmpty else { return nil }
        // "host:port:user:pass" lists
        let parts = raw.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: ":")
        if parts.count == 4, !raw.contains("@"), !raw.contains("://"), let p = Int(parts[1]) {
            return (kind, String(parts[0]), p, String(parts[2]), String(parts[3]))
        }
        return (kind, host, port, user, pass)
    }

    private func test() {
        let p = draft
        let pw = pass
        testing = true
        result = nil
        error = nil
        Task {
            do {
                result = try await ProxyCheck.run(p, password: pw.isEmpty ? nil : pw)
            } catch {
                self.error = error.localizedDescription
            }
            testing = false
        }
    }

    private func save() {
        let p = draft
        settings.proxy = p
        Keychain.set(pass.isEmpty ? nil : pass, for: Self.passwordKey)
        if vpn.currentMode == .proxy && vpn.phase == .connected {
            vpn.reconnect(to: .best, mode: .proxy)
            vpn.toast = T("Proxy saved. It's used from the next connection.")
        } else {
            vpn.toast = T("Proxy saved. Start it from Home → Proxy only")
        }
        dismiss()
    }
}

/// Everything about the live connection (opened by tapping the Live card).
struct ConnectionDetailsSheet: View {
    @Environment(\.palette) private var pal
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var vpn = VPNController.shared
    @ObservedObject private var settings = AppSettings.shared

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 12) {
                    GlassCard {
                        VStack(spacing: 0) {
                            if vpn.currentMode == .proxy {
                                row("Mode", T("Proxy only"))
                                row("Proxy", settings.proxy.summary)
                            } else if let s = vpn.current {
                                row("Server", s.shortName)
                                row("Location", s.flag + " " + ([s.city, s.countryName].filter { !$0.isEmpty }.joined(separator: ", ")))
                                row("Server address", "\(s.ip):\(s.port)")
                                row("Protocol", s.wg ? "WireGuard · UDP" : "OpenVPN · \(s.proto.label)")
                                if !s.operatorName.isEmpty { row("Run by", s.operatorName) }
                            } else {
                                row("Status", T("Not connected"))
                            }
                            if let e = vpn.exit {
                                row("Your IP", e.ip + (vpn.exitVerified ? "  ✓" : ""))
                                row("Seen in", e.place)
                                if !e.org.isEmpty { row("Network", e.org) }
                            }
                            if vpn.currentMode != .proxy {
                                row("DNS", settings.dnsMode == .server ? T("From the VPN server") : settings.dnsServers.joined(separator: ", "))
                            }
                            TimelineView(.periodic(from: .now, by: 1)) { ctx in
                                row("Connected for", vpn.connectedAt.map { Fmt.clock(ctx.date.timeIntervalSince($0)) } ?? "—")
                            }
                            row("Downloaded", Fmt.bytes(vpn.stats.rx))
                            row("Uploaded", Fmt.bytes(vpn.stats.tx), last: true)
                        }
                    }
                    LText("Only on this phone. Nothing is sent anywhere.")
                        .font(.system(size: 11)).foregroundColor(pal.subtext)
                }
                .padding(16)
            }
            .background(Backdrop(tint: nil).ignoresSafeArea())
            .navigationTitle(T("Connection details"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(T("Done")) { dismiss() } }
            }
        }
    }

    private func row(_ label: String, _ value: String, last: Bool = false) -> some View {
        VStack(spacing: 0) {
            HStack(alignment: .firstTextBaseline) {
                LText(label).font(.system(size: 14)).foregroundColor(pal.subtext)
                Spacer(minLength: 12)
                Text(verbatim: value).font(.system(size: 14, weight: .semibold)).foregroundColor(pal.text)
                    .multilineTextAlignment(.trailing).lineLimit(2).textSelection(.enabled)
            }
            .padding(.vertical, 11)
            if !last { Rectangle().fill(pal.line).frame(height: 0.6) }
        }
    }
}
