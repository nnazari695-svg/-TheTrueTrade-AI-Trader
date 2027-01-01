import WidgetKit

struct BotEntry: TimelineEntry {
    let date: Date
    /// Nil for all bots.
    let botId: Int64?
    /// Nil until the app has been opened.
    let snapshot: WidgetSnapshot?
}

struct BotTimelineProvider: AppIntentTimelineProvider {

    func placeholder(in context: Context) -> BotEntry {
        BotEntry(date: .now, botId: nil, snapshot: .sample)
    }

    func snapshot(for configuration: SelectBotIntent, in context: Context) async -> BotEntry {
        let saved = SnapshotStore.load()
        // The gallery shows what the widget looks like, also without bots.
        if context.isPreview, saved?.cards.first?.figures == nil {
            return BotEntry(date: .now, botId: nil, snapshot: .sample)
        }
        return BotEntry(date: .now, botId: configuration.bot?.botId, snapshot: saved)
    }

    /// The app reloads the widgets when it has new figures. In between only the date matters:
    /// "Today" goes at midnight UTC, and the time of the figures becomes a date at midnight here.
    func timeline(for configuration: SelectBotIntent, in context: Context) async -> Timeline<BotEntry> {
        let snapshot = SnapshotStore.load()
        let now = Date.now
        let midnights = [Calendar.utc, Calendar.current].compactMap {
            $0.nextDate(after: now, matching: DateComponents(hour: 0, minute: 0), matchingPolicy: .nextTime)
        }
        let dates = [now] + Set(midnights).sorted()
        return Timeline(
            entries: dates.map { BotEntry(date: $0, botId: configuration.bot?.botId, snapshot: snapshot) },
            policy: .atEnd
        )
    }
}
