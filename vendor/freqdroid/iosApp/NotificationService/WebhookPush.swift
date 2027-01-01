import Foundation

/// A decrypted FreqTrade webhook, worded exactly as Android words it (`parseFcmPayload` in
/// core/notifications FcmPayload.kt, `WebhookAlert.isLiquidationWarning` in :domain). Keep the
/// three in step.
///
///  - title: `title` → `bot_name` → `type` → "FreqDroid"
///  - message: `message` → `status` → raw text, as sent, for the inbox (which draws `*bold*` and `` `code` ``)
///  - body: message with that markdown stripped, for the notification banner
///  - bot: `bot_name` → `name`
struct WebhookPush {
    let title: String
    /// For the notification banner: `message` with `*bold*` and `` `code` `` stripped.
    let body: String
    /// As the webhook sent it, markers kept, for the in-app inbox (`PushInbox`).
    let message: String
    /// Empty when the webhook doesn't name its bot.
    let botName: String
    let type: String?

    private static let defaultTitle = "FreqDroid"

    static func parse(_ data: Data) -> WebhookPush {
        let text = String(decoding: data, as: UTF8.self).trimmingCharacters(in: .whitespacesAndNewlines)
        if text.hasPrefix("{"), let parsed = try? parseObject(text) {
            return parsed
        }
        return WebhookPush(title: defaultTitle, body: stripMarkdown(text), message: text, botName: "", type: nil)
    }

    /// Throws where Kotlin's `jsonPrimitive` throws (a field that is an object or array), so the
    /// same webhooks fall back to the raw text.
    private static func parseObject(_ text: String) throws -> WebhookPush? {
        guard let obj = try JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String: Any] else {
            return nil
        }
        let explicitTitle = try primitive(obj["title"]).flatMap(nonBlank)
        let botName = try primitive(obj["bot_name"]) ?? primitive(obj["name"]) ?? ""
        let type = try primitive(obj["type"]).flatMap(nonBlank)
        let title = explicitTitle ?? nonBlank(botName) ?? type ?? defaultTitle
        let rawBody = try primitive(obj["message"]) ?? primitive(obj["status"]) ?? text
        return WebhookPush(
            title: title, body: stripMarkdown(rawBody), message: rawBody, botName: botName, type: type
        )
    }

    private struct NotAPrimitive: Error {}

    /// A JSON string, number or boolean as text (like kotlinx's `contentOrNull`); nil for null or absent.
    private static func primitive(_ value: Any?) throws -> String? {
        switch value {
        case nil, is NSNull:
            return nil
        case let string as String:
            return string
        case let number as NSNumber:
            if CFGetTypeID(number) == CFBooleanGetTypeID() { return number.boolValue ? "true" : "false" }
            return number.stringValue
        default:
            throw NotAPrimitive()
        }
    }

    private static func nonBlank(_ s: String) -> String? {
        s.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : s
    }

    // `*bold*` (FreqTrade, Telegram) or `**bold**` (a hand-written template), as Android strips.
    private static let bold = try! NSRegularExpression(pattern: #"(\*\*?)([^*]+)\1"#)
    private static let code = try! NSRegularExpression(pattern: #"`([^`]+)`"#)

    static func stripMarkdown(_ text: String) -> String {
        let unbolded = bold.stringByReplacingMatches(
            in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "$2"
        )
        return code.stringByReplacingMatches(
            in: unbolded, range: NSRange(unbolded.startIndex..., in: unbolded), withTemplate: "$1"
        )
    }

    private static let liquidation = try! NSRegularExpression(
        pattern: #"liquidation[ _]warning"#, options: .caseInsensitive
    )

    var isLiquidationWarning: Bool {
        if type?.lowercased() == "liquidation_warning" { return true }
        return [body, title].contains { text in
            Self.liquidation.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) != nil
        }
    }
}
