import Foundation
import Network
import WireGuardKit

/// Turns a parsed wg-quick profile into WireGuardKit's configuration.
enum WireGuardBridge {
    static func tunnel(from cfg: WgQuickConfig, dnsOverride: [String], name: String?) throws -> TunnelConfiguration {
        guard let key = PrivateKey(base64Key: cfg.privateKey) else { throw WgQuickConfig.ParseError.badPrivateKey }
        var iface = InterfaceConfiguration(privateKey: key)
        iface.addresses = cfg.addresses.compactMap { IPAddressRange(from: $0) }
        guard !iface.addresses.isEmpty else { throw WgQuickConfig.ParseError.noAddress }
        let dns = dnsOverride.isEmpty ? cfg.dns : dnsOverride
        iface.dns = dns.compactMap { DNSServer(from: $0) }
        // Search domains in a DNS line (non-IP entries) are kept as search domains.
        iface.dnsSearch = dns.filter { DNSServer(from: $0) == nil }
        iface.mtu = cfg.mtu
        iface.listenPort = cfg.listenPort

        var peers: [PeerConfiguration] = []
        for p in cfg.peers {
            guard let pub = PublicKey(base64Key: p.publicKey) else { throw WgQuickConfig.ParseError.badPublicKey }
            var peer = PeerConfiguration(publicKey: pub)
            if let psk = p.presharedKey { peer.preSharedKey = PreSharedKey(base64Key: psk) }
            peer.allowedIPs = p.allowedIPs.compactMap { IPAddressRange(from: $0) }
            if peer.allowedIPs.isEmpty {
                peer.allowedIPs = ["0.0.0.0/0", "::/0"].compactMap { IPAddressRange(from: $0) }
            }
            if let ep = p.endpoint { peer.endpoint = WireGuardKit.Endpoint(from: ep) }
            peer.persistentKeepAlive = p.keepalive ?? 25
            peers.append(peer)
        }
        guard !peers.isEmpty, peers.first?.endpoint != nil else { throw WgQuickConfig.ParseError.noEndpoint }
        return TunnelConfiguration(name: name, interface: iface, peers: peers)
    }
}
