import Foundation
import NetworkExtension
import TunnelKit
import TunnelKitOpenVPN

enum VPNPhase: Equatable {
    case idle
    case connecting
    case connected
    case disconnecting
    case failed(String)
}

/// Runs the VPN: picks servers, configures the system VPN profile for Openlane's tunnel, starts and
/// stops it, tries the next server when one doesn't answer, and keeps the live numbers for Home.
@MainActor
final class VPNController: ObservableObject {
    static let shared = VPNController()

    @Published private(set) var phase: VPNPhase = .idle
    /// The server in use (or being tried).
    @Published private(set) var current: Server?
    @Published private(set) var currentMode: ServiceMode = .free
    @Published private(set) var connectedAt: Date?
    @Published private(set) var stats = TunnelStats()
    @Published private(set) var downBps: Double = 0
    @Published private(set) var upBps: Double = 0
    @Published private(set) var spark: [Double] = Array(repeating: 0, count: 40)
    @Published private(set) var exit: ExitInfo?
    @Published private(set) var exitVerified = false
    @Published private(set) var attemptText: String?
    @Published private(set) var lastSummary: SessionRecord?
    @Published private(set) var pausedUntil: Date?
    @Published private(set) var proxyOn = false
    @Published var toast: String?

    /// Preview mode (simulator and screenshots): the tunnel can't run there, so connecting is simulated.
    let demo: Bool

    private var manager: NETunnelProviderManager?
    private var statusObserver: NSObjectProtocol?
    private var candidates: [Server] = []
    private var attempt = 0
    private var target: Target = .best
    private var userStopping = false
    /// Between two servers: status changes are expected and ignored.
    private var switching = false
    private var statsTask: Task<Void, Never>?
    private var timeoutTask: Task<Void, Never>?
    private var pauseTask: Task<Void, Never>?
    private var rotateTask: Task<Void, Never>?
    private var lastStats = TunnelStats()
    private var lastStatsAt = Date()

    private var tunnelBundleId: String {
        (Bundle.main.object(forInfoDictionaryKey: "OLTunnelBundleID") as? String) ?? "app.openlane.vpn.tunnel"
    }

    private var settings: AppSettings { AppSettings.shared }

    private init() {
        #if targetEnvironment(simulator)
        demo = true
        #else
        demo = UserDefaults.standard.bool(forKey: "OLDemo")
        #endif
        if demo {
            if UserDefaults.standard.bool(forKey: "OLDemoConnected") { startDemoConnected() }
        } else {
            Task { await loadManager() }
        }
    }

    var isOn: Bool { phase == .connected || phase == .connecting }
    var isBusy: Bool { phase == .connecting || phase == .disconnecting }

    // MARK: System VPN profile

    private func loadManager() async {
        do {
            let all = try await NETunnelProviderManager.loadAllFromPreferences()
            let mine = all.first { ($0.protocolConfiguration as? NETunnelProviderProtocol)?.providerBundleIdentifier == tunnelBundleId }
            manager = mine
            if let m = mine { observe(m) }
            if let m = mine, m.connection.status == .connected || m.connection.status == .connecting {
                restore(from: m)
            }
        } catch {
            toast = T("Couldn't read the VPN settings: ") + error.localizedDescription
        }
    }

    private func restore(from m: NETunnelProviderManager) {
        let cfg = (m.protocolConfiguration as? NETunnelProviderProtocol)?.providerConfiguration ?? [:]
        let engine = TunnelEngine(rawValue: cfg[SharedKeys.engine] as? String ?? "") ?? .openvpn
        currentMode = engine == .proxy ? .proxy : (((cfg[SharedKeys.serverId] as? String) ?? "").hasPrefix("vg:") ? .free : .proton)
        if let id = cfg[SharedKeys.serverId] as? String { current = server(for: id) }
        proxyOn = engine == .proxy
        connectedAt = m.connection.connectedDate ?? Date()
        phase = m.connection.status == .connected ? .connected : .connecting
        if phase == .connected { didConnect(fresh: false) }
    }

    private func server(for id: String) -> Server? {
        if id.hasPrefix("wg:") { return WgProfiles.shared.byId(id) }
        if ProtonServers.isProtonId(id) { return ProtonServers.shared.byId(id) }
        return ServerRepository.shared.find(id)
    }

    private func observe(_ m: NETunnelProviderManager) {
        if let o = statusObserver { NotificationCenter.default.removeObserver(o) }
        statusObserver = NotificationCenter.default.addObserver(forName: .NEVPNStatusDidChange, object: m.connection, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.statusChanged() }
        }
    }

    private func ensureManager() async throws -> NETunnelProviderManager {
        if let m = manager { return m }
        let all = try await NETunnelProviderManager.loadAllFromPreferences()
        let m = all.first { ($0.protocolConfiguration as? NETunnelProviderProtocol)?.providerBundleIdentifier == tunnelBundleId }
            ?? NETunnelProviderManager()
        manager = m
        observe(m)
        return m
    }

    // MARK: Connect / disconnect

    /// Connects with the service picked on Home.
    func connect(_ target: Target? = nil, mode: ServiceMode? = nil) {
        let mode = mode ?? settings.service
        let t = target ?? Target.decode(settings.lastTarget)
        pausedUntil = nil
        pauseTask?.cancel()
        lastSummary = nil
        Task { await start(t, mode: mode) }
    }

    private func start(_ t: Target, mode: ServiceMode) async {
        target = t
        currentMode = mode
        attempt = 0
        exit = nil
        exitVerified = false
        phase = .connecting
        if mode == .proxy {
            guard settings.proxy.isSet else {
                fail(T("Add a proxy first (Proxy only → Edit)."))
                return
            }
            candidates = []
            current = nil
            attemptText = T("Starting proxy…")
            await launch(server: nil)
            return
        }
        attemptText = T("Finding the fastest server…")
        candidates = await pickCandidates(t, mode: mode)
        guard !candidates.isEmpty else {
            if mode == .proton {
                fail(T("Add your Proton login or import a WireGuard file first (Proton VPN screen)."))
            } else {
                fail(T("No free server is online there right now. Try another country or refresh the list."))
            }
            return
        }
        await tryCurrent()
    }

    private func pickCandidates(_ t: Target, mode: ServiceMode) async -> [Server] {
        let pref = settings.protoPref
        switch mode {
        case .free:
            let repo = ServerRepository.shared
            if repo.servers.isEmpty { await repo.refresh() }
            var t2 = t
            if t.isProton { t2 = .best }
            let first = repo.candidates(t2, proto: pref, max: 10)
            // Ping the shortlist from the phone so the closest ones go first.
            await repo.measurePing(first)
            return repo.candidates(t2, proto: pref, max: 6)
        case .proton:
            var list = WgProfiles.shared.forTarget(t.isProton ? t : .proton(t.countryCode))
            if ProtonAccount.shared.hasLogin {
                let ps = ProtonServers.shared
                if !ps.ready { await ps.refresh() }
                let pt: Target = t.isProton ? t : .proton(t.countryCode)
                await ps.measure(Array(ps.pool(for: pt).shuffled().prefix(16)))
                list += ps.candidates(pt, proto: pref, max: 6)
            }
            return Array(list.prefix(8))
        case .proxy:
            return []
        }
    }

    private func tryCurrent() async {
        guard attempt < candidates.count else {
            fail(T("None of the \(candidates.count) servers answered. Try another country or refresh the list."))
            return
        }
        let s = candidates[attempt]
        current = s
        attemptText = T("Connecting to \(s.countryName)…") + (candidates.count > 1 ? "  ·  \(attempt + 1)/\(candidates.count)" : "")
        await launch(server: s)
    }

    private func launch(server s: Server?) async {
        if demo {
            try? await Task.sleep(nanoseconds: 1_200_000_000)
            guard phase == .connecting else { return }
            if s == nil { proxyOn = true }
            connectedAt = Date()
            phase = .connected
            didConnect(fresh: true)
            return
        }
        do {
            let m = try await ensureManager()
            let proto = try buildProtocol(for: s)
            m.protocolConfiguration = proto
            m.localizedDescription = "Openlane"
            m.isEnabled = true
            // Always-on is switched on only once a server has answered (see didConnect),
            // so iOS doesn't keep restarting a server that's down while we try the next one.
            m.onDemandRules = []
            m.isOnDemandEnabled = false
            try await m.saveToPreferences()
            try await m.loadFromPreferences()
            AppGroup.defaults.removeObject(forKey: SharedKeys.lastError)
            AppGroup.defaults.removeObject(forKey: SharedKeys.openVPNLastError)
            userStopping = false
            proxyOn = s == nil
            try (m.connection as? NETunnelProviderSession)?.startTunnel(options: nil)
            armTimeout(seconds: s?.wg == true ? 15 : 30)
        } catch {
            if let e = error as? NEVPNError, e.code == .configurationReadWriteFailed {
                fail(T("iPhone didn't allow the VPN profile. Tap Allow when asked, then try again."))
            } else {
                fail(error.localizedDescription)
            }
        }
    }

    /// Always-on: iOS reconnects the VPN by itself (after a reboot, a network change, or a drop).
    private func enableOnDemandIfWanted() {
        guard settings.alwaysOn, !demo, let m = manager, !m.isOnDemandEnabled else { return }
        let rule = NEOnDemandRuleConnect()
        rule.interfaceTypeMatch = .any
        m.onDemandRules = [rule]
        m.isOnDemandEnabled = true
        Task { try? await m.saveToPreferences() }
    }

    /// Stops the tunnel and waits until iOS says it's down (used between servers).
    private func stopAndWait() async {
        switching = true
        userStopping = true
        if let m = manager, m.connection.status != .disconnected, m.connection.status != .invalid {
            m.connection.stopVPNTunnel()
            for _ in 0..<25 {
                try? await Task.sleep(nanoseconds: 200_000_000)
                if m.connection.status == .disconnected || m.connection.status == .invalid { break }
            }
        }
        try? await Task.sleep(nanoseconds: 300_000_000)
        switching = false
    }

    private func armTimeout(seconds: Double) {
        timeoutTask?.cancel()
        let tried = attempt
        timeoutTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(seconds * 1_000_000_000))
            guard !Task.isCancelled else { return }
            await MainActor.run {
                guard let self = self, self.phase == .connecting, self.attempt == tried else { return }
                self.attemptFailed(reason: nil)
            }
        }
    }

    func disconnect() {
        timeoutTask?.cancel()
        rotateTask?.cancel()
        userStopping = true
        if phase == .connected { endSession() }
        if demo {
            phase = .idle
            proxyOn = false
            return
        }
        phase = .disconnecting
        Task {
            if let m = manager {
                if m.isOnDemandEnabled {
                    m.isOnDemandEnabled = false
                    try? await m.saveToPreferences()
                }
                m.connection.stopVPNTunnel()
            } else {
                phase = .idle
            }
        }
    }

    func toggle() {
        if isOn || pausedUntil != nil {
            if pausedUntil != nil {
                pausedUntil = nil
                pauseTask?.cancel()
                connect()
            } else {
                disconnect()
            }
        } else {
            connect()
        }
    }

    /// Next server in the same place.
    func nextServer() {
        guard let s = current, currentMode != .proxy else { return }
        if s.wg, let n = WgProfiles.shared.next(after: s.id) {
            reconnect(to: .single(n.id), mode: .proton)
            return
        }
        if s.proton {
            ProtonServers.shared.markBad(s.name)
            reconnect(to: .proton(s.countryCode), mode: .proton)
        } else {
            ServerRepository.shared.markBad(s.id, for: 10 * 60)
            reconnect(to: .country(s.countryCode), mode: .free)
        }
    }

    func reconnect(to target: Target, mode: ServiceMode) {
        settings.lastTarget = target.encode()
        settings.service = mode
        if phase == .connected || phase == .connecting {
            endSession()
            if demo {
                phase = .idle
                connect(target, mode: mode)
                return
            }
            Task {
                phase = .connecting
                await stopAndWait()
                userStopping = false
                connect(target, mode: mode)
            }
        } else {
            connect(target, mode: mode)
        }
    }

    /// Pause for some minutes, then reconnect by itself.
    func pause(minutes: Int) {
        disconnect()
        let until = Date().addingTimeInterval(Double(minutes) * 60)
        pausedUntil = until
        pauseTask?.cancel()
        pauseTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(minutes) * 60 * 1_000_000_000)
            guard !Task.isCancelled else { return }
            await MainActor.run {
                guard let self = self, self.pausedUntil == until else { return }
                self.pausedUntil = nil
                self.connect()
            }
        }
    }

    // MARK: Status

    private func statusChanged() {
        guard let m = manager, !switching else { return }
        switch m.connection.status {
        case .connected:
            timeoutTask?.cancel()
            if phase != .connected {
                connectedAt = m.connection.connectedDate ?? Date()
                phase = .connected
                didConnect(fresh: true)
            }
        case .connecting, .reasserting:
            if phase != .connected { phase = .connecting }
        case .disconnecting:
            if userStopping { phase = .disconnecting }
        case .disconnected, .invalid:
            if phase == .connected { endSession() }
            if userStopping || phase == .idle {
                userStopping = false
                proxyOn = false
                if case .failed = phase {} else { phase = .idle }
            } else if phase == .connecting {
                attemptFailed(reason: lastTunnelError())
            } else {
                // Dropped while connected (network change the tunnel couldn't ride out).
                proxyOn = false
                phase = .failed(T("The VPN dropped. Tap to reconnect."))
            }
        @unknown default:
            break
        }
    }

    private func lastTunnelError() -> String? {
        AppGroup.defaults.string(forKey: SharedKeys.openVPNLastError) ?? AppGroup.defaults.string(forKey: SharedKeys.lastError)
    }

    private func attemptFailed(reason: String?) {
        timeoutTask?.cancel()
        let s = current
        if reason == "authentication", s?.proton == true {
            if s?.protonPaid == true, ProtonAccount.shared.plan != .paid { ProtonAccount.shared.plan = .free }
            userStopping = true
            manager?.connection.stopVPNTunnel()
            fail(s?.protonPaid == true
                 ? T("Login rejected for this server. It needs a paid Proton plan.")
                 : T("Login rejected. Check your Proton OpenVPN username and password."))
            return
        }
        if currentMode == .proxy {
            fail(T("The proxy couldn't start."))
            return
        }
        if let s = s {
            if s.proton { ProtonServers.shared.markBad(s.name) } else if !s.wg { ServerRepository.shared.markBad(s.id) }
        }
        attempt += 1
        guard settings.autoFailover, attempt < candidates.count else {
            userStopping = true
            manager?.connection.stopVPNTunnel()
            fail(candidates.count > 1
                 ? T("None of the \(candidates.count) servers answered. Try another country or refresh the list.")
                 : T("The server didn't answer. Try another one."))
            return
        }
        Task {
            await stopAndWait()
            userStopping = false
            phase = .connecting
            await tryCurrent()
        }
    }

    private func fail(_ message: String) {
        timeoutTask?.cancel()
        attemptText = nil
        phase = .failed(message)
    }

    private func didConnect(fresh: Bool) {
        attemptText = nil
        if fresh, let s = current, s.proton, s.protonPaid {
            ProtonAccount.shared.plan = .paid
        }
        if fresh { enableOnDemandIfWanted() }
        lastStats = TunnelStats()
        lastStatsAt = Date()
        stats = TunnelStats()
        spark = Array(repeating: 0, count: 40)
        startStats()
        scheduleRotation()
        Task { await verifyExit() }
    }

    private func startStats() {
        statsTask?.cancel()
        statsTask = Task { [weak self] in
            while !Task.isCancelled {
                await self?.pollStats()
                try? await Task.sleep(nanoseconds: 1_000_000_000)
            }
        }
    }

    private func pollStats() async {
        guard phase == .connected else { return }
        var s: TunnelStats?
        if demo {
            var d = stats
            let t = Date().timeIntervalSince(connectedAt ?? Date())
            d.rx = UInt64(t * 180_000 + 2_400_000)
            d.tx = UInt64(t * 24_000 + 310_000)
            s = d
        } else if let session = manager?.connection as? NETunnelProviderSession {
            s = await withCheckedContinuation { (cont: CheckedContinuation<TunnelStats?, Never>) in
                do {
                    try session.sendProviderMessage(Data([TunnelMessage.stats.rawValue])) { data in
                        cont.resume(returning: data.flatMap { try? JSONDecoder().decode(TunnelStats.self, from: $0) })
                    }
                } catch {
                    cont.resume(returning: nil)
                }
            }
        }
        guard let new = s else { return }
        let now = Date()
        let dt = max(now.timeIntervalSince(lastStatsAt), 0.5)
        if new.rx >= lastStats.rx && lastStats.rx > 0 {
            downBps = Double(new.rx - lastStats.rx) * 8 / dt
            upBps = Double(new.tx >= lastStats.tx ? new.tx - lastStats.tx : 0) * 8 / dt
        }
        if demo {
            downBps = 900_000 + Double.random(in: 0...2_400_000)
            upBps = 120_000 + Double.random(in: 0...300_000)
        }
        lastStats = new
        lastStatsAt = now
        stats = new
        spark = Array((spark + [downBps]).suffix(40))
    }

    private func verifyExit() async {
        if demo {
            exit = ExitInfo(ip: "219.100.37.239", city: "Tokyo", region: "Tokyo", countryCode: current?.countryCode ?? "JP", org: "SoftEther Telecommunication")
            exitVerified = true
            return
        }
        try? await Task.sleep(nanoseconds: 1_500_000_000)
        guard settings.verifyExit, phase == .connected else { return }
        if let info = await Geo.lookup() {
            exit = info
            if let s = current, !s.countryCode.isEmpty {
                exitVerified = info.countryCode == s.countryCode
            } else {
                exitVerified = true
            }
        }
    }

    private func endSession() {
        statsTask?.cancel()
        guard let start = connectedAt else { return }
        let place: String
        let code: String
        if currentMode == .proxy {
            place = T("Proxy only")
            code = ""
        } else {
            place = current?.countryName ?? ""
            code = current?.countryCode ?? ""
        }
        lastSummary = History.shared.record(start: start, end: Date(), place: place, countryCode: code,
                                            server: current?.shortName ?? settings.proxy.summary,
                                            bytes: stats.rx + stats.tx, kind: currentMode.rawValue)
        connectedAt = nil
        downBps = 0
        upBps = 0
    }

    func dismissSummary() { lastSummary = nil }

    // MARK: Rotating IP

    private func scheduleRotation() {
        rotateTask?.cancel()
        let minutes = settings.rotateMinutes
        guard minutes > 0, currentMode != .proxy else { return }
        rotateTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(minutes) * 60 * 1_000_000_000)
            guard !Task.isCancelled else { return }
            await MainActor.run {
                guard let self = self, self.phase == .connected else { return }
                self.nextServer()
            }
        }
    }

    // MARK: Building the tunnel profile

    private func buildProtocol(for s: Server?) throws -> NETunnelProviderProtocol {
        var extraKeys: [String: Any] = [SharedKeys.allowLan: settings.allowLan]
        let proto: NETunnelProviderProtocol
        if let s = s, s.wg {
            proto = NETunnelProviderProtocol()
            proto.providerBundleIdentifier = tunnelBundleId
            proto.serverAddress = "\(s.ip):\(s.port)"
            extraKeys[SharedKeys.engine] = TunnelEngine.wireguard.rawValue
            extraKeys[SharedKeys.wgConfig] = s.config
            extraKeys[SharedKeys.dns] = settings.dnsServers
            extraKeys[SharedKeys.title] = s.name
            extraKeys[SharedKeys.serverId] = s.id
            proto.includeAllNetworks = settings.killSwitch
            proto.excludeLocalNetworks = settings.allowLan
            proto.providerConfiguration = extraKeys
        } else if let s = s {
            proto = try openVPNProtocol(s)
            var cfg = proto.providerConfiguration ?? [:]
            cfg[SharedKeys.engine] = TunnelEngine.openvpn.rawValue
            cfg[SharedKeys.title] = s.shortName
            cfg[SharedKeys.serverId] = s.id
            for (k, v) in extraKeys { cfg[k] = v }
            proto.providerConfiguration = cfg
            proto.excludeLocalNetworks = settings.allowLan
        } else {
            let p = settings.proxy
            let payload = ProxyPayload(type: p.type, host: p.host.trimmingCharacters(in: .whitespaces), port: p.port,
                                       username: p.username.isEmpty ? nil : p.username,
                                       password: Keychain.get("proxy.password"))
            proto = NETunnelProviderProtocol()
            proto.providerBundleIdentifier = tunnelBundleId
            proto.serverAddress = "\(payload.host):\(payload.port)"
            extraKeys[SharedKeys.engine] = TunnelEngine.proxy.rawValue
            extraKeys[SharedKeys.proxy] = String(decoding: try JSONEncoder().encode(payload), as: UTF8.self)
            extraKeys[SharedKeys.title] = p.summary
            proto.providerConfiguration = extraKeys
        }
        return proto
    }

    private func openVPNProtocol(_ s: Server) throws -> NETunnelProviderProtocol {
        let parsed = try OpenVPN.ConfigurationParser.parsed(fromContents: s.config)
        var b = parsed.configuration.builder()
        if !s.proton {
            // VPN Gate runs SoftEther servers with older certificates.
            b.tlsSecurityLevel = 0
        }
        b.routingPolicies = [.IPv4, .IPv6]
        let dns = settings.dnsServers
        if !dns.isEmpty {
            b.dnsServers = dns
            b.noPullMask = [.dns]
        }
        var username: String?
        var passwordRef: Data?
        if s.proton {
            username = ProtonAccount.shared.username
            passwordRef = Keychain.reference(ProtonAccount.passwordKey)
        } else if parsed.configuration.authUserPass == true {
            // VPN Gate accepts vpn / vpn.
            Keychain.set("vpn", for: "vpngate.password")
            username = "vpn"
            passwordRef = Keychain.reference("vpngate.password")
        }
        var pc = OpenVPN.ProviderConfiguration(s.shortName, appGroup: AppGroup.id, configuration: b.build())
        pc.username = username
        pc.masksPrivateData = true
        var extra = NetworkExtensionExtra()
        extra.passwordReference = passwordRef
        extra.killSwitch = settings.killSwitch
        return try pc.asTunnelProtocol(withBundleIdentifier: tunnelBundleId, extra: extra)
    }

    // MARK: Preview

    private func startDemoConnected() {
        let s = Server(id: "vg:219.100.37.239:443:tcp", name: "public-vpn-126", ip: "219.100.37.239", port: 443, proto: .tcp,
                       countryCode: "JP", countryName: Countries.name("JP"), pingMs: 128, config: "")
        current = s
        currentMode = .free
        connectedAt = Date().addingTimeInterval(-14)
        phase = .connected
        didConnect(fresh: true)
    }
}
