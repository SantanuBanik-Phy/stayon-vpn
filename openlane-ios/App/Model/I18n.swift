import Foundation
import SwiftUI

enum AppLanguage: String, CaseIterable, Identifiable {
    case auto, en, bn
    var id: String { rawValue }
    var label: String {
        switch self {
        case .auto: return "Auto"
        case .en: return "English"
        case .bn: return "বাংলা"
        }
    }
}

/// App language, the same way the Android app does it: the UI is written in English, and in Bangla
/// every text goes through `tr`, which looks it up in bn.json (exact phrases, shared with Android)
/// and then bn-patterns.json (phrases with numbers or names in them). Missing ones stay English.
final class I18n: ObservableObject {
    static let shared = I18n()

    @Published var lang: AppLanguage {
        didSet { UserDefaults.standard.set(lang.rawValue, forKey: "language") }
    }

    private var phrases: [String: String] = [:]
    private var patterns: [(NSRegularExpression, String)] = []

    private init() {
        lang = AppLanguage(rawValue: UserDefaults.standard.string(forKey: "language") ?? "") ?? .auto
        if let url = Bundle.main.url(forResource: "bn", withExtension: "json"),
           let data = try? Data(contentsOf: url),
           let map = try? JSONDecoder().decode([String: String].self, from: data) {
            phrases = map
        }
        if let url = Bundle.main.url(forResource: "bn-patterns", withExtension: "json"),
           let data = try? Data(contentsOf: url),
           let list = try? JSONDecoder().decode([[String]].self, from: data) {
            patterns = list.compactMap { pair in
                guard pair.count == 2, let re = try? NSRegularExpression(pattern: "^" + pair[0] + "$") else { return nil }
                return (re, pair[1])
            }
        }
        // Phrases that are new on iPhone (bn-ios.json): {"phrases": {...}, "patterns": [[regex, template]]}.
        if let url = Bundle.main.url(forResource: "bn-ios", withExtension: "json"),
           let data = try? Data(contentsOf: url),
           let extra = try? JSONDecoder().decode(IOSPhrases.self, from: data) {
            phrases.merge(extra.phrases) { shared, _ in shared }
            patterns += extra.patterns.compactMap { pair in
                guard pair.count == 2, let re = try? NSRegularExpression(pattern: "^" + pair[0] + "$") else { return nil }
                return (re, pair[1])
            }
        }
    }

    private struct IOSPhrases: Decodable {
        var phrases: [String: String]
        var patterns: [[String]]
    }

    var isBangla: Bool {
        switch lang {
        case .bn: return true
        case .en: return false
        case .auto: return Locale.preferredLanguages.first?.hasPrefix("bn") ?? false
        }
    }

    func tr(_ s: String) -> String {
        guard isBangla, !s.isEmpty else { return s }
        if let t = phrases[s] { return t }
        let ns = s as NSString
        for (re, template) in patterns {
            guard let m = re.firstMatch(in: s, range: NSRange(location: 0, length: ns.length)) else { continue }
            var out = template
            for i in stride(from: m.numberOfRanges - 1, through: 1, by: -1) {
                let r = m.range(at: i)
                let g = r.location == NSNotFound ? "" : ns.substring(with: r)
                out = out.replacingOccurrences(of: "{tr:\(i)}", with: tr(g))
                out = out.replacingOccurrences(of: "{ago:\(i)}", with: ago(g))
                out = out.replacingOccurrences(of: "$\(i)", with: g)
            }
            return out
        }
        return s
    }

    private func ago(_ s: String) -> String {
        var t = s
        for (en, bn) in [(" min ago", " মিনিট আগে"), (" h ago", " ঘণ্টা আগে"), (" d ago", " দিন আগে")] {
            t = t.replacingOccurrences(of: en, with: bn)
        }
        return t.replacingOccurrences(of: "just now", with: "এইমাত্র").replacingOccurrences(of: "never", with: "কখনো না")
    }
}

/// Translate (no-op in English).
func T(_ s: String) -> String { I18n.shared.tr(s) }

/// A Text that goes through the translator.
struct LText: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View { Text(verbatim: T(text)) }
}
