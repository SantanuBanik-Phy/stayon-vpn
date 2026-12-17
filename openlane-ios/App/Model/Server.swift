import Foundation

enum Proto: String, Codable {
    case tcp, udp
    var label: String { rawValue.uppercased() }
}

/// One place you can connect to: a free VPN Gate server, a Proton server or an imported WireGuard profile.
struct Server: Identifiable, Equatable {
    var id: String
    var name: String
    var ip: String
    var port: Int
    var proto: Proto
    var countryCode: String
    var countryName: String
    var score: Int64 = 0
    var pingMs: Int = 0
    var speedBps: Int64 = 0
    var sessions: Int = 0
    var uptimeMs: Int64 = 0
    var operatorName: String = ""
    /// OpenVPN config text (or wg-quick text for WireGuard profiles).
    var config: String
    var lastSeen: Date?
    var proton = false
    var protonPaid = false
    var wg = false
    var city: String = ""

    var flag: String { Countries.flag(countryCode) }
    var speedMbps: Double { Double(speedBps) / 1_000_000 }
    var engine: TunnelEngine { wg ? .wireguard : .openvpn }

    var shortName: String {
        if wg { return name }
        if proton { return "Proton " + name.replacingOccurrences(of: "-FREE", with: "") }
        return "Server " + name.replacingOccurrences(of: "public-vpn-", with: "")
    }

    var protoLabel: String { wg ? "WireGuard" : "OpenVPN · \(proto.label)" }
}

/// What the person asked to connect to.
enum Target: Equatable {
    case best
    case country(String)
    case single(String)
    /// Proton servers: fastest in a country, or anywhere when nil.
    case proton(String?)

    var isProton: Bool {
        switch self {
        case .proton: return true
        case .single(let id): return id.hasPrefix("pv:") || id.hasPrefix("wg:")
        default: return false
        }
    }

    var countryCode: String? {
        switch self {
        case .country(let c): return c
        case .proton(let c): return c
        default: return nil
        }
    }

    func encode() -> String {
        switch self {
        case .best: return "best"
        case .country(let c): return "country:\(c)"
        case .single(let id): return "server:\(id)"
        case .proton(let c): return c.map { "proton:\($0)" } ?? "proton"
        }
    }

    static func decode(_ s: String?) -> Target {
        guard let s = s else { return .best }
        if s == "proton" { return .proton(nil) }
        if s.hasPrefix("proton:") { return .proton(String(s.dropFirst(7))) }
        if s.hasPrefix("country:") { return .country(String(s.dropFirst(8))) }
        if s.hasPrefix("server:") { return .single(String(s.dropFirst(7))) }
        return .best
    }
}
