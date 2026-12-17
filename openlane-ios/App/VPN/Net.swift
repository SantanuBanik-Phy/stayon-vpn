import Foundation
import Network

enum Net {
    static let session: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 15
        c.timeoutIntervalForResource = 40
        c.waitsForConnectivity = false
        c.httpAdditionalHeaders = ["User-Agent": "Mozilla/5.0 (iPhone) OpenlaneVPN"]
        return URLSession(configuration: c)
    }()

    static func get(_ url: String, timeout: TimeInterval = 15) async throws -> Data {
        guard let u = URL(string: url) else { throw URLError(.badURL) }
        var req = URLRequest(url: u, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: timeout)
        req.setValue("Mozilla/5.0 (iPhone) OpenlaneVPN", forHTTPHeaderField: "User-Agent")
        let (data, resp) = try await session.data(for: req)
        if let http = resp as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            throw URLError(.badServerResponse)
        }
        return data
    }

    static func getText(_ url: String, timeout: TimeInterval = 15) async throws -> String {
        String(decoding: try await get(url, timeout: timeout), as: UTF8.self)
    }

    static func getJSON(_ url: String, timeout: TimeInterval = 10) async throws -> [String: Any] {
        let data = try await get(url, timeout: timeout)
        guard let o = try JSONSerialization.jsonObject(with: data) as? [String: Any] else { throw URLError(.cannotParseResponse) }
        return o
    }

    private final class Once {
        private let lock = NSLock()
        private var fired = false
        func run(_ f: () -> Void) {
            lock.lock()
            defer { lock.unlock() }
            guard !fired else { return }
            fired = true
            f()
        }
    }

    /// Round trip of a TCP handshake from this phone, in ms (nil = no answer).
    static func tcpPing(host: String, port: Int, timeout: TimeInterval = 2.5) async -> Int? {
        await withCheckedContinuation { (cont: CheckedContinuation<Int?, Never>) in
            let p = NWEndpoint.Port(rawValue: UInt16(clamping: port)) ?? 443
            let conn = NWConnection(host: NWEndpoint.Host(host), port: p, using: .tcp)
            let once = Once()
            let start = DispatchTime.now().uptimeNanoseconds
            let finish: (Int?) -> Void = { v in
                once.run {
                    conn.stateUpdateHandler = nil
                    conn.cancel()
                    cont.resume(returning: v)
                }
            }
            conn.stateUpdateHandler = { state in
                switch state {
                case .ready:
                    let ms = Int((DispatchTime.now().uptimeNanoseconds - start) / 1_000_000)
                    finish(max(1, ms))
                case .failed, .waiting:
                    finish(nil)
                default:
                    break
                }
            }
            conn.start(queue: DispatchQueue.global(qos: .utility))
            DispatchQueue.global().asyncAfter(deadline: .now() + timeout) { finish(nil) }
        }
    }

    /// Pings many (id, host, port) at once, a dozen at a time. Only servers that answered are in the result.
    static func pingAll(_ items: [(String, String, Int)], timeout: TimeInterval = 2.5) async -> [String: Int] {
        var out: [String: Int] = [:]
        var index = 0
        while index < items.count {
            let chunk = Array(items[index..<min(index + 12, items.count)])
            index += chunk.count
            await withTaskGroup(of: (String, Int?).self) { group in
                for (id, host, port) in chunk {
                    group.addTask { (id, await tcpPing(host: host, port: port, timeout: timeout)) }
                }
                for await (id, ms) in group { if let ms = ms { out[id] = ms } }
            }
        }
        return out
    }
}
