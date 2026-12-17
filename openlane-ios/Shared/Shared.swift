import Foundation

/// Which engine the tunnel runs. The app picks it and passes it in the tunnel's provider configuration.
enum TunnelEngine: String, Codable {
    case openvpn
    case wireguard
    case proxy
}

/// Keys the app and the tunnel share (provider configuration and the app group's defaults).
enum SharedKeys {
    static let engine = "ol.engine"
    static let wgConfig = "ol.wg"
    static let proxy = "ol.proxy"
    static let dns = "ol.dns"
    static let title = "ol.title"
    static let serverId = "ol.server"
    static let allowLan = "ol.lan"
    /// Set by the tunnel when it stops with an error (a short code, see `TunnelFailure`).
    static let lastError = "ol.lastError"
    /// TunnelKit's own keys in the app group (OpenVPN engine).
    static let openVPNLastError = "OpenVPN.LastError"
    static let openVPNDataCount = "OpenVPN.DataCount"
}

enum AppGroup {
    static var id: String {
        (Bundle.main.object(forInfoDictionaryKey: "OLAppGroup") as? String) ?? "group.app.openlane.vpn"
    }

    static var defaults: UserDefaults {
        UserDefaults(suiteName: id) ?? .standard
    }

    static var containerURL: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: id)
    }
}

/// Proxy for "Proxy only" mode.
struct ProxyPayload: Codable, Equatable {
    var type: String // "http" or "socks5"
    var host: String
    var port: Int
    var username: String?
    var password: String?
}

/// Live numbers the app asks the tunnel for once a second.
struct TunnelStats: Codable, Equatable {
    var rx: UInt64 = 0
    var tx: UInt64 = 0
    var engine: String = ""
    /// Seconds since the last WireGuard handshake.
    var handshakeAge: Double?
}

/// Short failure codes the tunnel leaves for the app, so it can explain what went wrong.
enum TunnelFailure: String {
    case badConfig = "bad_config"
    case wgStart = "wg_start"
    case wgDns = "wg_dns"
    case proxySettings = "proxy_settings"
}

/// Messages the app sends to the tunnel.
enum TunnelMessage: UInt8 {
    case stats = 1
}
