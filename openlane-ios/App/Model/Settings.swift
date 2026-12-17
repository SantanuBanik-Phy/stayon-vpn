import Foundation
import SwiftUI

enum Appearance: String, CaseIterable, Identifiable {
    case auto, light, dark
    var id: String { rawValue }
    var label: String { rawValue == "auto" ? "Auto" : rawValue.capitalized }
    var icon: String {
        switch self {
        case .auto: return "circle.lefthalf.filled"
        case .light: return "sun.max.fill"
        case .dark: return "moon.fill"
        }
    }
}

enum ThemeStyle: String, CaseIterable, Identifiable {
    case aurora, plain, midnight, ocean, sunset, emerald, royal, neon, frost, blossom
    var id: String { rawValue }
    var label: String { self == .royal ? "Gold" : rawValue.capitalized }
}

enum DnsMode: String, CaseIterable, Identifiable {
    case server, cloudflare, adblock, malware, family, custom
    var id: String { rawValue }
    var label: String {
        switch self {
        case .server: return "VPN server's DNS"
        case .cloudflare: return "Cloudflare 1.1.1.1"
        case .adblock: return "Block ads & trackers"
        case .malware: return "Block malware"
        case .family: return "Family filter"
        case .custom: return "Custom"
        }
    }
    var blurb: String {
        switch self {
        case .server: return "Use what the VPN server hands out (falls back to Cloudflare)."
        case .cloudflare: return "Fast and private."
        case .adblock: return "AdGuard DNS: blocks ads, trackers and phishing."
        case .malware: return "Quad9: blocks known malicious domains."
        case .family: return "AdGuard Family: blocks adult content, forces SafeSearch."
        case .custom: return "Up to 4 DNS servers you choose."
        }
    }
    var servers: [String] {
        switch self {
        case .server, .custom: return []
        case .cloudflare: return ["1.1.1.1", "1.0.0.1"]
        case .adblock: return ["94.140.14.14", "94.140.15.15"]
        case .malware: return ["9.9.9.9", "149.112.112.112"]
        case .family: return ["94.140.14.15", "94.140.15.16"]
        }
    }
}

enum ProtoPref: String, CaseIterable, Identifiable {
    case any, udp, tcp
    var id: String { rawValue }
    var label: String { self == .any ? "Auto" : rawValue.uppercased() }
}

/// The three services on Home.
enum ServiceMode: String, CaseIterable, Identifiable {
    case free, proton, proxy
    var id: String { rawValue }
    var label: String {
        switch self {
        case .free: return "Free servers"
        case .proton: return "Proton VPN"
        case .proxy: return "Proxy only"
        }
    }
    var icon: String {
        switch self {
        case .free: return "bolt.fill"
        case .proton: return "checkmark.shield.fill"
        case .proxy: return "network"
        }
    }
}

enum ProxyType: String, CaseIterable, Identifiable {
    case http, socks5
    var id: String { rawValue }
    var label: String { self == .http ? "HTTP" : "SOCKS5" }
}

struct ProxyConfig: Codable, Equatable {
    var type: String = ProxyType.http.rawValue
    var host: String = ""
    var port: Int = 8080
    var username: String = ""
    var isSet: Bool { !host.trimmingCharacters(in: .whitespaces).isEmpty && (1...65535).contains(port) }
    var kind: ProxyType { ProxyType(rawValue: type) ?? .http }
    var summary: String { "\(kind.label) \(host):\(port)" }
}

/// Everything the person can set. Saved in the app's defaults (secrets go to the Keychain instead).
final class AppSettings: ObservableObject {
    static let shared = AppSettings()
    private let d = UserDefaults.standard

    @Published var appearance: Appearance { didSet { d.set(appearance.rawValue, forKey: "appearance") } }
    @Published var style: ThemeStyle { didSet { d.set(style.rawValue, forKey: "style") } }
    @Published var glassOn: Bool { didSet { d.set(glassOn, forKey: "glassOn") } }
    @Published var glassOpacity: Double { didSet { d.set(glassOpacity, forKey: "glassOpacity") } }
    @Published var motion: Bool { didSet { d.set(motion, forKey: "motion") } }
    @Published var dnsMode: DnsMode { didSet { d.set(dnsMode.rawValue, forKey: "dnsMode") } }
    @Published var customDns: String { didSet { d.set(customDns, forKey: "customDns") } }
    @Published var killSwitch: Bool { didSet { d.set(killSwitch, forKey: "killSwitch") } }
    @Published var alwaysOn: Bool { didSet { d.set(alwaysOn, forKey: "alwaysOn") } }
    @Published var allowLan: Bool { didSet { d.set(allowLan, forKey: "allowLan") } }
    @Published var autoFailover: Bool { didSet { d.set(autoFailover, forKey: "autoFailover") } }
    @Published var verifyExit: Bool { didSet { d.set(verifyExit, forKey: "verifyExit") } }
    @Published var protoPref: ProtoPref { didSet { d.set(protoPref.rawValue, forKey: "protoPref") } }
    @Published var service: ServiceMode { didSet { d.set(service.rawValue, forKey: "service") } }
    @Published var lastTarget: String? { didSet { d.set(lastTarget, forKey: "lastTarget") } }
    @Published var homeCountry: String { didSet { d.set(homeCountry, forKey: "homeCountry") } }
    @Published var pinned: [String] { didSet { d.set(pinned, forKey: "pinned") } }
    @Published var rotateMinutes: Int { didSet { d.set(rotateMinutes, forKey: "rotateMinutes") } }
    @Published var onboarded: Bool { didSet { d.set(onboarded, forKey: "onboarded") } }
    @Published var proxy: ProxyConfig {
        didSet { d.set(try? JSONEncoder().encode(proxy), forKey: "proxy") }
    }

    private init() {
        let d = UserDefaults.standard
        func str(_ k: String) -> String? { d.string(forKey: k) }
        func bool(_ k: String, _ def: Bool) -> Bool { d.object(forKey: k) == nil ? def : d.bool(forKey: k) }
        appearance = Appearance(rawValue: str("appearance") ?? "") ?? .auto
        style = ThemeStyle(rawValue: str("style") ?? "") ?? .aurora
        glassOn = bool("glassOn", true)
        glassOpacity = d.object(forKey: "glassOpacity") == nil ? 0.15 : d.double(forKey: "glassOpacity")
        motion = bool("motion", true)
        dnsMode = DnsMode(rawValue: str("dnsMode") ?? "") ?? .server
        customDns = str("customDns") ?? ""
        killSwitch = bool("killSwitch", false)
        alwaysOn = bool("alwaysOn", false)
        allowLan = bool("allowLan", true)
        autoFailover = bool("autoFailover", true)
        verifyExit = bool("verifyExit", true)
        protoPref = ProtoPref(rawValue: str("protoPref") ?? "") ?? .any
        service = ServiceMode(rawValue: str("service") ?? "") ?? .free
        lastTarget = str("lastTarget")
        homeCountry = str("homeCountry") ?? "IN"
        pinned = d.stringArray(forKey: "pinned") ?? []
        rotateMinutes = d.integer(forKey: "rotateMinutes")
        onboarded = bool("onboarded", false)
        if let data = d.data(forKey: "proxy"), let p = try? JSONDecoder().decode(ProxyConfig.self, from: data) {
            proxy = p
        } else {
            proxy = ProxyConfig()
        }
    }

    /// DNS servers to force on the tunnel ([] = the server's own).
    var dnsServers: [String] {
        if dnsMode == .custom {
            return customDns.split(whereSeparator: { $0 == "," || $0 == " " || $0 == "\n" })
                .map(String.init).filter { !$0.isEmpty }.prefix(4).map { $0 }
        }
        return dnsMode.servers
    }

    func togglePin(_ code: String) {
        if let i = pinned.firstIndex(of: code) { pinned.remove(at: i) } else { pinned.insert(code, at: 0) }
    }
}
