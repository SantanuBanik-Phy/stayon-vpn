import SwiftUI
import UniformTypeIdentifiers

/// Proton VPN set-up: the person's own OpenVPN login, their plan, and imported WireGuard files.
struct ProtonView: View {
    @Environment(\.palette) private var pal
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var account = ProtonAccount.shared
    @ObservedObject private var servers = ProtonServers.shared
    @ObservedObject private var wg = WgProfiles.shared
    @ObservedObject private var vpn = VPNController.shared

    @State private var editing = false
    @State private var user = ""
    @State private var pass = ""
    @State private var showPass = false
    @State private var importing: IncomingFile?
    @State private var picking = false
    @State private var removing: WgProfiles.Entry?
    @State private var message: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                aboutCard
                SectionTitle("Your Proton login (OpenVPN)")
                loginCard
                SectionTitle("Your Proton plan")
                planCard
                SectionTitle("WireGuard engine")
                wireGuardCard
                LText("Openlane isn't made by Proton. It connects to Proton's servers with the standard OpenVPN settings Proton publishes, using your own login, the same way Proton's guides for other OpenVPN apps do. Server list from the open-source gluetun project, refreshed by Openlane.")
                    .font(.system(size: 11))
                    .foregroundColor(pal.subtext)
                    .padding(.horizontal, 4)
                    .padding(.bottom, 24)
            }
            .padding(16)
        }
        .background(Backdrop(tint: nil).ignoresSafeArea())
        .navigationTitle(T("Proton VPN"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button(T("Done")) { dismiss() }.accessibilityIdentifier("proton-done")
            }
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: Self.importTypes) { result in
            guard case .success(let url) = result else { return }
            let access = url.startAccessingSecurityScopedResource()
            defer { if access { url.stopAccessingSecurityScopedResource() } }
            guard let data = try? Data(contentsOf: url), data.count < 256 * 1024 else {
                message = T("That file couldn't be read.")
                return
            }
            importing = IncomingFile(name: url.lastPathComponent, text: String(decoding: data, as: UTF8.self))
        }
        .sheet(item: $importing) { f in
            WgImportSheet(file: f)
                .environment(\.palette, pal)
                .preferredColorScheme(pal.dark ? .dark : .light)
        }
        .confirmationDialog(T("Remove this WireGuard profile?"), isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }), titleVisibility: .visible) {
            Button(T("Remove"), role: .destructive) {
                if let e = removing { wg.remove(e.id) }
                removing = nil
            }
            Button(T("Cancel"), role: .cancel) { removing = nil }
        }
        .onAppear {
            user = account.username
            editing = !account.hasLogin
        }
        .task { await wg.measure() }
    }

    static let importTypes: [UTType] = {
        var t: [UTType] = []
        if let conf = UTType(filenameExtension: "conf") { t.append(conf) }
        t.append(contentsOf: [.plainText, .text, .data])
        return t
    }()

    // MARK: Cards

    private var aboutCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 12) {
                    IconBadge(system: "lock.shield.fill", color: Color(hex: 0x8B5CF6), size: 44)
                    VStack(alignment: .leading, spacing: 2) {
                        LText("Proton VPN in Openlane").font(.system(size: 17, weight: .bold)).foregroundColor(pal.text)
                        LText("Proton servers with your own Proton login").font(.system(size: 12)).foregroundColor(pal.subtext)
                    }
                }
                bullet("Proton Free: 10 countries (Singapore, Japan, Netherlands, USA, Canada, Romania, Poland, Norway, Switzerland, Mexico). One device at a time.")
                bullet(T("A paid Proton plan (VPN Plus, Unlimited) unlocks all \(max(servers.countryCount, 100)) countries, India, UK and Bangladesh included."))
                bullet("You need your own account from proton.me. Openlane never creates accounts or stores your login anywhere but this phone.")
            }
        }
    }

    private func bullet(_ text: String) -> some View {
        HStack(alignment: .top, spacing: 8) {
            Circle().fill(pal.accent2).frame(width: 5, height: 5).padding(.top, 6)
            LText(text).font(.system(size: 13)).foregroundColor(pal.subtext).fixedSize(horizontal: false, vertical: true)
        }
    }

    @ViewBuilder private var loginCard: some View {
        GlassCard {
            if account.hasLogin && !editing {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(spacing: 12) {
                        IconBadge(system: "checkmark.seal.fill", color: pal.good, size: 40)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(verbatim: T("Login saved · \(T(account.plan.label))")).font(.system(size: 15, weight: .semibold)).foregroundColor(pal.text)
                            Text(verbatim: T("OpenVPN username \(Self.mask(account.username))")).font(.system(size: 12)).foregroundColor(pal.subtext)
                            LText("Kept in this iPhone's Keychain").font(.system(size: 11)).foregroundColor(pal.subtext)
                        }
                        Spacer()
                    }
                    HStack(spacing: 10) {
                        PillButton(title: "Change", icon: "pencil") {
                            user = account.username
                            pass = ""
                            editing = true
                        }
                        PillButton(title: "Remove", icon: "trash") {
                            if vpn.currentMode == .proton && vpn.phase != .idle { vpn.disconnect() }
                            account.forget()
                            user = ""
                            pass = ""
                            editing = true
                            vpn.toast = T("Proton login removed from this phone")
                        }
                    }
                }
            } else {
                VStack(alignment: .leading, spacing: 12) {
                    LText("Use the OpenVPN / IKEv2 username and password, not your Proton email. Sign in at account.protonvpn.com, then Account → OpenVPN username, and copy both.")
                        .font(.system(size: 13)).foregroundColor(pal.subtext).fixedSize(horizontal: false, vertical: true)
                    Link(destination: URL(string: "https://account.protonvpn.com/login")!) {
                        HStack(spacing: 6) {
                            Image(systemName: "arrow.up.right.square")
                            LText("Open Proton account page")
                        }
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(pal.accent2)
                    }
                    field(icon: "person.fill") {
                        TextField(T("OpenVPN username"), text: $user)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .textContentType(.username)
                            .accessibilityIdentifier("proton-user")
                    }
                    if user.contains("@") {
                        LText("That looks like an email. Proton's OpenVPN username is a random-looking text.")
                            .font(.system(size: 12)).foregroundColor(pal.warn)
                    }
                    field(icon: "key.fill") {
                        Group {
                            if showPass {
                                TextField(T("OpenVPN password"), text: $pass)
                            } else {
                                SecureField(T("OpenVPN password"), text: $pass)
                            }
                        }
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .textContentType(.password)
                        .accessibilityIdentifier("proton-pass")
                        Button { showPass.toggle() } label: {
                            Image(systemName: showPass ? "eye.slash" : "eye").foregroundColor(pal.subtext)
                        }
                        .accessibilityLabel(T(showPass ? "Hide password" : "Show password"))
                    }
                    HStack(spacing: 10) {
                        if account.hasLogin {
                            PillButton(title: "Cancel") { editing = false }
                        }
                        PillButton(title: "Save login", icon: "lock.fill", filled: true) {
                            let u = user.trimmingCharacters(in: .whitespacesAndNewlines)
                            guard !u.isEmpty, !pass.isEmpty else {
                                vpn.toast = T("Add your Proton login first.")
                                return
                            }
                            account.save(username: u, password: pass)
                            pass = ""
                            editing = false
                            vpn.toast = T("Proton login saved, encrypted on this phone")
                        }
                        .accessibilityIdentifier("proton-save")
                    }
                    LText("Kept in this iPhone's Keychain, which iOS encrypts. Only sent to Proton's VPN server when you connect.")
                        .font(.system(size: 11)).foregroundColor(pal.subtext).fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }

    private func field<C: View>(icon: String, @ViewBuilder _ content: () -> C) -> some View {
        HStack(spacing: 10) {
            Image(systemName: icon).foregroundColor(pal.accent2).frame(width: 20)
            content()
        }
        .font(.system(size: 15))
        .foregroundColor(pal.text)
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(pal.faint))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(pal.line, lineWidth: 0.8))
    }

    static func mask(_ u: String) -> String {
        guard u.count > 4 else { return u }
        return String(u.prefix(3)) + String(repeating: "•", count: min(8, u.count - 5)) + String(u.suffix(2))
    }

    private var planCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 10) {
                Segmented(options: [ProtonPlan.unknown, .free, .paid], selection: $account.plan, label: { p in
                    switch p {
                    case .unknown: return "Auto"
                    case .free: return "Free"
                    case .paid: return "Plus"
                    }
                })
                LText(planHint).font(.system(size: 12)).foregroundColor(pal.subtext).fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private var planHint: String {
        switch account.plan {
        case .unknown: return "Detecting: free countries work now. Tap a gold country to try it; if your plan allows it, every country unlocks."
        case .free: return "Proton Free: 10 countries. Upgraded? Pick Auto or Plus and connect to a paid country."
        case .paid: return T("Paid plan: all \(servers.countryCount) countries are open, and Fastest picks from them too.")
        }
    }

    private var wireGuardCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                LText("Connects in about a second and is usually faster than OpenVPN. Works with Proton Free and paid.")
                    .font(.system(size: 13)).foregroundColor(pal.subtext).fixedSize(horizontal: false, vertical: true)
                VStack(alignment: .leading, spacing: 6) {
                    step(1, "Open account.protonvpn.com and sign in.")
                    step(2, "Downloads → WireGuard configuration: pick a platform (iOS), a server, then Create.")
                    step(3, "Download the .conf file and import it here (or share it to Openlane).")
                }
                ForEach(wg.entries) { e in
                    profileRow(e)
                }
                HStack(spacing: 10) {
                    PillButton(title: "Import file", icon: "doc.badge.plus", filled: true) { picking = true }
                        .accessibilityIdentifier("wg-import")
                    PillButton(title: "Paste", icon: "doc.on.clipboard") {
                        let text = UIPasteboard.general.string ?? ""
                        if text.contains("[Interface]") || text.contains("[interface]") {
                            importing = IncomingFile(name: "", text: text)
                        } else {
                            vpn.toast = T("Copy the WireGuard file's text first.")
                        }
                    }
                }
                if let m = message {
                    Text(verbatim: m).font(.system(size: 12)).foregroundColor(pal.warn)
                }
                LText(wg.entries.isEmpty
                      ? "Each file holds a private key. Openlane keeps it in this iPhone's Keychain and never uploads it."
                      : "Proton mode on Home uses these first, fastest one first. Keys stay in this iPhone's Keychain.")
                    .font(.system(size: 11)).foregroundColor(pal.subtext).fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func step(_ n: Int, _ text: String) -> some View {
        HStack(alignment: .top, spacing: 8) {
            Text(verbatim: "\(n)")
                .font(.system(size: 11, weight: .bold))
                .foregroundColor(.white)
                .frame(width: 18, height: 18)
                .background(Circle().fill(pal.accent2))
            LText(text).font(.system(size: 13)).foregroundColor(pal.text).fixedSize(horizontal: false, vertical: true)
        }
    }

    private func profileRow(_ e: WgProfiles.Entry) -> some View {
        let id = "wg:" + e.id
        let on = vpn.current?.id == id && vpn.phase == .connected
        return HStack(spacing: 12) {
            Text(verbatim: e.countryCode.isEmpty ? "🔐" : Countries.flag(e.countryCode)).font(.system(size: 26))
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: e.name).font(.system(size: 15, weight: .semibold)).foregroundColor(pal.text).lineLimit(1)
                Text(verbatim: on ? T("connected") : "\(e.host):\(e.port)")
                    .font(.system(size: 12)).foregroundColor(on ? pal.good : pal.subtext).lineLimit(1)
            }
            Spacer(minLength: 6)
            PingBadge(ms: wg.ping[id])
            Button {
                vpn.connect(.single(id), mode: .proton)
                dismiss()
            } label: {
                Image(systemName: "power").font(.system(size: 14, weight: .bold)).foregroundColor(pal.accent)
                    .frame(width: 34, height: 34).background(Circle().fill(pal.accent.opacity(0.15)))
            }
            .buttonStyle(PressScale())
            .accessibilityLabel(T("Connect \(e.name)"))
            Button { removing = e } label: {
                Image(systemName: "trash").font(.system(size: 13, weight: .semibold)).foregroundColor(pal.bad)
                    .frame(width: 34, height: 34).background(Circle().fill(pal.bad.opacity(0.12)))
            }
            .buttonStyle(PressScale())
            .accessibilityLabel(T("Remove \(e.name)"))
        }
        .padding(10)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(pal.faint))
    }
}

/// Confirms a WireGuard file before it's saved. Nothing is saved without a tap here.
struct WgImportSheet: View {
    @Environment(\.palette) private var pal
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var vpn = VPNController.shared
    let file: IncomingFile?
    @State private var name = ""
    @State private var error: String?

    private var info: WgProfiles.Info? {
        guard let f = file else { return nil }
        return WgProfiles.inspect(f.text, fileName: f.name.isEmpty ? nil : f.name)
    }

    private var isOpenVPN: Bool {
        guard let t = file?.text.lowercased() else { return false }
        return !t.contains("[interface]") && t.contains("remote ") && (t.contains("<ca>") || t.contains("client"))
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let i = info {
                        GlassCard {
                            VStack(alignment: .leading, spacing: 12) {
                                HStack(spacing: 12) {
                                    Text(verbatim: i.countryCode.isEmpty ? "🔐" : Countries.flag(i.countryCode)).font(.system(size: 36))
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(verbatim: i.countryCode.isEmpty ? T("WireGuard") : Countries.name(i.countryCode))
                                            .font(.system(size: 18, weight: .bold)).foregroundColor(pal.text)
                                        Text(verbatim: i.proton ? "Proton VPN · WireGuard" : "WireGuard")
                                            .font(.system(size: 12)).foregroundColor(pal.subtext)
                                    }
                                }
                                detail("Server address", "\(i.host):\(i.port)")
                                if !i.address.isEmpty { detail("Tunnel address", i.address) }
                                HStack(spacing: 10) {
                                    Image(systemName: "tag.fill").foregroundColor(pal.accent2)
                                    TextField(T("Name"), text: $name)
                                        .textInputAutocapitalization(.never)
                                        .autocorrectionDisabled()
                                        .accessibilityIdentifier("wg-name")
                                }
                                .padding(12)
                                .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(pal.faint))
                            }
                        }
                        LText("Each file holds a private key. Openlane keeps it in this iPhone's Keychain and never uploads it.")
                            .font(.system(size: 12)).foregroundColor(pal.subtext).padding(.horizontal, 4)
                        if let e = error {
                            Text(verbatim: e).font(.system(size: 13)).foregroundColor(pal.bad).padding(.horizontal, 4)
                        }
                        HStack(spacing: 10) {
                            PillButton(title: "Cancel") { dismiss() }
                            PillButton(title: "Import", icon: "square.and.arrow.down", filled: true) { save(connect: false) }
                                .accessibilityIdentifier("wg-save")
                        }
                        PillButton(title: "Import and connect", icon: "power") { save(connect: true) }
                    } else {
                        GlassCard {
                            VStack(alignment: .leading, spacing: 10) {
                                IconBadge(system: "exclamationmark.triangle.fill", color: pal.warn, size: 40)
                                LText(isOpenVPN
                                      ? "That's an OpenVPN file. On iPhone, Openlane imports WireGuard files; Proton's OpenVPN servers are already built in (add your login on the Proton screen)."
                                      : "That isn't a WireGuard profile.")
                                    .font(.system(size: 14)).foregroundColor(pal.text).fixedSize(horizontal: false, vertical: true)
                                PillButton(title: "Close") { dismiss() }
                            }
                        }
                    }
                }
                .padding(16)
            }
            .background(Backdrop(tint: nil).ignoresSafeArea())
            .navigationTitle(T("Import WireGuard file"))
            .navigationBarTitleDisplayMode(.inline)
        }
        .presentationDetents([.medium, .large])
        .onAppear { name = info?.name ?? "" }
    }

    private func detail(_ label: String, _ value: String) -> some View {
        HStack {
            LText(label).font(.system(size: 13)).foregroundColor(pal.subtext)
            Spacer()
            Text(verbatim: value).font(.system(size: 13, weight: .semibold).monospacedDigit()).foregroundColor(pal.text).lineLimit(1)
        }
    }

    private func save(connect: Bool) {
        guard let f = file else { return }
        do {
            let e = try WgProfiles.shared.add(text: f.text, name: name, fileName: f.name.isEmpty ? nil : f.name)
            Router.shared.incomingFile = nil
            vpn.toast = T("WireGuard profile saved")
            dismiss()
            if connect { vpn.connect(.single("wg:" + e.id), mode: .proton) }
        } catch {
            self.error = error.localizedDescription
        }
    }
}
