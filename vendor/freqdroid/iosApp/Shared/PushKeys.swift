import CryptoKit
import Foundation
import Security

/// The push relay's sealed-box key pair and registration, in a Keychain access group the app
/// shares with its Notification Service Extension. Compiled into both targets.
///
/// Items are readable after the first unlock, so a push that arrives while the iPhone is locked
/// still opens, and stay on this device (no backup, no iCloud Keychain): the relay registration
/// and its key belong to this install.
///
/// Crypto is Apple's CryptoKit only, so the app uses no encryption beyond the system's (export
/// compliance: docs/app-store.md): an X25519 key pair, and single-shot HPKE (RFC 9180) with
/// `Curve25519_SHA256_ChachaPoly`, which the relay seals with `cryptography`'s HPKE
/// (pushRelay/crypto.py). The key is the same 32-byte X25519 key libsodium makes, so a key pair
/// created by an earlier build still works. Android keeps libsodium sealed boxes.
enum PushKeys {
    /// What a sealed message is for; the relay binds it into the encryption, so a push can't be
    /// passed off as a manage secret or the other way round.
    enum Purpose {
        case push, manageSecret

        var info: Data {
            switch self {
            case .push: Data("freqdroid push v2".utf8)
            case .manageSecret: Data("freqdroid manage secret v2".utf8)
            }
        }
    }

    /// HPKE's encapsulated key for X25519: the first 32 bytes of what the relay sends.
    private static let encapsulatedKeyBytes = 32

    private static let service = "com.codeskraps.freqdroid.push"
    private static let secretKeyAccount = "push.secretKey"
    private static let publicKeyAccount = "push.publicKey"

    /// `<team>.com.codeskraps.freqdroid.shared`, from Info.plist (both targets set it from
    /// the same build setting as their keychain-access-groups entitlement).
    private static var accessGroup: String? {
        Bundle.main.object(forInfoDictionaryKey: "FreqDroidKeychainGroup") as? String
    }

    // MARK: - Items

    static func read(_ account: String) -> String? {
        var query = baseQuery(account)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data
        else { return nil }
        return String(data: data, encoding: .utf8)
    }

    /// Stores `value`, or deletes the item when nil. False if the Keychain refused.
    @discardableResult
    static func write(_ account: String, _ value: String?) -> Bool {
        let deleted = SecItemDelete(baseQuery(account) as CFDictionary)
        guard let value else { return deleted == errSecSuccess || deleted == errSecItemNotFound }
        var item = baseQuery(account)
        item[kSecValueData as String] = Data(value.utf8)
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        return SecItemAdd(item as CFDictionary, nil) == errSecSuccess
    }

    private static func baseQuery(_ account: String) -> [String: Any] {
        var query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecUseDataProtectionKeychain as String: true,
        ]
        if let accessGroup { query[kSecAttrAccessGroup as String] = accessGroup }
        return query
    }

    // MARK: - Key pair

    /// The public key (32 raw bytes), creating and storing a key pair on first use. Nil if the
    /// Keychain refused. The app calls this before registering; the extension only reads.
    static func publicKey(create: Bool = true) -> Data? {
        if let key = privateKey() { return key.publicKey.rawRepresentation }
        guard create else { return nil }
        let key = Curve25519.KeyAgreement.PrivateKey()
        guard write(secretKeyAccount, key.rawRepresentation.base64EncodedString()),
              write(publicKeyAccount, key.publicKey.rawRepresentation.base64EncodedString())
        else {
            write(secretKeyAccount, nil)
            return nil
        }
        return key.publicKey.rawRepresentation
    }

    /// Opens what the relay sealed to this device for `purpose`; nil without a key pair or if it
    /// doesn't open (not ours, tampered with, or meant for the other purpose).
    static func open(_ sealed: Data, for purpose: Purpose) -> Data? {
        guard let key = privateKey(), sealed.count > encapsulatedKeyBytes else { return nil }
        do {
            var recipient = try HPKE.Recipient(
                privateKey: key,
                ciphersuite: .Curve25519_SHA256_ChachaPoly,
                info: purpose.info,
                encapsulatedKey: sealed.prefix(encapsulatedKeyBytes)
            )
            return try recipient.open(sealed.dropFirst(encapsulatedKeyBytes))
        } catch {
            return nil
        }
    }

    private static func privateKey() -> Curve25519.KeyAgreement.PrivateKey? {
        guard let sk = read(secretKeyAccount).flatMap({ Data(base64Encoded: $0) }),
              let key = try? Curve25519.KeyAgreement.PrivateKey(rawRepresentation: sk)
        else { return nil }
        return key
    }
}
