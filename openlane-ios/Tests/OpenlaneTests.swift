import XCTest
@testable import Openlane

final class OpenlaneTests: XCTestCase {
    // Made-up keys (32 random bytes each); not real profiles.
    static let priv = "yAnz5TF+lXXJte14tji3zlMNq+hd2rYUIgJBgB3fBmk="
    static let pub = "xTIBA5rboUvnH4htodjb6e697QjLERt1NAB4mZqp8Dg="

    static let protonConf = """
    [Interface]
    # Key for iPhone
    # Bouncing = 3
    PrivateKey = \(priv)
    Address = 10.2.0.2/32, 2a07:b944::2:2/128
    DNS = 10.2.0.1

    [Peer]
    # NL-FREE#123
    PublicKey = \(pub)
    AllowedIPs = 0.0.0.0/0, ::/0
    Endpoint = 185.107.56.1:51820
    """

    func testWireGuardParse() throws {
        let cfg = try WgQuickConfig.parse(Self.protonConf)
        XCTAssertEqual(cfg.privateKey, Self.priv)
        XCTAssertEqual(cfg.addresses, ["10.2.0.2/32", "2a07:b944::2:2/128"])
        XCTAssertEqual(cfg.dns, ["10.2.0.1"])
        XCTAssertEqual(cfg.peers.count, 1)
        XCTAssertEqual(cfg.endpointHost, "185.107.56.1")
        XCTAssertEqual(cfg.endpointPort, 51820)
        // Serialising and parsing again gives the same profile.
        XCTAssertEqual(try WgQuickConfig.parse(cfg.serialized()), cfg)
    }

    func testWireGuardRejectsBadFiles() {
        XCTAssertThrowsError(try WgQuickConfig.parse("hello"))
        XCTAssertThrowsError(try WgQuickConfig.parse(Self.protonConf.replacingOccurrences(of: Self.priv, with: "short")))
        XCTAssertThrowsError(try WgQuickConfig.parse(Self.protonConf.replacingOccurrences(of: "Endpoint = 185.107.56.1:51820", with: "")))
    }

    func testEndpointSplit() {
        XCTAssertEqual(WgQuickConfig.splitEndpoint("[2001:db8::1]:51820")?.host, "2001:db8::1")
        XCTAssertEqual(WgQuickConfig.splitEndpoint("vpn.example.com:443")?.port, 443)
        XCTAssertNil(WgQuickConfig.splitEndpoint("vpn.example.com"))
    }

    func testInspectFindsProtonCountry() {
        let info = WgProfiles.inspect(Self.protonConf, fileName: "wg-NL-FREE-123.conf")
        XCTAssertEqual(info?.countryCode, "NL")
        XCTAssertEqual(info?.proton, true)
        XCTAssertEqual(info?.name, "NL-FREE#123")
        XCTAssertEqual(info?.address, "10.2.0.2/32")
    }

    func testVpnGateLine() {
        let ovpn = "client\ndev tun\nproto tcp\nremote 219.100.37.1 1443\ncipher AES-128-CBC\n"
        let b64 = Data(ovpn.utf8).base64EncodedString()
        let line = "public-vpn-1,219.100.37.1,1000,12,50000000,Japan,JP,10,3600000,100,1000,2weeks,Daiyuu Nobori, Japan,,\(b64)"
        let s = ServerRepository.parseLine(line)
        XCTAssertEqual(s?.countryCode, "JP")
        XCTAssertEqual(s?.proto, .tcp)
        XCTAssertEqual(s?.port, 1443)
        XCTAssertEqual(s?.id, "vg:219.100.37.1:1443:tcp")
        XCTAssertEqual(s?.operatorName, "Daiyuu Nobori, Japan")
    }

    func testProxyLinks() {
        let a = ProxyView.parseLink("socks5://bob:p%40ss@10.0.0.2:1080")
        XCTAssertEqual(a?.kind, .socks5)
        XCTAssertEqual(a?.host, "10.0.0.2")
        XCTAssertEqual(a?.port, 1080)
        XCTAssertEqual(a?.user, "bob")
        XCTAssertEqual(a?.pass, "p@ss")
        let b = ProxyView.parseLink("1.2.3.4:8080:me:secret")
        XCTAssertEqual(b?.port, 8080)
        XCTAssertEqual(b?.pass, "secret")
        XCTAssertEqual(ProxyView.parseLink("proxy.example.com:3128")?.kind, .http)
    }

    func testTargetRoundTrip() {
        for t in [Target.best, .country("IN"), .single("vg:1.2.3.4:443:tcp"), .proton("SG"), .proton(nil)] {
            XCTAssertEqual(Target.decode(t.encode()), t)
        }
    }

    func testBanglaPhrases() {
        let i = I18n.shared
        let before = i.lang
        defer { i.lang = before }
        i.lang = .bn
        XCTAssertEqual(i.tr("Proxy type"), "প্রক্সির ধরন")
        XCTAssertEqual(i.tr("Connecting to India…"), "India-এ সংযোগ হচ্ছে…")
        i.lang = .en
        XCTAssertEqual(i.tr("Proxy type"), "Proxy type")
    }
}
