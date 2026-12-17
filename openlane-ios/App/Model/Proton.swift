import Foundation

/// One of Proton VPN's OpenVPN servers. Paid ones need a paid Proton plan (Plus, Unlimited...).
struct ProtonServer: Equatable {
    var name: String
    var cc: String
    var city: String
    var host: String
    var ip: String
    var tcp: Bool
    var udp: Bool
    var paid: Bool
}

enum ProtonPlan: String {
    case unknown, free, paid
    var label: String {
        switch self {
        case .unknown: return "Not sure yet"
        case .free: return "Free plan"
        case .paid: return "Paid plan"
        }
    }
}

/// The person's own Proton OpenVPN login (account.protonvpn.com → Account → OpenVPN / IKEv2 username).
/// The password stays in the Keychain; nothing is ever sent anywhere but Proton's servers.
@MainActor
final class ProtonAccount: ObservableObject {
    static let shared = ProtonAccount()
    static let passwordKey = "proton.password"

    @Published private(set) var username: String
    @Published var plan: ProtonPlan { didSet { UserDefaults.standard.set(plan.rawValue, forKey: "proton.plan") } }

    private init() {
        username = UserDefaults.standard.string(forKey: "proton.username") ?? ""
        plan = ProtonPlan(rawValue: UserDefaults.standard.string(forKey: "proton.plan") ?? "") ?? .unknown
    }

    var hasLogin: Bool { !username.isEmpty && Keychain.get(Self.passwordKey) != nil }

    func save(username: String, password: String) {
        let u = username.trimmingCharacters(in: .whitespacesAndNewlines)
        self.username = u
        UserDefaults.standard.set(u, forKey: "proton.username")
        Keychain.set(password, for: Self.passwordKey)
        plan = .unknown
    }

    func forget() {
        username = ""
        UserDefaults.standard.removeObject(forKey: "proton.username")
        Keychain.set(nil, for: Self.passwordKey)
        plan = .unknown
    }
}

/// Proton VPN's servers: the free ones (10 countries) and, for paid logins, every other country.
/// The list ships inside the app (made by the build from public data) and is refreshed from
/// Openlane's update channel. It holds no secrets: addresses plus Proton's public CA and
/// tls-crypt key, which are the same in every Proton OpenVPN file.
@MainActor
final class ProtonServers: ObservableObject {
    static let shared = ProtonServers()
    static let channelURL = "https://github.com/SantanuBanik-Phy/stayon-vpn/releases/download/openlane-v1.0.8/proton.json"
    /// Countries on Proton's free plan, nearest to South Asia first.
    static let freeCountries = ["SG", "JP", "NL", "US", "CA", "RO", "PL", "NO", "CH", "MX"]
    /// Paid countries shown first (the ones people here ask for most).
    static let paidFirst = ["IN", "BD", "GB", "SG", "US", "AE", "HK", "MY", "TH", "DE", "FR", "AU"]
    static let paidHubs = ["IN", "SG", "HK", "JP", "AE", "MY", "DE", "NL", "GB", "FR", "CH", "US", "CA", "AU"]
    static let udpPort = 51820
    static let tcpPort = 443

    @Published private(set) var servers: [ProtonServer] = []
    /// Round trip from this phone by server name.
    @Published private(set) var ping: [String: Int] = [:]
    @Published private(set) var pinging = false
    @Published private(set) var updatedAt: Date?

    private var ca = ""
    private var tlsCrypt = ""
    private var badUntil: [String: Date] = [:]

    private var cacheURL: URL {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent("proton.json")
    }

    private init() {
        var cached: Date?
        if let data = try? Data(contentsOf: cacheURL) { cached = try? load(data) }
        if let url = Bundle.main.url(forResource: "proton", withExtension: "json"), let data = try? Data(contentsOf: url) {
            let stamp = (try? JSONSerialization.jsonObject(with: data) as? [String: Any])?["updated"] as? Double ?? 0
            if cached == nil || Date(timeIntervalSince1970: stamp) > cached! { _ = try? load(data) }
        }
    }

    var ready: Bool { !servers.isEmpty && !ca.isEmpty }

    @discardableResult
    private func load(_ data: Data) throws -> Date {
        guard let o = try JSONSerialization.jsonObject(with: data) as? [String: Any] else { throw URLError(.cannotParseResponse) }
        var list: [ProtonServer] = []
        for (key, paid) in [("servers", false), ("paid", true)] {
            for s in o[key] as? [[String: Any]] ?? [] {
                guard let name = s["name"] as? String, let cc = s["cc"] as? String, let ip = s["ip"] as? String else { continue }
                list.append(ProtonServer(name: name, cc: cc.uppercased(), city: s["city"] as? String ?? "",
                                         host: s["host"] as? String ?? "", ip: ip,
                                         tcp: s["tcp"] as? Bool ?? true, udp: s["udp"] as? Bool ?? true, paid: paid))
            }
        }
        let newCa = o["ca"] as? String ?? ""
        let newKey = o["tlsCrypt"] as? String ?? ""
        guard list.count >= 10, newCa.contains("BEGIN CERTIFICATE"), newKey.contains("OpenVPN Static key") else {
            throw URLError(.cannotParseResponse)
        }
        ca = newCa
        tlsCrypt = newKey
        servers = list
        let at = Date(timeIntervalSince1970: o["updated"] as? Double ?? 0)
        updatedAt = at
        return at
    }

    func refreshIfStale() async {
        if let at = updatedAt, Date().timeIntervalSince(at) < 24 * 3600, ready { return }
        await refresh()
    }

    @discardableResult
    func refresh() async -> Bool {
        guard let data = try? await Net.get(Self.channelURL, timeout: 25) else { return false }
        let before = updatedAt ?? .distantPast
        guard let at = try? load(data), at >= before else { return false }
        try? data.write(to: cacheURL)
        return true
    }

    // MARK: Grouping

    struct CountryGroup: Identifiable {
        var code: String
        var servers: [ProtonServer]
        var bestPing: Int?
        var cities: [String]
        var paidOnly: Bool
        var id: String { code }
    }

    /// Countries in display order: free countries first, then paid ones (India, Bangladesh, UK... first).
    var countries: [CountryGroup] {
        let by = Dictionary(grouping: servers, by: \.cc)
        let rest = by.keys.filter { !Self.freeCountries.contains($0) && !Self.paidFirst.contains($0) }
            .sorted { Countries.name($0) < Countries.name($1) }
        var seenCodes = Set<String>()
        let order = (Self.freeCountries + Self.paidFirst + rest).filter { seenCodes.insert($0).inserted }
        let p = ping
        return order.compactMap { cc in
            guard let s = by[cc] else { return nil }
            var cities: [String] = []
            for c in s.map(\.city) where !c.isEmpty && !cities.contains(c) { cities.append(c) }
            return CountryGroup(code: cc, servers: s, bestPing: s.compactMap { p[$0.name] }.min(),
                                cities: cities, paidOnly: s.allSatisfy(\.paid))
        }
    }

    var paidCount: Int { servers.filter(\.paid).count }
    var countryCount: Int { Set(servers.map(\.cc)).count }

    func usable(_ s: ProtonServer) -> Bool { !s.paid || ProtonAccount.shared.plan != .free }

    /// Pings up to 4 servers per free country (2 per paid-only country) so every country gets a number.
    func measure(_ only: [ProtonServer]? = nil) async {
        let pick: [ProtonServer] = only ?? Dictionary(grouping: servers.filter { usable($0) }, by: \.cc).values.flatMap { g in
            Array(g.shuffled().prefix(g.allSatisfy(\.paid) ? 2 : 4))
        }
        guard !pick.isEmpty, !pinging else { return }
        pinging = true
        let res = await Net.pingAll(pick.map { ($0.name, $0.ip, Self.tcpPort) }, timeout: 2)
        var map = ping
        for s in pick { map[s.name] = res[s.name] }
        ping = map
        pinging = false
    }

    func markBad(_ name: String) { badUntil[name] = Date().addingTimeInterval(10 * 60) }
    private func isBad(_ name: String) -> Bool { (badUntil[name] ?? .distantPast) > Date() }

    // MARK: Servers for the tunnel

    static func isProtonId(_ id: String) -> Bool { id.hasPrefix("pv:") }

    func byId(_ id: String) -> Server? {
        guard Self.isProtonId(id) else { return nil }
        let rest = String(id.dropFirst(3))
        guard let colon = rest.lastIndex(of: ":") else { return nil }
        let name = String(rest[..<colon])
        let tcp = rest[rest.index(after: colon)...] == "tcp"
        return servers.first { $0.name == name }.map { toServer($0, tcp: tcp) }
    }

    /// An OpenVPN config for one Proton server. TunnelKit reads it (UDP first, then TCP on the same server).
    func toServer(_ p: ProtonServer, tcp: Bool) -> Server {
        var cfg = "client\ndev tun\n"
        var remotes: [String] = []
        if tcp || !p.udp {
            remotes.append("remote \(p.ip) \(Self.tcpPort) tcp")
        } else {
            remotes.append("remote \(p.ip) \(Self.udpPort) udp")
            if p.tcp { remotes.append("remote \(p.ip) \(Self.tcpPort) tcp") }
        }
        cfg += remotes.joined(separator: "\n") + "\n"
        cfg += "nobind\ncipher AES-256-GCM\nauth SHA512\nremote-cert-tls server\nauth-user-pass\nreneg-sec 0\ntun-mtu 1500\n"
        cfg += "<ca>\n\(ca.trimmingCharacters(in: .whitespacesAndNewlines))\n</ca>\n"
        cfg += "<tls-crypt>\n\(tlsCrypt.trimmingCharacters(in: .whitespacesAndNewlines))\n</tls-crypt>\n"
        let useTcp = tcp || !p.udp
        return Server(
            id: "pv:\(p.name):\(useTcp ? "tcp" : "udp")",
            name: p.name, ip: p.ip, port: useTcp ? Self.tcpPort : Self.udpPort, proto: useTcp ? .tcp : .udp,
            countryCode: p.cc, countryName: Countries.name(p.cc), pingMs: ping[p.name] ?? 0,
            config: cfg, proton: true, protonPaid: p.paid, city: p.city
        )
    }

    /// Servers to try, fastest first.
    func candidates(_ target: Target, proto: ProtoPref, max count: Int = 6) -> [Server] {
        let first: Server?
        if case .single(let id) = target { first = byId(id) } else { first = nil }
        let code: String?
        switch target {
        case .proton(let c): code = c
        case .single: code = first?.countryCode
        default: code = nil
        }
        let plan = ProtonAccount.shared.plan
        let inPlace = servers.filter { (code == nil || $0.cc == code) && $0.name != first?.name }
        var pool: [ProtonServer]
        if plan == .paid {
            pool = code == nil ? inPlace.filter { Self.paidHubs.contains($0.cc) || !$0.paid } : inPlace
        } else {
            pool = inPlace.filter { !$0.paid }
            if pool.isEmpty && code != nil { pool = inPlace }
        }
        let good = pool.filter { !isBad($0.name) }
        pool = good.isEmpty ? pool : good
        let p = ping
        let ranked = pool.filter { p[$0.name] != nil }.sorted { p[$0.name]! < p[$1.name]! } + pool.filter { p[$0.name] == nil }.shuffled()
        var out: [Server] = []
        if let f = first { out.append(f) }
        for s in ranked where out.count < count {
            out.append(toServer(s, tcp: proto == .tcp))
        }
        return out
    }

    /// Servers a target would start from, for pinging just before connecting.
    func pool(for target: Target) -> [ProtonServer] {
        let code: String?
        switch target {
        case .proton(let c): code = c
        case .single(let id): code = byId(id)?.countryCode
        default: code = nil
        }
        let plan = ProtonAccount.shared.plan
        return servers.filter { s in
            (code == nil ? (plan == .paid ? Self.paidHubs.contains(s.cc) : !s.paid) : s.cc == code) && usable(s)
        }
    }
}
