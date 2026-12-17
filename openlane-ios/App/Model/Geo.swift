import Foundation

/// Where the internet sees this phone: the public IP, city and network.
struct ExitInfo: Equatable {
    var ip: String
    var city: String
    var region: String
    var countryCode: String
    var org: String

    var place: String { [city, Countries.name(countryCode)].filter { !$0.isEmpty }.joined(separator: ", ") }
}

enum Geo {
    /// Looks up this phone's public address (ipwho.is, then ipinfo.io).
    static func lookup() async -> ExitInfo? {
        if let o = try? await Net.getJSON("https://ipwho.is/", timeout: 8), (o["success"] as? Bool) != false, let ip = o["ip"] as? String {
            let conn = o["connection"] as? [String: Any]
            return ExitInfo(ip: ip, city: o["city"] as? String ?? "", region: o["region"] as? String ?? "",
                            countryCode: (o["country_code"] as? String ?? "").uppercased(),
                            org: (conn?["isp"] as? String) ?? (conn?["org"] as? String) ?? "")
        }
        if let o = try? await Net.getJSON("https://ipinfo.io/json", timeout: 8), let ip = o["ip"] as? String {
            var org = o["org"] as? String ?? ""
            if org.hasPrefix("AS"), let space = org.firstIndex(of: " ") { org = String(org[org.index(after: space)...]) }
            return ExitInfo(ip: ip, city: o["city"] as? String ?? "", region: o["region"] as? String ?? "",
                            countryCode: (o["country"] as? String ?? "").uppercased(), org: org)
        }
        return nil
    }
}
