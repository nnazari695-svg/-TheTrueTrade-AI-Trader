import FreqDroidKit
import Foundation
import UIKit

/// The Swift half of the push relay on iPhone (Kotlin: `IosPushPlatform` in the shared module):
/// APNs registration for `FcmRegistrar`, and the Keychain items in `PushKeys`.
final class PushPlatform: NSObject, IosPushPlatform {

    static let shared = PushPlatform()

    /// Callbacks waiting for APNs; touched on the main thread only.
    private var waiting: [(String?) -> Void] = []

    /// A build run from Xcode gets device tokens for the APNs sandbox, every other build for
    /// production; the relay must send to the matching host.
    let relayPlatform: String = PushPlatform.usesSandbox() ? "ios-sandbox" : "ios"

    func requestDeviceToken(completion: @escaping (String?) -> Void) {
        DispatchQueue.main.async {
            self.waiting.append(completion)
            UIApplication.shared.registerForRemoteNotifications()
        }
    }

    /// From the app delegate.
    func didRegister(deviceToken: Data) {
        deliver(deviceToken.map { String(format: "%02x", $0) }.joined())
    }

    /// From the app delegate (no network, no aps-environment entitlement, ...).
    func didFailToRegister(_ error: Error) {
        print("FreqDroid: APNs registration failed: \(error.localizedDescription)")
        deliver(nil)
    }

    private func deliver(_ token: String?) {
        let callbacks = waiting
        waiting = []
        callbacks.forEach { $0(token) }
    }

    func publicKeyBase64() -> String? {
        PushKeys.publicKey()?.base64EncodedString()
    }

    /// The relay's claim answer: the manage secret, sealed with HPKE on iPhone (the Kotlin name
    /// is from Android, where it's a libsodium sealed box).
    func openSealedBox(ciphertextBase64: String) -> String? {
        guard let sealed = Data(base64Encoded: ciphertextBase64),
              let plaintext = PushKeys.open(sealed, for: .manageSecret)
        else { return nil }
        return plaintext.base64EncodedString()
    }

    func readItem(key: String) -> String? {
        PushKeys.read(key)
    }

    func writeItem(key: String, value: String?) {
        PushKeys.write(key, value)
    }

    /// `aps-environment` from the embedded provisioning profile. App Store and TestFlight builds
    /// carry no profile and always use production.
    private static func usesSandbox() -> Bool {
        #if targetEnvironment(simulator)
        return true
        #else
        guard let url = Bundle.main.url(forResource: "embedded", withExtension: "mobileprovision"),
              let data = try? Data(contentsOf: url),
              // The profile is a signed CMS envelope around a plain XML plist.
              let text = String(data: data, encoding: .isoLatin1),
              let start = text.range(of: "<?xml"),
              let end = text.range(of: "</plist>", range: start.upperBound..<text.endIndex),
              let plist = try? PropertyListSerialization.propertyList(
                  from: Data(text[start.lowerBound..<end.upperBound].utf8), format: nil
              ) as? [String: Any],
              let entitlements = plist["Entitlements"] as? [String: Any]
        else { return false }
        return entitlements["aps-environment"] as? String == "development"
        #endif
    }
}
