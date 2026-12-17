import Foundation
import Network

/// Tests a proxy before it's used: fetches Cloudflare's trace page through it and reports the
/// address and country the internet sees.
enum ProxyCheck {
    struct Result: Equatable {
        var ip: String
        var countryCode: String
        var ms: Int
    }

    enum CheckError: LocalizedError {
        case unreachable(String)
        var errorDescription: String? {
            switch self {
            case .unreachable(let why): return why
            }
        }
    }

    private final class AuthDelegate: NSObject, URLSessionTaskDelegate {
        let user: String
        let password: String
        init(user: String, password: String) {
            self.user = user
            self.password = password
        }

        func urlSession(_ session: URLSession, task: URLSessionTask, didReceive challenge: URLAuthenticationChallenge,
                        completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
            if challenge.protectionSpace.isProxy(), !user.isEmpty, challenge.previousFailureCount == 0 {
                completionHandler(.useCredential, URLCredential(user: user, password: password, persistence: .forSession))
            } else {
                completionHandler(.performDefaultHandling, nil)
            }
        }
    }

    static func run(_ p: ProxyConfig, password: String?) async throws -> Result {
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 12
        cfg.timeoutIntervalForResource = 20
        let host = p.host.trimmingCharacters(in: .whitespaces)
        let user = p.username
        let pass = password ?? ""
        if #available(iOS 17.0, *) {
            let ep = NWEndpoint.hostPort(host: NWEndpoint.Host(host), port: NWEndpoint.Port(rawValue: UInt16(clamping: p.port)) ?? 8080)
            let proxy = p.kind == .socks5 ? ProxyConfiguration(socksv5Proxy: ep) : ProxyConfiguration(httpCONNECTProxy: ep)
            if !user.isEmpty { proxy.applyCredential(username: user, password: pass) }
            cfg.proxyConfigurations = [proxy]
        } else if p.kind == .socks5 {
            cfg.connectionProxyDictionary = ["SOCKSEnable": 1, "SOCKSProxy": host, "SOCKSPort": p.port]
        } else {
            cfg.connectionProxyDictionary = [
                "HTTPEnable": 1, "HTTPProxy": host, "HTTPPort": p.port,
                "HTTPSEnable": 1, "HTTPSProxy": host, "HTTPSPort": p.port,
            ]
        }
        let session = URLSession(configuration: cfg, delegate: AuthDelegate(user: user, password: pass), delegateQueue: nil)
        defer { session.finishTasksAndInvalidate() }
        let t0 = Date()
        do {
            let (data, resp) = try await session.data(from: URL(string: "https://www.cloudflare.com/cdn-cgi/trace")!)
            if let http = resp as? HTTPURLResponse, http.statusCode == 407 {
                throw CheckError.unreachable(T("The proxy wants a different username or password."))
            }
            let text = String(decoding: data, as: UTF8.self)
            var ip = ""
            var loc = ""
            for line in text.split(separator: "\n") {
                if line.hasPrefix("ip=") { ip = String(line.dropFirst(3)) }
                if line.hasPrefix("loc=") { loc = String(line.dropFirst(4)) }
            }
            guard !ip.isEmpty else { throw CheckError.unreachable(T("The proxy answered, but not like a proxy.")) }
            return Result(ip: ip, countryCode: loc, ms: Int(Date().timeIntervalSince(t0) * 1000))
        } catch let e as CheckError {
            throw e
        } catch {
            throw CheckError.unreachable(error.localizedDescription)
        }
    }
}
