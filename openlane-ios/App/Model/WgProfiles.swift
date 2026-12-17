import Foundation

/// WireGuard profiles the person imported (Proton's free or paid .conf files, or any other).
/// The profile text (with its private key) is kept only in the iPhone's Keychain; the list here
/// holds just names and addresses.
@MainActor
final class WgProfiles: ObservableObject {
    static let shared = WgProfiles()

    struct Entry: Codable, Identifiable, Equatable {
        var id: String
        var name: String
        var host: String
        var port: Int
        var countryCode: String
        var proton: Bool
    }

    /// What a file holds, read before saving.
    struct Info: Equatable {
        var name: String
        var host: String
        var port: Int
        var countryCode: String
        var address: String
        var proton: Bool
    }

    @Published private(set) var entries: [Entry] = []
    @Published private(set) var ping: [String: Int] = [:]

    private init() {
        if let data = UserDefaults.standard.data(forKey: "wg.index"),
           let list = try? JSONDecoder().decode([Entry].self, from: data) {
            entries = list
        }
    }

    private func saveIndex() {
        UserDefaults.standard.set(try? JSONEncoder().encode(entries), forKey: "wg.index")
    }

    var servers: [Server] { entries.compactMap { server(for: $0, withConfig: false) } }

    private func server(for e: Entry, withConfig: Bool) -> Server? {
        let text = withConfig ? (Keychain.get("wg." + e.id) ?? "") : ""
        if withConfig && text.isEmpty { return nil }
        return Server(
            id: "wg:" + e.id, name: e.name, ip: e.host, port: e.port, proto: .udp,
            countryCode: e.countryCode,
            countryName: e.countryCode.isEmpty ? "WireGuard" : Countries.name(e.countryCode),
            pingMs: ping["wg:" + e.id] ?? 0,
            operatorName: e.proton ? "Proton VPN" : "",
            config: text, wg: true
        )
    }

    /// The profile with its key, for connecting.
    func byId(_ id: String) -> Server? {
        guard let e = entries.first(where: { "wg:" + $0.id == id }) else { return nil }
        return server(for: e, withConfig: true)
    }

    nonisolated static func inspect(_ text: String, fileName: String? = nil) -> Info? {
        guard let cfg = try? WgQuickConfig.parse(text), let host = cfg.endpointHost, let port = cfg.endpointPort else { return nil }
        // Proton writes the server under [Peer] as a comment, e.g. "# NL-FREE#123" or "# US-NY#45".
        var peerComment: String?
        var inPeer = false
        for raw in text.split(whereSeparator: \.isNewline) {
            let t = raw.trimmingCharacters(in: .whitespaces)
            if t.hasPrefix("[") { inPeer = t.lowercased() == "[peer]"; continue }
            if inPeer, t.hasPrefix("#") {
                let c = t.dropFirst().trimmingCharacters(in: .whitespaces)
                if !c.isEmpty { peerComment = c; break }
            }
        }
        let file = fileName.map { ($0 as NSString).lastPathComponent }.map { ($0 as NSString).deletingPathExtension }
        var cc = ""
        let patterns = ["(?:^|[^A-Za-z])([A-Z]{2})(?:-[A-Z0-9]+)?#\\d+", "(?:^|[-_ ])([A-Za-z]{2})[-_](?:FREE[-_#]?|[A-Za-z]{2,3}[-_#]?)?\\d+"]
        outer: for s in [peerComment, file].compactMap({ $0 }) {
            for p in patterns {
                guard let re = try? NSRegularExpression(pattern: p),
                      let m = re.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)),
                      let r = Range(m.range(at: 1), in: s) else { continue }
                var code = s[r].uppercased()
                if code == "UK" { code = "GB" }
                if Locale.Region.isoRegions.contains(where: { $0.identifier == code }) {
                    cc = code
                    break outer
                }
            }
        }
        var proton = cfg.dns.contains("10.2.0.1")
        if let c = peerComment, c.range(of: "^[A-Z]{2}(-[A-Z0-9]+)*#\\d+$", options: .regularExpression) != nil { proton = true }
        let name = String((peerComment ?? file ?? host).prefix(40))
        let addr = cfg.addresses.first { !$0.contains(":") } ?? cfg.addresses.first ?? ""
        return Info(name: name, host: host, port: port, countryCode: cc, address: addr, proton: proton)
    }

    enum ImportError: LocalizedError {
        case notWireGuard
        case keychain
        var errorDescription: String? {
            switch self {
            case .notWireGuard: return "That isn't a WireGuard profile."
            case .keychain: return "This iPhone couldn't store the profile safely, so it wasn't saved."
            }
        }
    }

    /// Saves a profile (text into the Keychain). Returns the new entry.
    @discardableResult
    func add(text: String, name: String, fileName: String? = nil) throws -> Entry {
        guard let info = Self.inspect(text, fileName: fileName), let cfg = try? WgQuickConfig.parse(text) else {
            throw ImportError.notWireGuard
        }
        let id = String(UUID().uuidString.replacingOccurrences(of: "-", with: "").prefix(12)).lowercased()
        guard Keychain.set(cfg.serialized(), for: "wg." + id) else { throw ImportError.keychain }
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let e = Entry(id: id, name: String((trimmed.isEmpty ? info.name : trimmed).prefix(40)), host: info.host,
                      port: info.port, countryCode: info.countryCode, proton: info.proton)
        entries.append(e)
        saveIndex()
        return e
    }

    func remove(_ serverId: String) {
        let id = serverId.hasPrefix("wg:") ? String(serverId.dropFirst(3)) : serverId
        Keychain.set(nil, for: "wg." + id)
        entries.removeAll { $0.id == id }
        saveIndex()
    }

    /// Profiles to try first: the picked one then the others, or a Proton country's profiles.
    func forTarget(_ target: Target) -> [Server] {
        switch target {
        case .single(let id):
            guard id.hasPrefix("wg:") else { return [] }
            let rest = entries.filter { "wg:" + $0.id != id }.sorted { (ping["wg:" + $0.id] ?? .max) < (ping["wg:" + $1.id] ?? .max) }
            return ([byId(id)] + rest.map { byId("wg:" + $0.id) }).compactMap { $0 }
        case .proton(let code):
            return entries.filter { code == nil || $0.countryCode == code }
                .sorted { (ping["wg:" + $0.id] ?? .max) < (ping["wg:" + $1.id] ?? .max) }
                .compactMap { byId("wg:" + $0.id) }
        default:
            return []
        }
    }

    func next(after id: String) -> Server? {
        guard entries.count > 1, let i = entries.firstIndex(where: { "wg:" + $0.id == id }) else { return nil }
        return byId("wg:" + entries[(i + 1) % entries.count].id)
    }

    /// WireGuard answers only to valid handshakes, so "ping" here is a check that the host resolves
    /// and the network path is up (a TCP handshake to port 443 of the same server, which Proton answers).
    func measure() async {
        let items = entries.map { ("wg:" + $0.id, $0.host, 443) }
        guard !items.isEmpty else { return }
        let res = await Net.pingAll(items, timeout: 2)
        var map = ping
        for (id, _, _) in items { map[id] = res[id] }
        ping = map
    }
}
