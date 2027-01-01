import AppIntents
import WidgetKit

/// The widget's one setting (hold it, Edit Widget).
struct SelectBotIntent: WidgetConfigurationIntent {
    static let title: LocalizedStringResource = "Choose bot"
    static let description = IntentDescription("Show all bots or one of them.")

    /// Nil until chosen: all bots.
    @Parameter(title: "Bot")
    var bot: BotSelection?
}

/// All bots, or one.
struct BotSelection: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Bot"
    static let defaultQuery = BotSelectionQuery()

    /// "summary" or "bot:<id>", as on Android.
    let id: String
    let name: String

    var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(name)") }

    static let summaryId = "summary"

    /// Nil for all bots.
    var botId: Int64? { id.hasPrefix("bot:") ? Int64(id.dropFirst(4)) : nil }
}

struct BotSelectionQuery: EntityQuery {

    func entities(for identifiers: [BotSelection.ID]) async throws -> [BotSelection] {
        let all = selections()
        // A deleted bot stays chosen, so the widget says so rather than turning into all bots.
        return identifiers.map { id in all.first { $0.id == id } ?? BotSelection(id: id, name: "Removed bot") }
    }

    func suggestedEntities() async throws -> [BotSelection] { selections() }

    func defaultResult() async -> BotSelection? { selections().first }

    private func selections() -> [BotSelection] {
        let bots = SnapshotStore.load()?.cards.compactMap { card in
            card.botId.map { BotSelection(id: "bot:\($0)", name: card.title) }
        }
        return [BotSelection(id: BotSelection.summaryId, name: "All bots")] + (bots ?? [])
    }
}
