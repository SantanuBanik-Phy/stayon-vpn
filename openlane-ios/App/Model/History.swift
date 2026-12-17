import Foundation

/// One finished connection (only kept on this phone).
struct SessionRecord: Codable, Identifiable, Equatable {
    var id = UUID()
    var start: Date
    var end: Date
    var place: String
    var countryCode: String
    var server: String
    var bytes: UInt64
    var kind: String

    var duration: TimeInterval { end.timeIntervalSince(start) }
}

/// Recent sessions and daily totals for the Tools tab (time protected, data used).
@MainActor
final class History: ObservableObject {
    static let shared = History()

    struct Day: Codable, Equatable {
        var seconds: Double = 0
        var bytes: UInt64 = 0
    }

    @Published private(set) var sessions: [SessionRecord] = []
    @Published private(set) var daily: [String: Day] = [:]

    private static let dayFormat: DateFormatter = {
        let f = DateFormatter()
        f.calendar = Calendar(identifier: .gregorian)
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()

    private init() {
        let d = UserDefaults.standard
        if let data = d.data(forKey: "history.sessions"), let s = try? JSONDecoder().decode([SessionRecord].self, from: data) { sessions = s }
        if let data = d.data(forKey: "history.daily"), let s = try? JSONDecoder().decode([String: Day].self, from: data) { daily = s }
    }

    private func save() {
        UserDefaults.standard.set(try? JSONEncoder().encode(sessions), forKey: "history.sessions")
        UserDefaults.standard.set(try? JSONEncoder().encode(daily), forKey: "history.daily")
    }

    static func key(_ date: Date) -> String { dayFormat.string(from: date) }

    @discardableResult
    func record(start: Date, end: Date, place: String, countryCode: String, server: String, bytes: UInt64, kind: String) -> SessionRecord? {
        guard end.timeIntervalSince(start) >= 5 else { return nil }
        let r = SessionRecord(start: start, end: end, place: place, countryCode: countryCode, server: server, bytes: bytes, kind: kind)
        sessions.insert(r, at: 0)
        if sessions.count > 30 { sessions.removeLast(sessions.count - 30) }
        add(seconds: r.duration, bytes: bytes, on: start)
        return r
    }

    /// Adds usage to a day (called once a session ends).
    func add(seconds: Double, bytes: UInt64, on date: Date) {
        let k = Self.key(date)
        var day = daily[k] ?? Day()
        day.seconds += seconds
        day.bytes += bytes
        daily[k] = day
        let cutoff = Self.key(Date().addingTimeInterval(-70 * 86400))
        daily = daily.filter { $0.key >= cutoff }
        save()
    }

    func clear() {
        sessions = []
        daily = [:]
        save()
    }

    /// The last 7 days, oldest first.
    func week(endingAt end: Date = Date()) -> [(label: String, day: Day, isToday: Bool)] {
        let cal = Calendar.current
        let f = DateFormatter()
        f.locale = Locale(identifier: I18n.shared.isBangla ? "bn" : "en")
        f.dateFormat = "EEE"
        return (0..<7).reversed().map { back in
            let date = cal.date(byAdding: .day, value: -back, to: end) ?? end
            return (label: f.string(from: date), day: daily[Self.key(date)] ?? Day(), isToday: back == 0)
        }
    }

    var todayBytes: UInt64 { daily[Self.key(Date())]?.bytes ?? 0 }

    var monthBytes: UInt64 {
        let prefix = String(Self.key(Date()).prefix(7))
        return daily.filter { $0.key.hasPrefix(prefix) }.reduce(0) { $0 + $1.value.bytes }
    }

    var weekSeconds: Double { week().reduce(0) { $0 + $1.day.seconds } }

    var previousWeekSeconds: Double {
        week(endingAt: Date().addingTimeInterval(-7 * 86400)).reduce(0) { $0 + $1.day.seconds }
    }
}
