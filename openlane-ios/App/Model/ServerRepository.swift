import Foundation

/// Free servers from VPN Gate (University of Tsukuba's volunteer network), via its public list,
/// plus Openlane's own collector list (published by the project's GitHub workflow), which gathers
/// VPN Gate servers around the clock. Servers seen in the last 36 hours are kept (a week for
/// India, UK, Bangladesh and USA, which are rare), the same as the Android app.
@MainActor
final class ServerRepository: ObservableObject {
    static let shared = ServerRepository()

    nonisolated static let sources = ["https://www.vpngate.net/api/iphone/", "http://www.vpngate.net/api/iphone/"]
    nonisolated static let collectorURL = "https://github.com/SantanuBanik-Phy/stayon-vpn/releases/download/openlane-v1.0.8/servers.csv"
    /// Countries people ask for most; shown first even when no free server is online there.
    static let featured = ["IN", "US", "GB", "BD", "JP", "SG", "KR", "DE"]
    nonisolated static let priority: Set<String> = ["IN", "GB", "BD", "US"]
    nonisolated static let keep: TimeInterval = 36 * 3600
    nonisolated static let priorityKeep: TimeInterval = 7 * 24 * 3600
    static let maxAge: TimeInterval = 30 * 60

    @Published private(set) var servers: [Server] = []
    @Published private(set) var loading = false
    @Published private(set) var error: String?
    @Published private(set) var updatedAt: Date?
    /// Round trip measured from this phone (TCP handshake), by server id.
    @Published private(set) var livePing: [String: Int] = [:]
    @Published private(set) var pinging = false

    /// id -> (last seen, raw CSV line)
    private var seen: [String: (Date, String)] = [:]
    private var badUntil: [String: Date] = [:]

    private var cacheURL: URL {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent("servers-seen.csv")
    }

    private init() {
        if let text = try? String(contentsOf: cacheURL, encoding: .utf8) {
            merge(Self.parseLines(text, defaultSeen: Date.distantPast))
            publish()
            updatedAt = (try? FileManager.default.attributesOfItem(atPath: cacheURL.path)[.modificationDate]) as? Date
        }
    }

    var isStale: Bool {
        guard let at = updatedAt else { return true }
        return Date().timeIntervalSince(at) > Self.maxAge || servers.isEmpty
    }

    func refreshIfStale() async {
        if isStale { await refresh() }
    }

    @discardableResult
    func refresh() async -> Bool {
        if loading { return false }
        loading = true
        error = nil
        defer { loading = false }
        let now = Date()
        var gotDirect = false
        var lastError: Error?
        for src in Self.sources {
            do {
                let text = try await Net.getText(src, timeout: 25)
                let parsed = await Task.detached { Self.parseLines(text, defaultSeen: now) }.value
                if !parsed.isEmpty {
                    merge(parsed)
                    gotDirect = true
                    break
                }
            } catch {
                lastError = error
            }
        }
        var gotCollector = false
        if let text = try? await Net.getText(Self.collectorURL, timeout: 25) {
            let parsed = await Task.detached { Self.parseLines(text, defaultSeen: now.addingTimeInterval(-1800)) }.value
            if !parsed.isEmpty {
                merge(parsed)
                gotCollector = true
            }
        }
        publish()
        if gotDirect || gotCollector {
            save()
            updatedAt = Date()
            return true
        }
        error = servers.isEmpty
            ? "Couldn't load the free server list (\(lastError?.localizedDescription ?? "no servers")). Check your internet and try again."
            : "Couldn't refresh the list, showing the servers seen earlier."
        return false
    }

    // MARK: Parsing

    /// Parsed lines: (server, last seen, raw csv line).
    nonisolated static func parseLines(_ text: String, defaultSeen: Date) -> [(Server, Date, String)] {
        var out: [(Server, Date, String)] = []
        let cutoff = Date().addingTimeInterval(-keep)
        let priorityCutoff = Date().addingTimeInterval(-priorityKeep)
        for raw in text.split(whereSeparator: \.isNewline) {
            var line = raw.trimmingCharacters(in: .whitespaces)
            if line.isEmpty || line.hasPrefix("*") || line.hasPrefix("#") { continue }
            var at = defaultSeen
            if let bar = line.firstIndex(of: "|"), let comma = line.firstIndex(of: ","), bar < comma {
                let stamp = line[..<bar]
                if stamp.count <= 20, let ms = Double(stamp) {
                    at = ms > 0 ? Date(timeIntervalSince1970: ms / 1000) : defaultSeen
                }
                line = String(line[line.index(after: bar)...])
            }
            guard let srv = parseLine(line) else { continue }
            if at != Date.distantPast && at < cutoff && !(priority.contains(srv.countryCode) && at > priorityCutoff) { continue }
            out.append((srv, at, line))
        }
        return out
    }

    nonisolated static func parseLine(_ line: String) -> Server? {
        let f = line.components(separatedBy: ",")
        guard f.count >= 15 else { return nil }
        let b64 = f[f.count - 1].trimmingCharacters(in: .whitespaces)
        guard !b64.isEmpty, let data = Data(base64Encoded: b64, options: .ignoreUnknownCharacters),
              let config = String(data: data, encoding: .utf8) ?? String(data: data, encoding: .isoLatin1),
              let pp = protoAndPort(config) else { return nil }
        let (proto, port) = pp
        let ip = f[1].trimmingCharacters(in: .whitespaces)
        let cc = f[6].trimmingCharacters(in: .whitespaces).uppercased()
        return Server(
            id: "vg:\(ip):\(port):\(proto.rawValue)",
            name: f[0].trimmingCharacters(in: .whitespaces),
            ip: ip,
            port: port,
            proto: proto,
            countryCode: cc,
            countryName: Countries.name(cc, fallback: f[5].trimmingCharacters(in: .whitespaces)),
            score: Int64(f[2].trimmingCharacters(in: .whitespaces)) ?? 0,
            pingMs: Int(f[3].trimmingCharacters(in: .whitespaces)) ?? 0,
            speedBps: Int64(f[4].trimmingCharacters(in: .whitespaces)) ?? 0,
            sessions: Int(f[7].trimmingCharacters(in: .whitespaces)) ?? 0,
            uptimeMs: Int64(f[8].trimmingCharacters(in: .whitespaces)) ?? 0,
            operatorName: f[12..<(f.count - 2)].joined(separator: ",").trimmingCharacters(in: .whitespaces),
            config: config
        )
    }

    /// The first `remote` line's protocol and port.
    nonisolated static func protoAndPort(_ config: String) -> (Proto, Int)? {
        var protoLine: String?
        var remote: [String]?
        for raw in config.split(whereSeparator: \.isNewline) {
            let parts = raw.trimmingCharacters(in: .whitespaces).split(whereSeparator: { $0 == " " || $0 == "\t" }).map(String.init)
            guard let key = parts.first?.lowercased() else { continue }
            if key == "remote", remote == nil, parts.count >= 3 { remote = parts }
            if key == "proto", parts.count >= 2 { protoLine = parts[1] }
        }
        guard let r = remote, let port = Int(r[2]) else { return nil }
        let p = (r.count >= 4 ? r[3] : (protoLine ?? "udp")).lowercased()
        return (p.hasPrefix("tcp") ? .tcp : .udp, port)
    }

    private func merge(_ parsed: [(Server, Date, String)]) {
        for (srv, at, line) in parsed {
            if let prev = seen[srv.id], prev.0 >= at { continue }
            seen[srv.id] = (at, line)
        }
    }

    private func publish() {
        let now = Date()
        var list: [Server] = []
        var keepIds = Set<String>()
        for (id, entry) in seen {
            guard var srv = Self.parseLine(entry.1) else { continue }
            let at = entry.0
            let limit = Self.priority.contains(srv.countryCode) ? Self.priorityKeep : Self.keep
            if at != Date.distantPast && now.timeIntervalSince(at) > limit { continue }
            srv.lastSeen = at == Date.distantPast ? nil : at
            keepIds.insert(id)
            list.append(srv)
        }
        seen = seen.filter { keepIds.contains($0.key) }
        servers = list
    }

    private func save() {
        var s = "# Openlane seen servers\n"
        for (_, entry) in seen {
            s += "\(Int64(entry.0.timeIntervalSince1970 * 1000))|\(entry.1)\n"
        }
        try? s.write(to: cacheURL, atomically: true, encoding: .utf8)
    }

    // MARK: Picking

    func find(_ id: String) -> Server? { servers.first { $0.id == id } }

    func count(in code: String) -> Int { servers.filter { $0.countryCode == code }.count }

    struct CountryCount: Identifiable {
        var code: String
        var count: Int
        var bestPing: Int?
        var id: String { code }
    }

    /// Countries with servers, most servers first, featured ones on top.
    var countries: [CountryCount] {
        let by = Dictionary(grouping: servers, by: \.countryCode)
        let ping = livePing
        return by.map { entry in
            CountryCount(code: entry.key, count: entry.value.count, bestPing: entry.value.compactMap { s in ping[s.id] }.min())
        }
            .sorted { a, b in
                let fa = Self.featured.firstIndex(of: a.code) ?? 99
                let fb = Self.featured.firstIndex(of: b.code) ?? 99
                if fa != fb { return fa < fb }
                return a.count > b.count
            }
    }

    func markBad(_ id: String, for seconds: TimeInterval = 20 * 60) { badUntil[id] = Date().addingTimeInterval(seconds) }
    func isBad(_ id: String) -> Bool { (badUntil[id] ?? .distantPast) > Date() }

    /// Higher is better: fast, close, not crowded, well rated by VPN Gate.
    func rank(_ s: Server) -> Double {
        let ping = Double(livePing[s.id] ?? (s.pingMs > 0 ? s.pingMs : 150))
        let mbps = min(max(s.speedMbps, 0), 500)
        let load = Double(min(s.sessions, 500))
        let ageH = s.lastSeen.map { Date().timeIntervalSince($0) / 3600 } ?? 0
        let stale: Double = livePing[s.id] != nil ? 0 : (ageH < 1.5 ? 0 : (ageH < 6 ? 25 : 50))
        return mbps * 2 - ping * 0.6 - load * 0.15 + min(Double(s.score) / 200_000, 60) - stale
    }

    /// Servers to try for a target, best first.
    func candidates(_ target: Target, proto: ProtoPref, max: Int = 6) -> [Server] {
        var pool: [Server]
        switch target {
        case .single(let id):
            guard let picked = find(id) else { return [] }
            let others = servers.filter { $0.countryCode == picked.countryCode && $0.id != picked.id && !isBad($0.id) }
                .sorted { rank($0) > rank($1) }
            return [picked] + others.prefix(max - 1)
        case .country(let code):
            pool = servers.filter { $0.countryCode == code }
        case .best:
            pool = servers
        case .proton:
            return []
        }
        let filtered: [Server]
        switch proto {
        case .any: filtered = pool
        case .tcp: filtered = pool.filter { $0.proto == .tcp }
        case .udp: filtered = pool.filter { $0.proto == .udp }
        }
        pool = filtered.isEmpty ? pool : filtered
        let good = pool.filter { !isBad($0.id) }
        return Array((good.isEmpty ? pool : good).sorted { rank($0) > rank($1) }.prefix(max))
    }

    /// Pings servers from this phone (all of a country, or the best 40 overall).
    func measurePing(_ list: [Server]? = nil) async {
        let pick = list ?? Array(servers.sorted { rank($0) > rank($1) }.prefix(40))
        guard !pick.isEmpty else { return }
        pinging = true
        let items = pick.map { ($0.id, $0.ip, $0.proto == .tcp ? $0.port : 443) }
        let res = await Net.pingAll(items)
        var map = livePing
        for s in pick { map[s.id] = res[s.id] }
        livePing = map
        pinging = false
    }
}
