import Foundation
import OSLog
import UserNotifications

/// Which step failed, never what the push said.
private let log = Logger(subsystem: "com.codeskraps.freqdroid", category: "push")

/// Opens push relay notifications (docs/push-relay.md → iPhone (APNs)).
///
/// The relay sends an alert with placeholder text, `mutable-content` and the FreqTrade webhook
/// sealed to this iPhone's key in `p` (HPKE, `v` 2; see PushKeys). iOS runs this extension before showing it, even when the
/// app isn't running: it opens the box, puts the bot's title and message in place of the
/// placeholder (worded as on Android, see WebhookPush), and files the message for the app's
/// inbox. Whatever goes wrong, iOS still shows the notification, with the placeholder text.
final class NotificationService: UNNotificationServiceExtension {

    private var contentHandler: ((UNNotificationContent) -> Void)?
    private var content: UNMutableNotificationContent?

    override func didReceive(
        _ request: UNNotificationRequest,
        withContentHandler contentHandler: @escaping (UNNotificationContent) -> Void
    ) {
        guard let content = request.content.mutableCopy() as? UNMutableNotificationContent else {
            contentHandler(request.content)
            return
        }
        self.contentHandler = contentHandler
        self.content = content

        log.debug("relay push received")
        if let push = Self.open(content.userInfo) {
            content.title = push.title
            content.body = push.body
            // Group per bot like Android, or every bot in one stack (Settings → Notifications → One
            // group for all bots, which the app mirrors into the app group); liquidation warnings
            // stand alone so they aren't folded away.
            if !push.isLiquidationWarning {
                if Self.groupAllBots {
                    content.threadIdentifier = "all-bots"
                } else if !push.botName.isEmpty {
                    content.threadIdentifier = "bot-\(push.botName)"
                }
            }
            // The app knows it's a relay push; the ciphertext needn't stay in Notification Center.
            content.userInfo = ["freqdroid_push": "relay"]
            PushInbox.add(push, id: request.identifier)
        }
        contentHandler(content)
        self.contentHandler = nil
    }

    override func serviceExtensionTimeWillExpire() {
        if let contentHandler, let content {
            contentHandler(content)
        }
        contentHandler = nil
    }

    /// `GROUP_ALL_BOTS_KEY` in `:domain`'s NtfySettings.kt, written by the app (GroupAllBots.ios.kt).
    private static var groupAllBots: Bool {
        UserDefaults(suiteName: "group.com.codeskraps.freqdroid")?.bool(forKey: "notifications_group_all_bots") ?? false
    }

    private static func open(_ userInfo: [AnyHashable: Any]) -> WebhookPush? {
        guard userInfo["v"] as? String == "2",
              let sealed = (userInfo["p"] as? String).flatMap({ Data(base64Encoded: $0) })
        else {
            log.error("not a relay push (no v=2 or p)")
            return nil
        }
        guard let plaintext = PushKeys.open(sealed, for: .push) else {
            log.error("push didn't open (no key pair in the Keychain, or not ours)")
            return nil
        }
        return WebhookPush.parse(plaintext)
    }
}
