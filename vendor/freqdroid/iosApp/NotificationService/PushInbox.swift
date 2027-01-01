import Foundation

/// Leaves a decrypted push for the app's notification inbox: one JSON file per push in the app
/// group's `PushInbox/` folder, which the app's `IosPushInbox` (shared module) imports and
/// deletes. Keep the fields in step with its `Entry`.
enum PushInbox {
    private static let appGroup = "group.com.codeskraps.freqdroid"

    static func add(_ push: WebhookPush, id: String) {
        guard let folder = FileManager.default
            .containerURL(forSecurityApplicationGroupIdentifier: appGroup)?
            .appendingPathComponent("PushInbox", isDirectory: true)
        else { return }
        var entry: [String: Any] = [
            "id": id,
            "botName": push.botName,
            "title": push.title,
            "message": push.message,
            "receivedAt": Int64(Date().timeIntervalSince1970 * 1000),
        ]
        if let type = push.type { entry["type"] = type }
        let safeName = id.unicodeScalars.allSatisfy { CharacterSet.alphanumerics.contains($0) || $0 == "-" }
            ? id : UUID().uuidString
        do {
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            let data = try JSONSerialization.data(withJSONObject: entry)
            try data.write(
                to: folder.appendingPathComponent("\(safeName).json"),
                options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]
            )
        } catch {
            // The notification still shows; it just won't be in the in-app list.
        }
    }
}
