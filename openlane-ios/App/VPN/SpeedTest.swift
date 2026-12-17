import Foundation

/// Speed test against Cloudflare's speed servers (the same as the Android app):
/// ping, then download and upload for a few seconds each.
@MainActor
final class SpeedTest: NSObject, ObservableObject {
    static let shared = SpeedTest()

    enum Stage: Equatable { case idle, ping, download, upload, done, failed(String) }

    @Published private(set) var stage: Stage = .idle
    @Published private(set) var pingMs: Int?
    @Published private(set) var downMbps: Double?
    @Published private(set) var upMbps: Double?
    @Published private(set) var live: Double = 0

    private let base = "https://speed.cloudflare.com"
    private var task: Task<Void, Never>?

    var running: Bool { [.ping, .download, .upload].contains(stage) }

    func start() {
        task?.cancel()
        pingMs = nil
        downMbps = nil
        upMbps = nil
        live = 0
        task = Task { await run() }
    }

    func cancel() {
        task?.cancel()
        stage = .idle
    }

    private func run() async {
        let cfg = URLSessionConfiguration.ephemeral
        cfg.requestCachePolicy = .reloadIgnoringLocalAndRemoteCacheData
        cfg.timeoutIntervalForRequest = 15
        let session = URLSession(configuration: cfg)
        defer { session.invalidateAndCancel() }
        do {
            stage = .ping
            var best = Int.max
            for _ in 0..<5 {
                let t0 = Date()
                _ = try await session.data(from: URL(string: "\(base)/__down?bytes=0")!)
                best = min(best, Int(Date().timeIntervalSince(t0) * 1000))
            }
            pingMs = best

            stage = .download
            downMbps = try await measureDownload(session)
            live = 0

            stage = .upload
            upMbps = try await measureUpload(session)
            live = 0
            stage = .done
        } catch is CancellationError {
            stage = .idle
        } catch {
            stage = .failed(error.localizedDescription)
        }
    }

    /// Downloads for up to 8 seconds and returns Mbps.
    private func measureDownload(_ session: URLSession) async throws -> Double {
        let url = URL(string: "\(base)/__down?bytes=50000000")!
        let (bytes, _) = try await session.bytes(from: url)
        let t0 = Date()
        var count = 0
        var lastUpdate = t0
        for try await _ in bytes {
            count += 1
            if count % 65_536 == 0 {
                let now = Date()
                if now.timeIntervalSince(lastUpdate) > 0.25 {
                    live = Double(count) * 8 / now.timeIntervalSince(t0) / 1_000_000
                    lastUpdate = now
                }
                if now.timeIntervalSince(t0) > 8 || Task.isCancelled { break }
            }
        }
        let secs = max(Date().timeIntervalSince(t0), 0.1)
        return Double(count) * 8 / secs / 1_000_000
    }

    /// Uploads chunks for up to 6 seconds and returns Mbps.
    private func measureUpload(_ session: URLSession) async throws -> Double {
        var req = URLRequest(url: URL(string: "\(base)/__up")!)
        req.httpMethod = "POST"
        req.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
        let chunk = Data(count: 2_000_000)
        let t0 = Date()
        var sent = 0
        while Date().timeIntervalSince(t0) < 6 && !Task.isCancelled {
            _ = try await session.upload(for: req, from: chunk)
            sent += chunk.count
            live = Double(sent) * 8 / Date().timeIntervalSince(t0) / 1_000_000
        }
        let secs = max(Date().timeIntervalSince(t0), 0.1)
        return Double(sent) * 8 / secs / 1_000_000
    }
}
