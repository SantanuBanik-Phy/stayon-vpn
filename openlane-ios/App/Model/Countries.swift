import Foundation

enum Countries {
    static func flag(_ code: String) -> String {
        let cc = code.uppercased()
        guard cc.count == 2, cc.unicodeScalars.allSatisfy({ $0.value >= 65 && $0.value <= 90 }) else { return "🌐" }
        var s = ""
        for u in cc.unicodeScalars {
            if let f = UnicodeScalar(0x1F1E6 + u.value - 65) { s.unicodeScalars.append(f) }
        }
        return s
    }

    static func name(_ code: String, fallback: String? = nil) -> String {
        let cc = code.uppercased()
        guard cc.count == 2 else { return fallback ?? code }
        let locale = Locale(identifier: I18n.shared.isBangla ? "bn" : "en")
        if let n = locale.localizedString(forRegionCode: cc), !n.isEmpty, n != cc { return n }
        return fallback ?? cc
    }

    private static let short = ["US": "USA", "GB": "UK", "AE": "UAE", "KR": "S. Korea", "RU": "Russia", "HK": "Hong Kong"]
    private static let shortBN = ["US": "যুক্তরাষ্ট্র", "GB": "যুক্তরাজ্য", "AE": "আমিরাত", "KR": "দ. কোরিয়া", "HK": "হংকং"]

    /// Short name for small tiles.
    static func shortName(_ code: String) -> String {
        let cc = code.uppercased()
        return (I18n.shared.isBangla ? shortBN[cc] : short[cc]) ?? name(cc)
    }

    /// The country this phone is in (from the region setting), for "you are here" on the map.
    static var here: String {
        Locale.current.region?.identifier ?? "IN"
    }
}
