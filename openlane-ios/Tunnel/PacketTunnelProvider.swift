import Foundation
import NetworkExtension
import os.log
import TunnelKitOpenVPNAppExtension
import WireGuardKit

/// Openlane's tunnel. One extension, three engines, picked by the app per connection:
/// - OpenVPN (free VPN Gate servers, Proton with a login): TunnelKit's provider, inherited as is
/// - WireGuard (imported .conf files, e.g. Proton's): WireGuardKit's adapter
/// - Proxy only: no tunnel for packets, just the phone's HTTP/SOCKS proxy settings
final class PacketTunnelProvider: OpenVPNTunnelProvider {
    private let log = Logger(subsystem: "app.openlane.vpn.tunnel", category: "tunnel")
    private var engine: TunnelEngine = .openvpn
    private var wireGuard: WireGuardAdapter?

    override func startTunnel(options: [String: NSObject]?, completionHandler: @escaping (Error?) -> Void) {
        let cfg = (protocolConfiguration as? NETunnelProviderProtocol)?.providerConfiguration ?? [:]
        engine = TunnelEngine(rawValue: cfg[SharedKeys.engine] as? String ?? "") ?? .openvpn
        AppGroup.defaults.removeObject(forKey: SharedKeys.lastError)
        log.info("Starting \(self.engine.rawValue, privacy: .public) tunnel")
        switch engine {
        case .openvpn:
            dataCountInterval = 1000
            appVersion = "Openlane iOS " + ((Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String) ?? "")
            super.startTunnel(options: options, completionHandler: completionHandler)
        case .wireguard:
            startWireGuard(cfg, completionHandler)
        case .proxy:
            startProxy(cfg, completionHandler)
        }
    }

    override func stopTunnel(with reason: NEProviderStopReason, completionHandler: @escaping () -> Void) {
        log.info("Stopping tunnel, reason \(reason.rawValue)")
        switch engine {
        case .openvpn:
            super.stopTunnel(with: reason, completionHandler: completionHandler)
        case .wireguard:
            if let wg = wireGuard {
                wg.stop { _ in completionHandler() }
                wireGuard = nil
            } else {
                completionHandler()
            }
        case .proxy:
            completionHandler()
        }
    }

    override func handleAppMessage(_ messageData: Data, completionHandler: ((Data?) -> Void)?) {
        guard messageData.first == TunnelMessage.stats.rawValue else {
            completionHandler?(nil)
            return
        }
        switch engine {
        case .openvpn:
            var stats = TunnelStats(engine: engine.rawValue)
            if let counts = AppGroup.defaults.array(forKey: SharedKeys.openVPNDataCount) as? [NSNumber], counts.count == 2 {
                stats.rx = counts[0].uint64Value
                stats.tx = counts[1].uint64Value
            }
            completionHandler?(try? JSONEncoder().encode(stats))
        case .wireguard:
            guard let wg = wireGuard else {
                completionHandler?(nil)
                return
            }
            wg.getRuntimeConfiguration { uapi in
                var stats = TunnelStats(engine: TunnelEngine.wireguard.rawValue)
                var handshake: Double = 0
                for line in (uapi ?? "").split(separator: "\n") {
                    let parts = line.split(separator: "=", maxSplits: 1).map(String.init)
                    guard parts.count == 2 else { continue }
                    switch parts[0] {
                    case "rx_bytes": stats.rx += UInt64(parts[1]) ?? 0
                    case "tx_bytes": stats.tx += UInt64(parts[1]) ?? 0
                    case "last_handshake_time_sec": handshake = max(handshake, Double(parts[1]) ?? 0)
                    default: break
                    }
                }
                if handshake > 0 { stats.handshakeAge = Date().timeIntervalSince1970 - handshake }
                completionHandler?(try? JSONEncoder().encode(stats))
            }
        case .proxy:
            completionHandler?(try? JSONEncoder().encode(TunnelStats(engine: engine.rawValue)))
        }
    }

    // MARK: WireGuard

    private func startWireGuard(_ cfg: [String: Any], _ done: @escaping (Error?) -> Void) {
        let tunnel: TunnelConfiguration
        do {
            guard let text = cfg[SharedKeys.wgConfig] as? String else { throw WgQuickConfig.ParseError.noInterface }
            tunnel = try WireGuardBridge.tunnel(from: WgQuickConfig.parse(text),
                                                dnsOverride: cfg[SharedKeys.dns] as? [String] ?? [],
                                                name: cfg[SharedKeys.title] as? String)
        } catch {
            fail(.badConfig, error, done)
            return
        }
        let adapter = WireGuardAdapter(with: self) { [weak self] _, message in
            self?.log.debug("wg: \(message, privacy: .public)")
        }
        wireGuard = adapter
        adapter.start(tunnelConfiguration: tunnel) { [weak self] error in
            guard let self = self else { return }
            if let error = error {
                let code: TunnelFailure
                switch error {
                case .dnsResolution: code = .wgDns
                default: code = .wgStart
                }
                self.wireGuard = nil
                self.fail(code, error, done)
            } else {
                self.log.info("WireGuard up")
                done(nil)
            }
        }
    }

    // MARK: Proxy only

    /// Points the phone's HTTP/HTTPS proxy (or a SOCKS proxy through a PAC script) at the person's
    /// proxy. No routes are taken over, so apps that ignore the system proxy go direct.
    private func startProxy(_ cfg: [String: Any], _ done: @escaping (Error?) -> Void) {
        guard let raw = cfg[SharedKeys.proxy] as? String,
              let data = raw.data(using: .utf8),
              let proxy = try? JSONDecoder().decode(ProxyPayload.self, from: data) else {
            fail(.badConfig, nil, done)
            return
        }
        let settings = NEPacketTunnelNetworkSettings(tunnelRemoteAddress: "127.0.0.1")
        let v4 = NEIPv4Settings(addresses: ["198.18.0.1"], subnetMasks: ["255.255.255.255"])
        v4.includedRoutes = []
        settings.ipv4Settings = v4
        let ps = NEProxySettings()
        if proxy.type == "socks5" {
            let target = "\(proxy.host):\(proxy.port)"
            ps.autoProxyConfigurationEnabled = true
            ps.proxyAutoConfigurationJavaScript =
                "function FindProxyForURL(url, host) { return \"SOCKS5 \(target); SOCKS \(target)\"; }"
        } else {
            let server = NEProxyServer(address: proxy.host, port: proxy.port)
            if let user = proxy.username, !user.isEmpty {
                server.authenticationRequired = true
                server.username = user
                server.password = proxy.password
            }
            ps.httpEnabled = true
            ps.httpServer = server
            ps.httpsEnabled = true
            ps.httpsServer = server
        }
        ps.excludeSimpleHostnames = true
        ps.exceptionList = ["localhost", "*.local", "127.0.0.1", "10.*", "192.168.*"]
        ps.matchDomains = [""]
        settings.proxySettings = ps
        setTunnelNetworkSettings(settings) { [weak self] error in
            if let error = error {
                self?.fail(.proxySettings, error, done)
            } else {
                done(nil)
            }
        }
    }

    private func fail(_ code: TunnelFailure, _ error: Error?, _ done: (Error?) -> Void) {
        log.error("Tunnel failed: \(code.rawValue, privacy: .public) \(String(describing: error), privacy: .public)")
        AppGroup.defaults.set(code.rawValue, forKey: SharedKeys.lastError)
        done(error ?? NSError(domain: "Openlane", code: 1, userInfo: [NSLocalizedDescriptionKey: code.rawValue]))
    }
}
