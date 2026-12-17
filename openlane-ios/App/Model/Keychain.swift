import Foundation
import Security

/// Small Keychain helper. Items live in the app group's access group so the tunnel can read them
/// (the Proton password is handed to it by reference). iOS encrypts Keychain items on the device.
enum Keychain {
    private static let service = "app.openlane.vpn"

    private static func base(_ account: String, group: Bool) -> [String: Any] {
        var q: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
        ]
        if group { q[kSecAttrAccessGroup as String] = AppGroup.id }
        return q
    }

    /// Unsigned simulator builds have no access groups; fall back to the app's own keychain there.
    private static var useGroup: Bool = true

    @discardableResult
    static func set(_ value: String?, for account: String) -> Bool {
        guard let value = value, !value.isEmpty else {
            SecItemDelete(base(account, group: useGroup) as CFDictionary)
            return true
        }
        let data = Data(value.utf8)
        var status = write(data, account, group: useGroup)
        if status == errSecMissingEntitlement || status == -34018 {
            useGroup = false
            status = write(data, account, group: false)
        }
        return status == errSecSuccess
    }

    private static func write(_ data: Data, _ account: String, group: Bool) -> OSStatus {
        let q = base(account, group: group)
        let update: [String: Any] = [kSecValueData as String: data]
        var status = SecItemUpdate(q as CFDictionary, update as CFDictionary)
        if status == errSecItemNotFound {
            var add = q
            add[kSecValueData as String] = data
            add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
            status = SecItemAdd(add as CFDictionary, nil)
        }
        return status
    }

    static func get(_ account: String) -> String? {
        for group in (useGroup ? [true, false] : [false]) {
            var q = base(account, group: group)
            q[kSecReturnData as String] = true
            q[kSecMatchLimit as String] = kSecMatchLimitOne
            var out: CFTypeRef?
            if SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let data = out as? Data {
                return String(data: data, encoding: .utf8)
            }
        }
        return nil
    }

    /// A persistent reference to the item (what NETunnelProviderProtocol.passwordReference wants).
    static func reference(_ account: String) -> Data? {
        for group in (useGroup ? [true, false] : [false]) {
            var q = base(account, group: group)
            q[kSecReturnPersistentRef as String] = true
            q[kSecMatchLimit as String] = kSecMatchLimitOne
            var out: CFTypeRef?
            if SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let data = out as? Data {
                return data
            }
        }
        return nil
    }
}
