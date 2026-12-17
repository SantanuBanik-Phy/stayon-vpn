import Foundation

/// A WireGuard profile in wg-quick format ([Interface] + [Peer] sections), as Proton and others
/// hand them out. Parsed without WireGuardKit so the app can check a file before saving it; the
/// tunnel turns it into WireGuardKit's TunnelConfiguration.
struct WgQuickConfig: Equatable {
    struct Peer: Equatable {
        var publicKey = ""
        var presharedKey: String?
        var allowedIPs: [String] = []
        var endpoint: String?
        var keepalive: UInt16?
    }

    var privateKey = ""
    var addresses: [String] = []
    var dns: [String] = []
    var mtu: UInt16?
    var listenPort: UInt16?
    var peers: [Peer] = []

    enum ParseError: Error, LocalizedError, Equatable {
        case noInterface
        case badPrivateKey
        case noAddress
        case noPeer
        case badPublicKey
        case noEndpoint
        case badLine(String)

        var errorDescription: String? {
            switch self {
            case .noInterface: return "This isn't a WireGuard file (no [Interface] section)."
            case .badPrivateKey: return "The file's PrivateKey is missing or damaged."
            case .noAddress: return "The file has no Address line."
            case .noPeer: return "The file has no [Peer] section."
            case .badPublicKey: return "A peer's PublicKey is missing or damaged."
            case .noEndpoint: return "The peer has no Endpoint (server address)."
            case .badLine(let l): return "Couldn't read this line: \(l)"
            }
        }
    }

    /// The first peer's server host and port.
    var endpointHost: String? { peers.first?.endpoint.flatMap { Self.splitEndpoint($0)?.host } }
    var endpointPort: Int? { peers.first?.endpoint.flatMap { Self.splitEndpoint($0)?.port } }

    static func isKey(_ s: String) -> Bool {
        guard let d = Data(base64Encoded: s.trimmingCharacters(in: .whitespaces)) else { return false }
        return d.count == 32
    }

    /// "host:port" or "[v6]:port".
    static func splitEndpoint(_ s: String) -> (host: String, port: Int)? {
        let t = s.trimmingCharacters(in: .whitespaces)
        if t.hasPrefix("[") {
            guard let close = t.firstIndex(of: "]") else { return nil }
            let host = String(t[t.index(after: t.startIndex)..<close])
            let rest = t[t.index(after: close)...]
            guard rest.hasPrefix(":"), let port = Int(rest.dropFirst()), (1...65535).contains(port) else { return nil }
            return (host, port)
        }
        guard let colon = t.lastIndex(of: ":") else { return nil }
        let host = String(t[..<colon])
        guard !host.isEmpty, let port = Int(t[t.index(after: colon)...]), (1...65535).contains(port) else { return nil }
        return (host, port)
    }

    private static func list(_ v: String) -> [String] {
        v.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    }

    static func parse(_ text: String) throws -> WgQuickConfig {
        var cfg = WgQuickConfig()
        var section = ""
        var sawInterface = false
        var peer: Peer?
        for raw in text.replacingOccurrences(of: "\r", with: "\n").split(separator: "\n", omittingEmptySubsequences: true) {
            var line = String(raw)
            if let hash = line.firstIndex(of: "#") { line = String(line[..<hash]) }
            line = line.trimmingCharacters(in: .whitespaces)
            if line.isEmpty { continue }
            if line.hasPrefix("[") && line.hasSuffix("]") {
                if let p = peer { cfg.peers.append(p) }
                peer = nil
                section = line.dropFirst().dropLast().lowercased()
                if section == "interface" { sawInterface = true }
                if section == "peer" { peer = Peer() }
                continue
            }
            guard let eq = line.firstIndex(of: "=") else { throw ParseError.badLine(line) }
            let key = line[..<eq].trimmingCharacters(in: .whitespaces).lowercased()
            let value = line[line.index(after: eq)...].trimmingCharacters(in: .whitespaces)
            switch section {
            case "interface":
                switch key {
                case "privatekey": cfg.privateKey = value
                case "address": cfg.addresses += list(value)
                case "dns": cfg.dns += list(value)
                case "mtu": cfg.mtu = UInt16(value)
                case "listenport": cfg.listenPort = UInt16(value)
                default: break // PostUp, Table... are desktop-only
                }
            case "peer":
                switch key {
                case "publickey": peer?.publicKey = value
                case "presharedkey": peer?.presharedKey = value
                case "allowedips": peer?.allowedIPs += list(value)
                case "endpoint": peer?.endpoint = value
                case "persistentkeepalive": peer?.keepalive = UInt16(value)
                default: break
                }
            default:
                break
            }
        }
        if let p = peer { cfg.peers.append(p) }
        guard sawInterface else { throw ParseError.noInterface }
        guard isKey(cfg.privateKey) else { throw ParseError.badPrivateKey }
        guard !cfg.addresses.isEmpty else { throw ParseError.noAddress }
        guard !cfg.peers.isEmpty else { throw ParseError.noPeer }
        for p in cfg.peers {
            guard isKey(p.publicKey) else { throw ParseError.badPublicKey }
            if let psk = p.presharedKey, !isKey(psk) { throw ParseError.badPublicKey }
        }
        guard let ep = cfg.peers.first?.endpoint, splitEndpoint(ep) != nil else { throw ParseError.noEndpoint }
        return cfg
    }

    /// Back to wg-quick text (what the app stores and hands to the tunnel).
    func serialized() -> String {
        var s = "[Interface]\nPrivateKey = \(privateKey)\n"
        if !addresses.isEmpty { s += "Address = \(addresses.joined(separator: ", "))\n" }
        if !dns.isEmpty { s += "DNS = \(dns.joined(separator: ", "))\n" }
        if let mtu = mtu { s += "MTU = \(mtu)\n" }
        if let lp = listenPort { s += "ListenPort = \(lp)\n" }
        for p in peers {
            s += "\n[Peer]\nPublicKey = \(p.publicKey)\n"
            if let psk = p.presharedKey { s += "PresharedKey = \(psk)\n" }
            if !p.allowedIPs.isEmpty { s += "AllowedIPs = \(p.allowedIPs.joined(separator: ", "))\n" }
            if let ep = p.endpoint { s += "Endpoint = \(ep)\n" }
            if let ka = p.keepalive { s += "PersistentKeepalive = \(ka)\n" }
        }
        return s
    }
}
